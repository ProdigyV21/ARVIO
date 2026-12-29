// What the calendar shows, as plain data: which releases are out and not watched, what comes day
// by day and which films are further away (Android's CalendarAgenda.kt).
import { calendarDate, parseCalendarDate, sortCalendarReleases, type CalendarRelease } from "@/lib/calendar";
import { isMediaWatched } from "@/lib/store/watchHistory";
import type { MediaItem, MediaType } from "@/lib/types";

/** The TV build adds three facts to the web app's releases (scripts/patches.mjs). */
export interface Release extends CalendarRelease { runtime?: number; still?: boolean; previous?: [number, number] }

const OUT_NOW_DAYS = 14, OUT_NOW_FILM_DAYS = 30, EPISODE_DAYS_AHEAD = 45, FILM_DAYS_AHEAD = 14, FILM_LATER_DAYS_AHEAD = 180;
/** The hour of the day for releases of which only the date is known. */
const DATE_ONLY_HOUR = 9;

export const asDate = (day: string) => parseCalendarDate(day) ?? new Date();
export function addDays(day: string, count: number): string { const date = asDate(day); date.setDate(date.getDate() + count); return calendarDate(date); }
export const todayDate = () => calendarDate(new Date());
export const upcomingPeriod = (today: string) => ({ first: addDays(today, -OUT_NOW_FILM_DAYS), last: addDays(today, FILM_LATER_DAYS_AHEAD) });

const titleKey = (release: Release) => `${release.item.mediaType}:${release.item.id}`;
export const isWatched = (release: Release, watched: ReadonlySet<string>) => isMediaWatched(release.item, watched as Set<string>, release.season, release.episode);
const instant = (release: Release) => release.timestamp ? Date.parse(release.timestamp) : null;

/** One card: a film, an episode, or several episodes of one show that belong together. */
export interface Card {
  key: string; releases: Release[]; lead: Release; outNow: boolean; watched: boolean;
  /** Every episode before this one that is already out has been watched. */
  upToDate: boolean;
  isEpisode: boolean; episodes: number;
  /** Three or more episodes from the first one on: a season that comes out in one go. */
  wholeSeason: boolean; newSeason: boolean; newSeries: boolean;
}
function card(releases: Release[], facts: { outNow?: boolean; watched?: boolean; upToDate?: boolean } = {}): Card {
  const lead = releases[0], isEpisode = lead.kind === "episode", outNow = facts.outNow === true;
  const episodes = isEpisode ? releases.length : 0;
  return {
    key: `${outNow ? "now:" : ""}${lead.id}`, releases, lead, outNow, watched: facts.watched === true, upToDate: facts.upToDate === true, isEpisode, episodes,
    wholeSeason: !outNow && episodes >= 3 && lead.episode === 1 && releases.every((release) => release.season === lead.season),
    newSeason: isEpisode && lead.episode === 1 && (lead.season ?? 0) > 1, newSeries: isEpisode && lead.episode === 1 && lead.season === 1
  };
}
function groups(releases: Release[], keyOf: (release: Release) => string): Release[][] {
  const found = new Map<string, Release[]>();
  for (const release of releases) { const key = keyOf(release), group = found.get(key); if (group) group.push(release); else found.set(key, [release]); }
  return Array.from(found.values());
}

export interface Agenda { outNow: Card[]; days: Array<{ date: string; cards: Card[] }>; later: Card[] }

/** One card per title for the releases of one day, in release order. */
export const dayCards = (releases: Release[], watched: ReadonlySet<string>): Card[] =>
  groups(sortCalendarReleases(releases) as Release[], titleKey).map((group) => card(group, { watched: group.every((release) => isWatched(release, watched)) }));

/** True once the release can be watched. With only a date, the day itself still counts as coming. */
export function isOut(release: Release, today: string, now: number): boolean {
  const at = instant(release);
  return at !== null ? at <= now : release.date < today;
}

