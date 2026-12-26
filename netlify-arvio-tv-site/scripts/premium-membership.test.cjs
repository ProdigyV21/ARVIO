const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { run } = require('./premium-journey.test.cjs');

const site = path.resolve(__dirname, '..');
const read = file => fs.readFileSync(path.join(site, file), 'utf8');
const premium = read('premium/index.html');
const copies = JSON.parse(read('premium/languages.json'));
const terms = JSON.parse(read('scripts/premium-membership-terms.json'));
const web = 'https://web.arvio.tv/';
const kofi = 'https://ko-fi.com/arvio/tiers';
const offer = JSON.parse(read('scripts/premium-offer-copy.json'));
function links(html) {
  return [...html.matchAll(/<a\b([^>]+)>([\s\S]*?)<\/a>/gu)].map(([, attributes, content]) => ({
    href: attributes.match(/\bhref="([^"]+)"/u)?.[1],
    placement: attributes.match(/\bdata-premium-placement="([^"]+)"/u)?.[1],
    classes: attributes.match(/\bclass="([^"]+)"/u)?.[1]?.split(/\s+/u) ?? [],
    text: content.replace(/<[^>]*>/gu, '').trim(),
  }));
}

test('Premium leads with hosted ARVIO Web and sends every plan to the web app', () => {
  const anchors = links(premium);
  const open = anchors.find(link => link.placement === 'hero-membership');
  assert.equal(open.href, web);
  assert.ok(open.classes.includes('button') && open.classes.includes('preview-button'));
  for (const placement of ['plan-monthly', 'plan-yearly', 'plan-lifetime', 'support-membership']) {
    const expected = placement === 'support-membership' ? web : web + '?premium_plan=' + placement.slice('plan-'.length);
    assert.equal(anchors.find(link => link.placement === placement)?.href, expected, placement);
  }
  // Ko-fi is only a secondary management link, never a button.
  for (const link of anchors.filter(link => link.href?.startsWith('https://ko-fi.com'))) {
    assert.equal(link.placement, 'manage-membership');
    assert.ok(!link.classes.includes('button'));
  }
  assert.match(premium, /<strong data-copy="priceMonthly">\$2\.99<\/strong>/u);
  assert.match(premium, /<strong data-copy="priceYearly">\$25<\/strong>/u);
  assert.match(premium, /Best value · save 30%/u);
  assert.match(premium, /One payment, no automatic renewal/u);
  assert.match(premium, /Message us within 7 days for a full refund\./u);
  assert.match(premium, /href="https:\/\/discord\.gg\/UavuEYMfQ4"/u);
  assert.doesNotMatch(premium, /coffee|trial|No payment required/iu);
  assert.match(premium, /Android &amp; TV stay free/u);
  // The support line closes the plans; it is never the headline.
  assert.ok(premium.indexOf('Your membership supports development.') > premium.indexOf('data-premium-placement="plan-yearly"'));
  assert.ok(premium.indexOf('<video') < premium.indexOf('id="plans"'), 'The tour belongs at the top');
  assert.match(premium, /<video[^>]+controls muted playsinline preload="none" poster="\/assets\/promo\/arvio-premium-poster.webp"/u);
});

test('The 12-month pass saving matches the monthly price', () => {
  assert.equal(Math.round((1 - 25 / (2.99 * 12)) * 100), 30);
});

test('Premium remains usable in English without JavaScript or translated-copy requests', () => {
  assert.equal(links(premium).filter(link => link.href === '#plans' && link.classes.includes('membership-button')).length, 2);
  assert.equal(links(premium).filter(link => link.href?.startsWith(web + '?premium_plan=')).length, 3);
  for (const key of new Set([...premium.matchAll(/data-copy="([A-Za-z]+)"/gu)].map(match => match[1]))) {
    for (const [locale, copy] of Object.entries(copies)) assert.ok(copy[key]?.trim(), `${locale}: ${key}`);
  }
});

