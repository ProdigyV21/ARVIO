const test = require('node:test');
const assert = require('node:assert/strict');
const { load, storage } = require('./load.cjs');

const plain = (value) => JSON.parse(JSON.stringify(value));
const window = { location: { origin: 'https://app.example' } };
const cw = load('lib/continueWatching.ts');
const base = { name: 'Home', token: 'token', userId: 'me', enabled: true };
const jellyfin = { ...base, id: 'jf', type: 'jellyfin', url: 'https://jf.example' };
const emby = { ...base, id: 'em', type: 'emby', url: 'https://emby.example' };
const plex = { ...base, id: 'px', type: 'plex', url: 'https://plex.example', serverId: 'machine',
  collections: [{ id: '1', name: 'Films', type: 'movie', enabled: true }, { id: '2', name: 'Series', type: 'show', enabled: true }] };

// The answers have the shape Jellyfin 12, Emby 4.10 and Plex 1.43 give.
function harness(respond, titles = {}) {
  const calls = [];
  const request = async (raw, init = {}) => {
    const url = new URL(new URL(raw).searchParams.get('url'));
    const call = { url, path: url.pathname, query: Object.fromEntries(url.searchParams), method: init.method ?? 'GET', body: init.body && JSON.parse(init.body) };
    calls.push(call);
    const answer = respond(call);
    if (typeof answer === 'number') throw Object.assign(new Error(`HTTP ${answer}`), { status: answer });
    if (answer === undefined) throw new Error('No connection');
    return answer;
  };
  const http = { jsonRequest: request, proxiedUrl: (url) => `https://app.example/api/proxy?url=${encodeURIComponent(url)}` };
  const homeserver = load('lib/homeserver.ts', { './http': http, './tmdb': { tmdb: async (path) => titles[path] ?? (() => { throw new Error('404'); })() } }, { window });
  const store = storage();
  const watch = load('lib/homeServerWatch.ts', { './homeserver': homeserver, './continueWatching': cw, './storage': store }, { window });
  return { homeserver, watch, calls, store };
}

const insideOut = { 'movie/150540': { title: 'Inside Out', original_title: 'Inside Out', release_date: '2015-06-17',
  translations: { translations: [{ iso_639_1: 'de', data: { title: 'Alles steht Kopf' } }, { iso_639_1: 'nl', data: { title: 'Binnenstebuiten' } }] } } };
const shownInDutch = { title: 'Binnenstebuiten', year: 2015, tmdbId: 150540 };

test('a film with a translated title here is found under the name the server keeps', async () => {
  for (const [name, language] of [['Inside Out', 'en'], ['Alles steht Kopf', 'de']]) {
    const film = { Id: 'film', Name: name, ProductionYear: 2015, ProviderIds: { Tmdb: '150540' } };
    const h = harness(({ path, query }) => path === '/System/Configuration' ? { PreferredMetadataLanguage: language }
      : { Items: query.SearchTerm === name ? [film] : [] }, insideOut);
    assert.equal(await h.homeserver.hasHomeServerTitleMatch([jellyfin], shownInDutch, 'movie'), true, name);
  }
  const p = harness(({ path, query }) => path === '/library/sections' ? { MediaContainer: { Directory: [{ language: 'de-DE' }] } }
    : { MediaContainer: { Metadata: query.title === 'Alles steht Kopf' ? [{ ratingKey: '1', title: query.title, year: 2015, Guid: [{ id: 'tmdb://150540' }] }] : [] } }, insideOut);
  assert.equal(await p.homeserver.hasHomeServerTitleMatch([plex], shownInDutch, 'movie'), true);
});

test('another film under a known name is not taken for it', async () => {
  const other = { Id: 'x', Name: 'Inside Out', ProductionYear: 2011, ProviderIds: { Tmdb: '77' } };
  const h = harness(({ path }) => path === '/System/Configuration' ? {} : { Items: [other] }, insideOut);
  assert.equal(await h.homeserver.hasHomeServerTitleMatch([jellyfin], shownInDutch, 'movie'), false);
});

test('Emby is asked by id, Jellyfin is not because it ignores the filter', async () => {
  const film = { Id: 'film', Name: 'Whatever', ProviderIds: { Tmdb: '150540' } };
  const h = harness(({ query }) => ({ Items: query.AnyProviderIdEquals === 'tmdb.150540' ? [film] : [] }));
  assert.equal(await h.homeserver.hasHomeServerTitleMatch([emby], shownInDutch, 'movie'), true);
  assert.equal(await h.homeserver.hasHomeServerTitleMatch([jellyfin], shownInDutch, 'movie'), false);
  assert.ok(h.calls.filter(({ url }) => url.host === 'jf.example').every(({ query }) => !query.AnyProviderIdEquals));
});

