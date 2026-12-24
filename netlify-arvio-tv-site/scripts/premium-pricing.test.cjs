const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { load } = require('../../web/tests/load.cjs');

const site = path.join(__dirname, '..');
const app = load('lib/premiumPrices.ts');
const read = file => fs.readFileSync(path.join(site, file), 'utf8');

test('The website shows the same prices as the hosted app', () => {
  for (const file of ['index.html', 'premium/index.html']) {
    const page = read(file);
    for (const price of [app.MONTHLY_PRICE, app.YEARLY_PRICE, app.LIFETIME_PRICE]) assert.ok(page.includes(`<strong>${price}</strong>`), `${file}: ${price}`);
    assert.ok(page.includes(`Best value · save ${app.YEARLY_SAVING}`), file);
  }
});

test('Every language has the same three prices, for every country', () => {
  const pages = fs.readdirSync(site).filter(name => fs.existsSync(path.join(site, name, 'premium/index.html')))
    .flatMap(name => [`${name}/index.html`, `${name}/premium/index.html`]);
  assert.ok(pages.length >= 36);
  for (const file of pages) {
    const prices = [...read(file).matchAll(/<p class="plan-price">[\s\S]*?<strong>([^<]+)<\/strong>/g)].map(match => match[1].replace(/[^\d.,]/g, '').replace(',', '.'));
    assert.deepEqual(prices.slice(0, 3), [app.MONTHLY_PRICE, app.YEARLY_PRICE, app.LIFETIME_PRICE].map(price => price.slice(1)), file);
  }
});
