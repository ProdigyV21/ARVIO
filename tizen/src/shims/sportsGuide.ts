// Which programmes in the TV guide are games (Android's SportsGuide.kt). The Android app knows more
// sports than the web app and leaves out more of what is not a game: placeholders between games,
// channels whose guide repeats their own name, listings shared by many event channels.
import type { IptvChannel, IptvNowNext, IptvProgram } from "@/lib/types";
import * as web from "@/lib/sportsGuide";

export * from "@/lib/sportsGuide";
type Event = web.SportsGuideEvent;
type SportId = Event["sportId"];
type Sport = (typeof web.guideSports)[number];

const sport = (id: string, title: string, asset: string, pattern: RegExp) => ({ id, title, asset, pattern }) as unknown as Sport;
/** The first one that fits wins: football codes before football, table tennis before tennis. */
export const guideSports = [
  sport("american-football", "American football", "american_football", /\b(american football|nfl|ncaa football|ncaaf|college football|cfb)\b/i),
  sport("australian-football", "Australian football", "afl", /\b(australian football|aussie rules|afl)\b/i),
  sport("basketball", "Basketball", "basketball", /\b(basketball|nba|wnba|euroleague|ncaab|ncaam|ncaaw|college basketball|march madness)\b/i),
  sport("f1", "Formula 1", "motor_sports", /\b(f1|formula 1|formula one)\b/i),
  sport("motorsport", "Motorsport", "motor_sports", /\b(motorsport|motor sports|motogp|nascar|indycar|superbike|formula e|rally)\b/i),
  sport("table-tennis", "Table tennis", "other", /\b(table tennis|ping pong|ittf|wtt)\b/i),
  sport("tennis", "Tennis", "tennis", /\b(tennis|atp|wta|wimbledon)\b/i),
  sport("kickboxing", "Kickboxing", "fight", /\b(kick ?boxing|muay thai|k-1|glory \d+)\b/i),
  sport("mma", "MMA", "fight", /\b(mma|ufc|bellator|pfl|cage warriors|ksw)\b/i),
  sport("boxing", "Boxing", "fight", /(?<!kick )\b(boxing|boxen)\b/i),
  sport("wrestling", "Wrestling", "fight", /\b(wrestling|wwe|aew|smackdown|njpw|wrestlemania|royal rumble|summerslam)\b/i),
  sport("cricket", "Cricket", "cricket", /\b(cricket|t20|t20i|odi|ipl|big bash|bbl|rcb|csk|kkr|srh|pbks|lsg)\b/i),
  sport("baseball", "Baseball", "baseball", /\b(baseball|mlb)\b/i),
  sport("hockey", "Ice hockey", "hockey", /\b(ice hockey|hockey|nhl)\b/i),
  sport("rugby", "Rugby", "rugby", /\b(rugby|six nations)\b/i),
  sport("golf", "Golf", "golf", /\b(golf|pga|lpga|ryder cup|solheim cup)\b/i),
  sport("snooker", "Snooker", "billiards", /\b(snooker|billiards)\b/i),
  sport("darts", "Darts", "darts", /\b(darts|pdc)\b/i),
  sport("cycling", "Cycling", "other", /\b(cycling|tour de france|vuelta|giro d italia)\b/i),
  sport("athletics", "Athletics", "other", /\b(athletics|track and field|diamond league)\b/i),
  sport("volleyball", "Volleyball", "other", /\b(volleyball)\b/i),
  sport("handball", "Handball", "other", /\b(handball)\b/i),
  sport("badminton", "Badminton", "other", /\b(badminton|bwf)\b/i),
  sport("football", "Football", "football", /\b(football|soccer|premier league|champions league|la liga|eredivisie|bundesliga)\b/i),
  sport("other", "Other sports", "other", /$^/i)
];
/** The order of the rows on the page. */
export const SPORT_ROWS = ["football", "basketball", "f1", "tennis", "mma", "boxing", "kickboxing", "wrestling", "american-football", "cricket", "baseball", "hockey", "motorsport", "rugby", "golf", "snooker", "darts",
  "australian-football", "cycling", "athletics", "volleyball", "handball", "table-tennis", "badminton", "other"] as SportId[];