test('Emby is recognised, also when it was saved as unknown', async () => {
  const h = harness(({ path }) => path.endsWith('/Views') ? { Items: [] } : { Id: 'id', ServerName: 'Home', Version: '4.10.3.0' });
  assert.equal((await h.homeserver.testHomeServerConnection(jellyfin)).connection.type, 'emby');
  const saved = JSON.stringify({ connections: [{ serverKind: 'UNKNOWN', serverUrl: 'https://a.example', accessToken: 't' }] });
  assert.equal(h.homeserver.parseHomeServerConnectionJson(saved)[0].type, 'emby');
  const j = harness(({ path }) => path.endsWith('/Views') ? { Items: [] } : { Id: 'id', ServerName: 'Emby box', ProductName: 'Jellyfin Server' });
  assert.equal((await j.homeserver.testHomeServerConnection(emby)).connection.type, 'jellyfin');
});

test('subtitle files on the server come with the source, tracks inside the video do not', async () => {
  const h = harness(({ path }) => path.endsWith('/PlaybackInfo') ? { MediaSources: [{ Id: 'v', Container: 'mkv', MediaStreams: [
    { Type: 'Subtitle', Index: 2, Codec: 'subrip', Language: 'nld', IsExternal: true, IsForced: true },
    { Type: 'Subtitle', Index: 3, Codec: 'subrip', Language: 'eng' },
    { Type: 'Subtitle', Index: 4, Codec: 'PGSSUB', Language: 'eng', IsExternal: true }] }] }
    : { Items: [{ Id: 'film', Name: 'Inside Out', ProductionYear: 2015, ProviderIds: { Tmdb: '150540' } }] });
  const target = { ...shownInDutch, title: 'Inside Out' };
  const [source] = await h.homeserver.resolveHomeServerMovieSources([jellyfin], target);
  assert.equal(source.subtitles.length, 1);
  assert.equal(source.subtitles[0].lang, 'nld');
  assert.equal(source.subtitles[0].isForced, true);
  assert.equal(source.subtitles[0].url, 'https://jf.example/Videos/film/v/Subtitles/2/0/Stream.srt?ApiKey=token&api_key=token');

  const item = { ratingKey: '1', title: 'Inside Out', year: 2015, Guid: [{ id: 'tmdb://150540' }], Media: [{ id: 1, Part: [{ id: 1, key: '/library/parts/1/file.mkv',
    Stream: [{ streamType: 3, id: 9, codec: 'srt', key: '/library/streams/9', languageCode: 'nld' }, { streamType: 3, id: 8, codec: 'srt', languageCode: 'eng' }] }] }] };
  const p = harness(() => ({ MediaContainer: { Metadata: [item] } }));
  const [plexSource] = await p.homeserver.resolveHomeServerMovieSources([plex], target);
  assert.deepEqual(plain(plexSource.subtitles.map(({ url }) => url)), ['https://plex.example/library/streams/9?X-Plex-Token=token']);
});

test('why a server gives no sources is told, except for an address that only works at home', async () => {
  for (const [status, reason] of [[401, 'sign-in'], [403, 'refused'], [502, 'unreachable'], [undefined, 'unreachable']]) {
    const problems = await harness(() => status).homeserver.findHomeServerProblems([jellyfin]);
    assert.deepEqual(plain(problems), [{ serverId: 'jf', serverName: 'Home', reason }]);
  }
  assert.deepEqual(plain(await harness(() => ({ Items: [] })).homeserver.findHomeServerProblems([jellyfin])), []);
  const local = harness(() => undefined);
  assert.deepEqual(plain(await local.homeserver.findHomeServerProblems([{ ...jellyfin, url: 'http://192.168.1.5:8096' }])), []);
  assert.equal(local.calls.length, 0);
  assert.match((await local.homeserver.testHomeServerConnection({ ...jellyfin, url: 'http://192.168.1.5:8096' })).error, /home network/);
});

