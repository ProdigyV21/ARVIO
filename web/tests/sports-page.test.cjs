// The Sports page: live matches on top, each match once, one click starts it.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const ts = require('typescript');
const { load } = require('./load.cjs');
const modules = {};
const sports = (name) => {
  if (name in modules) return modules[name];
  if (name === './http') return { jsonRequest: () => { throw Error('Unexpected request'); }, proxiedUrl: url => url };
  if (name === './config') return { config: {} };
  const code = ts.transpileModule(fs.readFileSync(path.join(__dirname, '../lib', `${name}.ts`), 'utf8'), { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 } }).outputText;
  const exported = modules[name] = {};
  new Function('exports', 'require', code)(exported, sports);
  return exported;
};
const page = sports('./sportsPage');
const { eventTeams } = sports('./sportsFollows');
const { readWebRoute, writeWebRoute } = load('lib/webNavigation.ts');
const { navigationSectionVisible } = load('lib/navigationVisibility.ts');

const plain = (value) => JSON.parse(JSON.stringify(value));
const now = Date.UTC(2026, 11, 30, 14, 0), hour = 3_600_000;
const channel = (id, name = id) => ({ id, name, group: 'Sport', streamUrl: `https://tv.example/${id}.m3u8` });
const event = (id, startsIn, extra = {}) => {
  const programme = { title: extra.title ?? id, startUtcMillis: now + startsIn, endUtcMillis: now + startsIn + 2 * hour };
  const channels = extra.channels ?? [channel(`${id}-tv`)];
  return { id, title: programme.title, sportId: 'football', programme, channels, schedules: Object.fromEntries(channels.map(ch => [ch.id, programme])), ...extra };
};
const source = (id, extra = {}) => ({ key: id, installation: 'https://a.example/manifest.json', addonId: 'a', addonName: 'Add-on', type: 'sport', eventId: id, title: id, genres: [], live: true, observedAt: now, ...extra });
const none = new Set();

test('live matches come first, league networks last, and every match shows once', () => {
  const live = event('live', -hour), big = event('big', -hour, { prominence: 200 }), later = event('later', hour);
  const general = event('general', -hour, { channelOnly: true });
  const network = event('network:espn', -hour, { channelOnly: true });
  const rows = page.sportsOverviewRows([later, general, live, big], [network], [], now, none);
  assert.deepEqual(plain(rows.map(row => row.id)), ['live-now', 'upcoming', 'live-channels', 'league-networks']);
  assert.deepEqual(plain(rows[0].events.map(item => item.id)), ['big', 'live']);
  const ids = rows.flatMap(row => row.events.map(item => item.id));
  assert.equal(new Set(ids).size, ids.length);
});

test('a live match without a picture is on top too, and followed teams lead', () => {
  const pictured = event('pictured', -hour, { artwork: 'https://img.example/a.jpg', prominence: 200 });
  const mine = event('mine', -hour, { title: 'Ajax vs Feyenoord' });
  const mineLater = event('mine-later', 5 * hour, { title: 'PSV vs Ajax' });
  const rows = page.sportsOverviewRows([pictured, mine, mineLater], [], [{ kind: 'team', name: 'Ajax' }], now, none);
  assert.deepEqual(plain(rows[0].events.map(item => item.id)), ['mine', 'pictured']);
  assert.deepEqual(plain(rows.find(row => row.id === 'my-sports').events.map(item => item.id)), ['mine-later']);
});

test('matches nobody can watch stay out of the overview', () => {
  assert.equal(page.sportsOverviewRows([event('none', -hour, { channels: [], addonSources: [] })], [], [], now, none).length, 0);
});

test('the days start today; the past week is separate', () => {
  assert.deepEqual(plain(page.SPORTS_COMING_DAYS), [0, 1, 2, 3, 4, 5, 6, 7]);
  assert.deepEqual(plain(page.SPORTS_PAST_DAYS), [-1, -2, -3, -4, -5, -6, -7]);
});

