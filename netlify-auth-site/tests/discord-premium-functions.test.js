const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const blobs = require("@netlify/blobs");
const store = require("../netlify/functions/_discord-premium-store");
const badge = require("../netlify/functions/_discord-premium");

const hash = (value) => crypto.createHash("sha256").update(value).digest("hex");
const emailHash = hash("viewer@example.test");
const discordId = "123456789012345678";

Object.assign(process.env, {
  DISCORD_PREMIUM_ENABLED: "true",
  DISCORD_PREMIUM_CLIENT_ID: "123456789012345678",
  DISCORD_PREMIUM_GUILD_ID: "123456789012345679",
  DISCORD_PREMIUM_ROLE_ID: "123456789012345680",
  DISCORD_PREMIUM_CLIENT_SECRET: "test-client-secret",
  DISCORD_PREMIUM_BOT_TOKEN: "test-bot-token"
});

// Netlify only sets NETLIFY_DB_URL for modern functions (default export).
// A `handler` export would turn these back into Lambda-compatible ones.
test("functions that use the badge database are modern functions", async () => {
  for (const name of ["discord-premium-reconcile", "discord-premium-callback"]) {
    const fn = await import(`../netlify/functions/${name}.mjs`);
    assert.equal(typeof fn.default, "function", name);
    assert.equal(fn.handler, undefined, name);
  }
});

test("reconcile reports totals, and logs the cause when it cannot run", async (t) => {
  const { default: reconcile } = await import("../netlify/functions/discord-premium-reconcile.mjs");
  const totals = { linked: 2, join: 0, inactive: 1, retry: 0 };
  const run = t.mock.method(store, "reconcileDiscordBadges", async (options) => {
    assert.equal(options.event, null);
    return totals;
  });
  t.mock.method(console, "log", () => {});
  const response = await reconcile();
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), totals);

  const logged = t.mock.method(console, "error", () => {});
  run.mock.mockImplementation(async () => { throw new Error("NETLIFY_DB_URL is not configured"); });
  assert.equal((await reconcile()).status, 500);
  assert.match(logged.mock.calls[0].arguments[1].message, /NETLIFY_DB_URL/);
});

test("the OAuth callback links the account and redirects with the result", async (t) => {
  const { default: callback } = await import("../netlify/functions/discord-premium-callback.mjs");
  const claimed = [];
  t.mock.method(store, "claimDiscordBadge", async (options) => { claimed.push(options); return "linked"; });
  t.mock.method(badge, "discordIdentity", async () => discordId);
  t.mock.method(console, "error", () => {});
  const state = badge.createState(emailHash, "viewer");
  const call = (cookie, query = "code=abc&state=" + state) => callback(new Request(badge.CALLBACK + "?" + query, { headers: { cookie } }));
  const cookie = badge.badgeCookie(state).split(";")[0];

  // Blobs as Netlify configures them for a modern function: strong reads work.
  const record = { source: "kofi", status: "active", plan: "yearly", tier: "12-month pass",
    startedAt: new Date(Date.now() - 86400000).toISOString(), expiresAt: new Date(Date.now() + 86400000).toISOString() };
  t.after(() => { delete process.env.NETLIFY_BLOBS_CONTEXT; });
  process.env.NETLIFY_BLOBS_CONTEXT = Buffer.from(JSON.stringify({
    edgeURL: "https://edge.example.test", uncachedEdgeURL: "https://uncached.example.test", siteID: "site", token: "token"
  })).toString("base64");
  const requested = [];
  t.mock.method(globalThis, "fetch", async (url) => {
    requested.push(String(url));
    if (String(url).includes("accounts/email/")) return Response.json({ accountId: "viewer", email: "viewer@example.test" });
    if (String(url).includes("entitlements/email/")) return Response.json(record);
    return new Response(null, { status: 404 });
  });

  const response = await call(cookie);
  assert.equal(response.status, 303);
  assert.equal(response.headers.get("location"), badge.SITE + "/?discord_badge=linked");
  assert.match(response.headers.get("set-cookie"), /Max-Age=0/);
  assert.equal(claimed[0].discordId, discordId);
  assert.equal(claimed[0].accountId, "viewer");
  assert.ok(requested.length > 0 && requested.every((url) => url.startsWith("https://uncached.example.test/")));

  assert.equal((await call("")).headers.get("location"), badge.SITE + "/?discord_badge=error");
  assert.equal((await call(cookie, "error=access_denied&state=" + state)).headers.get("location"), badge.SITE + "/?discord_badge=error");
  assert.equal(claimed.length, 1);
  assert.equal((await callback(new Request(badge.CALLBACK, { method: "POST" }))).status, 405);
});

test("the start function can check eligibility without strong Blobs reads", async (t) => {
  // Lambda-compatible functions get Blobs without uncachedEdgeURL.
  const event = {
    headers: { "x-nf-deploy-id": "deploy", "x-nf-site-id": "site" },
    blobs: Buffer.from(JSON.stringify({ url: "https://edge.example.test", token: "token" })).toString("base64")
  };
  t.after(() => { delete globalThis.netlifyBlobsContext; delete process.env.NETLIFY_BLOBS_CONTEXT; });
  blobs.connectLambda(event);
  await assert.rejects(blobs.getStore("arvio-auth").get("x", { consistency: "strong" }), /uncachedEdgeURL/);
  t.mock.method(globalThis, "fetch", async (url) =>
    String(url).includes("accounts/email/")
      ? Response.json({ accountId: "viewer", email: "viewer@example.test" })
      : new Response(null, { status: 404 }));
  assert.equal(await badge.eligibleForDiscordBadge(event, emailHash, "viewer"), false);
});
