// The assistant (lib/assistant.ts): what it tells the server, how a proposal becomes a settings
// change, undo, and the own-key route for people without Premium.
const test = require('node:test');
const assert = require('node:assert/strict');
const { load } = require('./load.cjs');

const plain = (value) => JSON.parse(JSON.stringify(value));
const parse = (ref, today) => plain(load('lib/assistantCatalogRef.ts').parseAssistantCatalogRef(ref, today));

test('a synced reference reads like the Android app reads it', () => {
  assert.deepEqual(parse('tmdb:titles:t1399, m603,x9,t1399,m0'), { kind: 'titles', refs: [{ type: 'tv', id: 1399 }, { type: 'movie', id: 603 }] });
  assert.deepEqual(parse('tmdb:discover:tv?limit=20&with_genres=18%2C35&sort_by=vote_average.desc&first_air_date.lte=today&api_key=x|movie?sort_by=drop table', '2026-12-24'), {
    kind: 'discover', limit: 20, parts: [
      { mediaType: 'tv', sortBy: 'vote_average.desc', params: { with_genres: '18,35', 'first_air_date.lte': '2026-12-24' } },
      { mediaType: 'movie', sortBy: 'popularity.desc', params: {} }
    ]
  });
  for (const other of ['tmdb:discover:person?x=1', 'tmdb:list:12:', undefined, 'mdblist:1']) assert.equal(parse(other), null);
});

test('a trending row keeps the titles that match, like the server and the Android app', () => {
  const { parts: [part] } = parse('tmdb:discover:tv?sort_by=trending.day&with_genres=16%2C10765&with_original_language=ja&first_air_date.lte=today', '2026-12-24');
  assert.equal(part.sortBy, 'trending.day');
  assert.equal(parse('tmdb:discover:tv?sort_by=trending.year').parts[0].sortBy, 'popularity.desc');
  const { keepsTrending } = load('lib/assistantCatalogRef.ts');
  const anime = { genre_ids: [16, 10765], original_language: 'ja', first_air_date: '2026-10-01', vote_average: 8, vote_count: 3 };
  assert.equal(keepsTrending(anime, part.params), true);
  for (const other of [{ genre_ids: [16] }, { original_language: 'en' }, { first_air_date: '2027-01-01' }, { first_air_date: '' }]) assert.equal(keepsTrending({ ...anime, ...other }, part.params), false);
  assert.equal(keepsTrending(anime, { with_genres: '18|16', without_genres: '99' }), true);
  assert.equal(keepsTrending(anime, { without_genres: '16' }), false);
  assert.equal(keepsTrending(anime, { 'vote_average.gte': '8.5' }), false);
});

test('film length and "hide what I have seen" travel in the reference', () => {
  const { hidesWatched } = load('lib/assistantCatalogRef.ts');
  assert.deepEqual(parse('tmdb:titles:m603,t1399,hide_watched'), { hideWatched: true, kind: 'titles', refs: [{ type: 'movie', id: 603 }, { type: 'tv', id: 1399 }] });
  const live = 'tmdb:discover:movie?limit=20&hide_watched=1&with_runtime.lte=120&sort_by=vote_average.desc';
  assert.deepEqual(parse(live), { kind: 'discover', limit: 20, hideWatched: true, parts: [{ mediaType: 'movie', sortBy: 'vote_average.desc', params: { 'with_runtime.lte': '120' } }] });
  assert.equal(hidesWatched({ sourceRef: live }), true);
  for (const other of ['tmdb:titles:m603', 'tmdb:discover:movie?hide_watched=0', undefined]) assert.equal(hidesWatched({ sourceRef: other }), false);
});

