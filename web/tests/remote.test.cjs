const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { load } = require('./load.cjs');

const remote = load('lib/remote.ts', { './http': {} });
const plain = (value) => JSON.parse(JSON.stringify(value));
const state = (id, playback, name = 'TV') => JSON.stringify({ type: 'state', id, name, playback });

test('the list of TVs follows what the relay says', () => {
  let tvs = remote.readRemoteMessage([], state('tv-1', null, 'Living room'), 5);
  tvs = remote.readRemoteMessage(tvs, state('tv-2', { title: 'Dune' }), 6);
  tvs = remote.readRemoteMessage(tvs, state('tv-1', { title: 'Alien' }, 'Living room'), 7);
  assert.deepEqual(plain(tvs), [{ id: 'tv-1', name: 'Living room', typing: false, profile: false, playback: { title: 'Alien' }, at: 7 }, { id: 'tv-2', name: 'TV', typing: false, profile: false, playback: { title: 'Dune' }, at: 6 }]);
  for (const noise of ['pong', 'null', '{}', '{"type":"state"}', '{"type":"other","id":"tv-1"}']) assert.equal(remote.readRemoteMessage(tvs, noise), tvs);
  assert.equal(remote.readRemoteMessage(tvs, '{"type":"gone","id":"tv-1"}').map((tv) => tv.id).join(), 'tv-2');
});

test('the position counts along while it plays and stops at the end', () => {
  const at = (playback, now) => remote.positionNow({ id: 'a', name: 'TV', at: 1_000, playback }, now);
  assert.equal(at({ position: 5_000, duration: 60_000, playing: true, speed: 1.5 }, 3_000), 8_000);
  assert.equal(at({ position: 5_000, duration: 60_000, playing: false, speed: 1 }, 3_000), 5_000);
  assert.equal(at({ position: 5_000, duration: 60_000, playing: true, speed: 1 }, 900_000), 60_000);
});

test('a title survives its way through the address, anything else does not', () => {
  const title = { type: 'tv', id: 1399, title: 'Game & #1', season: 0, episode: 2 };
  assert.deepEqual(plain(remote.readTitleHash(remote.titleHash(title))), title);
  for (const wrong of ['', '#guest=abc', '#open=%', '#open=null', '#open={"type":"app","id":1}', '#open={"type":"movie","id":"1"}']) assert.equal(remote.readTitleHash(wrong), null, wrong);
});

const tick = () => new Promise((done) => setTimeout(done));
const tv = (playback, more = {}) => ({ id: 'tv-1', name: 'Living room', typing: false, profile: false, playback, at: Date.now(), ...more });

test('the page hears what the TV does as soon as it changes, and that the TV is out of reach', async () => {
  const calls = remote.remoteCalls(() => {});
  calls.update(tv({ title: 'Dune', playing: false, position: 5_000, duration: 60_000, speed: 1 }), false);
  const first = await (await calls.call('/state?v=')).json();
  assert.deepEqual(plain({ ...first, playback: first.playback.position }), { v: first.v, device: 'Living room', typing: false, profile: false, playback: 5_000 });
  let second;
  void calls.call(`/state?v=${first.v}`).then(async (answer) => { second = await answer.json(); });
  await tick();
  assert.equal(second, undefined);
  calls.update(tv(null, { typing: true, profile: true }), false);
  await tick();
  assert.deepEqual([second.playback, second.typing, second.profile], [null, true, true]);
  const cut = calls.call(`/state?v=${second.v}`);
  calls.update(tv(null), true);
  await assert.rejects(cut);
  await assert.rejects(calls.call('/command', { body: '{"t":"key","k":"up"}' }));
  await assert.rejects(calls.call('/command', { body: '{"t":"text","v":"Dune"}' }));
});

test('the sleep timer counts down while the TV has no news', async () => {
  const calls = remote.remoteCalls(() => {});
  calls.update(tv({ title: 'Dune', playing: true, position: 0, duration: 9e6, speed: 1, sleepLeft: 900_000 }, { at: Date.now() - 240_000 }), false);
  const { playback } = await (await calls.call('/state?v=')).json();
  assert.ok(Math.abs(playback.sleepLeft - 660_000) < 1_000, String(playback.sleepLeft));
});

test('the TV on screen changes only when somebody picks another one', () => {
  const [attic, cellar] = ['attic', 'cellar'].map((id) => tv(null, { id }));
  const show = (devices, chosen, shown) => remote.tvOnScreen(devices, chosen, shown)?.id;
  assert.equal(show([], 'attic', attic), undefined);
  assert.equal(show([attic, cellar], '', undefined), 'attic');
  assert.equal(show([attic, cellar], 'cellar', attic), 'cellar');
  assert.equal(show([cellar, attic], '', attic), 'attic');
  assert.equal(show([cellar], 'attic', attic), 'attic');
  assert.equal(show([cellar], '', attic), 'attic');
});

test('a TV that was away is asked again, and a page that opens meanwhile knows', async () => {
  const sent = [];
  const calls = remote.remoteCalls((command) => sent.push(command.what));
  calls.update(tv(null), true);
  await assert.rejects(calls.call('/state?v='));
  const state = calls.call('/state?v=');
  const home = calls.call('/browse/home');
  calls.reconnected();
  assert.deepEqual(sent, ['home']);
  calls.update(tv(null), false);
  assert.deepEqual(sent, ['home', 'home']);
  assert.equal((await state).ok, true);
  calls.hear(JSON.stringify({ type: 'answer', id: 'tv-1', r: 1, status: 200, body: {} }));
  assert.equal((await home).ok, true);
});

