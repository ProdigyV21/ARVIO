// Localized homepages lead iPhone, iPad, Mac and Windows visitors to ARVIO Web
// (with its price); Android and TV visitors keep the free app first.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const root = path.join(__dirname, '..');
const homes = { de: 'de', fr: 'fr', nl: 'nl', it: 'it', sv: 'sv', da: 'da', nb: 'no', fi: 'fi', hi: 'hi', he: 'he' };

// Languages with the full translated homepage (scripts/homepage-locales/) use the
// English homepage's own device-aware hero instead of the directory template.
const fullHomes = new Set(fs.readdirSync(path.join(root, 'scripts/homepage-locales')).map(name => name.replace(/\.json$/, '')));

for (const [key, dir] of Object.entries(homes)) {
  if (fullHomes.has(key)) {
    test(`${dir}/ homepage is the full translated homepage with the device-aware hero`, () => {
      const html = fs.readFileSync(path.join(root, dir, 'index.html'), 'utf8');
      assert.ok(!html.includes('href="/guides/guide.css"'), 'not the directory template');
      assert.ok(html.includes("setAttribute('data-device',d)"), 'device-aware hero script kept');
      assert.match(html, /<script defer src="\/assets\/premium-pricing\.js\?v=1"><\/script>/, 'shared country-based pricing is loaded');
      assert.ok(html.includes(`href="/${dir}/premium/"`), 'Premium link stays in the page language');
    });
    continue;
  }
  test(`${dir}/ homepage has the device-aware hero`, () => {
    const html = fs.readFileSync(path.join(root, dir, 'index.html'), 'utf8');
    const locale = JSON.parse(fs.readFileSync(path.join(root, 'scripts/guide-locales', `${key}.json`), 'utf8')).locale;
    assert.match(html, /<div class="actions" id="hero-actions"><a class="button hero-apk" href="https:\/\/play\.google\.com\//);
    assert.match(html, new RegExp(`<a class="button secondary hero-web" href="/${dir}/premium/" data-premium-placement="hero-membership">`));
    assert.ok(html.includes(`<p class="hero-price-note" data-premium-pricing-home data-device-price-summary hidden>${locale.priceNote}</p>`), 'regional price summary retains the page language and starts hidden');
    assert.match(html, /<script defer src="\/assets\/premium-pricing\.js\?v=1"><\/script>/, 'shared country-based pricing is loaded');
    assert.match(html, /if\(\/Android\/i\.test\(u\+' '\+p\)\)return;/, 'Android keeps the app first');
    assert.match(html, /a\.insertBefore\(web,apk\)/);
  });
}
