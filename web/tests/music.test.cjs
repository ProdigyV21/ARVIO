const test = require('node:test');
const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const { load } = require('./load.cjs');

const text = load('lib/music/text.ts');
const charts = load('lib/music/chartCatalog.ts');
const { md5Hex } = load('lib/music/md5.ts');
const deezer = load('lib/music/deezer.ts', { './chartCatalog': charts, './text': text });
const taste = load('lib/music/taste.ts', { './text': text });

const track = (title, artist, durationSec = 200, extra = {}) => ({ id: title, title, artist, album: '', albumId: null, durationSec, coverUrl: null, streamUrl: 'https://x/y', ...extra });

test('chart songs match the same song in the user sources, not a different one', () => {
  const wanted = { title: 'Blinding Lights', artist: 'The Weeknd', durationSec: 200 };
  assert.ok(text.matchScore(wanted, track('Blinding Lights', 'The Weeknd', 201)) >= text.MATCH_THRESHOLD);
  assert.ok(text.matchScore(wanted, track('Blinding Lights (Remastered)', 'The Weeknd', 200)) >= text.MATCH_THRESHOLD);
  assert.ok(text.matchScore(wanted, track('Save Your Tears', 'The Weeknd', 200)) < text.MATCH_THRESHOLD);
  assert.ok(text.matchScore(wanted, track('Blinding Lights', 'Someone Else', 320)) < text.MATCH_THRESHOLD);
  // The exact title beats a live take.
  assert.ok(text.matchScore(wanted, track('Blinding Lights', 'The Weeknd')) > text.matchScore(wanted, track('Blinding Lights - Live', 'The Weeknd')));
});

test('search puts playlists first for playlist-like queries and songs first for a song', () => {
  const result = { artists: [], albums: [], tracks: [track('Flowers', 'Miley Cyrus')], playlists: [{ id: 'p', name: 'Gym', artist: '', artistId: null, coverUrl: null }] };
  assert.equal(text.searchOrder('top gym hits', result)[0], 'playlists');
  assert.equal(text.searchOrder('nederlandse hits 90s', result)[0], 'playlists');
  assert.equal(text.searchOrder('flowers', result)[0], 'tracks');
  assert.equal(text.wantsPlaylists('Hello'), false);
  assert.deepEqual(text.rankTracks('flowers', [track('Flowers (Demo)', 'X'), track('Wildflowers', 'Y'), track('Flowers', 'Miley Cyrus')]).map((t) => t.title)[0], 'Flowers');
});

test('the home leads with the country charts, then the user sources, then the other charts', () => {
  const shelf = (key) => ({ key, albums: [] });
  const arranged = text.arrangeHome([shelf('2/charts:country'), shelf('2/charts:charts'), shelf('2/charts:a'), shelf('2/charts:b'), shelf('2/charts:c'), shelf('0/NEWEST')]);
  assert.deepEqual([...arranged.map((s) => s.key)], ['2/charts:country', '2/charts:charts', '2/charts:a', '2/charts:b', '0/NEWEST', '2/charts:c']);
});

test('chart rows follow the app language and rotate by day', () => {
  const nl = charts.chartRows('nl-NL', '2026-11-26');
  assert.equal(nl[0].title, 'Top Nederland');
  assert.equal(nl[1].query, 'Top 50 Netherlands');
  assert.ok(nl.some((row) => row.key === 'christmas'), 'Christmas rows from mid November');
  assert.ok(!nl.some((row) => row.key === 'summer'));
  const de = charts.chartRows('de-DE', '2026-11-26');
  assert.equal(de[0].title, 'Top Deutschland');
  assert.equal(charts.chartRows('xx', '2026-11-26')[0].query, 'Top USA');
  const tomorrow = charts.chartRows('nl-NL', '2026-11-27');
  assert.deepEqual(nl.slice(0, 10), tomorrow.slice(0, 10), 'pinned rows stay');
  assert.notDeepEqual(nl.slice(10).map((r) => r.key), tomorrow.slice(10).map((r) => r.key), 'the rest rotates');
  assert.deepEqual(charts.chartRows('nl-NL', '2026-11-26'), nl, 'same day, same order');
});

test('charts follow the country, not the app language', () => {
  const en = charts.chartRows('en-US', '2026-11-26', 'nl');
  assert.equal(en[0].query, 'Top Netherlands');
  assert.equal(en[1].query, 'Top 50 Netherlands');
  assert.equal(en[1].title, 'Charts');
  assert.equal(en[2].query, 'Top 40 Nederland');
  const be = charts.chartRows('nl', '2026-11-26', 'BE');
  assert.equal(be[0].query, 'Top Belgium');
  assert.equal(be[0].title, 'Top België');
  assert.equal(charts.chartRows('en', '2026-11-26', 'GR')[0].query, 'Top Greece');
  assert.equal(charts.chartCountry('nl-BE', null), 'BE');
  assert.equal(charts.chartCountry('xx', null), 'US');
  assert.equal(charts.browserCountry('Europe/Amsterdam', ['en-US']), 'NL');
  assert.equal(charts.browserCountry('UTC', ['nl', 'nl-BE']), 'BE');
  assert.equal(charts.browserCountry(undefined, ['en']), null);
});