test('home network addresses are told apart from public ones', () => {
  const { isHomeNetworkAddress } = harness(() => undefined).homeserver;
  for (const url of ['http://192.168.1.5:32400', 'http://10.0.0.2', 'http://172.20.1.1', 'https://192-168-1-5.abc.plex.direct:32400', 'http://nas:8096', 'http://nas.local', 'http://[fd00::1]:8096']) assert.equal(isHomeNetworkAddress(url), true, url);
  for (const url of ['https://media.example', 'http://172.40.1.1', 'https://84-20-1-5.abc.plex.direct:32400', 'http://8.8.8.8:8096', 'http://[2001:db8::1]:8096']) assert.equal(isHomeNetworkAddress(url), false, url);
});

test('a Plex server saved with its home address is reached at the one plex.tv knows', async () => {
  const saved = { ...plex, url: 'http://192.168.1.5:32400', accountToken: 'account' };
  const h = harness(({ url, path }) => {
    if (url.host === 'plex.tv') return [{ clientIdentifier: 'machine', connections: [
      { uri: 'https://192-168-1-5.abc.plex.direct:32400', local: true }, { uri: 'https://1-1-1-1.abc.plex.direct:32400' },
      { uri: 'https://84-20-1-5.abc.plex.direct:32400' }, { uri: 'https://relay.plex.direct:443', relay: true }] }];
    if (path === '/identity') return { MediaContainer: { machineIdentifier: url.host.startsWith('84-') ? 'machine' : 'someone-else' } };
  });
  assert.equal((await h.homeserver.withCurrentAddress(saved)).url, 'https://84-20-1-5.abc.plex.direct:32400');
  assert.ok(h.calls.every(({ url }) => !url.host.includes('192') && !url.host.startsWith('relay')));
  const count = h.calls.length;
  await h.homeserver.withCurrentAddress(saved);
  assert.equal(h.calls.length, count, 'remembered');
  // Without a Plex account there is nothing to ask.
  assert.equal((await h.homeserver.withCurrentAddress({ ...saved, accountToken: undefined })).url, saved.url);
});

const played = '2026-12-20T20:00:00.0000000Z';
const recently = () => new Date(Date.now() - 3_600_000).toISOString();
function jellyfinHistory({ query }) {
  if (query.Ids) return { Items: [{ Id: 'show', Name: 'Money Heist', Type: 'Series', ProviderIds: { Tmdb: '71446' } }] };
  const episode = (n, data) => ({ Id: `e${n}`, Name: `Episode ${n}`, Type: 'Episode', SeriesId: 'show', ParentIndexNumber: 1, IndexNumber: n, RunTimeTicks: 36_000_000_000, UserData: data });
  if (query.Filters === 'IsPlayed') return { Items: [episode(1, { Played: true, LastPlayedDate: recently() })] };
  if (query.Filters === 'IsResumable') return { Items: [{ Id: 'f', Name: 'Film', Type: 'Movie', ProductionYear: 2015, RunTimeTicks: 36_000_000_000,
    ProviderIds: { Tmdb: '9' }, UserData: { PlaybackPositionTicks: 18_000_000_000, LastPlayedDate: played } }] };
  return { Items: [episode(2, { Played: false })] };
}

test('history of a server is read, kept for a quarter of an hour and survives an outage', async () => {
  let online = true;
  const h = harness((call) => online ? jellyfinHistory(call) : undefined);
  const state = plain(await h.watch.homeServerWatchState([jellyfin], [], 'a'));
  assert.deepEqual(state.watched.map(({ key }) => key), ['tv:71446:1:1']);
  assert.deepEqual(state.items.map((item) => [item.id, item.title, item.badge, item.resumePositionSeconds]),
    [[71446, 'Money Heist: Episode 2', 'Up Next', 0], [9, 'Film', undefined, 1800]]);
  const count = h.calls.length;
  await h.watch.homeServerWatchState([jellyfin], [], 'a');
  assert.equal(h.calls.length, count);
  online = false;
  const key = 'arvio.homeServerWatch.a';
  h.store.saveStored(key, { ...h.store.loadStored(key), at: 0 });
  assert.deepEqual(plain(await h.watch.homeServerWatchState([jellyfin], [], 'a')), state);
  // Another profile signed in with the same account: whose viewing is it?
  assert.deepEqual(plain(await h.watch.homeServerWatchState([jellyfin], [{ ...jellyfin, id: 'other' }], 'b')), { watched: [], items: [] });
});

