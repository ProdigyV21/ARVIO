const test = require("node:test");
const assert = require("node:assert/strict");
const Module = require("node:module");

// The real functions with blobs in memory and the relay's end of the ping recorded.
const stores = new Map();
let version = 0;
const getStore = (name) => {
  if (!stores.has(name)) stores.set(name, new Map());
  const records = stores.get(name);
  return {
    get: async (key) => (records.has(key) ? structuredClone(records.get(key).data) : null),
    getWithMetadata: async (key) => (records.has(key) ? structuredClone(records.get(key)) : null),
    getMetadata: async (key) => (records.has(key) ? { etag: records.get(key).etag, metadata: {} } : null),
    setJSON: async (key, data, options = {}) => {
      const current = records.get(key);
      if ((options.onlyIfNew && current) || (options.onlyIfMatch && current?.etag !== options.onlyIfMatch)) return { modified: false };
      const etag = `"${++version}"`;
      records.set(key, { data: JSON.parse(JSON.stringify(data)), etag });
      return { modified: true, etag };
    },
    delete: async (key) => { records.delete(key); }
  };
};
const load = Module._load;
Module._load = function (name, ...rest) {
  return name === "@netlify/blobs" ? { connectLambda() {}, getStore } : load.call(this, name, ...rest);
};
process.env.ARVIO_AUTH_SECRET = "test-secret-test-secret-test-secret";
const backend = require("../netlify/functions/_backend");
const live = require("../netlify/functions/_live");
const { verifyTicketV2, publicKeys, streamKeysStore } = require("../netlify/functions/_stream-keys");
const functions = Object.fromEntries(["account-live", "account-sync-push", "account-sync-pull", "account-sync-cursor", "account-sync-progress"]
  .map((name) => [name, require(`../netlify/functions/${name}`).handler]));
test.after(() => { Module._load = load; });

const pings = [];
let relay = () => new Response("{}");
global.fetch = async (url, init) => { pings.push({ url: String(url), init, body: JSON.parse(init.body) }); return relay(); };

const token = backend._test.signArvioAccessToken({ accountId: "7f0c0f5e-0000-4000-8000-000000000001", email: "ann@arvio.dev" });
async function call(name, body = {}) {
  const response = await functions[name]({ httpMethod: "POST", headers: { authorization: `Bearer ${token}` }, body: JSON.stringify(body) });
  return { status: response.statusCode, ...JSON.parse(response.body) };
}
const document = (accentColor) => ({ profiles: [{ id: "p1", name: "Ann" }, { id: "p2", name: "Bo" }], activeProfileId: "p1", watchlistByProfile: {}, accentColor, updatedAt: Date.now() });

test("nobody is pinged for an account without a live device", async () => {
  const saved = await call("account-sync-push", { payload: document("Red") });
  assert.equal(saved.accepted, true);
  assert.equal(pings.length, 0);
});

test("the ticket is signed, names no account and is no Premium ticket", async () => {
  const ticket = await call("account-live");
  assert.equal(ticket.enabled, true);
  assert.equal(ticket.url, "wss://resolve.arvio.tv/live");
  assert.match(ticket.ticket, /^live1\.\d+\.[0-9a-f]{32}\.[\w-]+\.[\w-]+$/);
  assert.ok(!ticket.ticket.includes("7f0c0f5e"));
  const [key] = await publicKeys(streamKeysStore({}));
  assert.equal(await verifyTicketV2(key, ticket.ticket.replace("live1", "v2")), false);
});

test("a save pings the live devices with the new revision and its sender", async () => {
  const saved = await call("account-sync-push", { payload: document("Blue"), clientId: "tv-1" });
  assert.equal(pings.length, 1);
  assert.equal(pings[0].url, "https://resolve.arvio.tv/live/changed");
  assert.match(pings[0].init.headers.authorization, /^Bearer ping1\./);
  assert.deepEqual(pings[0].body, { revision: saved.revision, origin: "tv-1", kind: "account" });
  // All three calls speak of the same version of the document.
  assert.equal((await call("account-sync-pull")).revision, saved.revision);
  assert.equal((await call("account-sync-cursor")).revision, saved.revision);
});

test("a save without news keeps the revision and wakes nobody", async () => {
  pings.length = 0;
  const first = await call("account-sync-push", { payload: document("Green") });
  assert.equal(pings.length, 1);
  const second = await call("account-sync-push", { payload: document("Green") });
  assert.equal(second.unchanged, true);
  assert.equal(second.revision, first.revision);
  assert.equal(pings.length, 1);
});

test("a device that is the only one connected causes no ping; progress is marked as such", async () => {
  pings.length = 0;
  const saved = await call("account-sync-push", { payload: document("White"), livePeers: 0 });
  assert.equal(pings.length, 0);
  const progress = await call("account-sync-progress", { profileId: "p1", op: "upsert", item: { id: 5, title: "Film", mediaType: "movie", progress: 40, updatedAtMs: Date.now() } });
  assert.equal(progress.applied, true);
  assert.equal(progress.previousRevision, saved.revision);
  assert.equal(pings[0].body.kind, "progress");
});

test("a relay that is down or slow never fails a save", async () => {
  relay = () => { throw new Error("offline"); };
  assert.equal((await call("account-sync-push", { payload: document("Teal") })).accepted, true);
  relay = () => new Response("{}", { status: 503 });
  assert.equal((await call("account-sync-push", { payload: document("Pink") })).accepted, true);
});

test("the channel can be switched off", async () => {
  process.env.LIVE_SYNC = "off";
  live._reset();
  pings.length = 0;
  assert.deepEqual(await call("account-live"), { status: 200, enabled: false });
  await call("account-sync-push", { payload: document("Gold") });
  assert.equal(pings.length, 0);
  delete process.env.LIVE_SYNC;
});
