// Guest browsing: hosted visitors without an account look around Home, Search
// and title pages; Play asks for an account and Premium first.
const test = require('node:test');
const assert = require('node:assert/strict');
const { load, storage } = require('./load.cjs');
const { sourceOf } = require('./sources.cjs');

function guestModule({ paywall = true, selfHosted = false, owner = null, hash = '', href = 'https://web.arvio.tv/' } = {}) {
  const store = storage();
  if (owner !== null) store.values.set('arvio.web.profilesOwner', owner);
  let replaced = null;
  const window = { location: { hash, href }, history: { state: null, replaceState: (_s, _t, url) => { replaced = url; } } };
  const mod = load('lib/guestBrowsing.ts', { './config': { config: { paywallEnabled: paywall, selfHosted } }, './storage': store }, { window });
  return { mod, replaced: () => replaced };
}

test('only hosted browsers that never held an account browse as a guest', () => {
  assert.equal(guestModule().mod.guestBrowsingAvailable(false), true);
  assert.equal(guestModule().mod.guestBrowsingAvailable(true), false, 'signed in');
  assert.equal(guestModule({ paywall: false }).mod.guestBrowsingAvailable(false), false, 'no paywall');
  assert.equal(guestModule({ selfHosted: true }).mod.guestBrowsingAvailable(false), false, 'self-hosted');
  assert.equal(guestModule({ owner: 'someone@example.com' }).mod.guestBrowsingAvailable(false), false, 'cached account data stays private');
  assert.equal(guestModule({ hash: '#access_token=a&refresh_token=b' }).mod.guestBrowsingAvailable(false), false, 'returning from sign-in');
  assert.deepEqual([...guestModule().mod.GUEST_SECTIONS], ['home', 'search']);
});

test('guest sign-in keeps the title and the chosen plan through the auth round trip', () => {
  const { mod, replaced } = guestModule({ href: 'https://web.arvio.tv/?utm_source=site&premium_plan=yearly&open=1&type=tv&id=9' });
  mod.prepareGuestSignIn({ id: 603, mediaType: 'movie' }, 'monthly', 1_800_000_000_000);
  const url = new URL(replaced());
  assert.equal(url.searchParams.get('utm_source'), 'site');
  assert.equal(url.searchParams.get('open'), '1');
  assert.equal(url.searchParams.get('type'), 'movie');
  assert.equal(url.searchParams.get('id'), '603');
  assert.equal(url.searchParams.get('premium_plan'), 'monthly');
  assert.equal(url.searchParams.get('premium_intent_at'), '1800000000000');
  const links = load('lib/partnerLinks.ts', { './premiumAnalytics': { premiumAttributionRedirectParams: () => new URLSearchParams() } });
  assert.equal(links.parsePartnerLink(url.search).status, 'valid');

  const plain = guestModule({ href: 'https://web.arvio.tv/?premium_plan=yearly&premium_intent_at=1' });
  plain.mod.prepareGuestSignIn(null);
  const cleared = new URL(plain.replaced());
  assert.equal(cleared.searchParams.has('premium_plan'), false, 'Sign in alone never selects a plan');
  assert.equal(cleared.searchParams.has('open'), false);
});

test('the shell lets guests in, and Play asks for an account before Premium', () => {
  const shell = sourceOf('components/shell/AppShell.tsx');
  assert.match(shell, /config\.paywallEnabled && !auth && !guest/);
  assert.match(shell, /guest \? <GuestBanner/);
  const gate = sourceOf('components/shell/Paywall.tsx');
  assert.match(gate, /offer && !accountId && <GuestPremiumOffer/);
  assert.match(gate, /offer && accountId && <PremiumOffer/);
  const offer = sourceOf('components/shell/PremiumOffer.tsx');
  const guestOffer = offer.slice(offer.indexOf('export function GuestPremiumOffer'));
  assert.ok(!guestOffer.includes('MembershipCheckout'), 'guests never reach payment without an account');
  assert.match(guestOffer, /prepareGuestSignIn\(selected \?\? null, plan\)/);
});

test('a signed-out browser forgets the previous account before the store reads it, and only then', () => {
  const make = (entries) => { const map = new Map(Object.entries(entries)); return { map, getItem: (k) => map.has(k) ? map.get(k) : null, removeItem: (k) => map.delete(k) }; };
  const account = { 'arvio.web.profilesOwner': '"a@example.com"', 'arvio.web.profiles': '[{"name":"Dad"}]', 'arvio.web.settings': '{}',
    'arvio.web.installed.addons': '[]', 'arvio.web.iptv.playlists': '[]', 'arvio.web.activeProfileId': '"p1"', 'arvio.web.avatarImages': '{}',
    'arvio.web.settings.outbox': 'pending' };
  const { mod } = guestModule();
  const signedOut = make(account);
  assert.equal(mod.clearSignedOutAccountCache(signedOut), true);
  assert.deepEqual([...signedOut.map.keys()], ['arvio.web.settings.outbox'], 'only the cached copies go; pending changes stay');
  const signedIn = make({ ...account, 'arvio.web.supabase.session': '{"userId":"u"}' });
  assert.equal(mod.clearSignedOutAccountCache(signedIn), false);
  assert.equal(signedIn.map.size, 9);
  assert.equal(guestModule({ hash: '#access_token=a&refresh_token=b' }).mod.clearSignedOutAccountCache(make(account)), false, 'returning from sign-in');
  assert.equal(guestModule({ selfHosted: true }).mod.clearSignedOutAccountCache(make(account)), false, 'self-hosted keeps local profiles');
  assert.equal(mod.clearSignedOutAccountCache(make({ 'arvio.web.profiles': '[]' })), false, 'never-signed-in guest data is left alone');
});
