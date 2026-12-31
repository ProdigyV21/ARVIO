const { test } = require('node:test');
const assert = require('node:assert/strict');
const { load } = require('./load.cjs');

const MB = 1024 * 1024;
const film = (type = 'video/x-matroska', total = 900 * MB, init = {}) => () => new Response(new Uint8Array(2), { status: 206, headers: { 'content-type': type, 'content-range': `bytes 0-1/${total}` }, ...init });
const playlist = (text) => () => new Response(text, { headers: { 'content-type': 'application/vnd.apple.mpegurl' } });
const blocked = () => { throw new TypeError('Failed to fetch'); };

function api(routes) {
  const seen = [];
  const module = load('lib/directPlayback.ts', {}, { fetch: async (url, init = {}) => {
    seen.push([String(url), init.headers?.Range]);
    assert.equal(init.credentials, 'omit');
    if (!routes[url]) throw new Error(`Unexpected ${url}`);
    return routes[url](init);
  } });
  return { seen, read: (url, options) => module.readableFromPage(url, { pageProtocol: 'https:', ...options }) };
}

test('a film whose host answers ranges is read straight from its host', async () => {
  const h = api({ 'https://cdn.example/film.mkv': film() });
  assert.equal(await h.read('https://cdn.example/film.mkv'), true);
  assert.deepEqual(h.seen, [['https://cdn.example/film.mkv', 'bytes=0-1']]);
});

test('refusals, error pages, placeholders and hosts without ranges are not direct', async () => {
  for (const answer of [blocked, () => new Response('no', { status: 403 }), film('text/html; charset=utf-8'), film('application/json'), film('video/mp4', MB),
    () => new Response(new Uint8Array(2), { headers: { 'content-type': 'video/mp4' } })]) {
    assert.equal(await api({ 'https://cdn.example/film.mkv': answer }).read('https://cdn.example/film.mkv'), false);
  }
});

test('an http:// film on the secure page is refused without a request', async () => {
  const h = api({});
  assert.equal(await h.read('http://cdn.example/film.mkv'), false);
  assert.equal(h.seen.length, 0);
});

test('HLS counts only when its first segment can be read too', async () => {
  const master = '#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow/index.m3u8\n';
  const media = '#EXTM3U\n#EXTINF:4,\nhttps://segments.example/1.ts\n';
  for (const [segment, expected] of [[() => new Response(new Uint8Array(2), { headers: { 'content-type': 'video/mp2t' } }), true], [blocked, false]]) {
    const h = api({ 'https://cdn.example/master.m3u8': playlist(master), 'https://cdn.example/low/index.m3u8': playlist(media), 'https://segments.example/1.ts': segment });
    assert.equal(await h.read('https://cdn.example/master.m3u8', { hls: true }), expected);
    assert.equal(h.seen.length, 3);
  }
});

test('a playlist behind a link without an extension is recognised by its type', async () => {
  const h = api({ 'https://cdn.example/play?id=1': playlist('#EXTM3U\n#EXTINF:4,\n/1.ts\n'), 'https://cdn.example/1.ts': film('video/mp2t', 5) });
  assert.equal(await h.read('https://cdn.example/play?id=1'), true);
});

test('a slow host does not hold up the start, and a host that refused is not asked again', async () => {
  const h = api({ 'https://slow.example/film.mkv': (init) => new Promise((_, reject) => init.signal.addEventListener('abort', () => reject(new Error('aborted')))) });
  const started = Date.now();
  assert.equal(await h.read('https://slow.example/film.mkv', { budgetMs: 40 }), false);
  assert.ok(Date.now() - started < 1000);
  assert.equal(await h.read('https://slow.example/film.mkv', { budgetMs: 40 }), false);
  assert.equal(h.seen.length, 1);
});

test('a cancelled start does not mark the host as refusing', async () => {
  const controller = new AbortController();
  let first = true;
  const h = api({ 'https://cdn.example/film.mkv': (init) => first ? (first = false, new Promise((_, reject) => init.signal.addEventListener('abort', () => reject(new Error('aborted'))))) : film()() });
  const pending = h.read('https://cdn.example/film.mkv', { signal: controller.signal });
  controller.abort();
  assert.equal(await pending, false);
  assert.equal(await h.read('https://cdn.example/film.mkv'), true);
});
