const test = require('node:test');
const assert = require('node:assert/strict');
const { load, storage } = require('./load.cjs');
const { defaultCatalogs, defaultRows, storedCatalogs, withAddedDefaults, catalogsPatch, legacyWebDefaultCatalogs, mergeCatalogs, setDefaultCollectionsEnabled,
  addMissingDefaultCollections, DEFAULT_COLLECTIONS_DISABLED } = load('lib/catalogs.ts');
const { collectionHomeCatalogs, collectionFolders, collectionMediaTypes } = load('lib/collectionPresentation.ts');
const { parseCustomCollections } = load('lib/customCollections.ts');
const rowsOf = catalogs => catalogs.filter(c => c.kind !== 'COLLECTION');
const EXTRA = 'collection_rail_kaptain_';
const plain = value => JSON.parse(JSON.stringify(value));
const ids = rows => Array.from(rows, row => row.id);
const fresh = () => plain(defaultCatalogs);
const legacy = () => plain(legacyWebDefaultCatalogs);
const custom = { id: 'my-list', name: 'My list', sourceType: 'mdblist', sourceUrl: 'https://mdblist.com/lists/me/list', enabled: true };

test('fresh web defaults contain the same catalogs and collection rows as Android', () => {
  const defaults = mergeCatalogs(undefined);
  assert.deepEqual(ids(defaults.filter(c => c.kind === 'STANDARD')), [
    'home_based_on_watched', 'trending_movies', 'trending_tv', 'trending_anime', 'favorite_tv', 'top10_movies_today',
    'top10_shows_today', 'just_added', 'top_movies_week', 'new_kdramas', 'coming_soon',
    'wetrakr_recs_shows', 'wetrakr_recs_movies'
  ]);
  const home = collectionHomeCatalogs(defaults);
  assert.deepEqual(ids(home), ids(defaultRows));
  assert.equal(home.length, 28);
  assert.deepEqual(home.slice(4, 9).map(c => c.name).join(), 'Discover,Streaming Services,Genres,Film Collections,By Decade');
  assert.ok(home.slice(-10).every(c => c.id.startsWith(EXTRA)), 'the other collection rows end the page');
  assert.equal(new Set(ids(defaults)).size, defaults.length);
  for (const id of ['latest_tv', 'action', 'bond', 'tmdb_popular_movies', 'tmdb_popular_tv', 'sports']) {
    assert.ok(!defaults.some(c => c.id === id), `${id} is not a default row`);
  }
});

test('all folders have artwork, sources with a name of their own and the correct media tabs', () => {
  const folders = defaultCatalogs.filter(c => c.kind === 'COLLECTION');
  assert.equal(folders.length, 451);
  for (const rail of defaultRows.filter(c => c.kind === 'COLLECTION_RAIL')) {
    assert.ok(collectionFolders(rail, defaultCatalogs).length > 0, rail.name);
  }
  for (const folder of folders) {
    assert.ok(folder.collectionCoverImageUrl.startsWith('https://'), folder.id);
    assert.ok(folder.collectionSources.length > 0, folder.id);
    assert.ok(folder.collectionSources.every(s => s.kind.startsWith('TMDB_') || s.kind === 'TRAKT_LIST'), folder.id);
    const names = folder.collectionSources.map(s => s.title);
    assert.ok(names.every(Boolean) && new Set(names).size === names.length, `${folder.id} repeats a row name`);
    const queries = folder.collectionSources.map(({ title, ...query }) => JSON.stringify(query));
    assert.equal(new Set(queries).size, queries.length, `${folder.id} repeats a row`);
  }
  const named = (name, rail) => folders.find(c => c.name === name && (!rail || c.collectionRailKey === rail || c.collectionGroup === rail));
  assert.equal(collectionMediaTypes(named('Netflix')).join(), 'movie,tv');
  assert.equal(collectionMediaTypes(named('Harry Potter')).join(), 'movie');
  assert.ok(named('New Movies').collectionSources.some(s => s.title === 'New Action Movies'));
  assert.ok(named('Netflix').collectionSources.some(s => s.title === 'Crime & Thriller Series'));
  const ofTheYear = folders.flatMap(c => c.collectionSources).filter(s => s.title.startsWith('Top of the Year'));
  assert.ok(ofTheYear.length > 0 && ofTheYear.every(s => /^\d{4}-\d\d-\d\d$/.test(Object.values(s.discoverParams).find(v => /^20/.test(v)))));
  assert.ok(!JSON.stringify(folders).includes('{yearAgo}'));
});

