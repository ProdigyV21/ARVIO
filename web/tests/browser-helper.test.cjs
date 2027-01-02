// The ARVIO Browser Helper: what goes through it, and that every part speaks the same language.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { load } = require('./load.cjs');

const ROOT = path.resolve(__dirname, '../..');
const extension = (name) => fs.readFileSync(path.join(ROOT, 'browser-extension', name), 'utf8');
const live = load('lib/liveTvPlayback.ts');
const helper = load('lib/browserHelper.ts');
const { helperFetchOver, asResponse } = load('lib/helperFetch.ts', {}, { DOMException, TypeError, MessageChannel });
const CHROME = { pageProtocol: 'https:', mse: true, nativeHls: true, preferNativeHls: false };
const VLC = { 'User-Agent': 'VLC/3.0.20 LibVLC/3.0.20' };
const summary = (plan) => Array.from(plan.attempts).map((a) => `${a.route}:${a.transport}${a.hlsEngine ? `/${a.hlsEngine}` : ''}:${a.variant}`);

/** The bridge frame's side of the line. */
function bridge(answer) {
  const { port1, port2 } = new MessageChannel();
  const seen = [];
  port2.onmessage = async ({ data }) => { seen.push(data); if (data.type === 'open') { const reply = await answer(data); if (reply) port2.postMessage({ id: data.id, ...reply }, reply.body ? [reply.body] : []); } };
  return { ask: helperFetchOver(port1), seen, close: () => { port1.close(); port2.close(); } };
}

test('only what a page cannot do itself goes to the helper at once', () => {
  assert.equal(helper.onlyHelperCanFetch('http://p.example/a.m3u8', undefined, 'https:'), true);
  assert.equal(helper.onlyHelperCanFetch('http://p.example/a.m3u8', undefined, 'http:'), false);
  assert.equal(helper.onlyHelperCanFetch('http://localhost:8080/a.m3u8', undefined, 'https:'), false);
  assert.equal(helper.onlyHelperCanFetch('https://p.example/a.m3u8', { referer: 'https://a.example/' }, 'https:'), true);
  assert.equal(helper.onlyHelperCanFetch('https://p.example/a.m3u8', { Authorization: 'x' }, 'https:'), false);
});

test('phones, TVs and browsers without its extensions are not offered it', () => {
  const chrome = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0 Safari/537.36';
  assert.equal(helper.helperSupported(chrome), true);
  assert.equal(helper.helperSupported(`${chrome} Edg/159.0.0.0`), true);
  assert.equal(helper.helperSupported('Mozilla/5.0 (Linux; Android 15; Pixel) AppleWebKit/537.36 Chrome/159.0.0.0 Mobile Safari/537.36'), false);
  assert.equal(helper.helperSupported('Mozilla/5.0 (iPhone; CPU iPhone OS 26_0 like Mac OS X) AppleWebKit/605.1.15 CriOS/159.0 Mobile/15E148 Safari/604.1'), false);
  assert.equal(helper.helperSupported('Mozilla/5.0 (SMART-TV; Linux; Tizen 8.0) AppleWebKit/537.36 Chrome/108.0 Safari/537.36'), false);
});

test('an http:// channel plays through the helper alone; an https one tries its own host first', () => {
  const routes = { helper: VLC };
  assert.deepEqual(summary(live.planLiveAttempts({ url: 'http://p.example/live/u/p/1.ts' }, CHROME, routes)), ['helper:mpegts:original', 'helper:hls/mse:twin']);
  const own = live.planLiveAttempts({ url: 'https://p.example/a.m3u8' }, CHROME, routes);
  assert.deepEqual(summary(own), ['direct:hls/mse:original', 'direct:hls/native:original', 'helper:hls/mse:original']);
  const headers = live.planLiveAttempts({ url: 'https://p.example/a.m3u8', headers: { Referer: 'https://a.example/', 'User-Agent': 'own' } }, CHROME, routes);
  assert.equal(headers.attempts[0].route, 'helper');
  assert.deepEqual({ ...headers.attempts[0].helper }, { 'User-Agent': 'own', Referer: 'https://a.example/' }, "the channel's own headers win");
});

