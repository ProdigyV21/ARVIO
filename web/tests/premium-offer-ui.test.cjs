const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const read = (file) => fs.readFileSync(path.resolve(__dirname, '..', file), 'utf8');

test('landing page and offer show the same plans, prices and refund line', () => {
  const plans = read('components/shell/PremiumPlans.tsx');
  assert.match(read('lib/premiumPurchaseOffer.ts'), /First 200 members only/);
  assert.match(plans, /within 7 days for a full refund/);
  assert.equal((plans.match(/<RefundLine \/>/g) ?? []).length, 2);
  assert.equal((plans.match(/availablePlans\(\)\.map/g) ?? []).length, 2);
  assert.match(read('components/shell/WebFeaturePreview.tsx'), /<PremiumPlans \/>/);
});

test('the offer asks for one choice: pick a plan, then one button', () => {
  const offer = read('components/shell/PremiumOffer.tsx');
  assert.equal((offer.match(/<PlanPicker /g) ?? []).length, 2, 'guests and members get the same picker');
  assert.equal((offer.match(/<MembershipCheckout /g) ?? []).length, 1);
  // The button, its Ko-fi page and its measurement follow the chosen plan.
  assert.ok(offer.includes('<MembershipCheckout key={plan} className="paywall-primary" entry={`explore_${intent}_${plan}`} href={checkoutUrlFor(plan) || undefined}'));
  // The account email is named at checkout; on a TV the QR card does that.
  assert.ok(offer.includes('showEmailHint={!tv}'));
  assert.ok(offer.includes('<PayOnPhone email={auth?.email} plan={plan} />'));
});

test('every buying step is translated in every packaged language', () => {
  const { PLAN_NAMES, PLAN_TERMS } = require('./load.cjs').load('lib/premiumPurchaseOffer.ts', { './entitlementPolicy': {} });
  const phrases = [...Object.values(PLAN_NAMES), ...Object.values(PLAN_TERMS), 'Continue to Ko-fi · {value0}', 'Get the 12-month pass', 'Subscribe monthly', 'Get lifetime Premium',
    'Sign in or create your ARVIO account, then complete payment on Ko-fi.', 'Your plan is ready. Complete payment securely on Ko-fi, then return here.'];
  for (const file of fs.readdirSync(path.resolve(__dirname, '../public/i18n')).filter((name) => name.endsWith('.json'))) {
    const dictionary = JSON.parse(read(`public/i18n/${file}`));
    for (const phrase of phrases) assert.ok(dictionary[phrase] && dictionary[phrase] !== phrase, `${file}: ${phrase}`);
  }
});

test('the play-blocking offer has no exit survey; lapsed members get it as a notice', () => {
  const offer = read('components/shell/PremiumOffer.tsx');
  const dialog = offer.slice(offer.indexOf('export function PremiumOffer('));
  assert.doesNotMatch(dialog, /<ExitSurvey/);
  assert.match(read('components/shell/MemberNotices.tsx'), /<ExitSurvey state=\{state\} account=\{account\} notice \/>/);
});

test('TV-class browsers get a pay-on-phone QR; pop-ups start on their main button and close on Back', () => {
  const offer = read('components/shell/PremiumOffer.tsx');
  assert.match(offer, /isTvClassBrowser\(\)/);
  assert.match(offer, /<PayOnPhone/);
  assert.match(offer, /event\.key === "Escape"/);
  assert.match(offer, /\.premium-picker \.paywall-primary/);
  const checkout = read('components/shell/MembershipCheckout.tsx');
  assert.match(checkout, /querySelector<HTMLElement>\("\.paywall-primary"\)\?\.focus/);
  assert.match(checkout, /Activation usually takes under a minute\./);
  assert.match(checkout, /DISCORD_URL/);
  const plans = read('components/shell/PremiumPlans.tsx');
  assert.match(plans, /navigator\.maxTouchPoints === 0/, 'phones and tablets are not TV-class');
  assert.match(plans, /https:\/\/arvio\.tv\//);
  assert.match(read('components/profile/PinDialog.tsx'), /middleKey\.current\?\.focus\(\)/);
  assert.match(read('components/livetv/SportsGuidePane.tsx'), /onKeyDown=\{\(event\) => \{ if \(event\.key === "Escape"\)/);
});

test('sign-in hands over without flashing a Back button, and only says "required" when it is', () => {
  const login = read('components/login/LoginScreen.tsx');
  assert.match(login, /if \(redirecting\) return \(/);
  assert.match(login, /\{cloudLoginRequired && <p className="login-tag">/);
});

test('the play offer names the chosen title and every headline is translated', () => {
  const offer = read('components/shell/PremiumOffer.tsx');
  assert.match(offer, /translateUi\("Watch \{title\} with ARVIO Premium", \{ title \}\)/);
  assert.doesNotMatch(offer, /premium-offer-eyebrow/);
  for (const locale of ['es', 'pt-BR', 'fr', 'de', 'nl']) {
    const dictionary = JSON.parse(read(`lib/i18n/generated/${locale}.json`));
    for (const key of ['Watch {title} with ARVIO Premium', 'Watch this with ARVIO Premium', 'Watch Live TV with ARVIO Premium', 'Download with ARVIO Premium', 'Open streams with ARVIO Premium']) {
      assert.ok(dictionary[key] && dictionary[key] !== key, `${locale}: ${key}`);
    }
    assert.match(dictionary['Watch {title} with ARVIO Premium'], /\{title\}/);
  }
});