const settings = (extra = {}) => ({
  language: 'nl-NL', aiApiKey: '', aiSubtitleModel: 'groq',
  catalogs: [
    { id: 'trending', name: 'Trending', sourceType: 'preinstalled', isPreinstalled: true, enabled: true },
    { id: 'custom_1', name: 'My list', sourceType: 'mdblist', sourceUrl: 'https://mdblist.com/lists/a/b', enabled: true },
    { id: 'custom_2', name: 'Other list', sourceType: 'mdblist', sourceUrl: 'https://mdblist.com/lists/a/c', enabled: true }
  ],
  hiddenCatalogIds: [], hiddenAddonCatalogIds: [], hiddenHomeServerCatalogIds: [],
  iptvPlaylists: [{ id: 'list_1', name: 'http://user:secret@host/get.php' }], iptvStalkerUrl: '', iptvStalkerMac: '',
  groupOrder: ['list_1|Sport'], hiddenGroupIds: ['list_1|Kids'], lockedIptvGroupIds: ['list_1|Adult'],
  favoriteGroupIds: [], favoriteChannelIds: ['cloud:npo1'], ...extra
});
const channel = (id, name, group, extra = {}) => ({ id: `list_1:${id}`, name, group, streamUrl: 'http://host/user/secret/1.ts', ...extra });
const channels = [
  channel('1', 'NPO 1', 'NL', { cloudId: 'cloud:npo1', tvgId: 'npo1' }), channel('2', 'NPO 2', 'NL'), channel('3', 'Ziggo', 'Sport'),
  channel('4', 'Zapp', 'Kids'), channel('5', 'Late NPO', 'Adult')
];

/** lib/assistant.ts with a stand-in server; `calls` holds every request made. */
function setup(respond, ticket = 'v2.ticket') {
  const calls = [];
  const fetch = async (url, init = {}) => {
    const call = { url, headers: init.headers, body: init.body ? JSON.parse(init.body) : null };
    calls.push(call);
    const [status, json] = respond(call, calls.length);
    return new Response(JSON.stringify(json), { status });
  };
  const globals = { fetch, navigator: { onLine: true } };
  const module = load('lib/assistant.ts', {
    './config': { config: { resolverUrl: 'https://resolver.test/' }, hasResolverConfig: () => true },
    './catalogs': load('lib/catalogs.ts'),
    './streamTicket': { currentStreamTicket: () => ticket, refreshStreamTicket: async () => {} },
    './subtitleAi': load('lib/subtitleAi.ts', {}, globals)
  }, globals);
  const ask = (current, message = 'hallo', extra = {}) => module.askAssistant({
    auth: { session: ticket ? { userId: 'u' } : null }, settings: current, channels, guide: {}, loadGuide: async () => ({}), message, earlier: [], ...extra
  });
  return { ...module, ask, calls };
}
const answer = (extra = {}) => ({ reply: 'Ok', memo: '{}', catalogs: [], changes: [], lookup: null, used: 3, limit: 30, ...extra });
const change = (type, targets, extra = {}) => ({ type, targets, name: '', position: 0, minutes: 0, source: '', ...extra });

test('the server gets names only: no addresses, no ids, nothing behind the PIN', async () => {
  const { ask, calls } = setup((call, n) => [200, answer(n === 1 ? { lookup: { words: ['npo'], groups: [] } } : {})]);
  const result = await ask(settings());
  assert.equal(result.ok, true);
  assert.deepEqual(plain(result.usage), { ownKey: false, used: 3, limit: 30 });
  assert.equal(calls.length, 2);
  assert.equal(calls[0].url, 'https://resolver.test/ai/assistant');
  assert.equal(calls[0].headers.Authorization, 'Bearer v2.ticket');
  assert.deepEqual(calls[0].body.catalogs, [
    { ref: 'c1', title: 'Trending', source: 'built into ARVIO' }, { ref: 'c2', title: 'My list', source: 'MDBList list b' }, { ref: 'c3', title: 'Other list', source: 'MDBList list c' }
  ]);
  assert.deepEqual(calls[0].body.playlists, [{ ref: 'p1', name: 'Playlist 1', offset: 0 }]);
  assert.deepEqual(calls[0].body.groups.map((g) => [g.ref, g.name, g.count, g.hidden]), [['g1', 'Sport', 1, false], ['g2', 'NL', 2, false], ['g3', 'Kids', 1, true]]);
  assert.equal(calls[0].body.channels, undefined);
  assert.deepEqual(calls[1].body.channels, [
    { ref: 'h1', name: 'NPO 1', group: 'NL', favorite: true, guide: true }, { ref: 'h2', name: 'NPO 2', group: 'NL', favorite: false, guide: false }
  ]);
  assert.doesNotMatch(JSON.stringify(calls), /secret|list_1|cloud:|Adult|Late NPO|mdblist/);
});