test('a provider that refused the helper is not asked again on that connection', () => {
  const plan = live.planLiveAttempts({ url: 'https://p.example/live/u/p/1.m3u8' }, CHROME, { helper: VLC });
  const direct = plan.attempts.find((a) => a.route === 'direct'), helped = plan.attempts.find((a) => a.route === 'helper');
  const context = { relayTicket: false };
  const refused = (attempt, httpStatus) => [{ attempt, fault: { kind: 'network', httpStatus } }];
  assert.equal(live.attemptAllowed(helped, refused(direct, 403), context), true, 'a player header may be all it wants');
  assert.equal(live.attemptAllowed(helped, refused(direct, 429), context), false);
  assert.equal(live.attemptAllowed(direct, refused(helped, 403), context), false);
});

test('an answer arrives as a stream with the address it ended at', async () => {
  const line = bridge(({ url, headers }) => ({ status: 206, url: 'http://1.2.3.4/a.ts', headers: [['content-range', 'bytes 0-3/9'], ['x-asked', `${url} ${headers.range}`]],
    body: new ReadableStream({ start(sink) { sink.enqueue(new Uint8Array([1, 2])); sink.enqueue(new Uint8Array([3, 4])); sink.close(); } }) }));
  const response = asResponse(await line.ask('http://p.example/a.ts', { headers: { range: 'bytes=0-3' } }), 'http://p.example/a.ts');
  assert.equal(response.status, 206);
  assert.equal(response.url, 'http://1.2.3.4/a.ts');
  assert.equal(response.redirected, true);
  assert.equal(response.headers.get('x-asked'), 'http://p.example/a.ts bytes=0-3');
  assert.deepEqual([...new Uint8Array(await response.arrayBuffer())], [1, 2, 3, 4]);
  line.close();
});

test('a failure looks like a failed fetch, and stopping reaches the other side', async () => {
  const line = bridge(({ url }) => url.includes('slow') ? null : { error: 'no route' });
  await assert.rejects(line.ask('http://p.example/a.ts'), (error) => error.name === 'TypeError' && error.message === 'Failed to fetch');
  const controller = new AbortController();
  const waiting = line.ask('http://p.example/slow.ts', { signal: controller.signal });
  setImmediate(() => controller.abort());
  await assert.rejects(waiting, { name: 'AbortError' });
  await new Promise((resolve) => setTimeout(resolve, 20));
  assert.deepEqual(line.seen.map((message) => message.type), ['open', 'open', 'stop']);
  line.close();
});

test('the extension serves web.arvio.tv only and the page finds its frame', () => {
  const manifest = JSON.parse(extension('manifest.json'));
  assert.deepEqual(manifest.content_scripts[0].matches, ['https://web.arvio.tv/*']);
  assert.deepEqual(manifest.web_accessible_resources, [{ resources: ['bridge.html'], matches: ['https://web.arvio.tv/*'] }]);
  assert.match(extension('announce.js'), /dataset\.arvioHelper = chrome\.runtime\.getURL\("bridge\.html"\)/);
  assert.match(extension('bridge.js'), /event\.source !== parent \|\| !fromPage\(event\.origin\)/);
  assert.doesNotMatch(Object.keys(manifest).join(), /key|update_url/, 'the stores refuse these');
});

test('the download is the extension in this repository (node scripts/pack-browser-helper.mjs)', async () => {
  const { pack, TARGET } = await import('../scripts/pack-browser-helper.mjs');
  assert.ok(pack().equals(fs.readFileSync(TARGET)));
});