test('a question gets its own answer, and is asked again when the connection was renewed meanwhile', async () => {
  const sent = [];
  const calls = remote.remoteCalls((command) => sent.push(plain(command)));
  calls.update(tv(null), false);
  const search = calls.call('/browse/search?q=dune%202'), open = calls.call('/command', { body: '{"t":"open","type":"movie","id":1,"play":true}' });
  assert.deepEqual(sent[0], { q: 'dune 2', t: 'browse', what: 'search', r: 1 });
  calls.reconnected();
  assert.deepEqual(sent.slice(2), [sent[0]]);
  calls.hear(JSON.stringify({ type: 'answer', id: 'tv-2', r: 1, status: 200, body: 'of another TV' }));
  calls.hear(JSON.stringify({ type: 'answer', id: 'tv-1', r: 2, status: 409, body: { error: 'no_profile' } }));
  calls.hear(JSON.stringify({ type: 'answer', id: 'tv-1', r: 1, status: 200, body: { items: [] } }));
  assert.deepEqual([(await open).ok, (await open).status], [false, 409]);
  assert.deepEqual(plain(await (await search).json()), { items: [] });
});

test('a press waits for nobody, and a TV that does not answer is no success', async () => {
  const calls = remote.remoteCalls(() => {});
  assert.equal((await calls.call('/command', { body: '{"t":"key","k":"up"}' })).ok, true);
  assert.equal((await calls.call('/command', { body: '{"t":"text","v":"Dune"}', wait: 5 })).ok, false);
});

test('a held button sends its repeats one by one, and counts as pressed only once one was sent', async (t) => {
  t.mock.timers.enable({ apis: ['setTimeout'] });
  const page = fs.readFileSync(path.join(__dirname, '../../app/src/main/assets/remote/index.html'), 'utf8');
  const part = (from, to) => page.slice(page.indexOf(from), page.indexOf(to));
  const sent = [], answers = [];
  const call = (_, { body }) => new Promise((done) => { sent.push(JSON.parse(body).k); answers.push(() => done({ ok: true })); });
  const settle = () => new Promise((done) => setImmediate(done));
  const { key, hold } = new Function('call', 'token', 'status', 'tap', 'document',
    part('let queue=', 'window.remoteKey') + part('const REPEATS=', 'function press(') + 'return {key,hold}')(call, 'token', () => {}, () => {}, { querySelector: () => null });
  let pressed = false;
  key('down', true);
  const release = hold('right', () => { pressed = true; });
  t.mock.timers.tick(400);
  await settle();
  // The repeat of the button before is still on its way: letting go now has to send the press.
  assert.deepEqual([pressed, sent], [false, ['down']]);
  answers[0]();
  await settle();
  t.mock.timers.tick(130);
  await settle();
  t.mock.timers.tick(130);
  await settle();
  assert.deepEqual([pressed, sent], [true, ['down', 'right']]);
  release();
  answers[1]();
  await settle();
  t.mock.timers.tick(1_000);
  await settle();
  assert.deepEqual(sent, ['down', 'right']);
});

test('a title refused without a profile or a connection comes back with them, any other does not', async () => {
  const page = fs.readFileSync(path.join(__dirname, '../../app/src/main/assets/remote/index.html'), 'utf8');
  const part = (from, to) => page.slice(page.indexOf(from), page.indexOf(to));
  const refused = async (online, profile, ...later) => {
    const shown = [];
    const { openTitle, offer } = new Function('online', 'profile', 'shown', 'answers', 'let wanted=null,starting;const web=null,token=null,T={},toast=()=>{},closeSheet=()=>{},show=()=>{},open_=()=>{},which=()=>{},setTimeout=()=>{},send=async()=>answers.shift(),details=item=>{wanted=null;shown.push(item)};'
      + part('const openTitle=', 'const at=item') + part('function offer()', 'token?start()') + 'return {openTitle,offer}')(online, profile, shown, [false, ...later]);
    for (const _ of [false, ...later]) await openTitle({ type: 'tv', id: 1399, title: 'Dune' }, true, { season: 1, episode: 2 });
    offer();
    offer();
    return shown;
  };
  const title = { type: 'tv', id: 1399, title: 'Dune', season: 1, episode: 2 };
  assert.deepEqual([await refused(true, false), await refused(false, true), await refused(true, true), await refused(false, true, true)], [[title], [title], [], []]);
});

test('ARVIO Web shows the page the TV serves', () => {
  const page = fs.readFileSync(path.join(__dirname, '../../app/src/main/assets/remote/index.html'), 'utf8').replace(/\r\n/g, '\n');
  assert.equal(require('../lib/remotePage.json').html, page, 'run node scripts/generate-translations.mjs in web');
  // What RemoteScreen.tsx fills in.
  for (const place of ['/*CONFIG*/null', 'url(/inter.ttf)']) assert.equal(page.split(place).length, 2, place);
});

test('a TV address needs no port, and nothing but a TV address passes', () => {
  assert.equal(remote.tvAddress(' 192.168.1.5 '), '192.168.1.5:8120');
  assert.equal(remote.tvAddress('http://tv.local:8122/#x'), 'tv.local:8122');
  for (const wrong of ['', 'javascript:alert(1)', '192.168.1.5:99999', 'a b', 'user@tv']) assert.equal(remote.tvAddress(wrong), null, wrong);
});
