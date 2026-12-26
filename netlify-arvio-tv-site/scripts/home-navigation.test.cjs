const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const site = path.resolve(__dirname, '..');
const read = file => fs.readFileSync(path.join(site, file), 'utf8');
const PLAY = 'https://play.google.com/store/apps/details?id=com.arvio.tv';

for (const file of ['index.html', 'es/index.html', 'pt-br/index.html', 'nl/index.html', 'ar/index.html']) {
  test(`${file}: the menu leads to the guides, Premium, GitHub, the app and ARVIO Web`, () => {
    const header = read(file).match(/<header class="nav">([\s\S]*?)<\/header>/u)[1];
    for (const link of [/href="[^"]*\/(?:guides|guias|handleidingen)\/"/u, /href="#premium"/u, /href="https:\/\/github\.com\/ProdigyV21\/ARVIO"/u, /href="#get-app"/u]) assert.match(header, link);
    assert.match(header, /class="btn small web" href="https:\/\/web\.arvio\.tv\/" data-premium-placement="header-membership"/u);
    assert.ok(!header.includes('target="_blank"'), 'ARVIO Web should navigate directly');
  });
  test(`${file}: the free app is offered in the opening screen and in its own section`, () => {
    const html = read(file);
    assert.ok(html.includes(`id="go-main" href="${PLAY}"`));
    const free = html.match(/<section class="free" id="get-app"[\s\S]*?<\/section>/u)[0];
    for (const href of [PLAY, '/apk', 'https://github.com/ProdigyV21/ARVIO']) assert.ok(free.includes(`href="${href}"`), href);
  });
  test(`${file}: links within the page have a target`, () => {
    const html = read(file);
    for (const [, id] of html.matchAll(/href="#([\w-]+)"/gu)) assert.ok(html.includes(`id="${id}"`), id);
  });
}

test('the terms page states the refund, the contact and the same prices', () => {
  const terms = fs.readFileSync(path.join(site, 'terms/index.html'), 'utf8');
  assert.match(terms, /<section id="refunds"/u);
  assert.match(terms, /within 7 days of paying/u);
  assert.match(terms, /mailto:arvio\.app@gmail\.com/u);
  for (const price of ['$2.99', '$25', '$69']) assert.ok(terms.includes(price), price);
  for (const file of ['index.html', 'nl/index.html', 'premium/index.html', 'nl/premium/index.html']) {
    const html = fs.readFileSync(path.join(site, file), 'utf8');
    assert.ok(html.includes('href="/terms/#refunds"') && html.includes('href="/terms/"'), file);
  }
});