test('only a live match starts on a click', () => {
  assert.equal(page.startsOnClick(event('live', -hour), now), true);
  assert.equal(page.startsOnClick(event('later', hour), now), false);
  assert.equal(page.startsOnClick(event('network:espn', -hour, { channelOnly: true }), now), false);
  assert.equal(page.startsOnClick(event('over', -hour, { fixture: { id: '1', status: 'finished', observedAt: now, broadcasters: [] } }), now), false);
});

test('one click tries the sure channels, then the add-ons, then the likely channels', () => {
  const match = event('m', -hour, { channels: [channel('sure')], possibleChannels: [channel('likely'), channel('usual'), channel('sure')], competition: 'Eredivisie',
    addonSources: [source('later', { startsAt: now + hour }), source('quiet', { live: false }), source('live')] });
  const plan = page.sportsStartPlan(match, {}, now);
  assert.deepEqual(plain(plan.sure.map(ch => ch.id)), ['sure']);
  assert.deepEqual(plain(plan.addons.map(item => item.eventId)), ['live', 'quiet']);
  assert.deepEqual(plain(plan.likely.map(ch => ch.id)), ['likely', 'usual']);
  // The channel chosen earlier for this competition goes first.
  const remembered = page.sportsStartPlan(match, { 'league:eredivisie': 'usual' }, now);
  assert.deepEqual(plain(remembered.sure.map(ch => ch.id)), ['usual', 'sure']);
});

test('tips, locked and upgrade rows of an add-on are never played', () => {
  const stream = (name, extra = {}) => ({ name, url: 'https://cdn.example/live.m3u8', headers: {}, external: false, ...extra });
  assert.equal(page.isPlayableSportsStream(stream('Sky Sports HD')), true);
  assert.equal(page.isPlayableSportsStream(stream('Main feed', { description: '1080p · Tip-off soon' })), false);
  for (const name of ['🔒 4K feed', 'Upgrade for more streams', 'TIP: use an external player', 'Black Friday sale', 'Configure this add-on']) assert.equal(page.isPlayableSportsStream(stream(name)), false, name);
  assert.equal(page.isPlayableSportsStream(stream('Feed', { external: true })), false);
  assert.equal(page.isPlayableSportsStream(stream('Feed', { url: 'https://addon.example/abc/configure' })), false);
  assert.equal(page.isPlayableSportsStream(stream('Feed', { url: 'https://ko-fi.com/someone' })), false);
});

test('every add-on stream is its own channel, so the next one can take over', () => {
  const item = source('match'), stream = { name: 'A', url: 'https://cdn.example/a.m3u8', headers: { Referer: 'https://a.example' }, external: false };
  const ids = [0, 1, 2].map(index => page.sportsAddonChannel(item, stream, index).id);
  assert.equal(new Set(ids).size, 3);
  assert.ok(ids.every(id => id.startsWith('sports-addon:')));
  assert.deepEqual(plain(page.sportsAddonChannel(item, stream).requestHeaders), stream.headers);
});

test('a session is not offered as a team to follow', () => {
  const teams = title => plain(eventTeams({ title }));
  assert.deepEqual(teams('World Darts Championship - Day 17 Afternoon Session'), []);
  assert.deepEqual(teams('Ajax - Feyenoord'), ['Ajax', 'Feyenoord']);
  assert.deepEqual(teams('England vs India, Day 3'), ['England', 'India, Day 3']);
});

test('Sports has its own address and menu item, hidden on kids profiles', () => {
  const url = writeWebRoute(new URL('https://web.arvio.tv/'), { section: 'sports', query: '', title: null });
  assert.equal(url.searchParams.get('view'), 'sports');
  assert.equal(readWebRoute(url).section, 'sports');
  assert.equal(navigationSectionVisible('sports', []), true);
  assert.equal(navigationSectionVisible('sports', ['sports']), false);
  assert.equal(navigationSectionVisible('sports', [], true), false);
});
