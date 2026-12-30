// Settings changed on ARVIO Web must arrive on the Android/TV app in the
// values the app understands (CloudSyncRepository / CloudProfileSettings).
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { load, storage } = require('./load.cjs');
const { playerSource, sourceOf, storeSource } = require('./sources.cjs');

/** `merge`: what the account server does with an upload; without one it is stored as sent. */
function cloudHarness(remote, merge = (_stored, upload) => upload.payload) {
  const disk = storage();
  const state = { remote };
  const cloud = load('lib/cloud.ts', {
    './config': { config: { netlifyBackendUrl: 'https://backend.invalid' }, hasNetlifyBackendUrl: () => true },
    './homeserver': { serializeHomeServerConnectionJson: () => '' },
    './iptv': load('lib/iptv.ts', { './http': {}, './storage': disk }), './mediaImages': {},
    './http': { jsonRequest: async (_url, options) => {
      if (options?.method === 'POST') { state.remote = merge(state.remote, JSON.parse(options.body)); return { accepted: true }; }
      return { payload: structuredClone(state.remote) };
    } },
  });
  const auth = { session: { userId: 'account', accessToken: 'test' }, isNetlifySession: true, accessToken: async () => 'test' };
  return { cloud, auth, remote: () => state.remote };
}

const store = storeSource();
function webDefaults() {
  // The defaults object is plain data apart from the default rows import.
  const start = store.indexOf('export const defaultSettings: AppSettings = {');
  const body = store.slice(store.indexOf('{', start), store.indexOf('\n};', start) + 2);
  return Function('defaultRows', `return (${body});`)([]);
}

test('AI model and accent colour sync as the names Android understands', async () => {
  const h = cloudHarness({ subtitleAiModel: 'GROQ_LLAMA_70B', accentColor: 'White', profileSettingsById: { p1: {} } });
  const base = { ...webDefaults(), aiSubtitleModel: 'groq', accentColor: 'arctic' };
  await h.cloud.saveCloudSettings(h.auth, { ...base, aiSubtitleModel: 'gemini', accentColor: 'purple' }, [], 'p1', [], base);
  assert.equal(h.remote().subtitleAiModel, 'GEMINI_FLASH_25');
  assert.equal(h.remote().accentColor, 'Violet');
  assert.equal(h.remote().focusBorderColor, 'Violet');
  const pulled = await h.cloud.pullCloudPayload(h.auth, 'p1');
  assert.equal(pulled.settings.aiSubtitleModel, 'gemini');
  assert.equal(pulled.settings.accentColor, 'purple');
  // Values written by Android, and by older web builds, read back correctly.
  assert.equal(h.cloud.webAiModel('GROQ_LLAMA_70B'), 'groq');
  assert.equal(h.cloud.webAiModel('off'), 'groq');
  assert.equal(h.cloud.webAccent('Indigo'), 'indigo');
  assert.equal(h.cloud.webAccent('Yellow'), 'gold');
  assert.equal(h.cloud.webAccent('gold'), 'gold');
  assert.equal(h.cloud.androidAccent('arctic'), 'White');
  // The newer accent colours round-trip both ways instead of falling back to White.
  for (const [web, android] of [['coral', 'Coral'], ['amber', 'Amber'], ['teal', 'Teal'], ['cyan', 'Cyan'], ['pink', 'Pink']]) {
    assert.equal(h.cloud.androidAccent(web), android);
    assert.equal(h.cloud.webAccent(android), web);
  }
});

test('the choice for AI subtitles included with Premium syncs with the Android app', async () => {
  const h = cloudHarness({ subtitleAiPremium: false, profileSettingsById: { p1: {} } });
  const base = webDefaults();
  await h.cloud.saveCloudSettings(h.auth, { ...base, aiPremium: true }, [], 'p1', [], base);
  assert.equal(h.remote().subtitleAiPremium, true);
  assert.equal((await h.cloud.pullCloudPayload(h.auth, 'p1')).settings.aiPremium, true);
});

test('a newer Android accent colour survives a web save of an unrelated setting', async () => {
  const h = cloudHarness({ accentColor: 'Teal', focusBorderColor: 'Teal', profileSettingsById: { p1: {} } });
  const pulled = await h.cloud.pullCloudPayload(h.auth, 'p1');
  assert.equal(pulled.settings.accentColor, 'teal');
  const base = { ...webDefaults(), ...pulled.settings };
  await h.cloud.saveCloudSettings(h.auth, { ...base, showBudget: !base.showBudget }, [], 'p1', [], base);
  assert.equal(h.remote().accentColor, 'Teal');
  assert.equal(h.remote().focusBorderColor, 'Teal');
});