test('catalog changes: new rows on top, own rows go, built-in rows hide, and undo puts all back', async () => {
  const before = settings();
  const { ask, assistantPatch, assistantUndoPatch } = setup(() => [200, answer({
    catalogs: [{ title: 'Romantiek', sourceRef: 'tmdb:titles:t1', count: 40, live: false, preview: [], notFound: [] }, { title: 'Leeg', sourceRef: 'tmdb:titles:', count: 0, live: false, preview: [], notFound: [] }],
    changes: [change('catalog_remove', ['c1', 'c2']), change('catalog_rename', ['c3'], { name: 'Films' }), change('catalog_move', ['c3'], { position: 1 })]
  })]);
  const proposal = (await ask(before)).value;
  const patch = plain(assistantPatch(proposal, before));
  assert.deepEqual(patch.catalogs.map((c) => [c.name, c.enabled]), [['Romantiek', true], ['Films', true], ['Trending', false]]);
  assert.equal(patch.catalogs[0].sourceType, 'tmdb');
  assert.deepEqual(patch.hiddenCatalogIds, ['trending']);
  const undone = { ...before, ...patch, ...plain(assistantUndoPatch(patch, before, proposal)) };
  assert.deepEqual(undone, plain(before));
});

test('Live TV changes write what the Android app reads', async () => {
  const before = settings();
  const { ask, assistantPatch, assistantUndoPatch } = setup((call, n) => [200, n === 1 ? answer({ lookup: { words: ['npo'], groups: ['g1'] } }) : answer({ changes: [
    change('group_show_only', ['g2']), change('group_order', ['g2']), change('group_rename', ['g2'], { name: 'Nederland' }), change('group_favorite', ['g2']),
    change('channel_favorite', ['h1', 'h2']), change('channel_order', ['h2']), change('guide_use', ['h2'], { source: 'h1' }), change('guide_none', ['h3']),
    change('guide_offset', ['p1'], { minutes: 60 }), change('group_hide', ['g99'])
  ] })]);
  const proposal = (await ask(before)).value;
  const patch = plain(assistantPatch(proposal, before));
  assert.deepEqual(patch, {
    hiddenGroupIds: ['list_1|Kids', 'list_1|Sport'],
    favoriteGroupIds: ['NL'],
    groupOrder: ['list_1|NL', 'list_1|Sport', 'list_1|Kids'],
    iptvGroupNames: { 'list_1|NL': 'Nederland' },
    iptvChannelOrder: { 'list_1|NL': ['list_1:2'] },
    favoriteChannelIds: ['list_1:2', 'cloud:npo1'],
    iptvGuideSources: { 'list_1:2': 'list_1:1', 'list_1:3': 'none' },
    iptvGuideOffsets: { list_1: 60 }
  });
  const undo = plain(assistantUndoPatch(patch, before, proposal));
  assert.deepEqual(undo.hiddenGroupIds, ['list_1|Kids']);
  assert.deepEqual(undo.iptvGuideOffsets, {});
});

