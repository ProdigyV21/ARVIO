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
  const ask = (current, message = 'hallo') => module.askAssistant({
    auth: { session: ticket ? { userId: 'u' } : null }, settings: current, channels, hasGuide: () => false, message, earlier: []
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
  const patch = plain(assistantPatch((await ask(before)).value, before));
  assert.deepEqual(patch.catalogs.map((c) => [c.name, c.enabled]), [['Romantiek', true], ['Films', true], ['Trending', false]]);
  assert.equal(patch.catalogs[0].sourceType, 'tmdb');
  assert.deepEqual(patch.hiddenCatalogIds, ['trending']);
  const undone = { ...before, ...patch, ...plain(assistantUndoPatch(patch, before)) };
  assert.deepEqual(undone, plain(before));
});

test('Live TV changes write what the Android app reads', async () => {
  const before = settings();
  const { ask, assistantPatch, assistantUndoPatch } = setup((call, n) => [200, n === 1 ? answer({ lookup: { words: ['npo'], groups: ['g1'] } }) : answer({ changes: [
    change('group_show_only', ['g2']), change('group_order', ['g2']), change('group_rename', ['g2'], { name: 'Nederland' }), change('group_favorite', ['g2']),
    change('channel_favorite', ['h1', 'h2']), change('channel_order', ['h2']), change('guide_use', ['h2'], { source: 'h1' }), change('guide_none', ['h3']),
    change('guide_offset', ['p1'], { minutes: 60 }), change('group_hide', ['g99'])
  ] })]);
  const patch = plain(assistantPatch((await ask(before)).value, before));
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
  const undo = plain(assistantUndoPatch(patch, before));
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