test('Android-only profile settings are written only once chosen on the web', async () => {
  const h = cloudHarness({ profileSettingsById: { p1: { netflixHomeStyle: false, trailerAutoPlay: true, homePresentationVersion: 0 } } });
  const base = webDefaults();
  // An unrelated change must not send defaults for the optional fields.
  await h.cloud.saveCloudSettings(h.auth, { ...base, showBudget: !base.showBudget }, [], 'p1', [], base);
  let profile = h.remote().profileSettingsById.p1;
  assert.equal(profile.netflixHomeStyle, false, 'kept the TV value');
  assert.equal('watchlistOnHome' in profile, false);
  assert.equal('autoPlayMaxQuality' in profile, false);
  assert.equal(profile.homePresentationVersion, 0);
  // Choosing them on the web sends them, with Android's vocabulary.
  const next = { ...base, netflixHomeStyle: true, autoPlayMaxQuality: '1080p', autoPlayMaxSizeGb: 15, guideRowCount: 8,
    streamSearchMode: 'sequential', animeEpisodeStructuring: 'standard', subtitleFont: 'Lexend', useForcedSubtitles: true, subtitleSize: 170 };
  await h.cloud.saveCloudSettings(h.auth, next, [], 'p1', [], base);
  profile = h.remote().profileSettingsById.p1;
  assert.equal(profile.netflixHomeStyle, true);
  assert.equal(profile.homePresentationVersion, 1, 'Android only applies home presentation fields from version 1');
  assert.equal(profile.autoPlayMaxQuality, '1080p');
  assert.equal(profile.autoPlayMaxSizeGb, 15);
  assert.equal(profile.guideRowCount, 8);
  assert.equal(profile.streamSearchMode, 'sequential');
  assert.equal(profile.animeEpisodeStructuring, 'standard');
  assert.equal(profile.subtitleFont, 'Lexend');
  assert.equal(profile.useForcedSubtitles, true);
  assert.equal(profile.subtitleSize, 'Extra Large');
  assert.ok(h.remote().fieldUpdatedAt['p:p1:netflixHomeStyle'] > 0, 'changes carry a merge timestamp');
  const pulled = (await h.cloud.pullCloudPayload(h.auth, 'p1')).settings;
  assert.equal(pulled.netflixHomeStyle, true);
  assert.equal(pulled.autoPlayMaxQuality, '1080p');
  assert.equal(pulled.guideRowCount, 8);
  assert.equal(pulled.subtitleFont, 'Lexend');
  assert.equal(pulled.streamSearchMode, 'sequential');
});

test('web saves preserve the TV-only addon details setting for every profile', async () => {
  const h = cloudHarness({ profileSettingsById: { p1: { showAddonStreamDetails: true }, p2: { showAddonStreamDetails: false } } });
  const base = webDefaults();
  await h.cloud.saveCloudSettings(h.auth, { ...base, showBudget: !base.showBudget }, [], 'p1', [], base);
  assert.equal(h.remote().profileSettingsById.p1.showAddonStreamDetails, true);
  assert.equal(h.remote().profileSettingsById.p2.showAddonStreamDetails, false);
  await h.cloud.saveCloudSettings(h.auth, base, [], 'p2', []);
  assert.equal(h.remote().profileSettingsById.p1.showAddonStreamDetails, true);
  assert.equal(h.remote().profileSettingsById.p2.showAddonStreamDetails, false);
});

test('account-wide Android toggles round-trip through the root of the payload', async () => {
  const h = cloudHarness({ subtitleAiEnabled: false, subtitlePreloadEnabled: true, dolbyVisionCompatEnabled: true, telegramSearchOnClickOnly: true, profileSettingsById: { p1: {} } });
  const base = webDefaults();
  await h.cloud.saveCloudSettings(h.auth, { ...base, aiFindBestMatch: true, subtitlePreload: false, dolbyVisionCompat: false, telegramSearchOnClickOnly: false }, [], 'p1', [], base);
  const root = h.remote();
  assert.equal(root.subtitleAiFindBestMatch, true);
  assert.equal(root.subtitlePreloadEnabled, false);
  assert.equal(root.dolbyVisionCompatEnabled, false);
  assert.equal(root.telegramSearchOnClickOnly, false);
  assert.ok(root.fieldUpdatedAt['g:subtitlePreloadEnabled'] > 0);
  const pulled = (await h.cloud.pullCloudPayload(h.auth, 'p1')).settings;
  assert.equal(pulled.aiFindBestMatch, true);
  assert.equal(pulled.subtitlePreload, false);
  assert.equal(pulled.dolbyVisionCompat, false);
  assert.equal(pulled.telegramSearchOnClickOnly, false);
});

