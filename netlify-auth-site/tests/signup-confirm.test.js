const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

process.env.ARVIO_AUTH_SECRET = "test-only-secret-that-is-longer-than-32-bytes";
process.env.APP_ANON_KEY = "test-app-key";
process.env.RESEND_API_KEY = "test-resend-key";

const app = { apikey: "test-app-key" };
const email = "person@arvio.tv";
const password = "chosen password";
const plan = "https://web.arvio.tv/?premium_plan=monthly&premium_intent_at=1795950000000";

// _backend.js over in-memory stores; the emails it sends are kept in `sent`.
// With `cached`, a read or list that does not go past the cache keeps giving its first answer, as on Netlify.
function fixture({ emailStatus = 200, cached = false } = {}) {
  const records = new Map();
  const cache = new Map();
  const sent = [];
  let context = {};
  const read = (id, { consistency } = {}, past) => {
    if (!cached) return records.get(id) ?? null;
    if (consistency === "strong") {
      if (!past) throw new Error("not configured with a 'uncachedEdgeURL' property");
      return records.get(id) ?? null;
    }
    if (!cache.has(id)) cache.set(id, records.get(id) ?? null);
    return cache.get(id);
  };
  const getStore = (name, past = !!context.uncachedEdgeURL, consistency = undefined) => ({
    get: async (key, options) => read(`${name}/${key}`, options, past),
    getWithMetadata: async (key) => records.has(`${name}/${key}`) ? { data: records.get(`${name}/${key}`), etag: "1" } : null,
    setJSON: async (key, data) => { records.set(`${name}/${key}`, data); return { modified: true, etag: "1" }; },
    delete: async (key) => { records.delete(`${name}/${key}`); },
    list: ({ prefix = "" } = {}) => {
      const newest = { blobs: [...records.keys()].filter((key) => key.startsWith(`${name}/${prefix}`)).map((key) => ({ key: key.slice(name.length + 1) })), directories: [] };
      const id = `list ${name}/${prefix}`;
      if (cached && consistency === "strong" && !past) throw new Error("not configured with a 'uncachedEdgeURL' property");
      if (cached && consistency !== "strong" && !cache.has(id)) cache.set(id, newest);
      const page = cached && consistency !== "strong" ? cache.get(id) : newest;
      return Object.assign(Promise.resolve(page), { async *[Symbol.asyncIterator]() { yield page; } });
    }
  });
  const module = { exports: {} };
  vm.runInNewContext(fs.readFileSync(require.resolve("../netlify/functions/_backend"), "utf8"), {
    module, Buffer, process, URL, setTimeout, clearTimeout,
    console: { ...console, error: () => {}, warn: () => {}, log: () => {} },
    fetch: async (url, init) => { sent.push(JSON.parse(init.body)); return new Response("{}", { status: emailStatus }); },
    require: (name) => name === "@netlify/blobs" ? { connectLambda: () => { context = {}; }, setEnvironmentContext: (value) => { context = value; }, getStore: (store) => getStore(store.name || store, undefined, store.consistency) } : require(name)
  });
  const backend = module.exports;
  const blobs = Buffer.from(JSON.stringify({ url: "https://cached.test", url_uncached: "https://newest.test", token: "t" })).toString("base64");
  const call = async (handler, body, ip = "198.51.100.1") => {
    const answer = await backend[handler]({ httpMethod: "POST", headers: { ...app, "x-nf-client-connection-ip": ip }, blobs, body: JSON.stringify(body) });
    return { status: answer.statusCode, body: JSON.parse(answer.body) };
  };
  return {
    backend, sent, call, records,
    account: () => records.get(`arvio-auth/accounts/email/${backend.sha256(email)}.json`),
    pending: () => [...records].find(([key]) => key.startsWith(`arvio-auth/signup-pending/${backend.sha256(email)}/`))?.[1],
    token: (mail = sent.at(-1)) => new URL(mail.text.match(/https:\S+/)[0]).searchParams.get("token")
  };
}

