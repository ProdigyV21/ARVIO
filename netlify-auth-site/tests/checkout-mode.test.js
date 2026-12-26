const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const test = require("node:test");
const vm = require("node:vm");

const html = fs.readFileSync(path.join(__dirname, "..", "index.html"), "utf8");

function slice(startMarker, endMarker) {
  const start = html.indexOf(startMarker);
  const end = html.indexOf(endMarker, start);
  assert.notEqual(start, -1, startMarker);
  assert.notEqual(end, -1, endMarker);
  return html.slice(start, end);
}

const context = { URL };
vm.runInNewContext(`${slice("    function isValidRedirectUri(uri) {", "    const statusEl")}
${slice("    function checkoutPlanFrom(uri) {", "    const checkoutPlan")}
planFrom = checkoutPlanFrom;`, context);
const planFrom = context.planFrom;

test("plan buttons on arvio.tv open the account step in checkout mode", () => {
  assert.equal(planFrom("https://web.arvio.tv/?premium_plan=monthly&premium_intent_at=1795950000000"), "monthly");
  assert.equal(planFrom("https://web.arvio.tv/?premium_plan=yearly&utm_source=arvio.tv"), "yearly");
  assert.equal(planFrom("https://web.arvio.tv/?premium_plan=lifetime"), "lifetime");
});

test("other sign-ins keep the normal account page", () => {
  assert.equal(planFrom(""), "");
  assert.equal(planFrom("https://web.arvio.tv/"), "");
  assert.equal(planFrom("https://web.arvio.tv/?premium_plan=weekly"), "");
  assert.equal(planFrom("https://example.com/?premium_plan=monthly"), "");
});

test("every checkout language has the same strings", () => {
  const block = slice("    const CHECKOUT_TEXT = {", "    function applyCheckoutModeUi");
  const keys = [...block.matchAll(/^\s{6}([a-z]{2}): \{(.*)\},?$/gm)].map(([, lang, body]) => [lang, [...body.matchAll(/(\w+): /g)].map(m => m[1]).join(",")]);
  assert.ok(keys.length >= 7);
  for (const [lang, list] of keys) assert.equal(list, keys[0][1], lang);
});

test("the account step shows the chosen plan with the price the web app charges", () => {
  const prices = fs.readFileSync(path.join(__dirname, "..", "..", "web", "lib", "premiumPrices.ts"), "utf8");
  const amount = name => `$${prices.match(new RegExp(`const ${name} = ([\\d.]+);`))[1]}`;
  assert.ok(html.includes(`const PLAN_PRICES = { monthly: "${amount("MONTHLY")}", yearly: "${amount("YEARLY")}", lifetime: "${amount("LIFETIME")}" };`));
  const block = slice("    const CHECKOUT_TEXT = {", "    function applyCheckoutModeUi");
  const text = vm.runInNewContext(`${block}; CHECKOUT_TEXT`);
  for (const [lang, t] of Object.entries(text)) {
    assert.equal(t.steps.length, 2, lang);
    for (const plan of ["monthly", "yearly", "lifetime"]) assert.ok(t.plans[plan].length === 2 && t.plans[plan].every(Boolean), `${lang} ${plan}`);
  }
});