test('built-in folders are shown but never saved', () => {
  const stored = storedCatalogs(defaultCatalogs);
  assert.deepEqual(ids(stored), ids(defaultRows));
  // An older app may still have saved its own folders: the current ones replace them.
  const older = { ...fresh().find(c => c.id === 'collection_service_netflix'), name: 'Old Netflix' };
  const shown = mergeCatalogs([...stored, older]);
  assert.equal(shown.filter(c => c.id === older.id).length, 1);
  assert.equal(shown.find(c => c.id === older.id).name, 'Netflix');
  assert.ok(!mergeCatalogs([custom]).some(c => c.kind === 'COLLECTION'), 'no folders without their row');
  assert.equal(mergeCatalogs(stored, [older.id]).find(c => c.id === older.id).enabled, false);
  assert.ok(JSON.stringify(catalogsPatch({ hiddenCatalogIds: [], hiddenAddonCatalogIds: [], hiddenHomeServerCatalogIds: [] }, shown).catalogs).length < 40_000);
});

test('an existing profile gets the new rows after its own, once, and keeps its order, names and hidden rows', () => {
  const before = rowsOf(fresh()).filter(c => !c.id.startsWith(EXTRA)).reverse();
  before.find(c => c.id === 'collection_rail_service').name = 'Services';
  before.find(c => c.id === 'collection_rail_genre').name = 'My genres';
  const rows = rowsOf(mergeCatalogs([custom, ...before]));
  assert.deepEqual(ids(rows).slice(0, before.length + 1), [custom.id, ...ids(before)]);
  assert.equal(rows.length, before.length + 11);
  assert.equal(rows.find(c => c.id === 'collection_rail_service').name, 'Streaming Services');
  assert.equal(rows.find(c => c.id === 'collection_rail_genre').name, 'My genres');
  // Removing one of them afterwards sticks.
  assert.equal(rowsOf(mergeCatalogs(rows.slice(0, -1))).length, rows.length - 1);
  const cores = ids(before).filter(id => id.startsWith('collection_rail_'));
  assert.ok(!mergeCatalogs(before, cores).some(c => c.id.startsWith(EXTRA)), 'not for a profile that hid all collections');
  assert.ok(!mergeCatalogs(before.filter(c => !cores.includes(c.id))).some(c => c.id.startsWith(EXTRA)), 'or removed them');
  assert.deepEqual(ids(withAddedDefaults([{ id: 'odd' }, ...plain(before)], [])).slice(0, 2), ['odd', before[0].id]);
});

test('an imported copy of the set is not doubled and gets its row names back', async () => {
  const pack = JSON.parse(require('node:fs').readFileSync(require('node:path').join(__dirname, '../../collections/kaptain-arvio-trimmed.json'), 'utf8'));
  const imported = plain(await parseCustomCollections(JSON.stringify(pack), 'https://example.com/pack.json'));
  assert.ok(imported.some(c => c.collectionSources?.some(s => s.title === 'New Action Movies')), 'a new import keeps the names');
  const nameless = imported.map(c => ({ ...c, collectionSources: c.collectionSources?.map(({ title, ...source }) => source) }));
  const shown = mergeCatalogs([...rowsOf(fresh()), ...nameless]);
  assert.equal(rowsOf(shown).filter(c => c.kind === 'COLLECTION_RAIL').length, 15);
  assert.ok(rowsOf(shown).filter(c => c.kind === 'COLLECTION_RAIL').every(c => c.packId?.startsWith('usercol_')));
  const newMovies = shown.find(c => c.kind === 'COLLECTION' && c.name === 'New Movies');
  assert.ok(newMovies.collectionSources.some(s => s.title === 'New Action Movies'));
  assert.equal(shown.filter(c => c.name === 'New Movies').length, 1);
  assert.ok(shown.filter(c => c.kind === 'COLLECTION' && c.collectionSources.length > 1).every(c => c.collectionSources.every(s => s.title)));
});