test("a sign-up becomes an account only through the emailed link", async () => {
  const { call, sent, account, pending, token } = fixture();
  const signup = await call("handleCloudAuthEmail", { email, password, redirect_uri: plan });
  assert.equal(signup.status, 403);
  assert.equal(signup.body.code, "email_confirmation_required");
  // Installed apps show their translated "verify your email" text on this word.
  assert.match(signup.body.error, /confirm/);
  assert.equal(signup.body.access_token, undefined);
  assert.equal(account(), undefined);
  assert.deepEqual(sent.map((mail) => mail.to), [[email]]);
  // Neither the link nor the browser key can be read back from what is stored.
  assert.ok(!JSON.stringify(pending()).includes(token().split(".")[1]));
  assert.ok(!JSON.stringify(pending()).includes(signup.body.browser_key));

  // The right password says what is missing, a wrong one says nothing.
  const early = await call("handleAuthLogin", { email, password });
  assert.deepEqual([early.status, early.body.code], [403, "email_confirmation_required"]);
  assert.equal((await call("handleAuthLogin", { email, password: "guess" })).status, 401);

  // Looking at the link, as mail scanners do, changes nothing.
  const check = await call("handleSignupConfirm", { action: "check", token: token(), browser_key: signup.body.browser_key });
  assert.deepEqual(check.body, { email, password_required: false });
  assert.equal(account(), undefined);

  const done = await call("handleSignupConfirm", { token: token(), browser_key: signup.body.browser_key });
  assert.equal(done.status, 200);
  assert.ok(done.body.access_token && done.body.refresh_token);
  assert.equal(done.body.redirect_uri, plan);
  assert.ok(account().emailVerifiedAt);
  assert.equal(pending(), undefined);
  assert.equal((await call("handleAuthLogin", { email, password })).status, 200);
  assert.equal((await call("handleSignupConfirm", { token: token(), browser_key: signup.body.browser_key })).status, 400);
});

test("outside the browser that signed up, the link asks for the chosen password", async () => {
  const { call, account, token } = fixture();
  await call("handleCloudAuthEmail", { email, password });
  assert.equal((await call("handleSignupConfirm", { action: "check", token: token() })).body.password_required, true);
  for (const attempt of [{}, { password: "guess" }, { browser_key: "guess" }]) {
    assert.equal((await call("handleSignupConfirm", { token: token(), ...attempt })).status, 401);
  }
  assert.equal(account(), undefined);
  assert.equal((await call("handleSignupConfirm", { token: token(), password })).status, 200);
});

test("a later sign-up for the same address does not cancel the earlier link", async () => {
  const { call, sent, token } = fixture();
  await call("handleCloudAuthEmail", { email, password });
  await call("handleCloudAuthEmail", { email, password: "somebody else" }, "203.0.113.9");
  // Both wait; each password gets the "confirm first" answer.
  for (const waiting of [password, "somebody else"]) assert.equal((await call("handleAuthLogin", { email, password: waiting })).status, 403);
  assert.equal((await call("handleSignupConfirm", { token: token(sent[0]), password })).status, 200);
  // The first confirmed link wins: the other one can no longer make an account.
  assert.equal((await call("handleSignupConfirm", { token: token(sent[1]), password: "somebody else" })).status, 409);
  assert.equal((await call("handleAuthLogin", { email, password: "somebody else" })).status, 401);
});

