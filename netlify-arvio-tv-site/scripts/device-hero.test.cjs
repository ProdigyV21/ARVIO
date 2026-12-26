// The homepage opens on the visitor's own device: Android and TV see the free app,
// iPhone, iPad, Mac and Windows see ARVIO Web. Every language is a full copy.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const root = path.join(__dirname, '..');
const read = file => fs.readFileSync(path.join(root, file), 'utf8');
const locales = fs.readdirSync(path.join(root, 'scripts/homepage-locales')).map(name => JSON.parse(read(`scripts/homepage-locales/${name}`)));
const pages = ['index.html', ...locales.map(({ meta }) => `${meta.directory}/index.html`)];

function open(html, { userAgent, maxTouchPoints = 0, width = 1440, hash = '' }) {
  const script = html.match(/<script>(\/\* The visitor's own device[\s\S]*?)<\/script>/u)[1];
  const attributes = {}, visited = [];
  vm.runInNewContext(script, {
    navigator: { userAgent, maxTouchPoints, platform: '' }, innerWidth: width,
    location: { hash, replace: url => visited.push(url) },
    document: { documentElement: { setAttribute: (name, value) => { attributes[name] = value; } } },
  });
  return { device: attributes['data-device'], screen: attributes['data-screen'], visited };
}

test('visitors start with their own device', () => {
  const html = read('index.html');
  const chrome = 'AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0';
  const mac = 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15';
  for (const [visitor, device, screen] of [
    [{ userAgent: `Mozilla/5.0 (Linux; Android 14; Pixel 8) ${chrome} Mobile Safari/537.36`, width: 412 }, 'android', 'mobile'],
    [{ userAgent: 'Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 Version/18.0 Mobile/15E148 Safari/604.1', maxTouchPoints: 5, width: 390 }, 'iphone', 'mobile'],
    [{ userAgent: mac, maxTouchPoints: 5, width: 1024 }, 'ipad', 'mobile'],
    [{ userAgent: mac }, 'mac', 'browser'],
    [{ userAgent: `Mozilla/5.0 (Windows NT 10.0; Win64; x64) ${chrome} Safari/537.36` }, 'windows', 'browser'],
    [{ userAgent: `Mozilla/5.0 (Linux; Android 12; BRAVIA 4K) ${chrome} Safari/537.36` }, 'tv', 'tv'],
    [{ userAgent: `Mozilla/5.0 (X11; CrOS x86_64 14541.0.0) ${chrome} Safari/537.36` }, '', 'browser'],
  ]) {
    const result = open(html, visitor);
    assert.deepEqual([result.device, result.screen], [device, screen], visitor.userAgent);
  }
});

test('old links to the film and the screenshots still arrive', () => {
  const html = read('index.html');
  for (const hash of ['#demo', '#screens']) assert.deepEqual(open(html, { userAgent: '', hash }).visited, [`/screenshots/${hash}`]);
  assert.deepEqual(open(html, { userAgent: '', hash: '#plans' }).visited, []);
  const screenshots = read('screenshots/index.html');
  assert.match(screenshots, /id="demo"/u);
  assert.match(screenshots, /id="screens"/u);
});

test('every picture the homepage opens exists', () => {
  const script = read('assets/home/home.js');
  const sets = [...script.matchAll(/set:'(\w+)'[^\]]*screens:\[([^\]]+)\]/gu)];
  assert.equal(sets.length, 3);
  for (const [, set, screens] of sets) for (const [, screen] of screens.matchAll(/'(\w+)'/gu)) {
    assert.ok(fs.existsSync(path.join(root, `assets/home/img/${set}-${screen}.webp`)), `${set}-${screen}.webp`);
  }
  for (const [, file] of read('index.html').matchAll(/\s(?:src|poster|href)="(\/assets\/[^"?]+)/gu)) assert.ok(fs.existsSync(path.join(root, file)), file);
  // The assistant film is named without its ending; the script picks the large or the small copy.
  const film = read('index.html').match(/id="film"[^>]*data-src="([^"]+)"/u)[1];
  for (const ending of ['.mp4', '-m.mp4']) assert.ok(fs.existsSync(path.join(root, film + ending)), film + ending);
});

test('every language is the full homepage in its own words', () => {
  const english = JSON.parse(read('index.html').match(/id="home-copy">([\s\S]*?)<\/script>/u)[1]);
  const keys = [...new Set([...read('index.html').matchAll(/\sdata-[il]="(\w+)"/gu)].map(match => match[1]).concat(Object.keys(english)))].sort();
  assert.equal(locales.length, 18);
  for (const { meta, strings } of locales) {
    assert.deepEqual(Object.keys(strings).sort(), keys, meta.directory);
    const html = read(`${meta.directory}/index.html`);
    assert.ok(!html.includes('href="/guides/guide.css"'), 'not the directory template');
    assert.ok(html.includes(`href="/${meta.directory}/premium/"`), 'Premium link stays in the page language');
    assert.doesNotMatch(html, /\{\w+\}(?!\))[^<]*<\/(?:p|b|h2|td|strong|span|a)>|<\/?\d>/u, 'no open placeholders');
    assert.ok(!html.includes('>Just ask for it.<'), meta.directory);
  }
});

test('the numbers in the English text match the plans and the Downloader code', () => {
  const html = read('index.html');
  const copy = JSON.parse(read('premium/languages.json'))['en-US'] ?? Object.values(JSON.parse(read('premium/languages.json')))[0];
  const { hours, assistantRequests } = JSON.parse(read('scripts/premium-ai-subtitles.json'));
  const code = html.match(/class="tv-code"[^>]*>(\d+)</u)[1];
  for (const text of [`You pay ${copy.priceYearly} once`, `Get 12 months for ${copy.priceYearly}`, `from ${copy.pricePerMonth} a month`, `Up to ${hours} hours of AI subtitles and ${assistantRequests} assistant requests`, `>${hours} hours a month`, `>${assistantRequests} requests a month`, `enter ${code}.`, `Downloader code ${code}`]) assert.ok(html.includes(text), text);
  for (const file of pages) assert.equal((read(file).match(new RegExp(code, 'gu')) || []).length, 3, `${file}: the code in the text, the questions and the TV button`);
});