test('without Premium the own key does it, and only goes to its provider', async () => {
  const respond = (call) => {
    if (call.url.includes('groq.com')) return [200, { choices: [{ message: { content: '{"reply":"Hoi"}' } }] }];
    return call.body.answer ? [200, answer({ reply: 'Hoi' })] : [200, { system: 'S', user: 'U' }];
  };
  const { ask, assistantAccess, calls } = setup(respond, '');
  const current = settings({ aiApiKey: 'gsk_key' });
  assert.deepEqual(plain(await assistantAccess({ session: null }, current)), { ok: true, value: null, usage: { ownKey: true } });
  const result = await ask(current);
  assert.equal(result.value.reply, 'Hoi');
  assert.deepEqual(plain(result.usage), { ownKey: true });
  assert.deepEqual(calls.map((call) => call.url), ['https://resolver.test/ai/assistant/own', 'https://api.groq.com/openai/v1/chat/completions', 'https://resolver.test/ai/assistant/own']);
  assert.deepEqual(calls[1].body.messages.map((m) => m.content), ['S', 'U']);
  assert.equal(calls[2].body.answer, '{"reply":"Hoi"}');
  assert.doesNotMatch(JSON.stringify([calls[0], calls[2]]), /gsk_key/);
});

test('Premium goes first; the own key takes over when the month is used up', async () => {
  const respond = (call) => {
    if (call.url.endsWith('/ai/assistant')) return call.body ? [429, { error: 'monthly_limit' }] : [200, { available: true, used: 30, limit: 30 }];
    if (call.url.includes('googleapis')) return [200, { candidates: [{ content: { parts: [{ text: '{"reply":"Hoi"}' }] } }] }];
    return call.body.answer ? [200, answer()] : [200, { system: 'S', user: 'U' }];
  };
  const { ask, assistantAccess } = setup(respond);
  const auth = { session: { userId: 'u' } };
  assert.deepEqual(plain(await assistantAccess(auth, settings())), { ok: false, error: 'monthly_limit', usage: { ownKey: false, used: 30, limit: 30 } });
  assert.deepEqual(plain(await ask(settings())), { ok: false, error: 'monthly_limit' });
  assert.deepEqual(plain((await ask(settings({ aiApiKey: 'AIza_key' }))).usage), { ownKey: true });
});

test('a key that does not answer is reported as such, and no key asks for Premium', async () => {
  const { ask } = setup((call) => call.url.includes('groq.com') ? [401, {}] : [200, { system: 'S', user: 'U' }], '');
  assert.deepEqual(plain(await ask(settings({ aiApiKey: 'gsk_wrong' }))), { ok: false, error: 'own_key' });
  assert.deepEqual(plain(await ask(settings())), { ok: false, error: 'no_premium' });
});

const HOUR = 3_600_000;
const programme = (title, from, hours = 1) => ({ title, startUtcMillis: from, endUtcMillis: from + hours * HOUR });

test('a question about TV gets the guide of the visible channels, and points at programmes', async () => {
  const now = Date.now();
  const { ask, calls } = setup((call, n) => [200, n === 1 ? answer({ lookup: { words: [], groups: [], guide: { words: [], from: '', to: '' }, recap: null } }) : answer({ programmes: ['e2', 'e9'] })]);
  const loaded = [];
  const guide = (title) => ({ now: programme(title, now - HOUR / 2), upcoming: [programme('Film', now + HOUR, 2)], recent: [] });
  const result = await ask(settings(), 'What is on TV?', {
    loadGuide: async (list) => { loaded.push(...list.map((item) => item.id)); return Object.fromEntries(list.map((item) => [item.id, guide(item.name)])); }
  });
  // The favourite first; hidden, locked and what is behind the PIN are never asked for.
  assert.deepEqual(loaded, ['list_1:1', 'list_1:3', 'list_1:2']);
  assert.equal(calls[0].body.version, 2);
  assert.match(calls[0].body.now, /^\d{4}-\d\d-\d\dT\d\d:\d\d$/);
  assert.equal(calls[1].body.channels, undefined);
  assert.deepEqual(calls[1].body.programmes.map((p) => [p.ref, p.title, p.channel]), [['e1', 'NPO 1', 'NPO 1'], ['e2', 'Ziggo', 'Ziggo'], ['e3', 'NPO 2', 'NPO 2'], ['e4', 'Film', 'NPO 1']]);
  assert.deepEqual(plain(result.value.programmes.map((p) => p.channelIds)), [['list_1:3']]);
});

