// Home on a computer: rows with tabs, one block for the collections, and a
// billboard whose rotation stays within its thumbnails.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { load } = require('./load.cjs');

const { pcHomeRows, activeTab } = load('lib/pcHomeRows.ts');
const { defaultCatalogs, legacyWebDefaultCatalogs } = load('lib/catalogs.ts');
const { createHeroController, HERO_THUMBS } = load('lib/homeHero.ts');
const byId = (id) => defaultCatalogs.find((catalog) => catalog.id === id);
const rail = (id) => ({ id, name: id, sourceType: 'tmdb', kind: 'COLLECTION_RAIL', enabled: true });
const shape = (rows) => [...rows].map((row) => row.kind === 'tabs' ? `${row.id}(${row.tabs.map((tab) => tab.label).join()})` : row.kind === 'collections' ? `collections(${row.rails.map((r) => r.id)})` : row.id);

test('default neighbours share a row, every collection row shares one block at the first one\'s place', () => {
  const rows = pcHomeRows([byId('trending_movies'), byId('trending_tv'), byId('trending_anime'), rail('a'), byId('top10_movies_today'), byId('top10_shows_today'), rail('b'), { ...rail('own'), kind: undefined }]);
  assert.deepEqual(shape(rows), ['trending(Movies,Series,Anime)', 'collections(a,b)', 'top10(Movies,Series)', 'own']);
});

test('the older default rows share one row per genre list and one per film series', () => {
  const rows = pcHomeRows(legacyWebDefaultCatalogs);
  assert.equal(rows.length, 12);
  assert.deepEqual(shape(rows).slice(-4), [
    'genres(Action,Comedy,Sci-Fi,Thriller,Drama,Horror,Documentary,Romance,Animation,Family)',
    'film_series(James Bond,Harry Potter,The Matrix,The Lord of the Rings,Jurassic Park)',
    'tmdb_popular_movies', 'tmdb_popular_tv'
  ]);
  const seen = rows.flatMap((row) => row.kind === 'tabs' ? row.tabs.map((tab) => tab.catalog.id) : [row.id]);
  assert.deepEqual([...seen], [...legacyWebDefaultCatalogs].map((catalog) => catalog.id));
});

test('renamed, moved and lone rows keep their own row', () => {
  assert.deepEqual(shape(pcHomeRows([{ ...byId('trending_movies'), name: 'Mine' }, byId('trending_tv'), byId('trending_anime')])), ['trending_movies', 'trending(Series,Anime)']);
  assert.deepEqual(shape(pcHomeRows([byId('trending_movies'), rail('a'), byId('trending_tv')])), ['trending_movies', 'collections(a)', 'trending_tv']);
  assert.deepEqual(shape(pcHomeRows([byId('trending_tv')])), ['trending_tv']);
  assert.equal(pcHomeRows([]).length, 0);
});

test('no catalog gets lost', () => {
  const all = [...defaultCatalogs, rail('x')];
  const seen = pcHomeRows(all).flatMap((row) => row.kind === 'tabs' ? row.tabs.map((tab) => tab.catalog.id) : row.kind === 'collections' ? row.rails.map((r) => r.id) : [row.id]);
  assert.deepEqual([...seen].sort(), all.map((catalog) => catalog.id).sort());
});

test('a row opens on the tab picked last, and on its first when that list is gone', () => {
  const [row] = pcHomeRows([byId('trending_movies'), byId('trending_tv')]);
  assert.equal(activeTab(row, {}).catalog.id, 'trending_movies');
  assert.equal(activeTab(row, { trending: 'trending_tv' }).catalog.id, 'trending_tv');
  assert.equal(activeTab(row, { trending: 'trending_anime' }).catalog.id, 'trending_movies');
});

test('the rotation stays within the thumbnails; picking one stops it', () => {
  const hero = createHeroController();
  hero.addToPool(Array.from({ length: 8 }, (_, index) => ({ id: index + 1, mediaType: 'movie', title: `${index + 1}`, backdrop: 'x' })));
  const order = [];
  for (let step = 0; step < 6; step++) { order.push(hero.getState().preview.id); hero.advance(HERO_THUMBS); }
  assert.deepEqual(order, [1, 2, 3, 4, 5, 1]);
  hero.pin(hero.getState().pool[3]);
  hero.advance(HERO_THUMBS);
  assert.equal(hero.getState().preview.id, 4);
});

test('tablets and phones get the same layout as computers, a TV browser never does', () => {
  const source = fs.readFileSync(path.join(__dirname, '../lib/pcLayout.ts'), 'utf8');
  assert.match(source, /!isTvMode\(\)/);
  // A mouse or a wide window as a condition left every iPad and phone with the old pages.
  assert.doesNotMatch(source, /matchMedia\([^)]*hover|"[^"]*\((hover|pointer|any-hover):/);
});

test('only a mouse opens the buttons on a poster, so one tap opens the title on a touch screen', () => {
  const source = fs.readFileSync(path.join(__dirname, '../components/media/PcCard.tsx'), 'utf8');
  assert.match(source, /pointerType === "mouse"/);
  assert.doesNotMatch(source, /onMouse(Enter|Move|Over)/);
});

test("the menu bar's search field keeps its own text while the Search page loads", () => {
  const source = require("node:fs").readFileSync(require("node:path").join(__dirname, "../components/shell/NavSearch.tsx"), "utf8");
  // A controlled field dropped every letter but the last until the page's code had arrived.
  assert.match(source, /<input[^>]*defaultValue=/);
  assert.doesNotMatch(source, /<input[^>]*\svalue=/);
});