test('track languages match Android names, codes and labels', () => {
  const l = load('lib/languages.ts');
  for (const [value, code] of [['English', 'en'], ['eng', 'en'], ['en-US', 'en'], ['Portuguese (Brazil)', 'pt-br'], ['pt_BR', 'pt-br'],
    ['Hebrew', 'he'], ['heb', 'he'], ['Dutch', 'nl'], ['dut', 'nl'], ['Off', ''], ['', ''], ['Auto (Original)', ''], ['Forced', '']]) {
    assert.equal(l.languageCode(value), code, value);
  }
  assert.equal(l.trackLanguageName('nl'), 'Dutch');
  assert.equal(l.trackLanguageName('pt-BR'), 'Portuguese (Brazil)');
  assert.equal(l.trackLanguageName('Off'), '');
  assert.ok(l.sameLanguage('English', 'eng'));
  assert.ok(l.sameLanguage('pt', 'Portuguese (Brazil)'));
  assert.ok(!l.sameLanguage('English', 'Dutch'));
  for (const name of l.TRACK_LANGUAGES) assert.notEqual(l.languageCode(name), name.toLowerCase(), `${name} has a code`);
});

test('every searchable setting points at a section and a row that exist', () => {
  const dir = path.join(__dirname, '../components/settings');
  const sources = ['sectionList.ts', ...fs.readdirSync(path.join(dir, 'sections')).map((f) => `sections/${f}`)]
    .map((f) => fs.readFileSync(path.join(dir, f), 'utf8')).join('\n');
  const index = fs.readFileSync(path.join(dir, 'settingsIndex.ts'), 'utf8');
  const sections = [...sources.matchAll(/\{ id: "([a-z]+)", group:/g)].map((m) => m[1]);
  assert.ok(sections.length >= 15);
  for (const [, section] of index.matchAll(/section: "([a-z]+)"/g)) assert.ok(sections.includes(section), section);
  for (const [, id] of index.matchAll(/ id: "([a-z0-9-]+)"/g)) assert.ok(sources.includes(`id="${id}"`), `row ${id}`);
});

test('the player matches Android-style subtitle names against track codes', () => {
  const player = playerSource();
  assert.match(player, /const desired = languageCode\(language\);/);
  assert.match(player, /languageCode\(settings\.defaultSubtitle\) !== "en"/);
  assert.doesNotMatch(player, /aiSubtitleModel !== "off"/);
});

test('longer language names win, and audio preferences match Android names', () => {
  const l = load('lib/languages.ts');
  assert.equal(l.languageCode('Malayalam (SDH)'), 'ml');
  assert.equal(l.languageCode('Malay'), 'ms');
  const remux = load('lib/remuxProtocol.ts');
  const track = (index, language) => ({ index, codec: 'aac', label: language, language, browserPlayable: true, passthrough: true });
  const tracks = [track(0, 'eng'), track(1, 'tur'), track(2, 'pol'), track(3, 'por')];
  assert.equal(remux.preferredAudioIndex(tracks, 'Turkish'), 1);
  assert.equal(remux.preferredAudioIndex(tracks, 'Polish'), 2);
  assert.equal(remux.preferredAudioIndex(tracks, 'Portuguese (Brazil)'), 3);
  assert.equal(remux.preferredAudioIndex(tracks, 'English'), 0);
  assert.equal(remux.preferredAudioIndex(tracks, ''), 0);
});

test('second audio language is used only when the first is missing', () => {
  const remux = load('lib/remuxProtocol.ts');
  const track = (index, language) => ({ index, codec: 'aac', label: language, language, browserPlayable: true, passthrough: true });
  const tracks = [track(0, 'deu'), track(1, 'eng'), track(2, 'dan')];
  assert.equal(remux.preferredAudioIndex(tracks, 'Danish,English'), 2);
  assert.equal(remux.preferredAudioIndex(tracks, 'Finnish,English'), 1);
  assert.equal(remux.preferredAudioIndex(tracks, 'Finnish,Swedish'), 0);
  assert.equal(remux.preferredAudioIndex(tracks, ',English'), 0);
  assert.equal(remux.preferredAudioIndex(tracks, 'None,English'), 0);
});

test('values older web builds wrote are rewritten for Android on the next save', async () => {
  const h = cloudHarness({ subtitleAiModel: 'gemini', accentColor: 'purple', profileSettingsById: { p1: {} } });
  const base = { ...webDefaults(), aiSubtitleModel: 'gemini', accentColor: 'purple' };
  await h.cloud.saveCloudSettings(h.auth, { ...base, showBudget: !base.showBudget }, [], 'p1', [], base);
  assert.equal(h.remote().subtitleAiModel, 'GEMINI_FLASH_25');
  assert.equal(h.remote().accentColor, 'Violet');
  assert.ok(h.remote().fieldUpdatedAt['g:subtitleAiModel'] > 0);
});

test('returning from a settings section does not leave the app history stuck', () => {
  const back = fs.readFileSync(path.join(__dirname, '../components/shell/BackHandler.tsx'), 'utf8');
  const guard = back.indexOf("route.section===current.section&&route.query===shownQuery)return;");
  assert.ok(guard > 0, 'a pop to the route already shown is ignored');
  assert.ok(guard < back.indexOf('applying.current=route;'), 'before it is recorded as pending');
  const ai = playerSource();
  assert.match(ai, /Boolean\(languageCode\(settings\.defaultSubtitle\)\) && languageCode\(settings\.defaultSubtitle\) !== "en"/, '"Forced" is not a translation target');
});

test('a TV Home style chosen on the web reaches updated and older apps', async () => {
  const { tvHomeStyleOf, withTvHomeStyle } = load('lib/tvHomeStyle.ts');
  const h = cloudHarness({ profileSettingsById: { p1: { netflixHomeStyle: true, netflixHomeBackdrop: false, homePresentationVersion: 1 } } });
  const pulled = await h.cloud.pullCloudPayload(h.auth, 'p1');
  const base = { ...webDefaults(), ...pulled.settings };
  assert.equal(tvHomeStyleOf(base), 'cards', 'shows what the TV that has not updated yet uses');
  // An unrelated save must not claim a choice: the updated app would take it for one.
  await h.cloud.saveCloudSettings(h.auth, { ...base, showBudget: !base.showBudget }, [], 'p1', [], base);
  assert.equal('tvHomeStyle' in h.remote().profileSettingsById.p1, false);
  for (const style of ['classic', 'cards', 'cards_hero']) {
    const before = { ...webDefaults(), ...(await h.cloud.pullCloudPayload(h.auth, 'p1')).settings };
    await h.cloud.saveCloudSettings(h.auth, { ...before, ...withTvHomeStyle(style) }, [], 'p1', [], before);
    const profile = h.remote().profileSettingsById.p1;
    assert.equal(profile.tvHomeStyle, style);
    assert.equal(profile.netflixHomeStyle, style !== 'classic');
    assert.equal(profile.netflixHomeBackdrop, style === 'cards_hero');
    assert.ok(h.remote().fieldUpdatedAt['p:p1:tvHomeStyle'] > 0);
    assert.equal(tvHomeStyleOf({ ...webDefaults(), ...(await h.cloud.pullCloudPayload(h.auth, 'p1')).settings }), style);
  }
  assert.equal(tvHomeStyleOf({}), 'cards_hero', 'the default of the app');
});

test('a catalog made by the assistant reaches the account, and only the profile it was made for', async () => {
  const h = cloudHarness({ profileSettingsById: { p1: {}, p2: {} }, catalogsByProfile: { p2: [] } });
  const { catalogsPatch, mergeCatalogs } = load('lib/catalogs.ts', {});
  const base = { ...webDefaults(), hiddenCatalogIds: [], hiddenAddonCatalogIds: [], hiddenHomeServerCatalogIds: [], catalogs: mergeCatalogs(undefined).filter(row => row.kind !== 'COLLECTION') };
  const row = { id: 'custom_assistant_1', name: 'Thrillers', title: 'Thrillers', sourceType: 'tmdb', sourceRef: 'tmdb:titles:m1,m2', enabled: true };
  await h.cloud.saveCloudSettings(h.auth, { ...base, ...catalogsPatch(base, [row, ...mergeCatalogs(base.catalogs)]) }, [], 'p1', [], base);
  assert.equal(h.remote().catalogsByProfile.p1[0].id, row.id);
  assert.equal(h.remote().catalogsByProfile.p2.length, 0);
  const pulled = await h.cloud.pullCloudPayload(h.auth, 'p1');
  assert.equal(pulled.settings.catalogs[0].sourceRef, row.sourceRef);
  assert.equal(pulled.settings.catalogs.length, base.catalogs.length + 1);
});

const serverFunctions = path.join(__dirname, '../../netlify-auth-site/netlify/functions');
const serverMerge = (stored, upload) => {
  const { correctClock } = require(path.join(serverFunctions, '_item-changes.js'));
  const { mergeAccountFields } = require(path.join(serverFunctions, '_sync-merge.js'));
  return mergeAccountFields(stored, correctClock(stored, upload.payload, upload.clientNow), { baseUpdatedAtMs: upload.baseUpdatedAtMs });
};

for (const [when, ahead] of [['without a time', null], ['saved earlier', -60_000], ['saved seconds ahead of this clock', 20_000], ['saved years ahead of this clock', 1e11]]) {
  test(`an added and moved catalog stays when the stored rows were ${when}`, async () => {
    const { catalogsPatch, mergeCatalogs, storedCatalogs } = load('lib/catalogs.ts', {});
    const rows = storedCatalogs(mergeCatalogs(undefined));
    const key = 'c:p1:catalogsByProfile';
    const h = cloudHarness({
      profiles: [{ id: 'p1', name: 'Ann' }], profileSettingsById: { p1: {} }, accentColor: 'White', catalogsByProfile: { p1: rows }, hiddenPreinstalledByProfile: { p1: [] },
      ...(ahead === null ? {} : { fieldUpdatedAt: { [key]: Date.now() + ahead, 'g:accentColor': Date.now() + ahead } })
    }, serverMerge);
    const stampBefore = h.remote().fieldUpdatedAt?.[key] ?? 0;
    const start = { ...webDefaults(), hiddenCatalogIds: [], hiddenAddonCatalogIds: [], hiddenHomeServerCatalogIds: [], catalogs: rows };
    const row = { id: 'custom_assistant_1', name: 'Thrillers', title: 'Thrillers', sourceType: 'tmdb', sourceRef: 'tmdb:titles:m1,m2', enabled: true };
    const added = { ...start, ...catalogsPatch(start, [row, ...mergeCatalogs(start.catalogs)]) };
    await h.cloud.saveCloudSettings(h.auth, added, [], 'p1', [], start);
    const order = mergeCatalogs(added.catalogs);
    order.splice(3, 0, order.shift());
    const moved = { ...added, ...catalogsPatch(added, order), accentColor: 'teal' };
    await h.cloud.saveCloudSettings(h.auth, moved, [], 'p1', [], added);
    assert.equal(h.remote().catalogsByProfile.p1.findIndex(item => item.id === row.id), 3);
    assert.notEqual(h.remote().accentColor, 'White', 'other settings are not held back either');
    // Newer than what the other devices hold, so they take it over.
    assert.ok(h.remote().fieldUpdatedAt[key] > stampBefore);
  });
}

test('an old copy of the account right after a save does not remove the row just added', async () => {
  const versions = [{ catalogsByProfile: { p1: [{ id: 'a', name: 'A', sourceType: 'tmdb', enabled: true }] }, fieldUpdatedAt: {} }];
  let oldCopies = 0;
  const cloud = load('lib/cloud.ts', {
    './config': { config: { netlifyBackendUrl: 'https://backend.invalid' }, hasNetlifyBackendUrl: () => true },
    './homeserver': { serializeHomeServerConnectionJson: () => '' },
    './iptv': load('lib/iptv.ts', { './http': {}, './storage': storage() }), './mediaImages': {},
    './http': { jsonRequest: async (_url, options) => {
      if (options?.method === 'POST') {
        versions.push(serverMerge(versions.at(-1), JSON.parse(options.body)));
        oldCopies = 1;
        return { accepted: true, previousRevision: `r${versions.length - 2}`, revision: `r${versions.length - 1}` };
      }
      const at = versions.length - 1 - (oldCopies-- > 0 ? 1 : 0);
      return { payload: structuredClone(versions[at]), revision: `r${at}` };
    } },
  });
  const auth = { session: { userId: 'account', accessToken: 'test' }, isNetlifySession: true, accessToken: async () => 'test' };
  const base = { ...webDefaults(), catalogs: versions[0].catalogsByProfile.p1 };
  const added = { ...base, catalogs: [{ id: 'new', name: 'New', sourceType: 'tmdb', enabled: true }, ...base.catalogs] };
  await cloud.saveCloudSettings(auth, added, [], 'p1', [], base);
  await cloud.saveCloudSettings(auth, { ...added, catalogs: [...added.catalogs].reverse() }, [], 'p1', [], added);
  assert.deepEqual(versions.at(-1).catalogsByProfile.p1.map((row) => row.id), ['a', 'new']);
  assert.deepEqual((await cloud.pullCloudPayload(auth, 'p1')).settings.catalogs.map((row) => row.id), ['a', 'new']);
});
