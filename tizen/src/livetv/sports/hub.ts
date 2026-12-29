// The games of the Sports page: which rows there are, what a card says, and the colours and flags of
// teams (Android's SportsHub.kt, SportsMySports.kt and SportsBoardPage.kt). No drawing here.
import type { SportsAddonStream } from "@/lib/sportsAddons";
import type { SportsEventArtwork, SportsFixture } from "@/lib/sportsArtwork";
import { channelMemoryKeys, isNetworkEvent, withRememberedFirst } from "@/lib/sportsExtras";
import { eventTeams, isFinished, isFollowed, localDateKey, localDayStart, sportsEventsForDay, sportsFollowKey, type SportsFollow, type SportsReminder } from "@/lib/sportsFollows";
import type { IptvChannel } from "@/lib/types";
import { availableEventChannels, guideSports, hasSportsChannels, isConfirmedLive, isOnAir, SPORT_ROWS, type SportsGuideEvent } from "~/shims/sportsGuide";
import type { T } from "~/ui/kit";

export type Game = SportsGuideEvent;
export interface GameRow { id: string; title: string; events: Game[]; /** Also the games past the cap. */ total: number }
export const ROW_MINE = "my-sports", ROW_LIVE = "live-now", ROW_SOON = "starting-soon", ROW_NETWORKS = "league-networks", ROW_DAY_LIVE = "day-live";
const SOON_MS = 3 * 3_600_000, ROW_CAP = 60, FIXTURE_MS = 4 * 3_600_000;

export const sportTitle = (id: string) => guideSports.find((sport) => sport.id === id)?.title ?? "Other sports";
/** Due to be on now while the score feed has not said so yet. */
export const isScheduledNow = (event: Game, now: number) => event.fixture?.status === "scheduled" && !isOnAir(event, now) && now >= event.programme.startUtcMillis && now - event.programme.startUtcMillis < 4 * 3_600_000;
const isOn = (event: Game, now: number) => isOnAir(event, now) || isScheduledNow(event, now);
const isShown = (event: Game, now: number) => hasSportsChannels(event, now) && !isFinished(event) && (isOn(event, now) || event.programme.startUtcMillis > now);
export const isGame = (event: Game) => !event.channelOnly && !isNetworkEvent(event);
export const teamsOf = (event: Game) => isGame(event) ? eventTeams(event) : [];

const NAMED_AFTER_COUNTRY = ["english premier league", "spanish la liga", "italian serie a", "german bundesliga", "french ligue 1", "dutch eredivisie"];
/** "English Premier League" is the Premier League to everyone, and only that fits on a card. */
export const leagueName = (name: string) => NAMED_AFTER_COUNTRY.includes(name.trim().toLowerCase()) ? name.trim().replace(/^\S+\s+/, "") : name;
export const competitionOf = (event: Game) => { const name = event.competition?.trim() || event.fixture?.league?.trim(); return name ? leagueName(name) : null; };
export const followName = (follow: SportsFollow) => follow.kind === "league" ? leagueName(follow.name) : follow.name;

// ── Rows ──
const start = (event: Game) => event.programme.startUtcMillis;
const rank = (event: Game) => event.prominence ?? 0;
const byId = (a: Game, b: Game) => a.id < b.id ? -1 : a.id > b.id ? 1 : 0;
const byRank = (a: Game, b: Game) => rank(b) - rank(a) || start(a) - start(b) || byId(a, b);
const byStart = (a: Game, b: Game) => start(a) - start(b) || rank(b) - rank(a) || byId(a, b);
const unique = (events: Game[]) => { const seen = new Set<string>(); return events.filter(({ id }) => !seen.has(id) && seen.add(id)); };

