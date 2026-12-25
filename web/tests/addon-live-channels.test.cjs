const test = require('node:test');
const assert = require('node:assert/strict');
const { load, storage } = require('./load.cjs');

const manifestUrl = 'https://addon.example/PRIVATE-TOKEN/manifest.json';
const skip = [{ name: 'skip' }];
const catalogs = [{ type: 'tv', id: 'all', name: 'Channels - TV', extra: skip }, { type: 'tv', id: 'sport', name: 'Sport - TV', extra: skip }];
const addon = (extra = {}) => ({ id: 'Test.Live TV', name: 'Test add-on', version: '1', manifestUrl, resources: ['catalog', 'stream'], catalogs, ...extra });
const channel = (id, extra = {}) => ({ id, type: 'tv', name: `Channel ${id}`, releaseInfo: '24/7', ...extra });
const plain = (value) => JSON.parse(JSON.stringify(value));

/** The three modules with one shared fake add-on server, cache and storage. */
function setup(answer) {
  const store = storage(), texts = new Map(), calls = [];
  const rules = load('lib/addonLiveChannels.ts');
  const http = { proxiedUrl: (url) => `proxy:${url}`, jsonRequest: async (url) => { calls.push(url); return answer(url); } };
  const sports = load('lib/sportsAddons.ts', { './http': http, './config': { config: {} }, './sportsGuide': {}, './sportsArtwork': {}, './addonStreamInfo': load('lib/addonStreamInfo.ts') });
  const loader = load('lib/addonLiveLoader.ts', { './addonLiveChannels': rules, './http': http, './sportsAddons': sports, './storage': store,
    './iptv': { sha1Hex: (text) => require('node:crypto').createHash('sha1').update(text).digest('hex'),
      readCachedText: async (key) => texts.has(key) ? { text: texts.get(key) } : null, writeCachedText: async (key, text) => { texts.set(key, text); } } },
  { setTimeout: (run) => setTimeout(run, 0) });
  const streams = load('lib/addonLiveStreams.ts', { './addonLiveChannels': rules, './addonLiveLoader': loader, './sportsAddons': sports });
  return { rules, loader, streams, store, texts, calls };
}
const skipOf = (url) => Number(/skip=(\d+)/.exec(url)?.[1] ?? 0);
const lost = () => { throw new TypeError('Failed to fetch'); };
const status = (code) => { throw Object.assign(new Error(`HTTP ${code}`), { status: code }); };

test('ids and sources are the same as in the Android app', () => {
  const { rules } = setup(() => ({}));
  const [source] = rules.addonLiveSources([addon()]);
  assert.equal(source.id, 'addon~test.live_tv');
  const made = rules.channelBuilder(source)(channel('nl:npo:1', { name: '☰ NL┃ NPO 1 HD', genres: ['┃NL┃ GENERAL'] }), catalogs[0]);
  assert.equal(made.channel.id, 'addon~test.live_tv:nl:npo:1');
  assert.equal(rules.addonChannelMetaId(made.channel.id), 'nl:npo:1');
  assert.equal(made.channel.name, 'NL| NPO 1 HD');
  assert.equal(made.channel.group, 'NL| GENERAL');
  assert.equal(made.channel.streamUrl, '');
  assert.deepEqual(plain(made.channel.addonTv), { addonId: 'Test.Live TV', type: 'tv' });
});

test('only add-ons that list and stream live channels are a source', () => {
  const { rules } = setup(() => ({}));
  const count = (extra) => rules.addonLiveSources([addon(extra)]).length;
  assert.equal(count({}), 1);
  assert.equal(count({ enabled: false }), 0);
  assert.equal(count({ resources: ['catalog'] }), 0);
  assert.equal(count({ resources: ['catalog', { name: 'stream', types: ['movie'] }] }), 0);
  assert.equal(count({ catalogs: [{ type: 'movie', id: 'm' }] }), 0);
  assert.equal(count({ catalogs: [{ type: 'tv', id: 'find', extra: [{ name: 'search', isRequired: true }] }] }), 0);
});

test('games, recaps and section headers are not channels', () => {
  const { rules } = setup(() => ({}));
  for (const meta of [channel('1', { releaseInfo: 'LIVE' }), channel('2', { releaseInfo: 'Dec 7, 14:45' }), channel('3', { name: '☰☰☰☰ NL ☰☰☰☰' }),
    channel('leaf:4'), channel('5', { releaseInfo: '', released: '2026-12-25' }), channel('6', { releaseInfo: undefined, description: 'Kickoff 20:00' }), channel('')])
    assert.equal(rules.isChannelItem(meta), false, JSON.stringify(meta));
  assert.equal(rules.isChannelItem(channel('7', { releaseInfo: undefined })), true);
});