test('a separate window is offered for http:// addresses the browser can play by itself, once that page is live', async () => {
  const page = (features) => load('lib/separateWindow.ts', { './config': { config: { selfHosted: false, resolverUrl: 'https://relay.example/' } } },
    { fetch: async (url) => { assert.equal(url, 'https://relay.example/health'); return { ok: true, json: async () => ({ features }) }; } });
  const early = page(['tv-guide']);
  assert.equal(await early.separateWindowReady(), false);
  assert.equal(early.separateWindowUrl(['http://p.example/1.m3u8'], '', '', true), null);
  const { separateWindowReady, separateWindowUrl } = page(['tv-guide', 'play-page', 'play-page-https']);
  assert.equal(await separateWindowReady(), true);
  const link = separateWindowUrl(['http://p.example/1.ts', 'http://p.example/1.m3u8?t=a#b', 'https://p.example/2.m3u8', ''], 'Één & twee', 'x', true);
  assert.equal(new URL(link).origin, 'http://play.arvio.tv');
  assert.equal(new URL(link).search, '', 'nothing of it is sent to the page\'s server');
  assert.deepEqual(JSON.parse(decodeURIComponent(new URL(link).hash.slice(1))).urls, ['http://p.example/1.m3u8?t=a#b']);
  assert.equal(separateWindowUrl(['http://p.example/1.m3u8'], '', '', false), null);
  assert.equal(separateWindowUrl(['https://p.example/1.m3u8'], '', '', true), null);
  assert.ok(separateWindowUrl(['https://p.example/1.m3u8'], '', '', true, true), 'its pieces lead to http://');
  assert.equal(separateWindowUrl(['https://p.example/1.ts'], '', '', true, true), null);
  const older = page(['play-page']);
  assert.equal(await older.separateWindowReady(), true);
  assert.equal(older.separateWindowUrl(['https://p.example/1.m3u8'], '', '', true, true), null, 'the page there cannot play it yet');
});

test('a channel is handed to the window when only its pieces are blocked', async () => {
  // What a page sees: a list it may read, and a piece that redirects to http://.
  const web = (answers) => async (url, init = {}) => {
    const answer = answers[url];
    if (!answer) throw new TypeError('Failed to fetch');
    const how = init.redirect === 'manual' ? 'manual' : init.mode === 'no-cors' ? 'blind' : 'read';
    if (!(how in answer)) throw new TypeError('Failed to fetch');
    return { ok: true, url, type: answer[how], headers: new Headers({ 'content-type': 'application/vnd.apple.mpegurl' }), text: async () => answer.list ?? '' };
  };
  const list = 'https://p.example/1.m3u8', piece = 'https://p.example/a.ts';
  const readable = { read: 'cors', blind: 'opaque', list: '#EXTM3U\n#EXTINF:8,\na.ts\n' };
  const page = (answers, userAgent = 'Chrome/140') => load('lib/separateWindow.ts', { './config': { config: {} } }, { fetch: web(answers), navigator: { userAgent }, AbortSignal, URL });
  const verdict = (answers) => page(answers).blockedChannel(list);
  assert.equal(await verdict({ [list]: readable, [piece]: { manual: 'opaqueredirect' } }), 'pieces');
  assert.equal(await verdict({ [list]: { ...readable, list: 'http://p.example/a.ts' } }), 'pieces');
  assert.equal(await verdict({ [list]: readable, [piece]: { manual: 'cors', blind: 'opaque', read: 'cors' } }), null, 'nothing is blocked');
  assert.equal(await verdict({ [list]: readable, [piece]: { blind: 'opaque' } }), 'closed');
  assert.equal(await verdict({ [list]: { blind: 'opaque' } }), 'closed');
  assert.equal(await verdict({ [list]: readable }), null, 'the pieces are gone');
  assert.equal(await verdict({}), null, 'the server is gone');

  const lib = page({ [list]: readable, [piece]: { manual: 'opaqueredirect' } });
  await lib.checkBlockedChannel(list);
  await lib.checkBlockedChannel(list);
  assert.deepEqual([...lib.blockedCopies()], [list]);
  const late = lib.checkBlockedChannel(list);
  lib.forgetBlockedCopies();
  await late;
  assert.equal(lib.blockedCopies().length, 0, 'another channel was opened meanwhile');
  const closed = { [list]: { blind: 'opaque' } }, chrome = page(closed), safari = page(closed, 'Safari/605');
  await chrome.checkBlockedChannel(list);
  await safari.checkBlockedChannel(list);
  assert.deepEqual([chrome.blockedCopies().length, safari.blockedCopies().length], [0, 1]);
});

