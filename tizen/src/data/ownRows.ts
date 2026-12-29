// The two rows of Home that ARVIO makes itself: "Coming Up" (new episodes from the calendar) and
// "Based on what you've watched". Clones of HomeComingUp.kt and HomeBasedOnWatched.kt.
import { useEffect, useMemo, useState } from "react";
import { calendarDate, calendarFollowedShows, calendarRegion, type CalendarRelease } from "@/lib/calendar";
import { loadCalendar, type CalendarRead } from "@/lib/calendarLoader";
import { calendarConnectionFingerprint, readCalendarSnapshot, saveCalendarSnapshot } from "@/lib/calendarSnapshot";
import { pullCloudWatchlist } from "@/lib/cloud";
import { traktItemToMedia } from "@/lib/mappers";
import { mdblistClient } from "@/lib/mdblist";
import { simklClient } from "@/lib/simkl";
import { authClient, traktClient, useAppPick } from "@/lib/store";
import { getBasicItem, mapTmdbItem, tmdb } from "@/lib/tmdb";
import type { MediaItem, MediaType } from "@/lib/types";
import { applyPendingWatchlist } from "@/lib/watchlistOutbox";

/** What the line under a title says beside its facts. */
export interface OwnItem extends MediaItem {
  /** The day the next episode airs, in place of the year. */
  comingUp?: string;
  /** The watched title this one is suggested for. */
  because?: string;
}
export const COMING_UP_ROW_ID = "home_coming_up";
export const BASED_ON_WATCHED_ROW_ID = "home_based_on_watched";
const HOUR = 3_600_000;
const plain = (item: MediaItem): MediaItem => ({ ...item, progress: 0, timeRemainingLabel: undefined, seasonNumber: undefined, episodeNumber: undefined, episodeTitle: undefined } as MediaItem);
const dayFrom = (days: number) => { const date = new Date(); date.setDate(date.getDate() + days); return calendarDate(date); };

export function upcomingItems(releases: CalendarRelease[], language: string, now = Date.now()): OwnItem[] {
  const today = calendarDate(new Date(now)), last = dayFrom(14), seen = new Set<string>();
  const format = (day: string) => { try { return new Intl.DateTimeFormat(language, { dateStyle: "medium" } as Intl.DateTimeFormatOptions).format(new Date(`${day}T12:00:00`)); } catch { return day; } };
  return releases
    .filter((release) => release.kind === "episode" && release.date >= today && release.date <= last && release.item.title)
    .filter((release) => release.timestamp ? Date.parse(release.timestamp) > now : release.date > today)
    .sort((a, b) => a.date.localeCompare(b.date) || (a.timestamp ?? "").localeCompare(b.timestamp ?? "") || a.item.title.localeCompare(b.item.title))
    .filter(({ item }) => { const key = `${item.mediaType}${item.id}`; return seen.has(key) ? false : Boolean(seen.add(key)); })
    .slice(0, 20).map((release) => ({ ...plain(release.item), comingUp: format(release.date) }));
}