test('a channel in several catalogs shows once, under the smallest one', () => {
  const { rules } = setup(() => ({}));
  const [source] = rules.addonLiveSources([addon()]);
  const build = rules.channelBuilder(source);
  const all = ['a', 'b', 'c'].map((id) => build(channel(id), catalogs[0]));
  const sport = [build(channel('b'), catalogs[1])];
  assert.deepEqual(plain(rules.mergeCatalogChannels([all, sport], 10).map(({ id, group }) => [id.split(':')[1], group])), [['a', 'Channels'], ['b', 'Sport'], ['c', 'Channels']]);
});

test('a list of thousands is read page by page past short pages, and the rest survives a lost page', async () => {
  const total = 2_350;
  let failing = true;
  const { rules, loader } = setup((url) => {
    if (url.includes('/sport/')) return { metas: [] };
    const from = skipOf(url);
    if (from === 600 && failing) status(502);
    const page = Array.from({ length: Math.max(0, Math.min(200, total - from)) }, (_, index) => channel(`c${from + index}`));
    return { metas: from === 400 ? page.slice(0, 150) : page };
  });
  const sources = rules.addonLiveSources([addon()]);
  const partial = await loader.loadAddonLiveChannels(sources);
  assert.equal(partial.channels.length, total - 50 - 200);
  assert.equal(partial.complete, false);
  assert.equal(partial.errors.length, 0);
  failing = false;
  const whole = await loader.loadAddonLiveChannels(sources, { fresh: true });
  assert.equal(whole.channels.length, total - 50);
  assert.equal(whole.complete, true);
});

test('an add-on that ignores paging does not repeat itself forever', async () => {
  const { rules, loader, calls } = setup(() => ({ metas: [channel('a'), channel('b')] }));
  const { channels } = await loader.loadAddonLiveChannels(rules.addonLiveSources([addon()]));
  assert.equal(channels.length, 2);
  assert.ok(calls.length <= 10);
});

test('the browser copy answers the next visit and holds no private link', async () => {
  const answer = (url) => ({ metas: skipOf(url) ? [] : [channel('a', { genres: ['News'], logo: 'https://img.example/a.png' }), channel('b')] });
  const first = setup(answer);
  const sources = first.rules.addonLiveSources([addon()]);
  const loaded = await first.loader.loadAddonLiveChannels(sources);
  await new Promise((resolve) => setTimeout(resolve, 5));
  assert.equal(first.texts.size, 1);
  assert.ok(![...first.texts.entries()].flat().join().includes('PRIVATE-TOKEN'));
  assert.ok(!JSON.stringify([...first.store.values]).includes('PRIVATE-TOKEN'));
  const copy = first.loader.unpackList([...first.texts.values()][0], sources[0]);
  assert.deepEqual(plain(copy.channels), plain(loaded.channels));
  const before = first.calls.length;
  await first.loader.loadAddonLiveChannels(sources);
  assert.equal(first.calls.length, before);
});

test('an add-on with games only is left to Sports and not asked again', async () => {
  const { rules, loader, calls } = setup(() => ({ metas: [channel('game', { releaseInfo: 'LIVE' })] }));
  const sources = rules.addonLiveSources([addon()]);
  assert.equal(loader.knownWithoutChannels(sources[0]), false);
  assert.equal((await loader.loadAddonLiveChannels(sources)).channels.length, 0);
  assert.equal(loader.knownWithoutChannels(sources[0]), true);
  const before = calls.length;
  await loader.loadAddonLiveChannels(sources);
  assert.equal(calls.length, before);
  await loader.loadAddonLiveChannels(sources, { fresh: true });
  assert.ok(calls.length > before);
});

test('an add-on that is down keeps its channels and says so', async () => {
  let down = false;
  const { rules, loader } = setup((url) => down ? status(503) : { metas: skipOf(url) ? [] : [channel('a')] });
  const sources = rules.addonLiveSources([addon()]);
  await loader.loadAddonLiveChannels(sources);
  down = true;
  const result = await loader.loadAddonLiveChannels(sources, { fresh: true });
  assert.equal(result.channels.length, 1);
  assert.deepEqual(plain(result.errors), [{ playlistId: 'addon~test.live_tv', name: 'Test add-on', message: 'Failed to fetch' }]);
});

test('the app server is used only for an add-on that refuses browsers, and never for a long list', async () => {
  const pages = (url) => ({ metas: Array.from({ length: 100 }, (_, index) => channel(`c${skipOf(url) + index}`)) });
  const refused = setup((url) => url.startsWith('proxy:') ? pages(url) : lost());
  const result = await refused.loader.loadAddonLiveChannels(refused.rules.addonLiveSources([addon({ catalogs: [catalogs[0]] })]));
  assert.ok(result.channels.length >= 100);
  // The requests already on their way when the refusal showed come on top.
  assert.ok(refused.calls.filter((url) => url.startsWith('proxy:')).length <= refused.loader.MAX_PROXY_REQUESTS + 5);
  const hiccup = setup((url) => skipOf(url) === 100 ? lost() : { metas: skipOf(url) ? [] : [channel('a')] });
  await hiccup.loader.loadAddonLiveChannels(hiccup.rules.addonLiveSources([addon({ catalogs: [catalogs[0]] })]));
  assert.equal(hiccup.calls.filter((url) => url.startsWith('proxy:')).length, 0);
});