test('the window is offered at once for a channel that needed it before', async () => {
  const values = new Map();
  const localStorage = { getItem: (key) => values.get(key) ?? null, setItem: (key, value) => values.set(key, value) };
  const channel = (id) => `https://p.example/live/${id}.m3u8?token=${Math.random()}`;
  const requests = [];
  // Every piece redirects to where a page may not go.
  const fetch = async (url, init = {}) => {
    requests.push(url);
    if (url.endsWith('/health')) return { ok: true, json: async () => ({ features: ['play-page', 'play-page-https'] }) };
    if (init.redirect === 'manual') return { type: 'opaqueredirect' };
    throw new TypeError('Failed to fetch');
  };
  const visit = () => load('lib/separateWindow.ts', { './config': { config: { selfHosted: false, resolverUrl: 'https://relay.example/' } } },
    { fetch, window: { localStorage }, navigator: { userAgent: 'Chrome/140' }, AbortSignal, URL });
  const first = visit();
  await first.offerKnownWindow(channel(1));
  assert.equal(first.blockedCopies().length, 0, 'nothing is known yet');
  const url = channel(1);
  const [early, late] = await Promise.all([first.checkBlockedChannel(url, 'https://p.example/a.ts'), first.checkBlockedChannel(url)]);
  assert.deepEqual([early, late], ['pieces', 'pieces']);
  assert.equal(requests.filter((request) => request === url).length, 0, 'the provider is not asked for the playlist again');
  assert.deepEqual([...first.blockedCopies()], [url]);

  const second = visit();
  const again = channel(1);
  await second.offerKnownWindow(again);
  assert.deepEqual([...second.blockedCopies()], [again]);
  assert.equal(second.knownWindowChannel(channel(3)), false);
  await second.checkBlockedChannel(channel(2), 'https://p.example/b.ts');
  assert.equal(second.knownWindowChannel(channel(3)), true, 'two channels of this provider needed it');
  second.forgetWindowChannel(channel(3));
  assert.equal(second.knownWindowChannel(channel(3)), false, 'one plays in the app after all');
  assert.equal(second.knownWindowChannel(channel(1)), true);
});

test('video never goes through ARVIO: without a relay of its own an installation gets no relay address', () => {
  const env = { NEXT_PUBLIC_ARVIO_RESOLVER_URL: 'https://resolve.arvio.tv' };
  const { config } = load('lib/config.ts', {}, { process: { env } });
  assert.equal(config.resolverUrl, 'https://resolve.arvio.tv');
  assert.equal(config.mediaRelayUrl, '');
  const resolver = load('lib/resolver.ts', { './config': { config } });
  assert.equal(resolver.resolverMediaUrl('https://h.example/a.m3u8', {}), null);
  assert.equal(resolver.declaredHeaderRelayUrl('https://h.example/a.mp4', { Referer: 'https://a.example/' }), null);
  assert.equal(resolver.resolverDownloadUrl('https://h.example/a.mp4', 'a.mp4'), null);
});

test('a film whose host wants headers: with the helper it is converted through it, without it the file is asked for plainly', async () => {
  const prepare = (installed) => load('lib/prepareBrowserStream.ts', {
    './debrid': { cachedDebridDirectUrl: () => null, parseDebridStream: () => null },
    './streamCompatibility': { playbackPlan: () => ({ route: 'here', method: 'remux' }), canTryRemux: () => true, canTryNative: () => true, streamTransport: () => 'file', streamContainer: () => 'mkv' },
    './homeServerPlayback': {},
    './browserHelper': { helperInstalled: () => installed, onlyHelperCanFetch: helper.onlyHelperCanFetch },
    './playerRecovery': load('lib/playerRecovery.ts'),
    './resolver': { declaredHeaderRelayUrl: () => null }
  }).prepareBrowserStream({ url: 'https://h.example/a.mkv', behaviorHints: { proxyHeaders: { request: { Referer: 'https://a.example/', Accept: '*/*', 'Icy-MetaData': '1' } } } }, {});
  const through = await prepare(true);
  assert.equal(through.remux, true);
  assert.equal(through.url, 'https://h.example/a.mkv');
  assert.equal(through.behaviorHints.proxyHeaders.request.Referer, 'https://a.example/', 'the helper sends it');
  const plain = await prepare(false);
  assert.equal(plain.helperWanted, true);
  assert.equal(plain.remux, true);
  assert.equal(plain.behaviorHints.proxyHeaders.request, undefined);
});
