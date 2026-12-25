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
    for (const price of [app.MONTHLY_PRICE, app.YEARLY_PRICE, app.LIFETIME_PRICE]) assert.ok(new RegExp(`<strong data-copy="price\\w+">\\${price}</strong>`).test(page), `${file}: ${price}`);
    assert.ok(page.includes(`Best value · save ${app.YEARLY_SAVING}`), file);
  }
});

test('Every language has the same three prices, for every country', () => {
  const pages = fs.readdirSync(site).filter(name => fs.existsSync(path.join(site, name, 'premium/index.html')))
    .flatMap(name => [`${name}/index.html`, `${name}/premium/index.html`]);
  assert.ok(pages.length >= 36);
  for (const file of pages) {
    const prices = [...read(file).matchAll(/<p class="plan-price">[\s\S]*?<strong data-copy="price\w+">([^<]+)<\/strong>/g)].map(match => match[1].replace(/[^\d.,]/g, '').replace(',', '.'));
    assert.deepEqual(prices.slice(0, 3), [app.MONTHLY_PRICE, app.YEARLY_PRICE, app.LIFETIME_PRICE].map(price => price.slice(1)), file);
  }
});
test('Included AI subtitle hours and assistant requests match the web app everywhere they are promised',()=>{
  const {load}=require('../../web/tests/load.cjs');
  const app=load('lib/premiumAi.ts',{'./streamTicket':{},'./config':{config:{}}});
  const {hours,liveHours,assistantRequests}=require('./premium-ai-subtitles.json');
  assert.deepEqual([hours,liveHours,assistantRequests],[app.PREMIUM_AI_HOURS,app.PREMIUM_AI_LIVE_HOURS,app.PREMIUM_ASSISTANT_REQUESTS]);
  const worker=fs.readFileSync(path.join(__dirname,'../../resolver-worker/wrangler.toml'),'utf8');
  assert.ok(worker.includes(`ASSISTANT_MONTHLY_REQUESTS = "${assistantRequests}"`));
  const site=path.join(__dirname,'..');
  assert.match(fs.readFileSync(path.join(site,'premium/index.html'),'utf8'),new RegExp(`Up to ${hours} hours of films and series`));
  // Every version of the AI subtitle guide names the same number.
  const guides=[...fs.readFileSync(path.join(site,'ai-subtitles-android-tv/index.html'),'utf8').matchAll(/hreflang="[^"]+" href="https:\/\/arvio\.tv([^"]+)"/g)].map(match=>match[1]);
  assert.ok(guides.length>12);
  for(const guide of guides)assert.match(fs.readFileSync(path.join(site,guide,'index.html'),'utf8'),new RegExp(`\\b${hours}\\b`),guide);
});
