// A followed team's page (league table, next games, last results) and club
// badges for game cards. Both come from TheSportsDB through the shared store,
// so many viewers of one team or club cost one upstream request per refresh.

const SPORTS = {
  FOOTBALL: 'Soccer', BASKETBALL: 'Basketball', AMERICAN_FOOTBALL: 'American Football', HOCKEY: 'Ice Hockey',
  BASEBALL: 'Baseball', RUGBY: 'Rugby', CRICKET: 'Cricket', AUSTRALIAN_FOOTBALL: 'Australian Football',
  VOLLEYBALL: 'Volleyball', HANDBALL: 'Handball',
};
const BADGE_HIT_MS = 30 * 86_400_000;
const BADGE_MISS_MS = 5 * 86_400_000;
const MAX_BADGE_NAMES = 24;
// Upstream lookups per request; the rest are answered by a later request.
const MAX_BADGE_LOOKUPS = 6;

const text = (value, max = 120) => typeof value === 'string' && value.trim() ? value.trim().slice(0, max) : null;
const number = value => {
  if (value === null || value === undefined || value === '') return null;
  const parsed = Number(String(value).replace(/^\+/, ''));
  return Number.isFinite(parsed) && Math.abs(parsed) < 100_000 ? parsed : null;
};

function image(value) {
  if (typeof value !== 'string' || value.length > 2048) return null;
  try {
    const url = new URL(value);
    return url.protocol === 'https:' && ['www.thesportsdb.com', 'r2.thesportsdb.com'].includes(url.hostname)
      && url.pathname.startsWith('/images/media/') && !url.search && !url.username && !url.password ? url.href : null;
  } catch { return null; }
}