/** What is on now, what starts soon, then a row for every sport, or for every competition of one sport. Each game once. */
function hubRows(events: Game[], now: number, byCompetition: boolean, placed: Set<string>, t: T): GameRow[] {
  const shown = events.filter((event) => isShown(event, now)), live = shown.filter((event) => isOnAir(event, now));
  const rows: GameRow[] = [];
  const add = (id: string, title: string, items: Game[]) => {
    const left = items.filter((event) => !placed.has(event.id));
    if (!left.length) return;
    // Games past the cap are not on screen here, so they keep their place further down.
    const first = left.slice(0, ROW_CAP);
    first.forEach((event) => placed.add(event.id));
    rows.push({ id, title, events: first, total: left.length });
  };
  add(ROW_LIVE, t("Live now"), unique([...live.filter((event) => !event.channelOnly).sort(byRank), ...shown.filter((event) => isScheduledNow(event, now) && !event.channelOnly).sort((a, b) => start(a) - start(b))]));
  add(ROW_SOON, t("Starting soon"), shown.filter((event) => !isOn(event, now) && start(event) > now && start(event) - now <= SOON_MS).sort(byStart));
  const rest = shown.filter((event) => !event.channelOnly).sort((a, b) => Number(isOn(b, now)) - Number(isOn(a, now)) || byStart(a, b));
  if (byCompetition) {
    const groups = new Map<string, Game[]>();
    for (const event of rest) { const name = competitionOf(event) ?? t(sportTitle(event.sportId)); const group = groups.get(name); if (group) group.push(event); else groups.set(name, [event]); }
    Array.from(groups).map(([name, items]) => ({ name, items, rank: Math.max(...items.map(rank)), start: Math.min(...items.map(start)) }))
      .sort((a, b) => b.rank - a.rank || a.start - b.start).forEach(({ name, items }) => add(`competition-${name.toLowerCase()}`, name, items));
  } else for (const sport of SPORT_ROWS) add(sport, t(sportTitle(sport)), rest.filter((event) => event.sportId === sport));
  add("live-channels", t("Live sports channels"), live.filter((event) => event.channelOnly));
  return rows;
}

function dayRows(events: Game[], follows: SportsFollow[], now: number, t: T): GameRow[] {
  const ordered = [...events].sort(byStart), placed = new Set<string>(), rows: GameRow[] = [];
  const add = (id: string, title: string, items: Game[]) => { if (items.length) { items.forEach((event) => placed.add(event.id)); rows.push({ id, title, events: items, total: items.length }); } };
  add(ROW_MINE, t("Your teams"), ordered.filter((event) => isFollowed(event, follows)));
  add(ROW_DAY_LIVE, t("Live now"), ordered.filter((event) => isOnAir(event, now) && !event.channelOnly && !placed.has(event.id)));
  for (const sport of SPORT_ROWS) add(`day-${sport}`, t(sportTitle(sport)), ordered.filter((event) => event.sportId === sport && !event.channelOnly && !placed.has(event.id)));
  return rows;
}

/** "all", "live", "mine" or a sport. */
export type Filter = string;
const fits = (event: Game, filter: Filter, follows: SportsFollow[], now: number) => filter === "all" || (filter === "live" ? isOnAir(event, now) : filter === "mine" ? isFollowed(event, follows) : event.sportId === filter);

export interface View { filter: Filter; /** Days from today; null is the overview. */ day: number | null }
export const viewKey = ({ filter, day }: View) => `${filter}@${day}`;
export function rowsOf(view: View, events: Game[], networks: Game[], fixtures: SportsEventArtwork[], follows: SportsFollow[], now: number, t: T): GameRow[] {
  const { filter, day } = view;
  if (day !== null) return dayRows(sportsEventsForDay(events, fixtures, localDateKey(localDayStart(now, day))).filter((event) => fits(event, filter, follows, now)), follows, now, t);
  const games = events.filter((event) => fits(event, filter, follows, now)), oneSport = !["all", "live", "mine"].includes(filter);
  const mine = filter === "mine" || !follows.length ? [] : games.filter((event) => isFollowed(event, follows) && isShown(event, now)).sort((a, b) => Number(isOnAir(b, now)) - Number(isOnAir(a, now)) || start(a) - start(b) || byId(a, b));
  const base = hubRows(games, now, oneSport, new Set(mine.map(({ id }) => id)), t);
  const known = filter === "all" ? networks : oneSport ? networks.filter((event) => event.sportId === filter) : [];
  const top = base.filter(({ id }) => id === ROW_LIVE || id === ROW_SOON);
  return [
    ...(mine.length ? [{ id: ROW_MINE, title: t("Your teams"), events: mine, total: mine.length }] : []), ...top,
    ...(known.length ? [{ id: ROW_NETWORKS, title: t("League networks"), events: known, total: known.length }] : []), ...base.slice(top.length)
  ];
}
const RAIL = ["football", "cricket", "basketball", "american-football", "baseball", "tennis", "f1", "hockey", "mma", "boxing", "wrestling", "kickboxing", "golf", "rugby", "motorsport", "volleyball", "table-tennis", "badminton", "cycling", "darts"];
/** The sports that have a game, most watched first. */
export function sportsWithGames(view: View, events: Game[], fixtures: SportsEventArtwork[], now: number): string[] {
  const games = view.day === null ? events.filter((event) => hasSportsChannels(event, now)) : sportsEventsForDay(events, fixtures, localDateKey(localDayStart(now, view.day)));
  const present = new Set<string>(games.map(({ sportId }) => sportId));
  return [...RAIL, ...SPORT_ROWS.filter((sport) => !RAIL.includes(sport))].filter((sport) => present.has(sport) || sport === view.filter);
}