test('server progress replaces an entry only when it is later', () => {
  const { mergeHomeServerProgress } = harness(() => undefined).watch;
  const minute = 60_000;
  const here = { id: 1, mediaType: 'tv', title: 'Show', seasonNumber: 1, episodeNumber: 2, progress: 20, image: 'art', activityAt: 100 * minute };
  const there = (episodeNumber, at, extra) => ({ ...here, image: '', episodeNumber, progress: 60, activityAt: at * minute, isHomeServerProgress: true, ...extra });
  const merge = (items, watched = []) => plain(mergeHomeServerProgress([here], { items, watched }));
  assert.equal(merge([there(2, 101)])[0].progress, 20);
  assert.deepEqual([merge([there(2, 110)])[0].progress, merge([there(2, 110)])[0].image], [60, 'art']);
  assert.equal(merge([there(3, 110)])[0].episodeNumber, 3);
  assert.equal(merge([there(3, 90)])[0].episodeNumber, 2);
  assert.equal(merge([there(3, 90, { id: 2 })]).length, 2);
  assert.deepEqual(merge([], [{ key: 'tv:1:1:2', at: 110 * minute }]), []);
  assert.equal(merge([], [{ key: 'tv:1:1:2', at: 90 * minute }]).length, 1);
});

test('marks of a season reach each kind of server together, and only where they change something', async () => {
  const titles = { 'tv/71446': { name: 'Money Heist', original_name: 'La casa de papel', first_air_date: '2017-05-02' } };
  const seen = { 1: true, 2: false, 3: false };
  const h = harness(({ url, path, query }) => {
    if (url.host === 'plex.example') {
      if (path.includes('scrobble')) return {};
      if (path === '/library/sections') return { MediaContainer: {} };
      if (path.endsWith('/allLeaves')) return { MediaContainer: { Metadata: Object.keys(seen).map((n) => ({ ratingKey: `e${n}`, parentIndex: 1, index: Number(n), viewCount: seen[n] ? 1 : 0 })) } };
      return { MediaContainer: { Metadata: query.title === 'Money Heist' ? [{ ratingKey: 'show', title: 'Money Heist', year: 2017, Guid: [{ id: 'tmdb://71446' }] }] : [] } };
    }
    if (path.includes('/PlayedItems/') || path.endsWith('/UserData')) return {};
    if (path === '/System/Configuration') return {};
    if (path.endsWith('/Episodes')) return { Items: Object.keys(seen).map((n) => ({ Id: `e${n}`, ParentIndexNumber: 1, IndexNumber: Number(n), UserData: { Played: seen[n] } })) };
    return { Items: query.SearchTerm === 'Money Heist' || query.AnyProviderIdEquals ? [{ Id: 'show', Name: 'Money Heist', ProviderIds: { Tmdb: '71446' } }] : [] };
  }, titles);
  const changes = () => h.calls.splice(0).filter(({ path }) => /scrobble|PlayedItems|UserData/.test(path)).map(({ url, path, query }) => `${url.host}${path}${query.key ? `?${query.key}` : ''}`).sort();
  const mark = async (watched, episodes) => {
    for (const episode of episodes) h.watch.sendHomeServerWatchedMark([jellyfin, emby, plex], { mediaType: 'tv', id: 71446, season: 1, episode }, watched, 'a');
    await new Promise((resolve) => setTimeout(resolve, 1_700));
  };
  await mark(true, [1, 2, 3]);
  assert.deepEqual(changes(), ['emby.example/Users/me/PlayedItems/e2', 'emby.example/Users/me/PlayedItems/e3', 'jf.example/Users/me/PlayedItems/e2',
    'jf.example/Users/me/PlayedItems/e3', 'plex.example/:/scrobble?e2', 'plex.example/:/scrobble?e3']);
  await mark(false, [1, 2]);
  assert.deepEqual(changes(), ['emby.example/Users/me/PlayedItems/e1/Delete', 'jf.example/Users/me/Items/e1/UserData', 'plex.example/:/unscrobble?e1']);
});

test('a mark made here is not undone by the last read of the server', async () => {
  const h = harness(jellyfinHistory);
  await h.watch.homeServerWatchState([jellyfin], [], 'a');
  h.watch.sendHomeServerWatchedMark([jellyfin], { mediaType: 'tv', id: 71446, season: 1, episode: 1 }, false, 'a');
  h.watch.sendHomeServerWatchedMark([jellyfin], { mediaType: 'movie', id: 9 }, true, 'a');
  const state = await h.watch.homeServerWatchState([jellyfin], [], 'a');
  assert.deepEqual(plain(state.watched.map(({ key }) => key)), ['movie:9']);
  assert.deepEqual(plain(state.items.map(({ id }) => id)), [71446]);
});