test('the guide: window, titles by name, and the longest programmes when there are too many', async () => {
  const { guideWindow, mergeProgrammes, findProgrammes, assistantLocalTime } = load('lib/assistantGuide.ts');
  const now = new Date(2026, 11, 27, 12, 0).getTime();
  assert.deepEqual(plain(guideWindow({ from: '2026-12-27T20:00', to: '2026-12-27T23:59' }, now)), { start: new Date(2026, 11, 27, 20).getTime(), end: new Date(2026, 11, 27, 23, 59).getTime() });
  assert.deepEqual(plain(guideWindow({ from: '2026-12-26T20:00', to: 'x' }, now)), { start: now, end: now + 4 * HOUR });
  assert.equal(guideWindow({ from: '2027-05-01T20:00', to: '' }, now).end, now + 7 * 24 * HOUR);
  assert.equal(assistantLocalTime(now), '2026-12-27T12:00');
  const [one, two] = channels;
  const rows = [[one, programme('News', now, 0.5)], [one, programme('Film', now + HOUR, 2)], [two, programme('Quiz', now)], [two, programme('film', now + HOUR, 2)]].map(([channel, program]) => ({ channel, program }));
  assert.deepEqual(plain(mergeProgrammes(rows, 2).map((p) => [p.ref, p.program.title, p.channelIds])), [['e1', 'Quiz', ['list_1:2']], ['e2', 'Film', ['list_1:1', 'list_1:2']]]);
  const groups = [{ ref: 'g1', key: 'list_1|NL' }, { ref: 'g3', key: 'list_1|Kids' }];
  const find = (words, groupRefs, load = async () => ({})) => findProgrammes({
    lookup: { words, from: '', to: '' }, groups, groupRefs, channels, settings: settings(), load, now,
    loaded: { 'list_1:2': { now: programme('Formula 1: race', now), upcoming: [], recent: [] }, 'list_1:4': { now: programme('Formula kids', now), upcoming: [], recent: [] } }
  });
  assert.deepEqual(plain((await find(['formula'], [])).map((p) => p.program.title)), ['Formula 1: race']);
  // Asked for by name, a hidden category does count. A provider that fails leaves what was loaded.
  assert.deepEqual(plain((await find([], ['g3'], async () => { throw new Error('down'); })).map((p) => p.channelName)), ['Zapp']);
});

test('the watch history goes along only when it is shared, once per title', async () => {
  const { assistantTitles, watchedTitles } = load('lib/assistantHistory.ts');
  const watched = await watchedTitles(new Set(['movie:1', 'tv:2:1:3', 'tv:2:1:10', 'tv:2', 'movie:404', 'tv:9:0:1']), async (type, id) => id === 404 ? null : { id, mediaType: type, title: `T${id}`, year: '2020' });
  const titles = plain(assistantTitles({ watching: [{ id: 9, mediaType: 'tv', title: 'Nine', seasonNumber: 2, episodeNumber: 5, badge: 'Up Next' }], watched, watchlist: [{ id: 1, mediaType: 'movie', title: 'T1' }, { id: 7, mediaType: 'movie', title: 'Seven', year: '1995' }] }));
  assert.deepEqual(titles.map((t) => [t.ref, t.title, t.year, t.state, t.season, t.episode, t.next]), [
    ['w1', 'Nine', 0, 'watching', 2, 5, true], ['w2', 'T2', 2020, 'watched', 1, 10, false], ['w3', 'T1', 2020, 'watched', 0, 0, false], ['w4', 'Seven', 1995, 'watchlist', 0, 0, false]
  ]);
  const { ask, calls } = setup(() => [200, answer()]);
  await ask(settings());
  await ask(settings(), 'hallo', { titles });
  assert.equal(calls[0].body.titles, null);
  assert.equal(calls[1].body.titles.length, 4);
});

