// A browser that has run out of space for ARVIO (about 5 MB) must still save and sync settings.
const test = require('node:test');
const assert = require('node:assert/strict');
const { load } = require('./load.cjs');

function browser(limit) {
  const values = new Map();
  const size = () => [...values].reduce((sum, [key, value]) => sum + key.length + value.length, 0);
  const localStorage = {
    get length() { return values.size; }, key: (index) => [...values.keys()][index] ?? null,
    getItem: (key) => values.get(key) ?? null, removeItem: (key) => values.delete(key),
    setItem: (key, value) => {
      if (size() - (values.has(key) ? key.length + values.get(key).length : 0) + key.length + value.length > limit) throw new Error('QuotaExceededError');
      values.set(key, value);
    }
  };
  return { values, storage: load('lib/storage.ts', {}, { window: { localStorage } }) };
}

const auth = { session: { userId: 'account' } };
const row = { id: 'custom_assistant_1', name: 'Thrillers', sourceType: 'tmdb', sourceRef: `tmdb:titles:${'m1,'.repeat(300)}`, enabled: true };

test('a new catalog pushes out caches, also the Trakt progress of this version', () => {
  for (const cache of ['arvio.web.trakt.progressCache.v3', 'arvio.web.calendarTitles.v1', 'arvio.web.simkl.snapshot:p1', 'arvio.homeServerWatch.p1']) {
    const { values, storage } = browser(5_000);
    storage.saveStored('arvio.web.supabase.session', { refresh_token: 'keep' });
    storage.saveStored(cache, 'x'.repeat(4_500));
    storage.saveStored('arvio.web.settings', { catalogs: [row] });
    assert.equal(storage.loadStored('arvio.web.settings', {}).catalogs?.length, 1, cache);
    assert.equal(values.has(cache), false);
    assert.equal(storage.loadStored('arvio.web.supabase.session', {}).refresh_token, 'keep');
  }
});

test('one cache does not push out another that costs more to fetch', () => {
  const { values, storage } = browser(5_000);
  storage.saveStored('arvio.web.simkl.snapshot:p1', 'x'.repeat(4_500));
  storage.saveStored('arvio.web.catalogRows.v3', { row: 'x'.repeat(1_000) });
  assert.equal(values.has('arvio.web.simkl.snapshot:p1'), true);
});

test('without any room the change is still sent, and a failed send is retried', async () => {
  const { storage } = browser(5_000);
  storage.saveStored('arvio.web.profiles.other', 'x'.repeat(4_900));
  const sent = [];
  let offline = true;
  const outbox = load('lib/settingsOutbox.ts', { './storage': storage, './cloud': { saveCloudSettings: async (_auth, settings) => {
    if (offline) throw new Error('offline');
    sent.push(settings);
  } } });
  outbox.queueSettings(auth, 'p1', { catalogs: [row] }, { catalogs: [] });
  assert.equal(outbox.hasPendingSettings(auth, 'p1'), true);
  await assert.rejects(outbox.flushSettingsOutbox(auth));
  assert.equal(outbox.hasPendingSettings(auth), true);
  offline = false;
  await outbox.flushSettingsOutbox(auth);
  assert.equal(sent[0].catalogs[0].name, 'Thrillers');
  assert.equal(outbox.hasPendingSettings(auth), false);
});
