const test = require('node:test');
const assert = require('node:assert/strict');
const { load } = require('./load.cjs');

const remote = load('lib/remote.ts', { './http': {} });
const plain = (value) => JSON.parse(JSON.stringify(value));
const state = (id, playback, name = 'TV') => JSON.stringify({ type: 'state', id, name, playback });

test('the list of TVs follows what the relay says', () => {
  let tvs = remote.readRemoteMessage([], state('tv-1', null, 'Living room'), 5);
  tvs = remote.readRemoteMessage(tvs, state('tv-2', { title: 'Dune' }), 6);
  tvs = remote.readRemoteMessage(tvs, state('tv-1', { title: 'Alien' }, 'Living room'), 7);
  assert.deepEqual(plain(tvs), [{ id: 'tv-1', name: 'Living room', playback: { title: 'Alien' }, at: 7 }, { id: 'tv-2', name: 'TV', playback: { title: 'Dune' }, at: 6 }]);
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
  assert.deepEqual(plain(remote.openCommand(title)), { t: 'open', play: true, type: 'tv', id: 1399, season: 0, episode: 2 });
  assert.deepEqual(plain(remote.openCommand({ type: 'movie', id: 603, title: 'x' })), { t: 'open', play: true, type: 'movie', id: 603 });
  for (const wrong of ['', '#guest=abc', '#open=%', '#open=null', '#open={"type":"app","id":1}', '#open={"type":"movie","id":"1"}']) assert.equal(remote.readTitleHash(wrong), null, wrong);
});

test('a title is asked for until the TV plays exactly that', () => {
  const film = { type: 'movie', id: 603, title: 'x' }, episode = { type: 'tv', id: 603, title: 'x', season: 0, episode: 2 };
  for (const other of [null, undefined, { type: 'tv', id: 603 }, { type: 'movie', id: 604 }]) assert.equal(remote.isPlaying(other, film), false);
  assert.equal(remote.isPlaying({ type: 'movie', id: 603 }, film), true);
  assert.equal(remote.isPlaying({ type: 'tv', id: 603, season: 0, episode: 1 }, episode), false);
  assert.equal(remote.isPlaying({ type: 'tv', id: 603, season: 0, episode: 2 }, episode), true);
  assert.equal(remote.isPlaying({ type: 'tv', id: 603, season: 0, episode: 1 }, { type: 'tv', id: 603, title: 'x' }), true);
});

test('a subtitle that is only a number on its site gets a readable name', () => {
  const names = (...labels) => plain(remote.trackNames(labels.map((label) => ({ label, selected: false }))));
  assert.deepEqual(names('English - 4167735', 'French - 88123', 'English · 4167733', 'English · Forced', 'Movie 2019'), ['English 1', 'French 1', 'English 2', 'English · Forced', 'Movie 2019']);
});

test('a TV address needs no port, and nothing but a TV address passes', () => {
  assert.equal(remote.tvAddress(' 192.168.1.5 '), '192.168.1.5:8120');
  assert.equal(remote.tvAddress('http://tv.local:8122/#x'), 'tv.local:8122');
  for (const wrong of ['', 'javascript:alert(1)', '192.168.1.5:99999', 'a b', 'user@tv']) assert.equal(remote.tvAddress(wrong), null, wrong);
});
