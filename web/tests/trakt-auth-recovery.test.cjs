const test = require('node:test');
const assert = require('node:assert/strict');
const { load, storage } = require('./load.cjs');

function harness(direct, proxy = async () => { throw new Error('Unexpected proxy request'); }) {
  const stored = storage();
  const http = load('lib/http.ts', { './config': { config: {} } });
  let proxyCalls = 0;
  const { TraktClient } = load('lib/trakt.ts', {
    './config': { config: { traktClientId: 'fixture-client', traktClientSecret: 'fixture-secret' }, hasTraktConfig: () => true },
    './storage': stored,
    './http': { ...http, jsonRequest: (...args) => { proxyCalls++; return proxy(...args); } }
  }, { fetch: direct, window: { location: { origin: 'https://web.example' } } });
  const client = new TraktClient();
  client.setProfile('first');
  return { client, stored, proxyCalls: () => proxyCalls, HttpError: http.HttpError };
}

// The hosted build: no client secret in the browser, so renewals go through the server.
function hostedHarness(globals = {}) {
  const stored = storage();
  const http = load('lib/http.ts', { './config': { config: {} } });
  let proxyCalls = 0;
  const h = { answer: async () => [], stored, HttpError: http.HttpError, proxyCalls: () => proxyCalls };
  const { TraktClient } = load('lib/trakt.ts', {
    './config': { config: { traktClientId: 'fixture-client', traktClientSecret: '' }, hasTraktConfig: () => true },
    './storage': stored,
    './http': { ...http, jsonRequest: async (url) => {
      assert.match(url, /\/api\/trakt\/oauth\/token$/);
      proxyCalls++;
      return h.answer();
    } }
  }, { fetch: async () => new Response('[]', { status: 200 }), window: { location: { origin: 'https://web.example' } }, ...globals });
  h.client = new TraktClient();
  h.client.setProfile('first');
  return h;
}

for (const status of [400, 401, 403, 404, 409, 410, 418, 429]) {
  test(`device poll preserves Trakt HTTP ${status} without hiding it behind a blocked proxy`, async () => {
    const h = harness(async () => new Response('{"error":"authorization_pending"}', {
      status, headers: { 'content-type': 'application/json', 'retry-after': '20' }
    }));
    await assert.rejects(h.client.pollDeviceToken('fixture-code'), error => error.status === status && error.retryAfter === '20');
    assert.equal(h.proxyCalls(), 0);
    assert.equal(h.client.isConnected, false);
  });
}

test('device code and approved token go straight to auth.trakt.tv with headers a browser may send there', async () => {
  const h = harness(async (url, init) => {
    assert.equal(new URL(url).hostname, 'auth.trakt.tv');
    assert.deepEqual([...new Headers(init.headers).keys()].sort(), ['accept', 'content-type']);
    assert.equal(JSON.parse(init.body).client_id, 'fixture-client');
    return new Response(JSON.stringify(url.endsWith('/code')
      ? { device_code: 'device', user_code: 'CODE', verification_url: 'https://trakt.tv/activate', expires_in: 600, interval: 5 }
      : { access_token: 'access', refresh_token: 'refresh', expires_in: 86400 }), { status: 200 });
  });
  assert.equal((await h.client.beginDeviceLink()).user_code, 'CODE');
  assert.equal((await h.client.pollDeviceToken('device')).access_token, 'access');
  assert.equal(h.proxyCalls(), 0);
});

test('a transport failure may use the existing backend fallback', async () => {
  const h = harness(async () => { throw new TypeError('Network unavailable'); }, async () => ({ access_token: 'access', refresh_token: 'refresh', expires_in: 60 }));
  assert.equal((await h.client.pollDeviceToken('device')).access_token, 'access');
  assert.equal(h.proxyCalls(), 1);
});