test('suggestions leave out what was seen and become a row only when asked', async () => {
  const before = settings();
  const preview = [1, 2].map((id) => ({ id, type: 'movie', title: `T${id}`, year: 2020, poster: '', rating: '', why: 'Short' }));
  const { ask, assistantPatch, waitsForYes } = setup(() => [200, answer({ catalogs: [{ title: 'Tonight', sourceRef: 'tmdb:titles:m1,m2,hide_watched', count: 2, live: false, preview, notFound: [], show: 'titles', hideWatched: true }] })]);
  const { value } = await ask(before, 'tonight?', { isSeen: ({ id }) => id === 1 });
  assert.deepEqual(plain(value.catalogs[0].preview.map((t) => t.id)), [2]);
  assert.equal(value.catalogs[0].count, 1);
  assert.equal(waitsForYes(value), false);
  assert.deepEqual(plain(assistantPatch(value, before)), {});
  assert.equal(assistantPatch(value, before, value.catalogs[0]).catalogs[0].name, 'Tonight');
});

test('a recap question is sent back as it was asked', async () => {
  const recap = { title: 'Dark', year: 2017, season: 1, episode: 4 };
  const { ask, calls } = setup((call, n) => [200, answer(n === 1 ? { lookup: { words: [], groups: [], guide: null, recap } } : { reply: 'So far' })]);
  assert.equal((await ask(settings())).value.reply, 'So far');
  assert.deepEqual(calls[1].body.recap, recap);
  assert.equal(calls[1].body.channels, undefined);
});

/** The settings registry in English, with the parts it shares with the pages. */
function choices(current, translate = (text) => text) {
  const lib = (name) => load(`lib/${name}.ts`);
  const mocks = {
    '@/lib/accents': lib('accents'), '@/lib/i18n/languageOptions': { CONTENT_LANGUAGE_OPTIONS: [['nl-NL', 'Nederlands'], ['en-US', 'English']] },
    '@/lib/languages': lib('languages'), '@/lib/navigationVisibility': lib('navigationVisibility'), '@/lib/premiumAi': { premiumAiOffered: () => true }, '@/lib/tvHomeStyle': lib('tvHomeStyle')
  };
  const index = load('components/settings/settingsIndex.ts');
  const shared = load('components/settings/settingChoices.ts', mocks);
  const { assistantSettings } = load('components/settings/assistantSettings.ts', { ...mocks, './settingChoices': shared, './settingsIndex': index });
  return { index, list: assistantSettings({ settings: current, sectionName: (id) => id === 'telegram' ? undefined : id, translate }) };
}
const withSettings = (extra = {}) => settings({
  subtitleSize: 100, subtitleColorName: 'White', subtitleColor: '#ffffff', subtitleStyle: 'outline', subtitleOffset: 'bottom', defaultSubtitle: 'nl', secondarySubtitle: '', audioLanguage: '',
  secondaryAudioLanguage: '', qualityFilterPreset: 'off', accentColor: 'arctic', dnsProvider: 'system', oledBlack: false, spoilerBlur: false, aiSubtitleModel: 'off', aiSubtitlesEnabled: false, aiPremium: false,
  aiApiKey: 'gsk_secret', torrServerUrl: 'http://torr.secret', hiddenNavigationSections: undefined, ...extra
});

