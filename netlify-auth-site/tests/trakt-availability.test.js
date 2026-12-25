const assert = require('node:assert/strict');
const test = require('node:test');
const { handleTraktProxy } = require('../netlify/functions/_backend');

test('upstream HTML denial is a retryable outage, not an invalid account or empty list', async () => {
  const previous = { fetch: global.fetch, key: process.env.APP_ANON_KEY, id: process.env.TRAKT_CLIENT_ID, secret: process.env.TRAKT_CLIENT_SECRET };
  process.env.APP_ANON_KEY = 'test-only-app-key';
  process.env.TRAKT_CLIENT_ID = 'test-only-client';
  process.env.TRAKT_CLIENT_SECRET = 'test-only-secret';
  const request = { httpMethod: 'GET', headers: { apikey: 'test-only-app-key' }, queryStringParameters: { path: '/sync/watchlist' } };
  try {
    global.fetch = async (_url, init) => {
      assert.match(init.headers['user-agent'], /^ARVIO\//);
      assert.equal(init.headers.accept, 'application/json');
      return new Response('<!doctype html><html><title>Attention Required</title></html>', { status: 403, headers: { 'content-type': 'text/html' } });
    };
    const blocked = await handleTraktProxy(request);
    assert.equal(blocked.statusCode, 503);
    assert.equal(JSON.parse(blocked.body).error, 'trakt_upstream_blocked');
    assert.equal(JSON.parse(blocked.body).message, 'Trakt is temporarily blocking this connection. Please try again later.');
    global.fetch = async () => new Response('<html>Blocked</html>', { status: 401, headers: { 'content-type': 'text/html' } });
    assert.equal((await handleTraktProxy(request)).statusCode, 503);
    global.fetch = async () => new Response('{"error":"rate_limit"}', { status: 429, headers: { 'retry-after': '60' } });
    const limited = await handleTraktProxy(request);
    assert.equal(limited.statusCode, 429);
    assert.equal(limited.headers['retry-after'], '60');
    global.fetch = async () => new Response('{"error":"invalid_token"}', { status: 401, headers: { 'content-type': 'application/json' } });
    assert.equal((await handleTraktProxy(request)).statusCode, 401);
    global.fetch = async () => new Response('[]', { status: 200, headers: { 'content-type': 'application/json' } });
    const healthy = await handleTraktProxy(request);
    assert.equal(healthy.statusCode, 200);
    assert.equal(healthy.body, '[]');
  } finally {
    global.fetch = previous.fetch;
    for (const [name, value] of [['APP_ANON_KEY', previous.key], ['TRAKT_CLIENT_ID', previous.id], ['TRAKT_CLIENT_SECRET', previous.secret]]) {
      if (value === undefined) delete process.env[name]; else process.env[name] = value;
    }
  }
});

test('sign-in goes to auth.trakt.tv, and to the old address only when the new one is out of reach', async () => {
  const previous = { fetch: global.fetch, warn: console.warn, key: process.env.APP_ANON_KEY, id: process.env.TRAKT_CLIENT_ID, secret: process.env.TRAKT_CLIENT_SECRET };
  process.env.APP_ANON_KEY = 'test-only-app-key';
  process.env.TRAKT_CLIENT_ID = 'test-only-client';
  process.env.TRAKT_CLIENT_SECRET = 'test-only-secret';
  const logged = [];
  console.warn = (line) => logged.push(line);
  let hosts = [];
  let bodies = [];
  const run = async (path, answer) => {
    hosts = [];
    bodies = [];
    global.fetch = async (url, init) => { const host = new URL(url).hostname; hosts.push(host); bodies.push(JSON.parse(init.body)); return answer(host, bodies.at(-1)); };
    return handleTraktProxy({ httpMethod: 'POST', headers: { apikey: 'test-only-app-key' }, body: '{"grant_type":"refresh_token","refresh_token":"viewer-token"}', queryStringParameters: { path, method: 'POST' } });
  };
  const ok = () => new Response('{"access_token":"new"}', { status: 200 });
  try {
    assert.equal((await run('/oauth/token', ok)).statusCode, 200);
    assert.deepEqual(hosts, ['auth.trakt.tv']);
    assert.deepEqual(bodies, [{ grant_type: 'refresh_token', refresh_token: 'viewer-token', client_id: 'test-only-client' }], 'renewed without the client secret');

    const wantsSecret = (_host, body) => body.client_secret ? ok() : new Response('{"error":"invalid_client","error_description":"client_secret required"}', { status: 400 });
    assert.equal((await run('/oauth/token', wantsSecret)).statusCode, 200);
    assert.equal(bodies.length, 2);
    assert.equal(bodies[1].client_secret, 'test-only-secret');

    const refused = await run('/oauth/token', () => new Response('{"error":"invalid_grant","error_description":"session not found"}', { status: 400 }));
    assert.equal(refused.statusCode, 400);
    assert.equal(JSON.parse(refused.body).error, 'invalid_grant');
    assert.deepEqual(hosts, ['auth.trakt.tv'], 'a refusal is final');
    assert.match(logged.join('\n'), /400 invalid_grant session not found/);
    assert.doesNotMatch(logged.join('\n'), /viewer-token|test-only/);

    const blocked = host => host === 'auth.trakt.tv' ? new Response('<html>Blocked</html>', { status: 403, headers: { 'content-type': 'text/html' } }) : ok();
    assert.equal((await run('/oauth/device/token', blocked)).statusCode, 200);
    assert.equal(bodies[0].client_secret, 'test-only-secret');
    assert.deepEqual(hosts, ['auth.trakt.tv', 'api.trakt.tv']);

    const offline = host => { if (host === 'auth.trakt.tv') throw new TypeError('fetch failed'); return ok(); };
    assert.equal((await run('/oauth/device/code', offline)).statusCode, 200);
    assert.deepEqual(hosts, ['auth.trakt.tv', 'api.trakt.tv']);

    await run('/scrobble/start', ok);
    assert.deepEqual(hosts, ['api.trakt.tv'], 'data stays where it was');
  } finally {
    global.fetch = previous.fetch;
    console.warn = previous.warn;
    for (const [name, value] of [['APP_ANON_KEY', previous.key], ['TRAKT_CLIENT_ID', previous.id], ['TRAKT_CLIENT_SECRET', previous.secret]]) {
      if (value === undefined) delete process.env[name]; else process.env[name] = value;
    }
  }
});