export function useComingUp(active: boolean): OwnItem[] {
  const { settings, auth, activeProfile, watchlist, continueWatching, watchedKeys, traktConnected, simklConnected, mdblistConnected } = useAppPick(
    "settings", "auth", "activeProfile", "watchlist", "continueWatching", "watchedKeys", "traktConnected", "simklConnected", "mdblistConnected");
  const enabled = active && (settings as { comingUpOnHome?: boolean }).comingUpOnHome === true;
  const [releases, setReleases] = useState<CalendarRelease[]>([]);
  const [tick, setTick] = useState(0);
  const followed = traktConnected || simklConnected ? [] : calendarFollowedShows(continueWatching, watchedKeys);
  const signature = [...watchlist, ...followed].map((item) => `${item.mediaType}${item.id}`).sort().join(",");
  const scope = `tvhome:${auth?.userId ?? "guest"}:${activeProfile?.id ?? ""}:${calendarConnectionFingerprint([String(traktConnected), String(simklConnected), String(mdblistConnected), signature])}`;
  useEffect(() => {
    if (!enabled) { setReleases([]); return undefined; }
    const key = `${scope}:${dayFrom(0)}:${settings.language}`;
    const saved = readCalendarSnapshot(key);
    if (saved) setReleases(saved.releases);
    const controller = new AbortController();
    const reads: CalendarRead[] = [{ source: "arvio", read: async () => [...(auth?.userId && activeProfile?.id
      ? await applyPendingWatchlist(authClient, activeProfile.id, await pullCloudWatchlist(authClient, activeProfile.id)) : watchlist), ...followed] }];
    if (traktConnected) reads.push({ source: "trakt", read: async () => [...(await traktClient.watchlist()), ...(await traktClient.calendarWatchingShows())].map(traktItemToMedia) });
    if (simklConnected) reads.push({ source: "simkl", read: async () => (await simklClient.watchlist(["plantowatch", "watching"], { throwOnError: true, resolveIds: false })).map(traktItemToMedia) });
    if (mdblistConnected) reads.push({ source: "mdblist", read: async () => (await mdblistClient.watchlist({ throwOnError: true })).map(traktItemToMedia) });
    // Home itself goes first.
    const start = window.setTimeout(() => {
      void loadCalendar({ sources: reads, start: dayFrom(-1), end: dayFrom(15), language: settings.language, region: calendarRegion(settings.language), customApiKey: settings.customTmdbApiKey, signal: controller.signal, cacheScope: scope,
        episodeSeason: (item, season) => controller.signal.aborted ? Promise.resolve([]) : traktClient.calendarSeason(item.id, season, item.traktId) })
        .then((value) => { if (controller.signal.aborted || (!value.releases.length && value.failedSources.length)) return; setReleases(value.releases); saveCalendarSnapshot(key, value); })
        .catch(() => undefined);
    }, saved ? 8000 : 2500);
    const again = window.setTimeout(() => setTick((count) => count + 1), HOUR);
    return () => { controller.abort(); window.clearTimeout(start); window.clearTimeout(again); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [enabled, scope, settings.language, settings.customTmdbApiKey, tick]);
  return useMemo(() => enabled ? upcomingItems(releases, settings.language) : [], [enabled, releases, settings.language]);
}

interface Seed { mediaType: MediaType; id: number; weight: number; title?: string }
const keyOf = (item: { mediaType: MediaType; id: number }) => `${item.mediaType}:${item.id}`;

/** An order that changes once a day. */
function shuffled<T>(list: T[], salt: number): T[] {
  let state = salt >>> 0 || 1;
  const random = () => { state = (state + 0x6d2b79f5) >>> 0; let value = Math.imul(state ^ (state >>> 15), 1 | state); value = (value + Math.imul(value ^ (value >>> 7), 61 | value)) ^ value; return ((value ^ (value >>> 14)) >>> 0) / 4294967296; };
  const out = list.slice();
  for (let index = out.length - 1; index > 0; index--) { const other = Math.floor(random() * (index + 1)); [out[index], out[other]] = [out[other], out[index]]; }
  return out;
}

/** Continue Watching first, the rest of the history fills up to eight. */
export function watchedSeeds(continueWatching: MediaItem[], movies: number[], shows: number[], salt: number): Seed[] {
  const seeds = new Map<string, Seed>();
  for (const item of continueWatching) {
    if (seeds.size >= 6) break;
    if (item.id > 0 && !seeds.has(keyOf(item))) seeds.set(keyOf(item), { mediaType: item.mediaType, id: item.id, weight: Math.max(0.5, 1 - seeds.size * 0.1), title: item.title || undefined });
  }
  const history = [...movies.slice().sort((a, b) => a - b).map((id) => ({ mediaType: "movie" as MediaType, id })), ...shows.slice().sort((a, b) => a - b).map((id) => ({ mediaType: "tv" as MediaType, id }))].filter((entry) => entry.id > 0 && !seeds.has(keyOf(entry)));
  for (const entry of shuffled(history, salt)) { if (seeds.size >= 8) break; seeds.set(keyOf(entry), { ...entry, weight: 0.45 }); }
  return Array.from(seeds.values());
}

/** Titles suggested for several watched ones rise; at most three are there because of the same one. */
export function rankWatched(found: Array<{ seed: Seed; items: MediaItem[] }>, excluded: (item: MediaItem) => boolean, limit = 10): Array<{ item: MediaItem; seed: Seed }> {
  const own = new Set(found.map(({ seed }) => keyOf(seed)));
  const all = new Map<string, { item: MediaItem; score: number; seed: Seed; best: number }>();
  for (const { seed, items } of found) {
    items.filter((item) => item.id > 0 && item.title && item.image).forEach((item, rank) => {
      const key = keyOf(item);
      if (own.has(key) || excluded(item)) return;
      const points = seed.weight / (1 + rank * 0.15), known = all.get(key);
      if (!known) { all.set(key, { item, score: points, seed, best: points }); return; }
      known.score += points;
      if (points > known.best) { known.best = points; known.seed = seed; }
    });
  }
  const ranked = Array.from(all.values()).sort((a, b) => b.score - a.score);
  const per = new Map<Seed, number>(), picked: typeof ranked = [];
  for (const entry of ranked) {
    if (picked.length >= limit) break;
    const count = per.get(entry.seed) ?? 0;
    if (count >= 3) continue;
    per.set(entry.seed, count + 1);
    picked.push(entry);
  }
  for (const entry of ranked) { if (picked.length >= limit) break; if (!picked.includes(entry)) picked.push(entry); }
  return picked.sort((a, b) => b.score - a.score).map(({ item, seed }) => ({ item, seed }));
}

const built = new Map<string, { key: string; items: OwnItem[] }>();
async function suggestions(seed: Seed, language: string): Promise<MediaItem[]> {
  type Page = { results?: Parameters<typeof mapTmdbItem>[0][] };
  let page = await tmdb<Page>(`${seed.mediaType}/${seed.id}/recommendations`, { language }).catch(() => null);
  if (!page?.results?.length) page = await tmdb<Page>(`${seed.mediaType}/${seed.id}/similar`, { language }).catch(() => null);
  const ids = new Set<number>();
  return (page?.results ?? []).map((entry) => mapTmdbItem({ ...entry, media_type: seed.mediaType }, seed.mediaType)).filter((item) => !ids.has(item.id) && Boolean(ids.add(item.id))).slice(0, 12);
}

export function useBasedOnWatched(enabled: boolean): OwnItem[] {
  const { settings, activeProfile, continueWatching, watchedKeys } = useAppPick("settings", "activeProfile", "continueWatching", "watchedKeys");
  const profile = activeProfile?.id ?? "";
  const [items, setItems] = useState<OwnItem[]>([]);
  useEffect(() => {
    setItems(enabled ? built.get(profile)?.items ?? [] : []);
    if (!enabled) return undefined;
    let live = true;
    // The lists come in one after another at the start: wait until they are quiet.
    const timer = window.setTimeout(() => {
      const movies = new Set<number>(), shows = new Set<number>();
      watchedKeys.forEach((key) => { const match = /^(movie|tv):(\d+)/.exec(key); if (match) (match[1] === "tv" ? shows : movies).add(Number(match[2])); });
      const day = Math.floor(Date.now() / 86_400_000);
      let salt = day * 31;
      for (const letter of profile) salt = (Math.imul(salt, 31) + letter.charCodeAt(0)) | 0;
      const seeds = watchedSeeds(continueWatching, Array.from(movies), Array.from(shows), salt);
      if (!seeds.length) { setItems([]); return; }
      const key = `${day}|${settings.language}|${movies.size}|${shows.size}|${seeds.map(keyOf).join(",")}`;
      if (built.get(profile)?.key === key) return;
      const continuing = new Set(continueWatching.map(keyOf));
      void (async () => {
        const found = await Promise.all(seeds.map(async (seed) => ({ seed, items: await suggestions(seed, settings.language) })));
        if (!live || found.every((entry) => !entry.items.length)) return;
        const picks = rankWatched(found, (item) => continuing.has(keyOf(item)) || (item.mediaType === "tv" ? shows : movies).has(item.id));
        const names = new Map<Seed, string>();
        await Promise.all(Array.from(new Set(picks.map((pick) => pick.seed))).map(async (seed) => {
          const title = seed.title ?? (await getBasicItem(seed.mediaType, seed.id, settings.language).catch(() => null))?.title;
          if (title) names.set(seed, title);
        }));
        if (!live) return;
        const row = picks.map(({ item, seed }): OwnItem => ({ ...plain(item), because: names.get(seed) }));
        built.set(profile, { key, items: row });
        setItems(row);
      })();
    }, 1500);
    return () => { live = false; window.clearTimeout(timer); };
  }, [enabled, profile, continueWatching, watchedKeys, settings.language]);
  return items;
}
