const test = require('node:test');
const assert = require('node:assert/strict');
const { load } = require('./load.cjs');
const policy = load('lib/entitlementPolicy.ts');
const { premiumPurchaseOffer } = load('lib/premiumPurchaseOffer.ts', { './entitlementPolicy': policy });
const now = Date.UTC(2026, 10, 17);
const paid = { entitled: true, reason: 'subscription', source: 'kofi', plan: 'yearly', expiresAt: '2027-11-17T00:00:00Z' };

test('selected monthly and annual offers keep their exact total and renewal terms', () => {
  for (const regional of [false, true]) {
    const monthly = premiumPurchaseOffer('monthly', regional, null, now);
    assert.equal(monthly.total, '$2.99');
    assert.equal(monthly.period, '/ month');
    assert.equal(monthly.saving, null);
  }
  const standard = premiumPurchaseOffer('yearly', false, null, now);
  assert.deepEqual([standard.total, standard.saving, standard.monthlyEquivalent], ['$25', '30%', '$2.08']);
  const regional = premiumPurchaseOffer('yearly', true, null, now);
  assert.equal(regional.total, '$10');
  assert.equal(regional.period, '/ 12 months');
  assert.equal(regional.saving, '72%');
  assert.equal(regional.monthlyEquivalent, '$0.83');
  for (const region of [false, true]) {
    const lifetime = premiumPurchaseOffer('lifetime', region, null, now);
    assert.deepEqual([lifetime.total, lifetime.period, lifetime.saving, lifetime.active], ['$69', 'once', null, false]);
  }
});

test('any existing valid access prevents a duplicate purchase, irrespective of the selected plan', () => {
  for (const plan of ['monthly', 'yearly']) for (const reason of ['subscription', 'grace', 'partner']) {
    assert.equal(premiumPurchaseOffer(plan, false, { ...paid, reason }, now).active, true);
  }
  assert.equal(premiumPurchaseOffer('monthly', false, { ...paid, plan: 'monthly' }, now).active, true);
  assert.equal(premiumPurchaseOffer('yearly', false, { ...paid, plan: 'monthly' }, now).active, true);
});

test('members with an end date can still buy lifetime; lifetime members are never charged again', () => {
  for (const plan of ['monthly', 'yearly']) assert.equal(premiumPurchaseOffer('lifetime', false, { ...paid, plan }, now).active, false);
  const forever = { ...paid, plan: 'lifetime', expiresAt: null };
  for (const plan of ['monthly', 'yearly', 'lifetime']) assert.equal(premiumPurchaseOffer(plan, false, forever, now).active, true);
});

test('a plan query, expired access and legacy trials cannot grant Premium', () => {
  assert.equal(premiumPurchaseOffer('yearly', true, null, now).active, false);
  assert.equal(premiumPurchaseOffer('yearly', true, { ...paid, entitled: false }, now).active, false);
  assert.equal(premiumPurchaseOffer('yearly', true, { ...paid, expiresAt: '2026-11-16T00:00:00Z' }, now).active, false);
  assert.equal(premiumPurchaseOffer('yearly', true, { ...paid, reason: 'trial' }, now).active, false);
  assert.equal(premiumPurchaseOffer('yearly', true, { ...paid, source: 'trial' }, now).active, false);
});
