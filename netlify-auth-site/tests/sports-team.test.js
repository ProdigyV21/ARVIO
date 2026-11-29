const { test } = require('node:test');
const assert = require('node:assert/strict');
const { teamQuery, pickTeam, getBadges, fetchTeam, teamKey } = require('../netlify/functions/_sports-team');
const { createHandler } = require('../netlify/functions/_sports-metadata');
const now = Date.parse('2026-11-29T10:00:00Z');
function store() {
  const records = new Map(); let revision = 0;
  return {
    records,
    getWithMetadata: async key => structuredClone(records.get(key)) ?? null,
    setJSON: async (key, data, options = {}) => {
      const old = records.get(key);
      if ((options.onlyIfNew && old) || (options.onlyIfMatch !== undefined && options.onlyIfMatch !== old?.etag)) return { modified: false };
      const etag = String(++revision); records.set(key, { data: structuredClone(data), etag }); return { modified: true, etag };
    },
  };
}
const respond = body => ({ ok: true, json: async () => body });
const badge = name => `https://r2.thesportsdb.com/images/media/team/badge/${name}.png`;

test('team queries accept a plain name or a known sport and a name', () => {
  assert.deepEqual(teamQuery('FOOTBALL~Liverpool'), { name: 'Liverpool', sport: 'Soccer', key: 'liverpool' });
  assert.equal(teamQuery('Ajax').sport, null);
  for (const bad of ['', 'x', 'CURLING~Team', 'a'.repeat(70), '<script>', 'FOOTBALL~']) assert.equal(teamQuery(bad), null, bad);
  assert.equal(teamKey('AFC Ajax'), 'ajax');
  assert.equal(teamKey('Brighton & Hove Albion'), 'brighton and hove albion');
});

test('a team is only picked on an exact name, in the asked sport, never a women\'s side by accident', () => {
  const rows = [
    { idTeam: '1', strTeam: 'Liverpool Women', strSport: 'Soccer' },
    { idTeam: '2', strTeam: 'Liverpool', strSport: 'Soccer', strTeamAlternate: 'Liverpool FC, LFC' },
    { idTeam: '3', strTeam: 'Liverpool Basket', strSport: 'Basketball' },
  ];
  assert.equal(pickTeam(rows, teamQuery('FOOTBALL~Liverpool')).idTeam, '2');
  assert.equal(pickTeam(rows, teamQuery('LFC')).idTeam, '2');
  assert.equal(pickTeam(rows, teamQuery('FOOTBALL~Liverpool Women')).idTeam, '1');
  assert.equal(pickTeam(rows, teamQuery('BASKETBALL~Liverpool')), null);
  assert.equal(pickTeam(rows, teamQuery('Liverpo')), null);
});

test('badges are cached, misses remembered, and lookups per request are bounded', async () => {
  let calls = 0;
  const fetcher = async url => {
    calls++;
    const name = decodeURIComponent(url.split('t=')[1]).replaceAll('_', ' ');
    if (name === 'Nobody') return respond({ teams: null });
    return respond({ teams: [{ idTeam: String(calls), strTeam: name, strSport: 'Soccer', strBadge: badge(name.replaceAll(' ', '')) }] });
  };
  const deps = { store: store(), apiKey: 'k', fetcher, now };
  const first = await getBadges(deps, ['FOOTBALL~Ajax', 'Nobody', 'FOOTBALL~PSV Eindhoven', 'bad<']);
  assert.deepEqual(first.badges, { Ajax: badge('Ajax'), Nobody: null, 'PSV Eindhoven': badge('PSVEindhoven') });
  assert.equal(calls, 3);
  await getBadges(deps, ['FOOTBALL~Ajax', 'Nobody']);
  assert.equal(calls, 3, 'second request is served from the store');
  const many = Array.from({ length: 30 }, (_, i) => `FOOTBALL~Club ${i}`);
  const bounded = await getBadges(deps, many);
  assert.equal(Object.keys(bounded.badges).length, 6);
  assert.equal(calls, 9);
});

test('team page: standings with badges, next games and last results from the team\'s side', async () => {
  const fetcher = async url => {
    if (url.includes('searchteams.php')) return respond({ teams: [{ idTeam: '10', strTeam: 'Alpha', strSport: 'Soccer', idLeague: '4328',
      strLeague: 'English Premier League', strCountry: 'England', strBadge: badge('alpha') }] });
    if (url.includes('eventsnext.php')) return respond({ events: [
      { idEvent: '2', strHomeTeam: 'Beta', strAwayTeam: 'Alpha', idHomeTeam: '11', idAwayTeam: '10', strTimestamp: '2026-12-06T15:00:00', strLeague: 'English Premier League' },
      { idEvent: '1', strHomeTeam: 'Alpha', strAwayTeam: 'Gamma', idHomeTeam: '10', idAwayTeam: '12', strTimestamp: '2026-12-02T20:00:00+00:00', strLeague: 'EFL Cup' },
    ] });
    if (url.includes('eventslast.php')) return respond({ results: [
      { idEvent: '0', strHomeTeam: 'Alpha', strAwayTeam: 'Beta', idHomeTeam: '10', idAwayTeam: '11', dateEvent: '2026-11-22', strTime: '15:00:00', intHomeScore: '1', intAwayScore: '2', strSeason: '2026-2027' },
    ] });
    if (url.includes('lookupleague.php')) return respond({ leagues: [{ strLeague: 'English Premier League', strCurrentSeason: '2026-2027' }] });
    if (url.includes('lookuptable.php?l=4328&s=2026-2027')) return respond({ table: [
      { intRank: '1', idTeam: '11', strTeam: 'Beta', strBadge: badge('beta'), intPlayed: '13', intPoints: '30', strForm: 'WWDWW' },
      { intRank: '2', idTeam: '10', strTeam: 'Alpha', strBadge: badge('alpha'), intPlayed: '13', intPoints: '27', intGoalDifference: '+11' },
    ] });
    return { ok: false };
  };
  const page = await fetchTeam({ fetcher, apiKey: 'k', now }, teamQuery('FOOTBALL~Alpha'));
  assert.equal(page.found, true);
  assert.equal(page.badge, badge('alpha'));
  assert.equal(page.standingsTitle, 'English Premier League');
  assert.deepEqual(page.standings.map(r => [r.rank, r.team, r.highlight, r.badge !== null]), [[1, 'Beta', false, true], [2, 'Alpha', true, true]]);
  assert.equal(page.standings[1].difference, 11);
  assert.deepEqual(page.next.map(g => g.id), ['1', '2']);
  assert.equal(page.next[1].homeBadge, badge('beta'), 'opponent badge from the table');
  assert.equal(page.next[1].home, false);
  assert.deepEqual(page.last.map(g => [g.id, g.result]), [['0', 'L']]);
});

test('handler: team and badges endpoints validate input', async () => {
  const handler = createHandler(async () => ({ store: store(), apiKey: 'k', now, fetcher: async () => respond({ teams: null }) }));
  const bad = await handler({ httpMethod: 'GET', queryStringParameters: { team: 'CURLING~x' } });
  assert.equal(bad.statusCode, 400);
  const missing = await handler({ httpMethod: 'GET', queryStringParameters: { team: 'FOOTBALL~Nobody' } });
  assert.equal(missing.statusCode, 200);
  assert.equal(JSON.parse(missing.body).found, false);
  const badges = await handler({ httpMethod: 'GET', queryStringParameters: { badges: 'Nobody|FOOTBALL~Ajax' } });
  assert.equal(badges.statusCode, 200);
  assert.deepEqual(JSON.parse(badges.body).badges, { Nobody: null, Ajax: null });
});