for (const status of [401, 403]) {
  test(`HTML ${status} during refresh retains the saved connection when both routes fail`, async () => {
    let h;
    h = harness(async () => new Response('<!DOCTYPE html><HTML>Blocked</HTML>', { status, headers: { 'content-type': 'text/html' } }),
      async () => { throw new h.HttpError(503, 'Trakt is temporarily blocking this connection. Please try again later.'); });
    const token = { access_token: 'saved', refresh_token: 'saved-refresh', expires_at: 1 };
    h.client.setToken(token);
    await assert.rejects(h.client.playback(), error => error.status === 503 && !error.message.includes('still connected'));
    assert.equal(h.client.token.access_token, token.access_token);
    assert.equal(h.stored.loadStored('arvio.web.trakt.token:first').refresh_token, token.refresh_token);
  });
}

test('genuine rejected refresh clears only the current connection, without proxy fallback', async () => {
  const h = harness(async () => new Response('{"error":"invalid_token"}', { status: 401 }));
  h.client.setToken({ access_token: 'old', refresh_token: 'old-refresh', expires_at: 1 });
  await assert.rejects(h.client.playback(), error => error.status === 401);
  assert.equal(h.client.isConnected, false);
  assert.equal(h.proxyCalls(), 0);
});

test('a late refresh rejection cannot disconnect another profile', async () => {
  let finish;
  const h = harness(() => new Promise(resolve => { finish = resolve; }));
  h.client.setToken({ access_token: 'first', refresh_token: 'first-refresh', expires_at: 1 });
  const pending = h.client.playback();
  h.client.setProfile('second');
  h.client.setToken({ access_token: 'second', refresh_token: 'second-refresh', expires_at: Date.now() + 86400000 });
  finish(new Response('{"error":"invalid_token"}', { status: 401 }));
  await assert.rejects(pending);
  assert.equal(h.client.token.access_token, 'second');
});

test('a dead refresh token (400 invalid_grant through the hosted proxy) asks to reconnect once', async () => {
  const h = hostedHarness();
  h.client.setToken({ access_token: 'old', refresh_token: 'old-refresh', expires_at: 1 });
  const asked = [];
  h.client.onReconnectRequired = profileId => asked.push(profileId);
  h.answer = async () => { throw new h.HttpError(400, 'session not found', null, 'invalid_grant'); };
  await assert.rejects(h.client.playback(), error => error.code === 'invalid_grant');
  assert.equal(h.client.isConnected, false);
  assert.equal(h.client.needsReconnect, true);
  assert.deepEqual(asked, ['first']);
  assert.equal(h.stored.values.has('arvio.web.trakt.token:first'), false);
  await h.client.playback();
  assert.equal(h.proxyCalls(), 1, 'the dead token is never sent again');
  h.client.setProfile('second');
  assert.equal(h.client.needsReconnect, false, 'only the affected profile is asked');
  h.client.setProfile('first');
  assert.equal(h.client.needsReconnect, true, 'the question survives a reload');
  h.client.setToken({ access_token: 'new', refresh_token: 'new-refresh', expires_at: Date.now() + 86400000 });
  assert.equal(h.client.needsReconnect, false);
  h.client.disconnect();
  assert.equal(h.client.needsReconnect, false, 'signing out on purpose is not a lost login');
});

for (const [name, status, code] of [['another 400', 400, 'invalid_request'], ['a wrong ARVIO client credential', 401, 'invalid_client'], ['a 429', 429, null], ['a 502', 502, null]]) {
  test(`${name} during renewal keeps the saved login`, async () => {
    const h = hostedHarness();
    h.client.setToken({ access_token: 'old', refresh_token: 'old-refresh', expires_at: 1 });
    h.answer = async () => { throw new h.HttpError(status, 'no', null, code); };
    await assert.rejects(h.client.playback(), error => error.status === status);
    assert.equal(h.client.isConnected, true);
    assert.equal(h.client.needsReconnect, false);
  });
}

test('a login renewed by another tab is used instead of the spent refresh token', async () => {
  const h = hostedHarness();
  h.client.setToken({ access_token: 'old', refresh_token: 'old-refresh', expires_at: 1 });
  h.stored.saveStored('arvio.web.trakt.token:first', { access_token: 'tab2', refresh_token: 'tab2-refresh', expires_at: Date.now() + 86400000 });
  await h.client.playback();
  assert.equal(h.client.token.access_token, 'tab2');
  assert.equal(h.proxyCalls(), 0);
});