test('Every Premium locale has explicit monthly terms, plan copy and a localized action', () => {
  for (const [locale, copy] of Object.entries(copies)) {
    const base = locale.split('-')[0];
    const termKey = locale.startsWith('no-') ? 'nb' : locale in terms ? locale : base;
    assert.equal(copy.membershipTerms, terms[termKey], locale);
    assert.ok(copy.open.endsWith('ARVIO Web') || copy.open.includes('ARVIO Web'), locale);
    for (const key of Object.keys(offer.en)) assert.ok(copy[key]?.trim(), `${locale}: ${key}`);
    for (const key of ['trial', 'trialNoPayment', 'trialEligibility', 'afterTrial', 'coffee', 'join']) {
      assert.equal(Object.hasOwn(copy, key), false, `${locale}: stale ${key}`);
    }
    if (base !== 'en') assert.notEqual(copy.membershipTerms, terms.en, locale);
  }
  for (const locale of ['es-ES', 'pt-BR', 'nl-NL', 'de-DE', 'fr-FR', 'ja-JP']) {
    assert.notEqual(copies[locale].headline, offer.en.headline, locale);
    assert.notEqual(copies[locale].refund, offer.en.refund, locale);
  }
  assert.equal(copies['en-US'].refund, "Doesn't work on your device? Message us within 7 days for a full refund.");
});

test('Public Premium routes and generation sources never promise free trial access', () => {
  for (const file of [
    'index.html', 'es/index.html', 'pt-br/index.html', 'premium/index.html',
    'arvio-web/index.html', 'es/arvio-web/index.html', 'pt-br/arvio-web/index.html',
    'browser-playback-guide/index.html', 'premium-redirect.html', 'premium-redirect.js',
    'scripts/build-premium.py', 'scripts/generate-localized-homepages.mjs',
    'scripts/generate-localized-guides.mjs', 'media-kit/reviewer-brief.txt',
  ]) {
    assert.doesNotMatch(read(file), /\btrial\b|Iniciar teste gratuito|Iniciar prueba gratuita|Try it free for 3 days/iu, file);
  }
});

test('Legacy Premium and membership redirects open ARVIO Web without requesting a trial', () => {
  const { premiumDestination } = require('../premium-redirect');
  for (const placement of ['', '/nav', '/hero', '/spotlight', '/preview', '/details', '/faq', '/footer']) {
    const target = new URL(premiumDestination('/go/premium' + placement));
    assert.equal(target.origin, 'https://web.arvio.tv');
    assert.equal(target.searchParams.has('intent'), false);
    assert.equal(target.searchParams.get('utm_campaign'), 'premium');
  }
  for (const placement of ['/nav', '/spotlight', '/details', '/footer']) {
    assert.equal(new URL(premiumDestination('/go/membership' + placement)).origin, 'https://web.arvio.tv');
  }
  assert.equal(premiumDestination('/go/membership/hero'), null);
});