test("an expired or made-up link creates nothing, and the daily cleanup removes old sign-ups", async () => {
  const { backend, call, account, pending, token } = fixture();
  await call("handleCloudAuthEmail", { email, password });
  await backend.handleRetentionCleanup({ headers: {} });
  assert.ok(pending());
  const link = token();
  for (const bad of ["", "x.y", `${link.split(".")[0]}.guess`, `../accounts/email/${link}`]) {
    assert.equal((await call("handleSignupConfirm", { token: bad, password })).status, 400);
  }
  pending().expiresAt = new Date(Date.now() - 1000).toISOString();
  assert.equal((await call("handleSignupConfirm", { token: link, password })).status, 400);
  assert.equal((await call("handleAuthLogin", { email, password })).status, 401);
  assert.equal(account(), undefined);
  await backend.handleRetentionCleanup({ headers: {} });
  assert.equal(pending(), undefined);
});

test("a TV that asked for the account is signed in on confirmation, while its code is valid", async () => {
  for (const expired of [false, true]) {
    const { call, token, records } = fixture();
    const tv = (await call("handleTvAuthStart", {})).body;
    const signup = await call("handleTvAuthComplete", { code: tv.user_code, email, password, intent: "signup" });
    assert.deepEqual([signup.status, signup.body.code], [403, "email_confirmation_required"]);
    assert.equal((await call("handleTvAuthStatus", { device_code: tv.device_code })).body.status, "pending");
    if (expired) for (const session of records.values()) if (session.userCode) session.expiresAt = new Date(Date.now() - 1000).toISOString();
    const done = await call("handleSignupConfirm", { token: token(), browser_key: signup.body.browser_key });
    assert.deepEqual([done.status, done.body.tv_requested, done.body.tv_paired], [200, true, !expired]);
    const status = (await call("handleTvAuthStatus", { device_code: tv.device_code })).body;
    assert.equal(status.status, expired ? "expired" : "approved");
    assert.equal(!!status.access_token, !expired);
  }
});

test("an installed app that signs in after the confirmation gets its sign-in", async () => {
  const { call, token } = fixture();
  const tv = (await call("handleTvAuthStart", {})).body;
  const signIn = { code: tv.user_code, email, password, intent: "signin" };
  await call("handleTvAuthComplete", { ...signIn, intent: "signup" });
  assert.equal((await call("handleTvAuthComplete", signIn)).body.code, "email_confirmation_required");
  await call("handleSignupConfirm", { token: token(), password });
  assert.equal((await call("handleTvAuthComplete", { ...signIn, password: "guess" })).status, 401);
  for (const intent of ["signin", "signup"]) {
    const done = await call("handleTvAuthComplete", { ...signIn, intent });
    assert.deepEqual([done.status, done.body.ok], [200, true]);
  }
  await call("handleCloudAuthEmail", { email: "other@arvio.tv", password });
  await call("handleSignupConfirm", { token: token(), password });
  assert.equal((await call("handleTvAuthComplete", { ...signIn, email: "other@arvio.tv" })).status, 400);
  assert.equal((await call("handleTvAuthStatus", { device_code: tv.device_code })).body.status, "approved");
  assert.equal((await call("handleTvAuthComplete", signIn)).status, 400);
});

test("trying again sends no second email within a minute, and links already sent keep working", async () => {
  const { call, sent, pending, token } = fixture();
  await call("handleCloudAuthEmail", { email, password });
  const again = await call("handleCloudAuthEmail", { email, password });
  assert.equal(again.status, 403);
  assert.equal(sent.length, 1);
  assert.equal((await call("handleSignupConfirm", { action: "check", token: token(), browser_key: again.body.browser_key })).body.password_required, false);
  pending().createdAt = new Date(Date.now() - 61_000).toISOString();
  const later = await call("handleCloudAuthEmail", { email, password });
  assert.equal(sent.length, 2);
  // Either link finishes the latest try, in the browser that made it.
  for (const mail of sent) assert.equal((await call("handleSignupConfirm", { action: "check", token: token(mail), browser_key: later.body.browser_key })).body.password_required, false);
  assert.equal((await call("handleSignupConfirm", { token: token(sent[0]), password })).status, 200);
});

