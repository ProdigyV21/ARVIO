const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const root = path.resolve(__dirname, '..');
const read = (file) => fs.readFileSync(path.join(root, file), 'utf8');
const hubs = [...read('guides/index.html').matchAll(/rel="alternate" hreflang="([^"]+)" href="https:\/\/arvio\.tv\/([^"]+)"/gu)].filter(([, language]) => language !== 'x-default').map(([, , route]) => `${route}index.html`);
const { strings } = JSON.parse(read('scripts/guides-hub-copy.json'));
const count = (text, pattern) => (text.match(pattern) ?? []).length;

test('the guides page has the same parts in every language', () => {
  assert.equal(hubs.length, 19);
  assert.equal(Object.keys(strings).length, 19);
  const english = read('guides/index.html');
  for (const file of hubs) {
    const html = read(file);
    for (const [part, pattern] of [['guides', /data-search="/gu], ['subjects', /<section class="topic"/gu], ['devices', /<article>/gu], ['questions', /<details>/gu], ['search', /id="guide-search"/gu]]) {
      assert.equal(count(html, pattern), count(english, pattern), `${file}: ${part}`);
    }
    assert.ok(html.includes('<header class="nav">') && html.includes('class="language-links"'), `${file}: menu and footer of the homepage`);
    assert.doesNotMatch(html, /undefined|<\/?1>|data-[il]="/u, file);
  }
});

test('every translation is complete and keeps its links', () => {
  for (const [language, copy] of Object.entries(strings)) {
    assert.deepEqual(Object.keys(copy), Object.keys(strings.en), language);
    for (const [key, text] of Object.entries(copy)) {
      assert.ok(text.trim(), `${language}.${key}`);
      assert.equal(count(text, /<1>.+?<\/1>/gu), count(strings.en[key], /<1>.+?<\/1>/gu), `${language}.${key}: link`);
    }
  }
});

test('guides share one menu and footer with the homepage', () => {
  const footer = read('index.html').match(/<footer>[\s\S]*?<\/footer>/u)[0];
  const links = [...footer.matchAll(/<nav aria-label="Footer"[\s\S]*?<\/nav>/gu)][0][0].match(/href="[^"]+"/gu);
  for (const name of fs.readdirSync(root)) {
    const file = path.join(name, 'index.html');
    if (!fs.existsSync(path.join(root, file)) || !read(file).includes('/guides/guide.css')) continue;
    const html = read(file);
    for (const link of links) assert.ok(html.includes(link), `${file}: footer misses ${link}`);
    assert.ok(!html.includes('site-header'), `${file}: old menu`);
  }
});
