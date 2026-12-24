const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const site = path.resolve(__dirname, '..');
const read = (file) => fs.readFileSync(path.join(site, file), 'utf8');
const codes = (html) => [...html.matchAll(/class="tv-code"[^>]*>([^<]+)</gu)].map((match) => match[1]);
const load = async () => (await import('../netlify/functions/apk.mjs')).handleApk;
const RELEASES = 'https://github.com/ProdigyV21/ARVIO/releases';

const github = (tag, assetStatus) => async (url) => url === `${RELEASES}/latest`
  ? new Response(null, { status: 302, headers: { location: `${RELEASES}/tag/${tag}` } })
  : new Response(null, { status: assetStatus });

test('every page and the README show the same Downloader code', () => {
  const [code] = codes(read('index.html'));
  assert.match(code, /^\d{5,8}$/u);
  assert.notEqual(Number(code), 0, 'placeholder code');
  const locales = fs.readdirSync(site).filter((dir) => fs.existsSync(path.join(site, dir, 'premium/index.html')));
  assert.equal(locales.length, 18);
  for (const file of ['index.html', ...locales.map((dir) => `${dir}/index.html`)]) assert.deepEqual(codes(read(file)), [code, code], file);
  for (const file of ['fire-tv-media-player/index.html', ...locales.map((dir) => `${dir}/arvio-fire-tv/index.html`).filter((file) => fs.existsSync(path.join(site, file)))]) {
    assert.deepEqual(codes(read(file)), [code], file);
  }
  assert.ok(read('fire-tv-media-player/index.html').includes(`<strong class="tv-code-inline">${code}</strong>`));
  assert.ok(read('../README.md').includes(`**\`${code}\`**`));
});

test('/apk sends visitors to the newest signed APK', async () => {
  const response = await (await load())(github('v9.8.7', 302));
  assert.equal(response.status, 302);
  assert.equal(response.headers.get('location'), `${RELEASES}/download/v9.8.7/ARVIO-v9.8.7-sideload-release.apk`);
});

test('/apk falls back to the release page when the APK is missing or GitHub fails', async () => {
  const handle = await load();
  for (const fetchImpl of [github('v9.8.7', 404), async () => new Response(null, { status: 500 }), async () => { throw new Error('offline'); }]) {
    const response = await handle(fetchImpl);
    assert.equal(response.headers.get('location'), `${RELEASES}/latest`);
    assert.match(response.headers.get('netlify-cdn-cache-control'), /max-age=30\b/u);
  }
});