test('recognizable old web defaults migrate once while retaining custom lists and visibility', () => {
  const old = legacy();
  old.find(c => c.id === 'top10_shows_today').enabled = false;
  old.find(c => c.id === 'comedy').enabled = false;
  const migrated = mergeCatalogs([custom, ...old, { ...custom, id: 'last' }], ['action', 'harry_potter']);
  assert.deepEqual(ids(rowsOf(migrated)), ['my-list', ...ids(defaultRows), 'last']);
  assert.equal(migrated.find(c => c.id === 'top10_shows_today').enabled, false);
  assert.equal(migrated[0].sourceUrl, custom.sourceUrl);
  assert.deepEqual(plain(mergeCatalogs(migrated, ['action', 'harry_potter'])), plain(migrated));
});

test('removed reordered renamed or replaced defaults and explicitly empty profiles are not reset', () => {
  for (const old of [[], [custom], legacy().slice(1), [...legacy().slice(1), legacy()[0]],
    legacy().map(c => c.id === 'trending_movies' ? { ...c, name: 'My movies' } : c),
    legacy().map(c => c.id === 'action' ? { ...c, sourceUrl: custom.sourceUrl } : c)]) {
    assert.deepEqual(ids(mergeCatalogs(old)), ids(old));
  }
  assert.deepEqual(ids(mergeCatalogs(fresh())), ids(defaultCatalogs), 'Android sync is not expanded or reordered');
});

test('migrating a fully hidden old home does not resurrect new collection rows', () => {
  assert.ok(rowsOf(mergeCatalogs(legacy(), ids(legacy()))).every(c => !c.enabled));
  assert.ok(rowsOf(mergeCatalogs(legacy().map(c => ({ ...c, enabled: false })))).every(c => !c.enabled));
});

test('Android global collection disable and legacy hides apply without hiding imported collections', () => {
  const imported = { ...fresh().find(c => c.kind === 'COLLECTION'), id: 'usercol_mine', isPreinstalled: false };
  const rows = [...fresh(), imported];
  const importedRow = { id: 'usercol_row', kind: 'COLLECTION_RAIL', name: 'Mine', sourceType: 'preinstalled', packId: 'usercol_1', collectionRailKey: 'custom_usercol_1_mine', enabled: true };
  const collectionRows = catalogs => ids(catalogs.filter(c => c.enabled && c.kind === 'COLLECTION_RAIL'));
  const hidden = mergeCatalogs([...rows, importedRow], [DEFAULT_COLLECTIONS_DISABLED]);
  assert.deepEqual(collectionRows(hidden), ['usercol_row']);
  assert.equal(hidden.find(c => c.id === 'usercol_mine').enabled, true);
  assert.equal(hidden.find(c => c.id === 'trending_movies').enabled, true);
  const oldHides = ['collection_rail_service', 'collection_rail_genre', 'collection_rail_franchise', ...['netflix', 'disneyplus',
    'apple_tvplus', 'prime_video', 'hbo_max', 'hulu', 'paramountplus', 'peacock', 'starz', 'shudder', 'mgmplus', 'discoveryplus',
    'crunchyroll'].map(name => `collection_service_${name}`)];
  assert.deepEqual(collectionRows(mergeCatalogs(fresh(), oldHides)), []);
  // Changing something else leaves them off.
  const settings = { hiddenCatalogIds: [DEFAULT_COLLECTIONS_DISABLED], hiddenAddonCatalogIds: [], hiddenHomeServerCatalogIds: [] };
  assert.ok(catalogsPatch(settings, hidden).hiddenCatalogIds.includes(DEFAULT_COLLECTIONS_DISABLED));
});