test('a stream is asked for on opening, reused until it expires, and the next link follows a failure', async () => {
  const soon = Math.floor(Date.now() / 1000) + 3600;
  let asked = 0;
  const { streams, rules } = setup((url) => { asked++; assert.ok(url.endsWith('/stream/tv/nl%3Anpo1.json')); return { streams: [
    { name: 'A', url: `https://cdn.example/a?exp=${soon}`, behaviorHints: { proxyHeaders: { request: { Referer: 'https://x.example/' } } } }, { name: 'B', url: 'https://cdn.example/b' }] }; });
  const addons = [addon()];
  const target = rules.channelBuilder(rules.addonLiveSources(addons)[0])(channel('nl:npo1'), catalogs[0]).channel;
  assert.equal(streams.knownAddonChannel(target, addons), null);
  const first = await streams.resolveAddonChannel(target, addons);
  assert.ok(first.streamUrl.startsWith('https://cdn.example/a'));
  assert.equal(first.requestHeaders.Referer, 'https://x.example/');
  await streams.resolveAddonChannel(target, addons);
  assert.equal(asked, 1);
  const next = await streams.resolveAddonChannel(target, addons, { failedUrl: first.streamUrl });
  assert.equal(next.streamUrl, 'https://cdn.example/b');
  assert.equal(asked, 1);
  const again = await streams.resolveAddonChannel(target, addons, { failedUrl: next.streamUrl });
  assert.equal(asked, 2);
  assert.ok(again.streamUrl.startsWith('https://cdn.example/a'));
  await assert.rejects(streams.resolveAddonChannel(target, []), /no playable stream/);
});

test('a link says itself when it expires', () => {
  const { streams } = setup(() => ({}));
  assert.equal(streams.streamExpiry('https://a.example/x?expires=1800000000'), 1_800_000_000_000);
  assert.equal(streams.streamExpiry('https://a.example/x?psig=1.1800000000.abc:def'), 1_800_000_000_000);
  assert.equal(streams.streamExpiry(`https://a.example/x?token=${btoa('{"exp":1800000000}')}`), 1_800_000_000_000);
  assert.equal(streams.streamExpiry('https://a.example/x'), null);
});

test('Live TV gets the add-on channels behind the playlists, hidden categories left out', () => {
  const { rules } = setup(() => ({}));
  const own = { id: 'list_1:1', name: 'Own', group: 'A', streamUrl: 'https://x.example/1' };
  const extra = { id: 'addon~x:1', name: 'Add-on', group: 'B', streamUrl: '' };
  const snapshot = { channels: [own], allChannels: [own], signature: 's', scopeKey: 'p' };
  const merged = rules.withAddonChannels(snapshot, [extra], []);
  assert.deepEqual(plain([merged.channels.length, merged.allChannels.length, merged.addonChannelCount, merged.signature]), [1, 2, 1, 's']);
  assert.equal(rules.withAddonChannels(snapshot, [], []), snapshot);
});

test("a playlist's own guide also fills add-on channels, by name", async () => {
  const time = (offset) => new Date(Date.now() + offset).toISOString().replace(/[-:T]/g, '').slice(0, 14) + ' +0000';
  const xml = `<tv><channel id="ch.101"><display-name lang="nl">NPO 1</display-name></channel><channel id="ch.102"><display-name>NPO 2</display-name></channel>
    <programme start="${time(-60_000)}" stop="${time(3_600_000)}" channel="ch.101"><title>News</title></programme>
    <programme start="${time(-60_000)}" stop="${time(3_600_000)}" channel="ch.102"><title>Film</title></programme></tv>`;
  const iptv = load('lib/iptv.ts', { './http': { textRequest: async () => xml, proxiedUrl: (url) => url }, './storage': storage() });
  const playlist = (m3uUrl) => ({ id: 'list_1', name: 'List', enabled: true, m3uUrl, epgUrl: 'https://guide.example/guide.xml' });
  const channels = [{ id: 'addon~x:1', name: 'NL| NPO 1 FHD', group: 'NL', streamUrl: '' }, { id: 'addon~x:2', name: 'NL| Other', group: 'NL', streamUrl: '' }];
  const guide = await iptv.loadIptvGuideForChannels([playlist('https://list.example/list.m3u')], channels);
  assert.deepEqual(plain(Object.entries(guide).map(([id, entry]) => [id, entry.now?.title])), [['addon~x:1', 'News']]);
  assert.deepEqual(plain(await iptv.loadIptvGuideForChannels([], channels)), {});
});