test("the emailed link and the new password work at once, whatever was read before", async () => {
  const { call, token } = fixture({ cached: true });
  assert.equal((await call("handleAuthLogin", { email, password })).status, 401);
  await call("handleCloudAuthEmail", { email, password });
  assert.equal((await call("handleAuthLogin", { email, password })).body.error.includes("confirm"), true, "still to confirm");
  assert.equal((await call("handleSignupConfirm", { token: token(), password })).status, 200);
  assert.equal((await call("handleAuthLogin", { email, password })).status, 200);
});

test("existing accounts keep working and get no second sign-up", async () => {
  const { call, sent, token } = fixture();
  await call("handleCloudAuthEmail", { email, password });
  await call("handleSignupConfirm", { token: token(), password });
  const again = await call("handleCloudAuthEmail", { email, password: "another one" });
  assert.equal(again.status, 409);
  assert.match(again.body.error, /already exists/);
  assert.equal(sent.length, 1);
  assert.equal((await call("handleAuthLogin", { email, password })).status, 200);
});

test("sign-up emails are limited, and a refused email is reported", async () => {
  const { call } = fixture();
  const seen = [];
  for (let index = 0; index < 4; index++) seen.push((await call("handleCloudAuthEmail", { email, password })).status);
  assert.deepEqual(seen, [403, 403, 403, 429]);
  const failed = await fixture({ emailStatus: 429 }).call("handleCloudAuthEmail", { email, password });
  assert.equal(failed.status, 503);
  assert.match(failed.body.error, /could not send the email/);
});

test("a link emailed before sign-ups were kept per link still works", async () => {
  const { backend, call, records, account, token } = fixture();
  await call("handleCloudAuthEmail", { email, password });
  const [key, pending] = [...records].find(([name]) => name.includes("/signup-pending/"));
  records.delete(key);
  const old = `arvio-auth/signup-pending/${backend.sha256(email)}.json`;
  records.set(old, { ...pending, secretHash: "replaced", earlierSecretHashes: [pending.secretHash] });
  assert.equal((await call("handleSignupConfirm", { token: `${token().split(".")[0]}.guess`, password })).status, 400);
  assert.equal((await call("handleSignupConfirm", { token: token(), password })).status, 200);
  assert.ok(account());
  assert.equal(records.has(old), false);
});

test("one address gets at most five sign-up emails an hour", async () => {
  const { backend, call, sent, records } = fixture();
  const seen = [];
  for (let index = 0; index < 6; index++) {
    // A new caller and a new minute each time, so only the hourly count is left.
    records.delete(`auth-rate-limits/ip/${backend.sha256(`signup-email:${email}`)}.json`);
    const signup = { email, password: `${password} ${index}` };
    seen.push((await call("handleCloudAuthEmail", signup, `198.51.100.${index + 10}`)).status);
    // Trying again at once sends nothing, so it does not count.
    if (index < 5) assert.equal((await call("handleCloudAuthEmail", signup, `198.51.100.${index + 10}`)).status, 403);
  }
  assert.deepEqual(seen, [403, 403, 403, 403, 403, 429]);
  assert.equal(sent.length, 5);
});

test("every checkout language also has the confirmation texts", () => {
  const html = fs.readFileSync(path.join(__dirname, "..", "index.html"), "utf8");
  const read = (name, end) => { const start = html.indexOf(`const ${name} = {`); return vm.runInNewContext(`${html.slice(start, html.indexOf(end, start))}; ${name}`); };
  const confirm = read("CONFIRM_TEXT", "    const SIGNUP_KEY");
  for (const lang of Object.keys(read("CHECKOUT_TEXT", "    function applyCheckoutModeUi"))) assert.ok(confirm[lang], lang);
  for (const [lang, text] of Object.entries(confirm)) {
    assert.deepEqual(Object.keys(text), Object.keys(confirm.en), lang);
    assert.ok(text.sent.includes("{email}") && text.who.includes("{email}"), lang);
  }
});