/** A refresh keeps the games on screen in their order, and adds new ones after them. A game that only changed rows goes to its own place at once. */
export function steadyRows(previous: GameRow[], next: GameRow[]): GameRow[] {
  if (!previous.length) return next;
  const old = new Map(previous.map((row) => [row.id, row])), known = new Set<string>();
  previous.forEach((row) => row.events.forEach(({ id }) => known.add(id)));
  return next.map((row) => {
    const shown = old.get(row.id);
    if (!shown) return row;
    const place = new Map<string, number>();
    shown.events.forEach(({ id }, index) => { if (!place.has(id)) place.set(id, index); });
    const events = row.events.filter(({ id }) => place.has(id)).sort((a, b) => place.get(a.id)! - place.get(b.id)!);
    for (const event of row.events) {
      if (place.has(event.id) || !known.has(event.id)) continue;
      const before = new Set(row.events.slice(0, row.events.indexOf(event)).map(({ id }) => id));
      let at = events.length - 1;
      while (at >= 0 && !before.has(events[at].id)) at--;
      events.splice(at + 1, 0, event);
    }
    return { ...row, events: [...events, ...row.events.filter(({ id }) => !place.has(id) && !known.has(id))] };
  });
}

/** Scores come from a feed that runs behind a new schedule: until it catches up, a game keeps its last one. */
export function withKnownScores(events: Game[], memory: Map<string, SportsFixture>, now: number): Game[] {
  const result = events.map((event) => {
    const { fixture } = event, last = memory.get(event.id), fresh = last && now - last.observedAt < FIXTURE_MS;
    if (fixture && fixture.homeScore === undefined && last?.homeScore !== undefined && last.id === fixture.id && fresh) return { ...event, fixture: { ...fixture, homeScore: last.homeScore, awayScore: last.awayScore } };
    if (fixture) { memory.set(event.id, fixture); return event; }
    return fresh ? { ...event, fixture: last } : event;
  });
  for (const key of Array.from(memory.keys()).slice(0, Math.max(0, memory.size - 4000))) memory.delete(key);
  return result;
}

// ── What is said about a game ──
export function scoreOf(event: Game, now: number): { home: number; away: number } | null {
  const { fixture } = event;
  if (fixture?.homeScore === undefined || fixture.awayScore === undefined) return null;
  // The feed refreshes less often than "live" goes stale: a game that is still on keeps its last score.
  const known = isConfirmedLive(event, now) || isFinished(event) || (fixture.status === "live" && isOnAir(event, now) && now - fixture.observedAt < 2 * 3_600_000);
  return known ? { home: fixture.homeScore, away: fixture.awayScore } : null;
}
/** Without a repeated label in front, such as "Football: ". Names such as "UFC 310: ..." stay. */
export function titleOf(event: Game): string {
  const label = event.title.match(/^([^:]{1,40}):\s+/);
  if (!label) return event.title;
  const name = label[1].trim().toLowerCase();
  const double = name === event.competition?.trim().toLowerCase() || ["live", "soccer", "sport", "sports"].includes(name) || guideSports.some(({ title }) => title.toLowerCase() === name);
  return double ? event.title.slice(label[0].length).trim() || event.title : event.title;
}
/** A channel's name without the labels in front and the quality after it. */
export function channelBadge(name: string): string {
  let rest = name.trim();
  for (let turn = 0; turn < 3; turn++) {
    const next = rest.replace(/^[^:|·]{1,24}[:|·]\s*/, "");
    if (next === rest || !next.trim()) break;
    rest = next;
  }
  return rest.replace(/(?:\s+(?:hd|fhd|uhd|4k|sd|raw|ᴿᴬᵂ|ᴴᴰ|ᶠᴴᴰ|backup|\+|1080p?|720p?))+\s*$/i, "").trim() || name.trim();
}
const cardChannel = (event: Game, now: number) => {
  const channel = (isOnAir(event, now) ? availableEventChannels(event, now) : event.channels)[0] ?? event.possibleChannels?.[0];
  return channel ? channelBadge(channel.name) : event.addonSources?.[0]?.addonName ?? null;
};