/** Names compare without accents, punctuation or club affixes ("FC", "AFC", "Club"). */
function teamKey(value) {
  return String(value || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase()
    .replace(/&/g, ' and ').replace(/[^a-z0-9]+/g, ' ').trim()
    .replace(/^(?:(?:fc|cf|afc|sc|club|ac|as)\s+)+|(?:\s+(?:fc|cf|afc|sc))+$/g, '').trim();
}

/** "Liverpool" or "FOOTBALL~Liverpool": a sane team name and an optional known sport, or null. */
function teamQuery(value) {
  if (typeof value !== 'string' || value.length > 90) return null;
  const at = value.indexOf('~');
  const sportName = at > 0 ? value.slice(0, at) : null;
  const name = (at > 0 ? value.slice(at + 1) : value).trim();
  if (sportName !== null && !SPORTS[sportName]) return null;
  if (name.length < 2 || name.length > 60 || /[\u0000-\u001f<>{}\\]/.test(name) || !teamKey(name)) return null;
  return { name, sport: sportName ? SPORTS[sportName] : null, key: teamKey(name) };
}

async function json(fetcher, url) {
  const response = await fetcher(url, { signal: AbortSignal.timeout(4_000), redirect: 'error', headers: { Accept: 'application/json' } });
  if (!response.ok) throw new Error('Unavailable');
  return response.json();
}

/**
 * The team a name means: an exact name (or listed alternate name) match,
 * preferring the asked sport. Never a fuzzy guess, so a card never shows the
 * wrong club's badge.
 */
function pickTeam(rows, query) {
  const candidates = (Array.isArray(rows) ? rows : []).filter(row => row && /^\d+$/.test(String(row.idTeam)));
  const names = row => [row.strTeam, row.strTeamShort, ...String(row.strTeamAlternate || '').split(',')].map(teamKey).filter(Boolean);
  const exact = candidates.filter(row => names(row).includes(query.key));
  const sport = row => !query.sport || row.strSport === query.sport;
  // Women's and youth sides share the name; the asked name says which one is meant.
  const qualifier = /\b(women|w|u\d{2}|youth|ii|b)\b/;
  const fitting = exact.filter(sport).filter(row => qualifier.test(query.key) || !qualifier.test(teamKey(row.strTeam)));
  return fitting[0] || null;
}

async function searchTeam({ fetcher, apiKey }, query) {
  const base = `https://www.thesportsdb.com/api/v1/json/${encodeURIComponent(apiKey)}`;
  const payload = await json(fetcher, `${base}/searchteams.php?t=${encodeURIComponent(query.name.replaceAll(' ', '_'))}`);
  return pickTeam(payload?.teams, query);
}

// ── Badges ─────────────────────────────────────────────────────────────────

/** Badge records outlive the 24 h catalogue window, so they keep their own small cache. */
async function badgeFor(dependencies, query, budget) {
  const { store, now = Date.now() } = dependencies;
  const key = `badge-v1:${query.sport || 'any'}:${query.key}`.slice(0, 200);
  const record = await store.getWithMetadata(key, { type: 'json', consistency: 'eventual' }).catch(() => null);
  const cached = record?.data;
  if (cached && cached.version === 1 && now - cached.updatedAt < (cached.badge ? BADGE_HIT_MS : BADGE_MISS_MS)) return cached.badge;
  if (!dependencies.apiKey || budget.left <= 0) return cached?.badge ?? undefined;
  budget.left -= 1;
  try {
    const team = await searchTeam({ fetcher: dependencies.fetcher || fetch, apiKey: dependencies.apiKey }, query);
    const badge = image(team?.strBadge) || image(team?.strTeamBadge) || null;
    await store.setJSON(key, { version: 1, updatedAt: now, badge }).catch(() => {});
    return badge;
  } catch {
    return cached?.badge ?? undefined;
  }
}

/**
 * Badges for up to 24 teams: name -> URL, or null when the club has none.
 * Names still unknown (lookup budget spent, upstream down) are left out, so
 * the client asks again later instead of remembering a miss.
 */
async function getBadges(dependencies, values) {
  const queries = values.map(teamQuery).filter(Boolean).slice(0, MAX_BADGE_NAMES);
  const budget = { left: MAX_BADGE_LOOKUPS };
  const badges = {};
  for (let i = 0; i < queries.length; i += 6) {
    await Promise.all(queries.slice(i, i + 6).map(async query => {
      const badge = await badgeFor(dependencies, query, budget);
      if (badge !== undefined) badges[query.name] = badge;
    }));
  }
  return { version: 1, badges };
}

// ── Team page ──────────────────────────────────────────────────────────────

function utcTimestamp(row) {
  const value = row.strTimestamp || (row.dateEvent && row.strTime ? `${row.dateEvent}T${row.strTime}` : row.dateEvent ? `${row.dateEvent}T00:00:00` : '');
  if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2}/.test(value)) return null;
  const timestamp = value.replace(' ', 'T');
  const parsed = Date.parse(/[zZ]|[+-]\d{2}:?\d{2}$/.test(timestamp) ? timestamp : `${timestamp}Z`);
  return Number.isFinite(parsed) ? parsed : null;
}

function teamGame(row, teamId, badges) {
  if (!row || !/^\d+$/.test(String(row.idEvent))) return null;
  const homeTeam = text(row.strHomeTeam), awayTeam = text(row.strAwayTeam);
  const startsAt = utcTimestamp(row);
  if (!homeTeam || !awayTeam || startsAt === null) return null;
  const home = String(row.idHomeTeam) === String(teamId);
  if (!home && String(row.idAwayTeam) !== String(teamId)) return null;
  const homeScore = number(row.intHomeScore), awayScore = number(row.intAwayScore);
  const scored = homeScore !== null && awayScore !== null;
  const own = home ? homeScore : awayScore, other = home ? awayScore : homeScore;
  return {
    id: String(row.idEvent), startsAt, homeTeam, awayTeam, home,
    homeBadge: image(row.strHomeTeamBadge) || badges.get(String(row.idHomeTeam)) || null,
    awayBadge: image(row.strAwayTeamBadge) || badges.get(String(row.idAwayTeam)) || null,
    league: text(row.strLeague), venue: text(row.strVenue, 160),
    ...(scored ? { homeScore, awayScore, result: own > other ? 'W' : own < other ? 'L' : 'D' } : {}),
  };
}