test('Every homepage sends Premium buttons to ARVIO Web and shows every plan', () => {
  const homes = fs.readdirSync(site).filter(name => fs.existsSync(path.join(site, name, 'premium/index.html')));
  assert.equal(homes.length, 18);
  for (const home of ['', ...homes]) {
    const file = path.posix.join(home, 'index.html');
    const html = read(file);
    const anchors = links(html);
    const expected = {
      'header-membership': web, 'premium-section': `${web}?premium_plan=monthly`, 'premium-yearly': `${web}?premium_plan=yearly`,
      'premium-lifetime': `${web}?premium_plan=lifetime`, 'closing-web': web,
    };
    for (const [placement, href] of Object.entries(expected)) {
      const link = anchors.find(anchor => anchor.placement === placement);
      assert.equal(link?.href, href, `${file}: ${placement}`);
      assert.ok(link.classes.includes('btn') && link.text, `${file}: ${placement}`);
    }
    const kofiLinks = anchors.filter(anchor => anchor.href?.startsWith('https://ko-fi.com'));
    assert.deepEqual(kofiLinks.map(anchor => anchor.placement), ['manage-membership'], file);
    assert.ok(!kofiLinks[0].classes.includes('btn'), file);
    // Every homepage links the Premium page in its own language.
    assert.equal(anchors.find(anchor => anchor.placement === 'hero-details')?.href, path.posix.join('/', home, 'premium/'), file);
    assert.equal((html.match(/<article class="plan(?: top)?">/gu) || []).length, 3, file);
    assert.match(html, /href="\/terms\/#refunds" hreflang="en">[^<]*7/u, file);
    assert.doesNotMatch(html, /coffee|café|cafezinho|\b198\b/iu, file);
  }
});
test('Homepage and Premium placements measure web clicks and the secondary Ko-fi link without blocking navigation', async () => {
  for (const url of ['https://arvio.tv/', 'https://arvio.tv/premium/?lang=nl-NL']) {
    for (const placement of ['header-membership', 'hero-membership', 'premium-section', 'premium-yearly', 'premium-lifetime', 'plan-monthly', 'plan-yearly', 'plan-lifetime', 'support-membership']) {
      const result = run({ url, fetchFails: true, destinations: [{ href: web, placement }] });
      assert.equal(new URL(result.activate(0)).origin, 'https://web.arvio.tv');
      await Promise.resolve();
      const click = result.events.find(event => event.event_name === 'web_clicked');
      assert.equal(click.metadata.content, placement);
      assert.equal(click.metadata.page, url.includes('/premium/') ? 'premium' : 'home');
    }
    const manage = run({ url, fetchFails: true, destinations: [{ href: kofi, placement: 'manage-membership' }] });
    assert.equal(manage.activate(0), kofi);
    assert.equal(manage.events.find(event => event.event_name === 'membership_clicked').metadata.content, 'manage-membership');
  }
  for (const navigator of [{ doNotTrack: '1' }, { globalPrivacyControl: true }]) {
    const result = run({ navigator, destinations: [{ href: web, placement: 'hero-membership' }] });
    assert.equal(result.activate(0), web);
    assert.equal(result.events.length, 0);
  }
});

async function renderLocale(locale, available = true) {
  const elements = [...new Set([...premium.matchAll(/data-copy="([A-Za-z]+)"/gu)].map(match => match[1]))]
    .map(key => ({ dataset: { copy: key }, textContent: '' }));
  const images = Array.from({ length: 4 }, () => ({}));
  const hero = {};
  const select = { replaceChildren() {}, append() {}, setAttribute() {}, addEventListener() {} };
  const document = {
    documentElement: { lang: 'en' }, getElementById: () => select, createElement: () => ({}),
    querySelectorAll: selector => selector === '[data-copy]' ? elements : images,
    querySelector: () => hero,
  };
  await vm.runInNewContext(read('premium/premium.js'), {
    document, fetch: async () => ({ ok: available, json: async () => copies }),
    navigator: { languages: [locale] }, location: { href: 'https://arvio.tv/premium/' },
    URL, Intl, history: { replaceState() {} },
  });
  return { document, elements, select };
}

test('Premium renders the new terms correctly for all languages, including RTL', async () => {
  for (const locale of Object.keys(copies)) {
    const result = await renderLocale(locale);
    assert.equal(result.document.documentElement.lang, locale);
    assert.equal(result.document.documentElement.dir, /^(ar|he|fa|ur)-/u.test(locale) ? 'rtl' : 'ltr');
    assert.equal(result.elements.find(element => element.dataset.copy === 'preview').textContent, copies[locale].preview);
    assert.equal(result.elements.find(element => element.dataset.copy === 'membershipTerms').textContent, copies[locale].membershipTerms);
  }
  const fallback = await renderLocale('nl-NL', false);
  assert.equal(fallback.document.documentElement.lang, 'en');
});
