const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const vm = require("node:vm");

process.env.ARVIO_AUTH_SECRET = "test-only-secret-that-is-longer-than-32-bytes";
process.env.APP_ANON_KEY = "test-app-key";
process.env.TMDB_API_KEY = "tmdb-key";
process.env.TRAKT_CLIENT_ID = "trakt-id";
process.env.TRAKT_CLIENT_SECRET = "trakt-secret";

const account = { accountId: "account-1", email: "person@example.test" };
const app = { apikey: "test-app-key" };

// _backend.js over in-memory stores, with every outgoing request recorded and answered "{}".
function fixture() {
  const records = new Map();
  const fetched = [];
  const getStore = (name) => ({
    get: async (key) => records.get(`${name}/${key}`) ?? null,
    getWithMetadata: async (key) => records.has(`${name}/${key}`) ? { data: records.get(`${name}/${key}`), etag: "1" } : null,
    setJSON: async (key, data) => { records.set(`${name}/${key}`, data); return { modified: true, etag: "1" }; },
    delete: async (key) => { records.delete(`${name}/${key}`); },
    // Awaited by some callers and paged through by others, as the real store allows.
    list: () => { const page = { blobs: [], directories: [] }; return Object.assign(Promise.resolve(page), { async *[Symbol.asyncIterator]() { yield page; } }); }
  });
  const module = { exports: {} };
  vm.runInNewContext(fs.readFileSync(require.resolve("../netlify/functions/_backend"), "utf8"), {
    module, Buffer, process, URL, setTimeout, clearTimeout,
    console: { ...console, error: () => {}, warn: () => {} },
    fetch: async (url) => { fetched.push(String(url)); return new Response("{}", { headers: { "content-type": "application/json" } }); },
    require: (name) => name === "@netlify/blobs" ? { connectLambda: () => {}, getStore } : require(name)
  });
  const backend = module.exports;
  const accountKey = `accounts/email/${backend.sha256(account.email)}.json`;
  return { backend, fetched, accountKey, put: (store, key, data) => records.set(`${store}/${key}`, data), get: (store, key) => records.get(`${store}/${key}`) };
}

test("setting a new password ends the sessions issued before it", async () => {
  const value = fixture();
  const { backend } = value;
  value.put("arvio-auth", value.accountKey, account);
  const old = {
    headers: { ...app, authorization: `Bearer ${backend._test.signArvioAccessToken(account)}` },
    refresh: { httpMethod: "POST", headers: app, body: JSON.stringify({ refresh_token: backend._test.signArvioRefreshToken(account) }) }
  };
  assert.equal((await backend.resolveIdentity({ headers: old.headers })).supabaseUserId, account.accountId);

  // Tokens carry the second they were issued in; the reset has to fall in a later one.
  await new Promise((resolve) => setTimeout(resolve, 1100));
  value.put("arvio-auth", backend._test.passwordSetupKeyForToken("reset-token"), { ...account, expiresAt: new Date(Date.now() + 60_000).toISOString() });
  const reset = await backend.handleAuthPasswordComplete({ httpMethod: "POST", headers: app, body: JSON.stringify({ token: "reset-token", password: "a new password" }) });
  assert.equal(reset.statusCode, 200);

  await assert.rejects(backend.resolveIdentity({ headers: old.headers }), (error) => error.statusCode === 401);
  assert.equal((await backend.handleAuthRefresh(old.refresh)).statusCode, 401);
  // The session the reset itself returned works.
  const fresh = JSON.parse(reset.body);
  assert.equal((await backend.resolveIdentity({ headers: { ...app, authorization: `Bearer ${fresh.access_token}` } })).supabaseUserId, account.accountId);
  assert.equal((await backend.handleAuthRefresh({ httpMethod: "POST", headers: app, body: JSON.stringify({ refresh_token: fresh.refresh_token }) })).statusCode, 200);
});

test("password guessing is slowed for one account and for one caller", async () => {
  const { backend } = fixture();
  const login = (email, ip) => backend.handleAuthLogin({ httpMethod: "POST", headers: { ...app, "x-nf-client-connection-ip": ip }, body: JSON.stringify({ email, password: "guess" }) });
  const statuses = async (count, email, ip) => {
    const seen = [];
    for (let index = 0; index < count; index++) seen.push((await login(typeof email === "function" ? email(index) : email, ip)).statusCode);
    return seen;
  };
  // Ten guesses a minute at one account, wherever they come from.
  assert.deepEqual(await statuses(11, "victim@example.test", "198.51.100.1"), [...Array(10).fill(401), 429]);
  assert.equal((await login("victim@example.test", "198.51.100.2")).statusCode, 429);
  assert.equal((await login("someone@example.test", "198.51.100.2")).statusCode, 401);
  // Thirty a minute from one caller, whatever accounts they aim at.
  assert.deepEqual((await statuses(31, (index) => `user${index}@example.test`, "203.0.113.9")).slice(-2), [401, 429]);
});

test("a new password also ends the refresh tokens older apps still hold", async () => {
  for (const passwordChangedAt of [undefined, new Date().toISOString()]) {
    const value = fixture();
    const { backend } = value;
    value.put("arvio-auth", value.accountKey, { ...account, passwordChangedAt });
    value.put("arvio-auth", `refresh/${backend.sha256("old-app-token")}.json`, { ...account, expiresAt: new Date(Date.now() + 60_000).toISOString() });
    const answer = await backend.handleAuthRefresh({ httpMethod: "POST", headers: app, body: JSON.stringify({ refresh_token: "old-app-token" }) });
    assert.equal(answer.statusCode, passwordChangedAt ? 401 : 200);
  }
});

test("reset emails are limited for one address and for one caller", async () => {
  for (const handler of ["handleCloudAuthReset", "handleAuthPasswordStart"]) {
    const { backend } = fixture();
    const reset = async (email, ip) => (await backend[handler]({ httpMethod: "POST", headers: { ...app, "x-nf-client-connection-ip": ip }, body: JSON.stringify({ email }) })).statusCode;
    const seen = [];
    for (let index = 0; index < 4; index++) seen.push(await reset("person@arvio.tv", "198.51.100.1"));
    assert.deepEqual(seen, [200, 200, 200, 429]);
    assert.equal(await reset("person@arvio.tv", "198.51.100.2"), 429);
    for (let index = 0; index < 10; index++) assert.equal(await reset(`user${index}@arvio.tv`, "203.0.113.9"), 200);
    assert.equal(await reset("one-more@arvio.tv", "203.0.113.9"), 429);
  }
});

test("the TMDB and Trakt proxies check the path that is really sent", async () => {
  const { backend, fetched } = fixture();
  const call = (handler, path) => handler({ httpMethod: "GET", headers: app, queryStringParameters: { path } });
  for (const path of ["/movie/../authentication/guest_session/new", "/movie/%2e%2e/account", "/movie\\..\\account"]) {
    assert.equal((await call(backend.handleTmdbProxy, path)).statusCode, 403, path);
  }
  for (const path of ["/users/../oauth/revoke", "/users/%2E%2E/checkin"]) {
    assert.equal((await call(backend.handleTraktProxy, path)).statusCode, 403, path);
  }
  assert.deepEqual(fetched, []);

  assert.equal((await call(backend.handleTmdbProxy, "/movie/603")).statusCode, 200);
  assert.equal(new URL(fetched[0]).pathname, "/3/movie/603");
  assert.equal((await call(backend.handleTraktProxy, "/users/me")).statusCode, 200);
  assert.equal(new URL(fetched[1]).pathname, "/users/me");
});