/**
 * How long a team page is kept. Tables move all match day, so a quarter of an
 * hour; five minutes from this team's kick-off until its result has settled, or
 * when a part of the page could not be loaded.
 */
function teamRefresh(page) {
  if (!page.found) return 3600_000;
  const playing = [...page.next, ...page.last].some(game => game.startsAt <= page.updatedAt && page.updatedAt - game.startsAt < 6 * 3600_000);
  return page.partial || playing ? 5 * 60_000 : 15 * 60_000;
}

async function fetchTeam({ fetcher, apiKey, now }, query) {
  const team = await searchTeam({ fetcher, apiKey }, query);
  if (!team) return { version: 1, updatedAt: now, found: false, name: query.name };
  const base = `https://www.thesportsdb.com/api/v1/json/${encodeURIComponent(apiKey)}`;
  const id = String(team.idTeam);
  const leagueId = /^\d+$/.test(String(team.idLeague)) ? String(team.idLeague) : null;
  let partial = false;
  const optional = promise => promise.catch(() => { partial = true; return null; });
  const [next, last, league] = await Promise.all([
    optional(json(fetcher, `${base}/eventsnext.php?id=${id}`)),
    optional(json(fetcher, `${base}/eventslast.php?id=${id}`)),
    leagueId ? optional(json(fetcher, `${base}/lookupleague.php?id=${leagueId}`)) : null,
  ]);
  const leagueRow = Array.isArray(league?.leagues) ? league.leagues[0] : null;
  const season = [leagueRow?.strCurrentSeason, ...(last?.results || []).map(row => row?.strSeason)]
    .find(value => typeof value === 'string' && /^[\d-]{4,9}$/.test(value)) || null;
  const table = leagueId && season
    ? await optional(json(fetcher, `${base}/lookuptable.php?l=${leagueId}&s=${encodeURIComponent(season)}`)) : null;
  const tableRows = Array.isArray(table?.table) ? table.table.slice(0, 40) : [];
  const badges = new Map(tableRows.map(row => [String(row?.idTeam), image(row?.strBadge) || image(row?.strTeamBadge)]).filter(([, badge]) => badge));
  const ownBadge = image(team.strBadge) || image(team.strTeamBadge);
  if (ownBadge) badges.set(id, ownBadge);
  const standings = tableRows.flatMap((row, index) => {
    const name = text(row?.strTeam);
    if (!name) return [];
    return [{ rank: number(row.intRank) ?? index + 1, team: name, badge: badges.get(String(row.idTeam)) || null,
      played: number(row.intPlayed), won: number(row.intWin), drawn: number(row.intDraw), lost: number(row.intLoss),
      difference: number(row.intGoalDifference), points: number(row.intPoints),
      form: typeof row.strForm === 'string' ? row.strForm.toUpperCase().replace(/[^WDL]/g, '').slice(-5) : null,
      highlight: String(row.idTeam) === id }];
  });
  const games = (rows, past) => {
    const seen = new Set();
    return (rows || []).map(row => teamGame(row, id, badges))
      .filter(game => game && !seen.has(game.id) && seen.add(game.id))
      .filter(game => past ? game.result : !game.result && game.startsAt > now - 3 * 3600_000)
      .sort((a, b) => past ? b.startsAt - a.startsAt : a.startsAt - b.startsAt).slice(0, 5);
  };
  return {
    version: 1, updatedAt: now, found: true, partial, id, name: text(team.strTeam) || query.name, badge: ownBadge,
    sport: text(team.strSport), country: text(team.strCountry), league: text(team.strLeague) || text(leagueRow?.strLeague),
    season, standingsTitle: standings.length ? text(leagueRow?.strLeague) || text(team.strLeague) : null,
    standings, next: games(next?.events, false), last: games(last?.results, true),
  };
}

module.exports = { SPORTS, teamKey, teamQuery, pickTeam, getBadges, fetchTeam, teamRefresh, teamGame };