const anySport = new RegExp(guideSports.map(({ pattern }) => pattern.source).join("|"), "i");
export const sportOf = (text: string): Sport | undefined => anySport.test(text) ? guideSports.find(({ pattern }) => pattern.test(text)) : undefined;
const OTHER = guideSports[guideSports.length - 1];

const genericChannel = /\b(sports?|espn|eurosport|dazn|bein sports?|sky sports?|bt sports?|tnt sports?|fox sports?|supersports?|sportsnet|star sports?|eleven sports?|willow)\b/i;
export const sportsChannelSport = (text: string): Sport | undefined => sportOf(text) ?? (genericChannel.test(text) ? OTHER : undefined);
const liveCue = /\b(live|on air|match|game|race|grand prix|qualifying|tournament|coverage|championship|event)\b/i;
export const allowsChannelOnlyFallback = (programme: IptvProgram, fallback?: Sport) => fallback === OTHER || liveCue.test(programme.title);

/** What event channels show between games: "ENDED | ...", "Next | ...", "NO EVENT STREAMING", "24/7 ...". */
const placeholder = /^\W*(end(ed)?|finished|full ?time|next|up ?next|coming up|upcoming|starts? (at|soon)|no event|offline|closed)\b|\bno (live )?events?\b|\b24\/7\b|\bevent (starts|begins)\b|@\s*(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?\s+\d{1,2}\b|\|\s*all\s*\||\b8k exclusive\b|\(\d{4}-\d{2}-\d{2}[ t]\d{1,2}:\d{2}/i;
const parkedChannel = /\bno (live )?events?\b|\bno stream/i;
const channelText = (value: string) => value.replace(/^\s*[a-z]{2,3}\s*[:|]\s*/i, "").replace(/\b(hd|fhd|uhd|sd|4k|8k|hevc|raw|backup)\b/gi, " ")
  .toLowerCase().replace(/[^\p{L}\p{N}]+/gu, " ").replace(/\b0+(\d)/g, "$1").trim();

/** A guide that only repeats the channel's own name is not a game. */
export function titleIsChannelName(title: string, channelName: string): boolean {
  const a = channelText(title), b = channelText(channelName);
  return Boolean(a && b) && (a === b || (b.length >= 8 && a.startsWith(`${b} `)) || (a.length >= 8 && b.startsWith(`${a} `)));
}

const stopWords = new Set(["the", "and", "live", "vs", "fc", "sc", "university", "state", "college"]);
const teamWords = (value: string) => new Set(channelText(value).split(" ").filter((word) => word.length >= 3 && !stopWords.has(word)));
const last = (value: string, mark: string) => value.slice(value.lastIndexOf(mark) + 1);
/** The game an event channel is named after: "US: VTSU_Castleton vs Eastern" is "VTSU Castleton vs Eastern". */
export function channelMatchup(channelName: string): string | null {
  const plain = channelName.replace(/_/g, " ").trim(), split = plain.match(/\s(?:vs?\.?|versus|@)\s/i);
  if (!split) return null;
  const left = last(last(last(plain.slice(0, split.index), "|"), "·"), ":").trim().replace(/^(?:\d{1,3}\s*[-.:]?\s+)(?=\p{L})/u, "").trim();
  const right = plain.slice(split.index! + split[0].length).replace(/\s*(?:[([|]|\s@\s|\s-\s|\s\d{1,2}[:.h]\d{2}\b).*$/i, "").replace(/(?:\s+(?:hd|fhd|uhd|sd|4k|8k|hevc|raw|backup|ᴿᴬᵂ|ᴴᴰ|ᶠᴴᴰ|ᵁᴴᴰ))+\s*$/i, "").trim();
  return teamWords(left).size && teamWords(right).size ? `${left} vs ${right}` : null;
}
/** Its guide is a listing shared by all event channels when it names other teams. */
const namesOtherEvent = (title: string, named: string) => { const words = teamWords(title); return !Array.from(teamWords(named)).some((word) => words.has(word)); };

const sportCodes: Record<string, string> = { soc: "soccer", fut: "soccer", bkb: "basketball", bsk: "basketball", hoc: "hockey", hky: "hockey", ten: "tennis", cri: "cricket", crk: "cricket", rug: "rugby", nfl: "nfl", nba: "nba", nhl: "nhl", mlb: "mlb", mma: "mma", box: "boxing" };
/** "Live | China - Great Britain | all | 8K EXCLUSIVE | ES: SOC": the game is the part with both teams. */
function fromListing(programme: IptvProgram): IptvProgram {
  const { title } = programme;
  if ((!title.includes("|") && !/8k/i.test(title)) || !/\|\s*all\s*\||\b8k exclusive\b/i.test(title)) return programme;
  const parts = title.split("|").map((part) => part.trim()).filter(Boolean), game = parts.find((part) => /\s(?:vs?\.?|versus|[-–—])\s/i.test(part));
  if (!game) return programme;
  const code = parts.map((part) => sportCodes[part.match(/^[a-z]{2,3}\s*:\s*([a-z]{2,4})$/i)?.[1].toLowerCase() ?? ""]).find(Boolean);
  return { ...programme, title: game, category: [programme.category, code].filter(Boolean).join(" ") || undefined };
}

const nonEvent = /\b(highlights?|hoogtepunten|samenvatting|resumen|replay|replica|herhaling|wiederholung|repeticion|repetición|rediffusion|re-?run|classic|news|magazine|review|preview|cancelled|canceled|postponed|abandoned|sendepause|off air|no signal|best of|teleshopping|infomercial|documentary)\b/i;
const matchup = /\s+(?:vs?\.?|versus|at|[-–—])\s+/i;
const teamSports = new Set<string>(["football", "basketball", "american-football", "baseball", "hockey", "rugby", "australian-football", "volleyball", "handball"]);
const competitions = ["UEFA Champions League", "Premier League", "La Liga", "Eredivisie", "Bundesliga", "Serie A", "Ligue 1", "WNBA", "NBA", "Euroleague", "NFL", "MLB", "NHL", "Wimbledon", "UFC", "Formula 1"]
  .map((name) => ({ name, pattern: new RegExp(`\\b${name}\\b`, "i") }));
const onAir = (programme: IptvProgram, now: number) => programme.startUtcMillis <= now && now < programme.endUtcMillis;

interface Known { sport: Sport; identity: string; competition?: string }
function classify(programme: IptvProgram, fallback?: Sport): Known | null {
  if (nonEvent.test(programme.title) || placeholder.test(programme.title)) return null;
  const text = `${programme.category ?? ""} ${programme.title}`;
  let found = sportOf(text);
  if (!found && fallback && (matchup.test(programme.title) || (fallback === OTHER && liveCue.test(programme.title)))) found = fallback;
  if (!found) return null;
  // "#8 Tennessee vs #1 Ohio State": poll rankings are US college sport, also on a channel filed under Football.
  if (found.id === "football" && /(^|[\s|:])#\d{1,2}\s+\p{L}/u.test(programme.title)) found = guideSports[0];
  return { sport: found, identity: web.sportsEventIdentity(programme.title), competition: competitions.find(({ pattern }) => pattern.test(text))?.name };
}

/** Inputs must already exclude hidden and locked groups. This never asks for a stream. */
export function buildSportsGuideEvents(channels: IptvChannel[], guide: Record<string, IptvNowNext>, now: number, end?: number): Event[] {
  const tomorrow = new Date(now);
  tomorrow.setDate(tomorrow.getDate() + 2);
  tomorrow.setHours(0, 0, 0, 0);
  const until = end ?? tomorrow.getTime();
  const groups = new Map<string, Event[]>(), known = new Map<string, Known | null>();
  const add = (kind: Sport, identity: string, programme: IptvProgram, channel: IptvChannel, more: { competition?: string; channelOnly?: boolean; artwork?: string } = {}) => {
    const key = `${kind.id}|${identity}`;
    let group = groups.get(key);
    if (!group) groups.set(key, group = []);
    const old = group.find(({ programme: other }) => {
      const overlap = Math.min(other.endUtcMillis, programme.endUtcMillis) - Math.max(other.startUtcMillis, programme.startUtcMillis);
      return Math.abs(other.startUtcMillis - programme.startUtcMillis) <= 15 * 60_000 && overlap > 0 && overlap >= Math.min(other.endUtcMillis - other.startUtcMillis, programme.endUtcMillis - programme.startUtcMillis) / 2;
    });
    if (!old) {
      group.push({ id: `${key}|${programme.startUtcMillis}`, title: programme.title, sportId: kind.id, programme, channels: [channel], schedules: { [channel.id]: programme },
        artwork: web.safeSportsImage(programme.artworkUrl) ?? web.safeSportsImage(more.artwork), channelOnly: more.channelOnly, competition: more.competition });
      return;
    }
    if (!old.schedules![channel.id]) old.channels.push(channel);
    old.schedules![channel.id] = programme;
    old.artwork = old.artwork ?? web.safeSportsImage(programme.artworkUrl);
    old.competition = old.competition ?? more.competition;
  };
  for (const channel of channels) {
    const slice = guide[channel.id], name = channel.listName ?? channel.name;
    if (!slice || parkedChannel.test(name)) continue;
    const fallback = sportsChannelSport(`${channel.group} ${name}`), named = channelMatchup(name), seen = new Set<string>();
    // One game per channel that is named after one: the slot on air now, else the next one.
    let own: IptvProgram | null = null;
    for (const listed of [slice.now, slice.next, slice.later, ...slice.upcoming]) {
      if (!listed || !(listed.endUtcMillis > now) || !(listed.startUtcMillis < until) || !(listed.endUtcMillis > listed.startUtcMillis) || !listed.title.trim()) continue;
      const programme = fromListing(listed), key = `${programme.title}|${programme.startUtcMillis}|${programme.endUtcMillis}`;
      if (seen.has(key)) continue;
      seen.add(key);
      // Copies of a channel share programme text: work it out once.
      const textKey = `${programme.title}|${programme.category ?? ""}|${fallback?.id ?? ""}`;
      let meta = known.get(textKey);
      if (meta === undefined) known.set(textKey, meta = classify(programme, fallback));
      // A team game is over in a few hours; a block of half a day is a placeholder.
      if (meta && programme.endUtcMillis - programme.startUtcMillis >= 6 * 3_600_000 && (teamSports.has(meta.sport.id) || (meta.sport === OTHER && matchup.test(programme.title)))) meta = null;
      const channelOnly = !meta && allowsChannelOnlyFallback(programme, fallback) && onAir(programme, now) && !nonEvent.test(programme.title) && !placeholder.test(programme.title);
      if (!meta && !(channelOnly && fallback)) continue;
      if (named && (!meta || namesOtherEvent(programme.title, named))) {
        if (!own || programme.startUtcMillis < own.startUtcMillis) own = programme;
      } else if (meta) {
        if (named || !titleIsChannelName(programme.title, name)) add(meta.sport, meta.identity, programme, channel, { competition: meta.competition });
      } else add(fallback!, web.sportsEventIdentity(programme.title), programme, channel, { channelOnly: true, artwork: channel.logo });
    }
    if (named && own) add(sportOf(`${channel.group} ${name}`) ?? OTHER, web.sportsEventIdentity(named), { ...own, title: named, description: undefined, artworkUrl: undefined }, channel);
  }
  return Array.from(groups.values()).reduce<Event[]>((all, group) => all.concat(group), [])
    .sort((a, b) => Number(web.isOnAir(b, now)) - Number(web.isOnAir(a, now)) || a.programme.startUtcMillis - b.programme.startUtcMillis || a.title.localeCompare(b.title));
}