/** "20:45" today, "Tomorrow 20:45", "Sat 20:45", "3 Jan 20:45"; a live game says when it began. */
export function timeLabels(now: number, clock: (at: number) => string, language: string, t: T): (event: Game) => string {
  const weekday = new Intl.DateTimeFormat(language, { weekday: "short" }), date = new Intl.DateTimeFormat(language, { day: "numeric", month: "short" });
  const today = localDayStart(now, 0);
  return (event) => {
    const at = start(event);
    if (isFinished(event)) return t("Finished");
    if (isOnAir(event, now)) return (event.fixture || event.programme.endUtcMillis > at) && now >= at && isGame(event) ? `${t("LIVE")} · ${clock(at)}` : t("LIVE");
    if (isScheduledNow(event, now)) return t("Started %1$s", clock(at));
    const ahead = Math.round((localDayStart(at, 0) - today) / 86_400_000);
    return ahead === 0 ? clock(at) : ahead === 1 ? `${t("Tomorrow")} ${clock(at)}` : `${(ahead >= 2 && ahead <= 6 ? weekday : date).format(at)} ${clock(at)}`;
  };
}

export interface CardTeam { name: string; badge: string | null; flag: string | null; sport: string; score: number | null }
export interface Card { /** The row and the game: "live-now|123". */ key: string; time: string; live: boolean; channel: string | null; competition: string | null; teams: CardTeam[]; title: string; reminded: boolean }
export function cardOf(event: Game, key: string, rowTitle: string, now: number, time: string, reminded: boolean): Card {
  const teams = teamsOf(event), score = teams.length ? scoreOf(event, now) : null, competition = competitionOf(event);
  const team = (name: string, badge: string | undefined, points: number | undefined): CardTeam => ({ name, badge: badge ?? null, flag: badge ? null : countryFlag(name), sport: event.sportId, score: points ?? null });
  return {
    key, time, live: isOnAir(event, now), channel: cardChannel(event, now), title: titleOf(event), reminded,
    competition: competition && competition.toLowerCase() !== rowTitle.toLowerCase() ? competition : null,
    teams: teams.length === 2 ? [team(teams[0], event.teamArtwork?.homeBadge, score?.home), team(teams[1], event.teamArtwork?.awayBadge, score?.away)] : []
  };
}
/** Different games can carry the same id. */
export function distinctKeys(events: Game[]): string[] {
  const seen = new Map<string, number>();
  return events.map(({ id }) => { const count = seen.get(id) ?? 0; seen.set(id, count + 1); return `${id || "item"}#${count}`; });
}

