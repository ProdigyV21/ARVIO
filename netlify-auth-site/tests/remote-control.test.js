const test = require("node:test");
const assert = require("node:assert/strict");
const Module = require("node:module");

// The real functions with blobs in memory. A guest link that was deleted stays in the cache, as at Netlify.
const stores = new Map(), cached = new Map();
const getStore = (name) => {
  if (!stores.has(name)) stores.set(name, new Map());
  const records = stores.get(name);
  const keys = (prefix) => [...records.keys()].filter((key) => key.startsWith(prefix)).map((key) => ({ key }));
  return {
    get: async (key, { consistency } = {}) => structuredClone(records.get(key) ?? (consistency === "strong" ? null : cached.get(key)) ?? null),
    setJSON: async (key, data) => { records.set(key, JSON.parse(JSON.stringify(data))); return { modified: true }; },
    delete: async (key) => { if (name === "remote-guests") cached.set(key, records.get(key)); records.delete(key); },
    list: ({ prefix = "" } = {}) => Object.assign(Promise.resolve({ blobs: keys(prefix) }), {
      async *[Symbol.asyncIterator]() { yield { blobs: keys(prefix) }; }
    })
  };
};
const load = Module._load;
Module._load = function (name, ...rest) {
  return name === "@netlify/blobs" ? { connectLambda() {}, getStore } : load.call(this, name, ...rest);
};
process.env.ARVIO_AUTH_SECRET = "test-secret-test-secret-test-secret";
const backend = require("../netlify/functions/_backend");
const { accountTag } = require("../netlify/functions/_live");
const { MAX_GUESTS } = require("../netlify/functions/_remote");
const { publicKeys, streamKeysStore, verifyTicketV2 } = require("../netlify/functions/_stream-keys");
const { handler } = require("../netlify/functions/remote-control");
test.after(() => { Module._load = load; });

const ann = { accountId: "7f0c0f5e-0000-4000-8000-000000000001", email: "ann@arvio.dev" };
const bo = { accountId: "7f0c0f5e-0000-4000-8000-000000000002", email: "bo@arvio.dev" };
const tagOf = (who) => accountTag({ supabaseUserId: who.accountId });
const premium = (who, on) => {
  const key = `email/${backend.sha256(who.email)}.json`;
  return on ? getStore("entitlements").setJSON(key, { status: "active", source: "kofi", plan: "yearly", startedAt: "2026-01-01", expiresAt: "2099-01-01" })
    : getStore("entitlements").delete(key);
};
async function call(who, body) {
  const headers = who ? { authorization: `Bearer ${backend._test.signArvioAccessToken(who)}` } : {};
  const response = await handler({ httpMethod: "POST", headers, body: JSON.stringify(body) });
  return { status: response.statusCode, ...JSON.parse(response.body) };
}
const invite = (who = ann, extra = {}) => call(who, { action: "invite", name: "Sitter", hours: 4, ...extra });

test.beforeEach(async () => { stores.get("remote-guests")?.clear(); await premium(ann, true); await premium(bo, false); });

test("only Premium gets a ticket, for its own account and for minutes", async () => {
  assert.deepEqual(await call(bo, { action: "ticket" }), { status: 403, error: "premium_required" });
  assert.equal((await call(null, { action: "ticket" })).status, 401);
  const { status, url, ticket, expiresAt } = await call(ann, { action: "ticket" });
  assert.equal(status, 200);
  assert.equal(url, "wss://resolve.arvio.tv/remote/control");
  assert.match(ticket, new RegExp(`^remote1\\.\\d+\\.${tagOf(ann)}\\.[\\w-]+\\.[\\w-]+$`));
  assert.ok(Date.parse(expiresAt) - Date.now() <= 5 * 60_000);
  const [key] = await publicKeys(streamKeysStore({}));
  assert.equal(await verifyTicketV2(key, ticket.replace("remote1", "v2")), false);
});

test("a guest link works without an account until it is revoked", async () => {
  const { link, id } = await invite();
  const guest = await call(null, { action: "guest", link });
  assert.match(guest.ticket, new RegExp(`^guest1\\.\\d+\\.${tagOf(ann)}\\.${id}\\.`));
  assert.deepEqual((await call(ann, { action: "guests" })).guests.map((each) => [each.id, each.name]), [[id, "Sitter"]]);
  assert.equal((await call(ann, { action: "revoke", id })).status, 200);
  assert.deepEqual(await call(null, { action: "guest", link }), { status: 403, error: "link_ended" });
});

test("a guest link ends with its time and with the owner's Premium", async () => {
  const { link, id } = await invite();
  await premium(ann, false);
  assert.equal((await call(null, { action: "guest", link })).status, 403);
  await premium(ann, true);
  assert.equal((await call(null, { action: "guest", link })).status, 200);
  const record = stores.get("remote-guests").get(`${tagOf(ann)}/${id}`);
  record.expiresAt = new Date(Date.now() - 1000).toISOString();
  assert.equal((await call(null, { action: "guest", link })).status, 403);
  assert.deepEqual((await call(ann, { action: "guests" })).guests, []);
});

test("a changed link opens nothing", async () => {
  const { link } = await invite();
  const [tag, id, secret] = link.split(".");
  const other = (secret[0] === "A" ? "B" : "A") + secret.slice(1);
  for (const wrong of [`${tag}.${id}.${other}`, `${tagOf(bo)}.${id}.${secret}`, `${tag}.${id}`, `../${link}`, "", null, { link }]) {
    assert.equal((await call(null, { action: "guest", link: wrong })).status, 403, String(wrong));
  }
});

test("the secret and the owner's address never come back", async () => {
  const { link } = await invite();
  const secret = link.split(".")[2];
  assert.ok(!JSON.stringify([...stores.get("remote-guests").values()]).includes(secret));
  const listed = JSON.stringify(await call(ann, { action: "guests" }));
  assert.ok(!listed.includes("Hash") && !listed.includes(ann.email));
});

test("another account can neither see nor revoke a guest", async () => {
  const { link, id } = await invite();
  assert.deepEqual((await call(bo, { action: "guests" })).guests, []);
  await call(bo, { action: "revoke", id });
  assert.equal((await call(null, { action: "guest", link })).status, 200);
});

test("links are limited in number and time, and need Premium", async () => {
  assert.equal((await invite(bo)).error, "premium_required");
  for (const hours of [0, -1, 1.5, 169, "x", null]) assert.equal((await invite(ann, { hours })).error, "invalid_duration", String(hours));
  for (let n = 0; n < MAX_GUESTS; n += 1) assert.equal((await invite()).status, 200);
  assert.equal((await invite()).error, "too_many_guests");
});

test("the daily cleanup removes links that have ended and keeps the others", async () => {
  const ended = await invite(), running = await invite();
  const guests = stores.get("remote-guests");
  const key = [...guests.keys()].find((name) => name.endsWith(ended.id));
  guests.set(key, { ...guests.get(key), expiresAt: new Date(Date.now() - 1000).toISOString() });
  await backend.handleRetentionCleanup({ headers: {} });
  assert.deepEqual([...guests.values()].map((guest) => guest.id), [running.id]);
});