/** A film in the cinema is never "out now": it cannot be watched at home yet. */
export function agendaOf(entries: Release[], watched: ReadonlySet<string>, today: string, now: number): Agenda {
  const ordered = sortCalendarReleases(entries) as Release[];
  const isUpToDate = (release: Release) => Boolean(release.previous && watched.has(`tv:${release.item.id}:${release.previous[0]}:${release.previous[1]}`));
  const last = (list: Card) => list.releases[list.releases.length - 1].date;
  const out = ordered.filter((release) => release.kind !== "cinema" && release.date >= addDays(today, -(release.kind === "episode" ? OUT_NOW_DAYS : OUT_NOW_FILM_DAYS)) && isOut(release, today, now));
  const outNow = groups(out.filter((release) => !isWatched(release, watched)), titleKey)
    // A film that came out digitally and then on disc is still one film.
    .map((group) => card(group[0].kind === "episode" ? group : group.slice(0, 1), { outNow: true, upToDate: isUpToDate(group[0]) }))
    .sort((a, b) => Number(b.upToDate) - Number(a.upToDate) || last(b).localeCompare(last(a)));
  const outIds = new Set(outNow.flatMap((entry) => entry.releases.map((release) => release.id))), waiting = new Set(outNow.map((entry) => titleKey(entry.lead)));
  const coming = ordered.filter((release) => release.date >= today && !outIds.has(release.id));
  // Only the first episode to come can say it: later ones follow episodes that are not out yet.
  const upToDate = new Set(groups(coming.filter((release) => release.kind === "episode" && !isWatched(release, watched)), titleKey)
    .filter((group) => !waiting.has(titleKey(group[0])) && isUpToDate(group[0])).map((group) => group[0].id));
  const days = groups(coming.filter((release) => release.date <= addDays(today, release.kind === "episode" ? EPISODE_DAYS_AHEAD : FILM_DAYS_AHEAD)), (release) => release.date)
    .map((group) => ({ date: group[0].date, cards: dayCards(group, watched).map((entry) => ({ ...entry, upToDate: entry.releases.some((release) => upToDate.has(release.id)) })) }));
  const later = groups(coming.filter((release) => release.kind !== "episode" && release.date > addDays(today, FILM_DAYS_AHEAD) && release.date <= addDays(today, FILM_LATER_DAYS_AHEAD)), (release) => `${titleKey(release)}:${release.date}`)
    .map((group) => card(group, { watched: group.every((release) => isWatched(release, watched)) }));
  return { outNow, days, later };
}
export const isEmpty = (agenda: Agenda) => !agenda.outNow.length && !agenda.days.length && !agenda.later.length;

// ── Reminders ──
/** A title someone wants to hear about. For a series that is every new episode. */
export interface Follow { mediaType: MediaType; id: number; title: string }
/** One card to come. Several episodes on one day are one reminder. */
export interface Reminder { key: string; mediaType: MediaType; mediaId: number; title: string; at: number; kind: Release["kind"]; season?: number; episode?: number; episodeTitle?: string; episodeCount: number }
export interface Reminders { follows: Follow[]; scheduled: Reminder[] }
export const isFollowed = (reminders: Reminders, item: MediaItem) => reminders.follows.some((follow) => follow.mediaType === item.mediaType && follow.id === item.id);

export function remindersFor(item: { mediaType: MediaType; id: number }, entries: Release[], now: number): Reminder[] {
  const own = sortCalendarReleases(entries.filter((release) => release.item.mediaType === item.mediaType && release.item.id === item.id)) as Release[];
  return groups(own, (release) => release.date).flatMap((day) => {
    const first = day[0], at = instant(first) ?? asDate(first.date).setHours(DATE_ONLY_HOUR, 0, 0, 0);
    return at <= now ? [] : [{ key: first.id, mediaType: item.mediaType, mediaId: item.id, title: first.item.title, at, kind: first.kind, season: first.season, episode: first.episode, episodeTitle: first.episodeTitle, episodeCount: first.kind === "episode" ? day.length : 0 }];
  });
}
export function toggled(reminders: Reminders, item: MediaItem, entries: Release[], now: number): Reminders {
  const others = reminders.scheduled.filter((entry) => entry.mediaType !== item.mediaType || entry.mediaId !== item.id);
  return isFollowed(reminders, item) ? { follows: reminders.follows.filter((follow) => follow.mediaType !== item.mediaType || follow.id !== item.id), scheduled: others }
    : { follows: [...reminders.follows, { mediaType: item.mediaType, id: item.id, title: item.title }], scheduled: [...others, ...remindersFor(item, entries, now)].sort((a, b) => a.at - b.at) };
}
/** Takes over new and moved dates. A title without dates keeps what it had: it may have failed to load. */
export function refreshed(reminders: Reminders, entries: Release[], now: number): Reminders {
  const seen = new Set<string>();
  const next = reminders.follows.flatMap((follow) => {
    const old = reminders.scheduled.filter((entry) => entry.mediaType === follow.mediaType && entry.mediaId === follow.id), fresh = remindersFor(follow, entries, now);
    return fresh.length ? [...old.filter((entry) => entry.at <= now), ...fresh] : old;
  }).filter((entry) => !seen.has(entry.key) && Boolean(seen.add(entry.key))).sort((a, b) => a.at - b.at);
  return JSON.stringify(next) === JSON.stringify(reminders.scheduled) ? reminders : { ...reminders, scheduled: next };
}
