const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const vm = require("node:vm");

process.env.ARVIO_AUTH_SECRET = "test-only-secret-that-is-longer-than-32-bytes";
process.env.APP_ANON_KEY = "test-app-key";

const account = { accountId: "account-1", email: "person@example.test" };
const DAY_MS = 24 * 60 * 60 * 1000;

// _backend.js over in-memory stores. `fail(rule)` makes the reads and deletes `rule` picks throw.
function fixture() {
  const records = new Map();
  let failing = () => false;
  const id = (store, key) => `${store}/${key}`;
  const check = (store, key) => {
    if (failing(store, key)) throw Object.assign(new Error("storage unavailable"), { status: 500 });
  };
  const keysOf = (store, prefix = "") => [...records.keys()]
    .filter((key) => key.startsWith(id(store, prefix)))
    .map((key) => key.slice(store.length + 1));
  const getStore = (name) => ({
    get: async (key) => { check(name, key); return records.get(id(name, key)) ?? null; },
    getWithMetadata: async (key) => {
      check(name, key);
      return records.has(id(name, key)) ? { data: records.get(id(name, key)), etag: "1" } : null;
    },
    setJSON: async (key, data) => { records.set(id(name, key), data); return { modified: true, etag: "1" }; },
    delete: async (key) => { check(name, key); records.delete(id(name, key)); },
    // As @netlify/blobs: pages to iterate with `paginate`, otherwise one awaited result.
    list: ({ prefix = "", paginate } = {}) => {
      const keys = keysOf(name, prefix);
      const page = {
        blobs: keys.map((key) => ({ key })),
        directories: [...new Set(keys.map((key) => key.split("/").slice(0, prefix.split("/").length).join("/")))]
      };
      return paginate ? (async function* pages() { yield page; })() : Promise.resolve(page);
    }
  });
  const module = { exports: {} };
  vm.runInNewContext(fs.readFileSync(require.resolve("../netlify/functions/_backend"), "utf8"), {
    module, Buffer, process, URL, clearTimeout,
    console: { ...console, error: () => {}, warn: () => {} },
    // The deletion job waits eight seconds between its two passes.
    setTimeout: (callback) => setTimeout(callback, 0),
    require: (name) => name === "@netlify/blobs" ? { connectLambda: () => {}, getStore } : require(name)
  });
  const backend = module.exports;
  return {
    backend,
    put: (store, key, data) => records.set(id(store, key), data),
    get: (store, key) => records.get(id(store, key)),
    has: (store, key) => records.has(id(store, key)),
    fail: (rule) => { failing = rule; },
    accountKey: `accounts/email/${backend.sha256(account.email)}.json`
  };
}

test("a storage error while checking a session is not a rejected session", async () => {
  const value = fixture();
  const { backend } = value;
  value.put("arvio-auth", value.accountKey, account);
  const headers = { authorization: `Bearer ${backend._test.signArvioAccessToken(account)}`, apikey: "test-app-key" };
  const refresh = { httpMethod: "POST", headers: { apikey: "test-app-key" }, body: JSON.stringify({ refresh_token: backend._test.signArvioRefreshToken(account) }) };

  assert.equal((await backend.resolveIdentity({ headers })).supabaseUserId, account.accountId);
  assert.equal((await backend.handleAuthRefresh(refresh)).statusCode, 200);

  value.fail((store, key) => store === "arvio-auth" && key === value.accountKey);
  await assert.rejects(backend.resolveIdentity({ headers }), (error) => error.statusCode === 503);
  // 401 would make the app give up on a refresh token that is still good.
  assert.equal((await backend.handleAuthRefresh(refresh)).statusCode, 503);
});

test("a missing or deleted account is still a rejected session", async () => {
  const value = fixture();
  const { backend } = value;
  const issuedLongAgo = { ...account, accountId: "account-2" };
  value.put("arvio-auth", value.accountKey, issuedLongAgo);
  const headers = { authorization: `Bearer ${backend._test.signArvioAccessToken(account)}` };

  await assert.rejects(backend.resolveIdentity({ headers }), (error) => error.statusCode === 401);
  await assert.rejects(backend.resolveIdentity({ headers: {} }), (error) => error.statusCode === 401);
  await assert.rejects(backend.resolveIdentity({ headers: { authorization: "Bearer not-a-token" } }), (error) => error.statusCode === 401);
});

test("retention removes every usage day past the limit, not only the newest one", async () => {
  const value = fixture();
  const key = (daysAgo) => `date/${new Date(Date.now() - daysAgo * DAY_MS).toISOString().slice(0, 10)}/anonymous/event.json`;
  for (const daysAgo of [0, 30, 31, 32, 45]) value.put("app-usage", key(daysAgo), { daysAgo });

  const result = await value.backend.handleRetentionCleanup({});

  assert.equal(JSON.parse(result.body).usage_events, 3);
  for (const daysAgo of [0, 30]) assert.equal(value.has("app-usage", key(daysAgo)), true, `${daysAgo} days old is kept`);
  for (const daysAgo of [31, 32, 45]) assert.equal(value.has("app-usage", key(daysAgo)), false, `${daysAgo} days old is removed`);
});

test("saving the account document keeps no second copy of it", () => {
  // Nothing read those copies, and each one held the account's tokens.
  for (const file of ["account-sync-push", "account-sync-progress", "_backend"]) {
    assert.doesNotMatch(fs.readFileSync(require.resolve(`../netlify/functions/${file}`), "utf8"), /events\.setJSON|appendSnapshotEvent/, file);
  }
});

function deletionJob(value) {
  const { backend } = value;
  const snapshotKey = backend.snapshotKeys({ email: account.email, supabaseUserId: account.accountId }).supabase;
  value.put("arvio-auth", value.accountKey, account);
  value.put("account-sync", snapshotKey, { payload: { profiles: [] } });
  value.put("account-deletion-jobs", "jobs/job-1.json", {
    jobId: "job-1", status: "queued", email: account.email, accountId: account.accountId,
    workerTokenHash: backend.sha256("worker-token")
  });
  return { snapshotKey, run: () => backend.runAccountDeletionJob({}, "job-1", "worker-token") };
}

test("account deletion is not reported complete while the account document remains", async () => {
  const value = fixture();
  const { snapshotKey, run } = deletionJob(value);
  value.fail((store, key) => store === "account-sync" && key === snapshotKey);

  const job = await run();

  assert.equal(job.status, "failed");
  assert.equal(value.has("account-sync", snapshotKey), true);
});

test("account deletion frees the billing email the account had linked", async () => {
  const value = fixture();
  const { backend } = value;
  const { snapshotKey, run } = deletionJob(value);
  const accountHash = backend.sha256(account.email);
  const linked = `link-owner/${backend.sha256("billing@example.test")}`;
  const someoneElses = `link-owner/${backend.sha256("other@example.test")}`;
  value.put("entitlements", `email/${accountHash}.json`, { status: "active", linkedFrom: "billing@example.test" });
  value.put("entitlements", linked, { accountHash });
  value.put("entitlements", someoneElses, { accountHash: "another-account" });

  const job = await run();

  assert.equal(job.status, "complete");
  assert.equal(value.has("account-sync", snapshotKey), false);
  assert.equal(value.has("entitlements", linked), false);
  assert.equal(value.has("entitlements", someoneElses), true);
});