test('a rejection that lost the race against another tab keeps the newer login', async () => {
  const h = hostedHarness();
  h.client.setToken({ access_token: 'old', refresh_token: 'old-refresh', expires_at: 1 });
  h.answer = async () => {
    h.stored.saveStored('arvio.web.trakt.token:first', { access_token: 'tab2', refresh_token: 'tab2-refresh', expires_at: Date.now() + 86400000 });
    throw new h.HttpError(400, 'session not found', null, 'invalid_grant');
  };
  await assert.rejects(h.client.playback());
  assert.equal(h.client.token.access_token, 'tab2');
  assert.equal(h.client.needsReconnect, false);
});

test('renewals take one lock per profile, and a lock that never comes free does not block them', async () => {
  const names = [];
  const renewed = async () => ({ access_token: 'new', refresh_token: 'new-refresh', expires_in: 604800 });
  const free = hostedHarness({ navigator: { locks: { request: async (name, _options, run) => { names.push(name); return run(); } } } });
  free.client.setToken({ access_token: 'old', refresh_token: 'old-refresh', expires_at: 1 });
  free.answer = renewed;
  await free.client.playback();
  assert.deepEqual(names, ['arvio.trakt.refresh:first']);
  assert.equal(free.client.token.access_token, 'new');
  const stuck = hostedHarness({ navigator: { locks: { request: async () => { throw new Error('timed out waiting'); } } } });
  stuck.client.setToken({ access_token: 'old', refresh_token: 'old-refresh', expires_at: 1 });
  stuck.answer = renewed;
  await stuck.client.playback();
  assert.equal(stuck.client.token.access_token, 'new');
});

test('error bodies keep their machine-readable code', async () => {
  const http = load('lib/http.ts', { './config': { config: {} } }, {
    fetch: async () => new Response('{"error":"invalid_grant","error_description":"session not found"}', { status: 400 })
  });
  await assert.rejects(http.jsonRequest('https://web.example/api/trakt/oauth/token'), error =>
    error.status === 400 && error.code === 'invalid_grant' && error.message === 'session not found');
});

const DAY = 86400000;

test('a login is renewed on use days before it expires, and only once', async () => {
  const h = hostedHarness();
  h.client.setToken({ access_token: 'old', refresh_token: 'old-refresh', expires_at: Date.now() + 4 * DAY });
  h.answer = async () => ({ access_token: 'new', refresh_token: 'new-refresh', expires_in: 7 * DAY / 1000 });
  await h.client.playback();
  await h.client.playback();
  assert.equal(h.proxyCalls(), 1);
  assert.equal(h.client.token.access_token, 'new');
  const days = (h.client.token.renew_at - Date.now()) / DAY;
  assert.ok(days > 1.9 && days < 2.1, `renews again in ${days} days`);
});

test('a login from less than two days ago is left alone', async () => {
  const h = hostedHarness();
  h.client.setToken({ access_token: 'old', refresh_token: 'old-refresh', expires_at: Date.now() + 5.5 * DAY });
  await h.client.playback();
  assert.equal(h.proxyCalls(), 0);
});

for (const [name, status, code] of [['refused', 400, 'invalid_grant'], ['unavailable', 502, null]]) {
  test(`an early renewal that is ${name} keeps the login until it really expires`, async () => {
    const h = hostedHarness();
    h.client.setToken({ access_token: 'old', refresh_token: 'old-refresh', expires_at: Date.now() + 4 * DAY });
    h.answer = async () => { throw new h.HttpError(status, 'no', null, code); };
    await h.client.playback();
    await h.client.playback();
    assert.equal(h.proxyCalls(), 1, 'not tried again on every call');
    assert.equal(h.client.token.access_token, 'old');
    assert.equal(h.client.needsReconnect, false);
    if (code !== 'invalid_grant') return;
    h.client.token.expires_at = 1;
    await assert.rejects(h.client.playback());
    assert.equal(h.client.needsReconnect, true);
  });
}
