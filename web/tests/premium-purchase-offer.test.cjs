const test = require('node:test');
const assert = require('node:assert/strict');
const { load } = require('./load.cjs');
const policy = load('lib/entitlementPolicy.ts');
const { premiumPurchaseOffer } = load('lib/premiumPurchaseOffer.ts', { './entitlementPolicy': policy });
const now = Date.UTC(2026, 10, 17);
const paid = { entitled: true, reason: 'subscription', source: 'kofi', plan: 'yearly', expiresAt: '2027-11-17T00:00:00Z' };

test('selected monthly and annual offers keep their exact total and renewal terms', () => {
  const monthly = premiumPurchaseOffer('monthly', null, now);
  assert.deepEqual([monthly.total, monthly.period, monthly.saving], ['$2.99', '/ month', null]);
  const yearly = premiumPurchaseOffer('yearly', null, now);
  assert.deepEqual([yearly.total, yearly.period, yearly.saving, yearly.monthlyEquivalent], ['$25', '/ 12 months', '30%', '$2.08']);
  const lifetime = premiumPurchaseOffer('lifetime', null, now);
  assert.deepEqual([lifetime.total, lifetime.period, lifetime.saving, lifetime.active], ['$69', 'once', null, false]);
});

test('any existing valid access prevents a duplicate purchase, irrespective of the selected plan', () => {
  for (const plan of ['monthly', 'yearly']) for (const reason of ['subscription', 'grace', 'partner']) {
    assert.equal(premiumPurchaseOffer(plan, { ...paid, reason }, now).active, true);
  }
  assert.equal(premiumPurchaseOffer('monthly', { ...paid, plan: 'monthly' }, now).active, true);
  assert.equal(premiumPurchaseOffer('yearly', { ...paid, plan: 'monthly' }, now).active, true);
});

test('members with an end date can still buy lifetime; lifetime members are never charged again', () => {
  for (const plan of ['monthly', 'yearly']) assert.equal(premiumPurchaseOffer('lifetime', { ...paid, plan }, now).active, false);
  const forever = { ...paid, plan: 'lifetime', expiresAt: null };
  for (const plan of ['monthly', 'yearly', 'lifetime']) assert.equal(premiumPurchaseOffer(plan, forever, now).active, true);
});

test('a plan query, expired access and legacy trials cannot grant Premium', () => {
  assert.equal(premiumPurchaseOffer('yearly', null, now).active, false);
  assert.equal(premiumPurchaseOffer('yearly', { ...paid, entitled: false }, now).active, false);
  assert.equal(premiumPurchaseOffer('yearly', { ...paid, expiresAt: '2026-11-16T00:00:00Z' }, now).active, false);
  assert.equal(premiumPurchaseOffer('yearly', { ...paid, reason: 'trial' }, now).active, false);
  assert.equal(premiumPurchaseOffer('yearly', { ...paid, source: 'trial' }, now).active, false);
});