// ── Watching ──
export const gameChannels = (event: Game, memory: Record<string, string>, now: number): IptvChannel[] => {
  const all = [...(isOnAir(event, now) ? availableEventChannels(event, now) : event.channels), ...(event.possibleChannels ?? [])], seen = new Set<string>();
  return withRememberedFirst(all.filter(({ id }) => !seen.has(id) && seen.add(id)), memory, channelMemoryKeys(event));
};
export const canOpen = (event: Game, now: number) => isOn(event, now);
export const canRemind = (event: Game, now: number) => !isNetworkEvent(event) && !isFinished(event) && !isOnAir(event, now) && start(event) > now;
const notAStream = /🔒|\b(premium|upgrade|unlock|locked|subscribe|sale|black friday|discount|tip|donat\w*|support the project|configure|settings|install)\b/i;
const notAHost = /^(www\.)?(google|paypal|patreon)\.com$|^ko-fi\.com$/i;
/** Add-ons also list locked teasers, tips and settings links as streams: those are never the one that Watch plays. */
export function isPlayable(stream: SportsAddonStream): boolean {
  if (stream.external) return false;
  try {
    const url = new URL(stream.url.trim());
    return /^(https?|rtmp|rtsp):$/.test(url.protocol) && Boolean(url.hostname) && !notAHost.test(url.hostname) && !/\/configure\/*$/i.test(url.pathname) && !notAStream.test(`${stream.name} ${stream.description ?? ""}`);
  } catch { return false; }
}
/** Without the automatic reminders of teams that are not followed any more. */
export function withoutUnfollowed(reminders: SportsReminder[], events: Game[], follows: SportsFollow[]): SportsReminder[] {
  if (!reminders.some(({ auto }) => auto)) return reminders;
  const games = new Map(events.map((event) => [event.id, event])), teams = new Set(follows.filter(({ kind }) => kind === "team").map(({ name }) => sportsFollowKey(name)));
  return reminders.filter((reminder) => {
    const names = eventTeams(games.get(reminder.eventId) ?? ({ title: reminder.title } as Game));
    return !reminder.auto || !names.length || names.some((name) => teams.has(sportsFollowKey(name)));
  });
}

// ── Teams ──
export function teamInitials(name: string): string {
  const words = name.split(/[ \-.]/).filter((word) => /^[\p{L}\p{N}]/u.test(word));
  return (words.length ? words.length === 1 ? words[0].slice(0, 3) : words.slice(0, 3).map((word) => word[0]).join("") : name.slice(0, 2)).toUpperCase();
}
const PALETTE = ["#c8102e", "#0b3d91", "#00843d", "#6a1b9a", "#e65100", "#00838f", "#1565c0", "#ad1457", "#2e7d32", "#283593", "#8e0000", "#4e342e"];
/** A steady colour per team, until its badge is known. */
export function fallbackColor(name: string, avoid?: string): string {
  let hash = 0;
  for (const char of name.trim().toLowerCase().split("")) hash = (hash * 31 + char.charCodeAt(0)) | 0;
  const index = ((hash % 12) + 12) % 12;
  return PALETTE[index] === avoid ? PALETTE[(index + 5) % 12] : PALETTE[index];
}
const COUNTRIES = "NL:netherlands,nederland,holland|BE:belgium,belgie,belgië,belgia,belgique|DE:germany,duitsland,deutschland,tyskland|FR:france,frankrijk,frankrike|ES:spain,spanje,españa,spania|IT:italy,italie,italië,italia|PT:portugal|GB-ENG:england,engeland|GB-SCT:scotland,schotland|GB-WLS:wales|GB:great britain,united kingdom|IE:ireland,ierland,republic of ireland|NO:norway,noorwegen,norge|SE:sweden,zweden,sverige|DK:denmark,denemarken,danmark|FI:finland,suomi|IS:iceland,ijsland|PL:poland,polen,polska|CZ:czech republic,czechia,tsjechie,tsjechië|SK:slovakia|AT:austria,oostenrijk,österreich|CH:switzerland,zwitserland,schweiz|HR:croatia,kroatie,kroatië,hrvatska|RS:serbia,servie,servië|SI:slovenia|BA:bosnia and herzegovina,bosnia|ME:montenegro|AL:albania,albanie,albanië|MK:north macedonia|GR:greece,griekenland|TR:turkey,turkiye,türkiye,turkije|HU:hungary,hongarije|RO:romania,roemenie,roemenië|BG:bulgaria,bulgarije|UA:ukraine,oekraine,oekraïne|GE:georgia|AM:armenia|AZ:azerbaijan|IL:israel|CY:cyprus|LU:luxembourg,luxemburg|EE:estonia|LV:latvia|LT:lithuania|US:usa,united states|CA:canada|MX:mexico|BR:brazil,brazilie,brazilië,brasil|AR:argentina,argentinie,argentinië|UY:uruguay|CO:colombia|CL:chile|PE:peru|EC:ecuador|PY:paraguay|VE:venezuela|BO:bolivia|JP:japan|KR:south korea,korea republic|CN:china|AU:australia,australie,australië|NZ:new zealand,nieuw-zeeland|IN:india|PK:pakistan|BD:bangladesh|LK:sri lanka|AF:afghanistan|ZA:south africa,zuid-afrika|ZW:zimbabwe|SA:saudi arabia|QA:qatar|AE:united arab emirates,uae|IR:iran|IQ:iraq|JO:jordan|EG:egypt|MA:morocco,marokko|TN:tunisia|DZ:algeria|NG:nigeria|GH:ghana|SN:senegal|CM:cameroon,kameroen|CI:ivory coast,cote d'ivoire";
const codes = new Map<string, string>();
COUNTRIES.split("|").forEach((entry) => { const [code, names] = entry.split(":"); names.split(",").forEach((name) => codes.set(name, code)); });
/** The flag of a national team ("Norge", "Belgium U21"), null for a club. */
export function countryFlag(name: string): string | null {
  const code = codes.get(name.trim().toLowerCase().replace(/(\s+(u\d{2}|women|(\(w\))|a|xi|w))+$/, "").trim());
  if (!code) return null;
  if (code.includes("-")) return String.fromCodePoint(0x1f3f4, ...code.replace("-", "").toLowerCase().split("").map((char) => 0xe0000 + char.charCodeAt(0)), 0xe007f);
  return String.fromCodePoint(...code.split("").map((char) => 0x1f1e6 + char.charCodeAt(0) - 65));
}