test('taste keeps played artists and settled searches, and the personal rows lead', () => {
  const t0 = 1_700_000_000_000, day = 86_400_000;
  let t = taste.emptyTaste();
  t = taste.recordPlay(t, 'Old Band', t0 - 120 * day);
  t = taste.recordPlay(t, 'Dua Lipa feat. DaBaby', t0);
  t = taste.recordPlay(t, 'Dua Lipa', t0 + 1);
  t = taste.recordPlay(t, 'Simon & Garfunkel', t0 + 2);
  assert.deepEqual([...t.artists.map((a) => a.name)], ['Dua Lipa', 'Simon & Garfunkel', 'Old Band']);
  assert.equal(t.artists[0].plays, 2);
  assert.equal(taste.artistsForToday(t, t0 + day, 20000)[0], 'Dua Lipa');
  for (const q of ['du', 'dua', 'dua lipa', 'top gym hits']) t = taste.recordSearch(t, q, t0);
  assert.deepEqual([...taste.recentSearches(t)], ['top gym hits', 'dua lipa']);
  // Same JSON shape as the Android app's Gson.
  assert.equal(JSON.stringify(taste.parseTaste(JSON.stringify(t))), JSON.stringify(t));
  assert.equal(JSON.stringify(taste.parseTaste('{"artists":[null,{"name":"X"}]}').artists), '[{"name":"X","plays":1,"lastPlayed":0}]');
  const shelf = (key) => ({ key, albums: [] });
  const arranged = text.arrangeHome([shelf('2/charts:country'), shelf('2/charts:charts'), shelf('2/charts:you:artist:7'), shelf('2/charts:you:searches'), shelf('2/charts:a'), shelf('2/charts:b'), shelf('2/charts:c'), shelf('0/NEWEST')]);
  assert.equal(arranged[6].key, '0/NEWEST');
});

test('chart songs carry a match placeholder instead of a Deezer stream', () => {
  const parsed = deezer.parseTrack({ id: 7, title: 'Song', title_short: 'Song', duration: 180, artist: { name: 'Band' }, album: { title: 'LP', cover_xl: 'https://c/x.jpg' } });
  assert.equal(parsed.id, 'deezer:7');
  assert.ok(parsed.streamUrl.startsWith('arvio-music-match://'));
  const params = text.placeholderParams(parsed.streamUrl);
  assert.equal(params.get('t'), 'Song');
  assert.equal(params.get('a'), 'Band');
  assert.equal(params.get('d'), '180');
  // Android writes "+"-free URIs too, but a "+" must still read as a space.
  assert.equal(text.placeholderParams('arvio-music-match://track?t=Two+Words&a=A').get('t'), 'Two Words');
  assert.equal(deezer.parsePlaylist({ id: 9, title: 'Top', nb_tracks: 50, user: { name: 'Deezer' } }).id, 'playlist:9');
});

// Deezer's answers, cut down: [id, title, owner id, owner name, fans].
const lists = (...rows) => ({ data: rows.map(([id, title, userId, name, fans]) => ({ id, title, nb_tracks: 50, fans, user: { id: userId, name } })) });
const CHARTS = [637006841, 'Deezer Charts'], BENELUX = [304139225, 'Deezer Benelux Editor'];

function homeWith(answers) {
  const fetch = async (input) => {
    const url = new URL(input);
    const key = url.pathname === '/search/playlist' ? url.searchParams.get('q') : url.pathname;
    return new Response(JSON.stringify(answers[key] ?? { data: [] }));
  };
  const source = load('lib/music/deezer.ts', { './chartCatalog': charts, './text': text }, { fetch });
  return async (language, country) => {
    const { shelves } = await source.homeShelves(language, '2026-12-25', country);
    return Object.fromEntries(shelves.map((shelf) => [shelf.key.replace('charts:', ''), [...shelf.albums.map((a) => a.name)]]));
  };
}

