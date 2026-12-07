const test = require('node:test');
const assert = require('node:assert/strict');
const { load, storage } = require('./load.cjs');

// Trakt access tokens last 7 days and refresh tokens are single use. One login shared through the
// cloud broke about weekly on whichever browser or device refreshed second, so each browser keeps
// its own login: the cloud never supplies, replaces or receives a Trakt credential.

function traktHarness(direct) {
  const stored = storage();
  const http = load('lib/http.ts', { './config': { config: {} } });
  const { TraktClient } = load('lib/trakt.ts', {
    './config': { config: { traktClientId: 'fixture-client', traktClientSecret: 'fixture-secret' }, hasTraktConfig: () => true },
    './storage': stored,
    './http': { ...http, jsonRequest: async () => { throw new Error('Unexpected proxy request'); } }
  }, { fetch: direct, window: { location: { origin: 'https://web.example' } } });
  const client = new TraktClient();
  client.setProfile('first');
  return { client, stored };
}

function cloudHarness(root) {
  let payload = root;
  const cloud = load('lib/cloud.ts', {
    './config': { config: { netlifyBackendUrl: 'https://backend.invalid' }, hasNetlifyBackendUrl: () => true },
    './homeserver': {}, './iptv': {}, './mediaImages': {},
    './http': { jsonRequest: async (_url, request) => {
      if (request?.method === 'POST') { payload = JSON.parse(request.body).payload; return { accepted: true }; }
      return { payload };
    } }
  });
  return { cloud, payload: () => payload };
}

const auth = { session: { userId: 'account', accessToken: 'test' }, isNetlifySession: true, accessToken: async () => 'test' };
const legacy = { accessToken: 'shared-access', refreshToken: 'shared-refresh', expiresAt: 1_800_000_000, updatedAt: 100 };

test('a refresh keeps the renewed pair in this browser only', async () => {
  const h = traktHarness(async () => new Response(
    JSON.stringify({ access_token: 'new-access', refresh_token: 'new-refresh', expires_in: 604800 }), { status: 200 }));
  h.client.setToken({ access_token: 'old', refresh_token: 'old-refresh', expires_at: 1 });
  await h.client.playback().catch(() => undefined);
  assert.equal(h.client.token.access_token, 'new-access');
  assert.equal(h.client.token.refresh_token, 'new-refresh');
  assert.equal(h.stored.values.get('arvio.web.trakt.token:first').refresh_token, 'new-refresh');
  assert.equal('onTokenRefreshed' in h.client, false, 'nothing publishes the renewed pair');
});

test('saving the tracking choice never writes a Trakt credential and keeps the legacy entry as it is', async () => {
  const { cloud, payload } = cloudHarness({ traktTokens: { p1: { ...legacy } }, traktLinked: true });
  await cloud.saveCloudTrackingSelection(auth, 'p1', {
    provider: 'TRAKT',
    traktToken: { access_token: 'browser-access', refresh_token: 'browser-refresh', expires_at: 1_900_000_000_000 },
    simklToken: null,
    mdbListApiKey: null,
    changedDomains: ['routing', 'trakt']
  });
  assert.deepEqual(payload().traktTokens, { p1: legacy });
  assert.equal(payload().traktLinked, true);
  assert.equal(JSON.stringify(payload()).includes('browser-'), false);
  assert.equal(payload().mdbListSyncByProfile.p1.provider, 'TRAKT');
  assert.equal(payload().mdbListSyncByProfile.p1.writeToTrakt, true);
});

test('disconnecting in one browser leaves the shared entry for not-yet-updated devices', async () => {
  const { cloud, payload } = cloudHarness({ traktTokens: { p1: { ...legacy } } });
  await cloud.saveCloudTrackingSelection(auth, 'p1', {
    provider: 'NONE', traktToken: null, simklToken: null, mdbListApiKey: null, changedDomains: ['routing', 'trakt']
  });
  assert.deepEqual(payload().traktTokens, { p1: legacy });
});

test('a new account payload gets no Trakt entry at all', async () => {
  const { cloud, payload } = cloudHarness({});
  await cloud.saveCloudTrackingSelection(auth, 'p1', {
    provider: 'TRAKT',
    traktToken: { access_token: 'a', refresh_token: 'r', expires_at: 1_900_000_000_000 },
    simklToken: null, mdbListApiKey: null, changedDomains: ['routing', 'trakt']
  });
  assert.equal(payload().traktTokens, undefined);
  assert.equal(payload().traktLinked, undefined);
});

test('reading the tracking choice never hands out a Trakt credential', async () => {
  const { cloud } = cloudHarness({ traktTokens: { p1: { ...legacy } } });
  const snapshot = await cloud.pullCloudTrackingSelection(auth, 'p1');
  assert.equal('traktToken' in snapshot, false);
  assert.equal(JSON.stringify(snapshot).includes('shared-'), false);
  assert.equal(snapshot.traktLinked, true, 'the legacy entry still says the profile uses Trakt');
  assert.equal(snapshot.provider, 'TRAKT');
  assert.equal(snapshot.trackingPreferences.writeToTrakt, true);
});

test('an explicit Trakt choice stays Trakt without any credential in the cloud', async () => {
  const { cloud } = cloudHarness({ mdbListSyncByProfile: { p1: { provider: 'TRAKT', continueWatchingReadMode: 'TRAKT' } } });
  const snapshot = await cloud.pullCloudTrackingSelection(auth, 'p1');
  assert.equal(snapshot.provider, 'TRAKT');
  assert.equal(snapshot.traktLinked, false);
  assert.equal(snapshot.trackingPreferences.continueWatchingReadMode, 'trakt');
  assert.equal(snapshot.needsCleanup, false);
});

test('a browser not signed in to the chosen tracker reads from the one it is signed in to', async () => {
  const saved = storage();
  const tracker = (name, isConnected) => ({ isConnected, currentProfileId: 'a', watched: async () => [{ name }] });
  const sync = load('lib/sync.ts', {
    './storage': saved,
    './store': { traktClient: tracker('trakt', false) },
    './simkl': { simklClient: tracker('simkl', true) },
    './mdblist': { mdblistClient: { isConnected: false } }
  });
  sync.saveTrackingPreferences('a', {
    watchlistReadMode: 'trakt', continueWatchingReadMode: 'trakt', watchedReadMode: 'trakt',
    writeToTrakt: true, writeToSimkl: false
  });
  const rows = await sync.syncClient().watched('shows', 'continueWatching');
  assert.equal(rows.length, 1);
  assert.equal(rows[0].name, 'simkl');
});