test('explicit default-collection toggles round trip the Android marker without affecting custom folders', () => {
  const imported = { ...fresh().find(c => c.kind === 'COLLECTION'), id: 'usercol_mine', isPreinstalled: false };
  const disabled = setDefaultCollectionsEnabled([...fresh(), imported], ['deleted'], false);
  assert.ok(disabled.hiddenIds.includes(DEFAULT_COLLECTIONS_DISABLED));
  assert.equal(disabled.catalogs.find(c => c.id === imported.id).enabled, true);
  const enabled = setDefaultCollectionsEnabled(mergeCatalogs(disabled.catalogs, disabled.hiddenIds), disabled.hiddenIds, true);
  assert.deepEqual(Array.from(enabled.hiddenIds), ['deleted']);
  assert.ok(mergeCatalogs(enabled.catalogs, enabled.hiddenIds).every(c => c.enabled));
});

test('default service genre discover and franchise sources load without add-ons', async () => {
  const calls = [];
  const api = load('lib/tmdb.ts', {
    './config': { config: {} }, './storage': storage(), './metadata/anizip': {}, './metadata/dispatcher': {},
    './mediaImages': { tmdbImageUrl: () => '' }, './http': {
      proxiedUrl: x => x, apiProxiedUrl: x => x, jsonRequest: async raw => {
        const url = new URL(raw, 'https://web.invalid'); calls.push(url);
        if (url.pathname.includes('/collection/')) return { parts: [
          { id: 2, title: 'Later', release_date: '2002-01-01' }, { id: 1, title: 'Earlier', release_date: '2001-01-01' }
        ] };
        return { results: [{ id: 1, title: 'Film', name: 'Show' }], total_pages: 1 };
      }
    }
  }, { window: { location: { origin: 'https://web.invalid' } } });
  for (const name of ['Netflix', 'Action', 'New Movies', 'Harry Potter']) {
    const folder = defaultCatalogs.find(c => c.kind === 'COLLECTION' && c.name === name);
    for (const source of folder.collectionSources.filter(s => ['TMDB_DISCOVER', 'TMDB_COLLECTION'].includes(s.kind))) assert.ok((await api.loadCollectionSource(source, 'en-US', [])).length);
  }
  assert.ok(calls.some(url => url.pathname.endsWith('/discover/tv') && url.searchParams.get('with_watch_providers')?.split('|').includes('8')));
  assert.ok(calls.some(url => url.searchParams.get('with_genres') === '10759'));
  const films = await api.loadCollectionSource({ kind: 'TMDB_COLLECTION', tmdbCollectionId: 1241 }, 'en-US', []);
  assert.deepEqual(ids(films), [1, 2]);
});

test('addMissingDefaultCollections appends built-in collections without dropping custom rows', () => {
  const customPack = { id: 'collection_rail_custom', kind: 'COLLECTION_RAIL', collectionRailKey: 'my_pack', name: 'My Pack', sourceType: 'preinstalled', enabled: true };
  const existingNetflix = { ...defaultCatalogs.find(c => c.id === 'collection_service_netflix'), enabled: false };
  const current = [custom, customPack, existingNetflix];
  const added = addMissingDefaultCollections(current, [DEFAULT_COLLECTIONS_DISABLED, 'collection_service_netflix', 'collection_rail_service', 'collection_row_service']);
  assert.equal(added.catalogs[0].id, custom.id);
  assert.equal(added.catalogs[1].id, customPack.id);
  assert.equal(added.catalogs.find(c => c.id === 'collection_service_netflix').enabled, false, 'existing folder visibility stays intact');
  assert.equal(added.catalogs.filter(c => c.id === 'collection_service_netflix').length, 1, 'no duplicates');
  assert.ok(added.catalogs.some(c => c.id === 'collection_rail_service' && c.enabled));
  assert.ok(!added.hiddenIds.includes(DEFAULT_COLLECTIONS_DISABLED));
  assert.ok(!added.hiddenIds.includes('collection_row_service'));
  assert.ok(added.hiddenIds.includes('collection_service_netflix'));
  assert.equal(mergeCatalogs(added.catalogs, added.hiddenIds).find(c => c.id === 'collection_rail_service').enabled, true);
});