test('the country row shows the official charts, not copies with the same name', async () => {
  const home = homeWith({
    '/user/637006841/playlists': lists([1, 'Top Netherlands', ...CHARTS, 200], [2, 'Top Brazil', ...CHARTS, 900], [3, 'Top Worldwide', ...CHARTS, 100],
      [4, 'Top Netherlands 2025', ...CHARTS, 1], [5, 'Top Netherlands 2026', ...CHARTS, 1], [6, 'Top France', ...CHARTS, 500], [7, 'Top Women Germany', ...CHARTS, 9],
      [8, 'Top Belgium', 12, 'Deezer Charts ', 999]),
    'Top Netherlands': lists([20, 'Top Netherlands', 10, 'pycli'], [1, 'Top Netherlands', ...CHARTS], [21, 'top netherlands!', 11, 'someone'],
      [22, 'Top Netherlands 2024', ...BENELUX], [23, 'Top 100 Netherlands', 13, 'fan']),
    'Top 40 Nederland': lists([30, 'Top 40 Nederland', 10, 'pycli'], [31, 'Top 40 Nederland', 11, 'x'], [32, 'Top Russia 2020', 4036701362, 'Deezer Best Of'],
      [33, 'Nederlandse Top 40', 537654895, 'Nederlandse Top 40'], [34, 'Danmark Hot 40', 9, 'Deezer Denmark Editor'], [35, 'Tijdloos', ...BENELUX])
  });
  const nl = await home('nl-NL', 'NL');
  assert.deepEqual(nl.country, ['Top Netherlands', 'Top Netherlands 2026', 'Top Netherlands 2025', 'Top Netherlands 2024']);
  // The rest of the official charts; "Deezer Charts " with a space is somebody else.
  assert.deepEqual(nl.charts, ['Top Worldwide', 'Top Brazil', 'Top France']);
  assert.deepEqual(nl.local0, ['Nederlandse Top 40', 'Tijdloos', 'Top 40 Nederland']);
});

test('a country with one official chart and no other lists gets it in the charts row', async () => {
  const home = homeWith({ '/user/637006841/playlists': lists([1, 'Top Bolivia', ...CHARTS, 1], [2, 'Top Brazil', ...CHARTS, 900], [3, 'Top Worldwide', ...CHARTS, 100]) });
  const bo = await home('es', 'BO');
  assert.equal(bo.country, undefined);
  assert.deepEqual(bo.charts, ['Top Worldwide', 'Top Bolivia', 'Top Brazil']);
});

test('genre rows keep to the editors when there are enough, and a row never repeats a title', async () => {
  const jazz = (id, name) => [id, name, 902801015, 'Yannick - Deezer Jazz & Blues Editor'];
  const home = homeWith({
    Jazz: lists([1, 'Jazz', 10, 'a'], [2, 'JAZZ', 11, 'b'], jazz(3, 'Chill Jazz'), jazz(4, 'Jazz Coffee'), jazz(5, 'Blue Notes'), jazz(6, 'Jazz Lounge')),
    'Gym hits': lists([10, 'Gym hits', 10, 'a'], [11, 'GYM HITS', 11, 'b'], [12, 'Gym hits 2026', 12, 'mail@example.com'], [13, 'Workout Rock', 594680711, 'uDiscover Playlists'],
      [14, '100% Gym Class', 13, 'Deezer Artist Editor'])
  });
  const us = await home('en-US', 'US');
  assert.deepEqual(us.jazz, ['Chill Jazz', 'Jazz Coffee', 'Jazz Lounge', 'Blue Notes']);
  assert.deepEqual(us.gym, ['Workout Rock', 'Gym hits', 'Gym hits 2026', '100% Gym Class']);
  assert.equal(deezer.parsePlaylist({ id: 1, title: 'x', user: { name: 'mail@example.com' } }).artist, '');
});

test('a home with a failed request says so, so it is not kept for the day', async () => {
  const run = async (broken) => {
    const fetch = async (input) => {
      const url = new URL(input);
      if (broken && url.searchParams.get('q') === 'Top Netherlands') return new Response('', { status: 503 });
      return new Response(JSON.stringify(lists([1, 'Jazz one', 1, 'a'], [2, 'Jazz two', 2, 'b'], [3, 'Jazz three', 3, 'c'])));
    };
    return (await load('lib/music/deezer.ts', { './chartCatalog': charts, './text': text }, { fetch }).homeShelves('nl', '2026-12-25', 'NL')).complete;
  };
  assert.equal(await run(false), true);
  assert.equal(await run(true), false);
});

test('searching keeps every playlist, with repeated titles last', async () => {
  const fetch = async () => new Response(JSON.stringify(lists([1, 'Top Germany', 10, 'a'], [2, 'Top Germany', ...CHARTS], [3, 'Germany mix', 11, 'b'])));
  const source = load('lib/music/deezer.ts', { './chartCatalog': charts, './text': text }, { fetch });
  assert.deepEqual([...(await source.searchPlaylists('top germany')).map((a) => a.id)], ['playlist:2', 'playlist:3', 'playlist:1']);
});

test('Subsonic token login uses a standard MD5', () => {
  for (const value of ['', 'secret1234abcd', 'wachtwoord✓salt']) assert.equal(md5Hex(value), crypto.createHash('md5').update(value).digest('hex'));
});