test('settings are changed after a yes, two on one field add up, and undo puts them back', async () => {
  const before = withSettings();
  const { list } = choices(before);
  const refOf = (name) => `s${list.findIndex((item) => item.name === name) + 1}`;
  const { ask, calls, assistantPatch, assistantUndoPatch, assistantNameOf } = setup(() => [200, answer({ changes: [
    change('setting_set', [refOf('Size')], { name: 'Large' }), change('setting_set', [refOf('Show Search')], { name: 'Off' }), change('setting_set', [refOf('Show Music')], { name: 'Off' }),
    change('setting_set', [refOf('AI subtitle translation')], { name: 'On' }), change('setting_set', [refOf('Home style')], { name: 'Cards' }), change('setting_set', [refOf('Color')], { name: 'Pink' }), change('setting_open', [refOf('Trakt')])
  ] })]);
  const { value } = await ask(before, 'bigger subtitles', { choices: list });
  assert.equal(value.changes.length, 5);
  assert.equal(assistantNameOf(value.context, refOf('Size')), 'Size');
  assert.deepEqual(plain(value.openSettings.map((item) => [item.section, item.name])), [['services', 'Trakt']]);
  const patch = plain(assistantPatch(value, before));
  assert.deepEqual(patch, { subtitleSize: 140, hiddenNavigationSections: ['search', 'music'], aiSubtitlesEnabled: true, aiSubtitleModel: 'groq', tvHomeStyle: 'cards', netflixHomeStyle: true, netflixHomeBackdrop: false });
  const undo = plain(assistantUndoPatch(patch, before, value));
  assert.equal(undo.subtitleSize, 100);
  assert.deepEqual(undo.hiddenNavigationSections, []);
  assert.deepEqual([undo.aiSubtitlesEnabled, undo.aiSubtitleModel, undo.tvHomeStyle, undo.netflixHomeBackdrop], [false, 'off', 'cards_hero', true]);
  const sent = calls[0].body.settings;
  assert.deepEqual(sent.find((item) => item.name === 'Size'), { ref: refOf('Size'), name: 'Size', where: 'subtitles', about: sent.find((item) => item.name === 'Size').about, value: 'Medium', options: ['Small', 'Medium', 'Large', 'Extra large'] });
  assert.doesNotMatch(JSON.stringify(calls), /secret/);
});

test('every setting is known by what the page calls it, and fits the server', () => {
  const current = withSettings();
  const { list, index } = choices(current);
  assert.ok(list.length > 90 && list.length <= 150, String(list.length));
  assert.ok(list.every((item) => item.options.length <= 80));
  // A control that lost its row would never be offered.
  const source = require('node:fs').readFileSync(require('node:path').join(__dirname, '../components/settings/assistantSettings.ts'), 'utf8');
  const controls = [...source.slice(source.indexOf('const CONTROLS'), source.indexOf('const LEFT_OUT')).matchAll(/^  "?([a-z-]+)"?: (?:\{|toggle|list|numbers|tab)/gm)].map((match) => match[1]);
  const ids = new Set(index.SETTINGS_INDEX.map((entry) => entry.id));
  assert.ok(controls.length > 50);
  assert.deepEqual(controls.filter((id) => !ids.has(id)), []);
  for (const item of list.filter((entry) => entry.options.length)) {
    for (const option of item.options) {
      const patch = item.patch(option, current);
      if (option === item.value) assert.equal(patch, null, `${item.name}: ${option}`);
      else assert.ok(patch && Object.keys(patch).length, `${item.name}: ${option}`);
    }
  }
  assert.equal(list.some((item) => item.section === 'telegram' || item.section === 'premium' || item.section === 'assistant'), false);
});

test('settings read in the language of the menus', () => {
  const { list } = choices(withSettings(), (text) => ({ Size: 'Grootte', Large: 'Groot' })[text] ?? text);
  const size = list.find((item) => item.name === 'Grootte');
  assert.deepEqual(plain(size.patch('Groot', withSettings())), { subtitleSize: 140 });
});
