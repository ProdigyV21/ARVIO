// The releases of everything on someone's watchlists (Android's ReleaseCalendarViewModel.kt).
// The web app's loader does the work; what it found stays here while the app is open.
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { calendarDate, calendarFollowedShows, calendarMonthDays, calendarRegion, type CalendarSource } from "@/lib/calendar";
import { loadCalendar, type CalendarRead, type CalendarResult } from "@/lib/calendarLoader";
import { calendarConnectionFingerprint, mergeCalendarRefresh, readCalendarSnapshot, saveCalendarSnapshot } from "@/lib/calendarSnapshot";
import { pullCloudWatchlist } from "@/lib/cloud";
import { traktItemToMedia } from "@/lib/mappers";
import { mdblistClient } from "@/lib/mdblist";
import { simklClient } from "@/lib/simkl";
import { authClient, traktClient, useAppPick } from "@/lib/store";
import type { MediaItem, MediaType } from "@/lib/types";
import { applyPendingWatchlist } from "@/lib/watchlistOutbox";
import type { IconName } from "~/ui/icons";
import { useNow } from "~/ui/kit";
import { addDays, agendaOf, asDate, todayDate, upcomingPeriod, type Release } from "./agenda";
import { refreshReminders } from "./reminders";

export type CalendarView = "upcoming" | "month";
export type SourceId = "all" | CalendarSource;
export const SOURCES: Record<SourceId, { label: string; icon: IconName }> = {
  all: { label: "All watchlists", icon: "allWatchlists" }, arvio: { label: "ARVIO watchlist", icon: "arvioMark" },
  trakt: { label: "Trakt", icon: "trakt" }, simkl: { label: "SIMKL", icon: "simkl" }, mdblist: { label: "MDBList", icon: "mdblist" }
};
const FRESH_MS = 2 * 60_000;
interface Choice { view: CalendarView; type: MediaType | null; source: SourceId; selected: string; today: string }
/** Per profile: the view, the filter and the day, for a visit to another page and back. */
const choices = new Map<string, Choice>();
/** Per period what was loaded, and when it was complete. */
const loaded = new Map<string, { value: CalendarResult; at: number }>();
const lists = new Map<string, { scope: string; at: number; items: MediaItem[] }>();

export function useCalendar(on: boolean) {
  const { settings, auth, activeProfile, watchlist, continueWatching, watchedKeys, traktConnected, simklConnected, mdblistConnected } = useAppPick(
    "settings", "auth", "activeProfile", "watchlist", "continueWatching", "watchedKeys", "traktConnected", "simklConnected", "mdblistConnected");
  const profile = activeProfile?.id ?? "local", owner = `${auth?.userId ?? "guest"}:${profile}`, language = settings.language || "en";
  const now = useNow(), today = todayDate();
  const [, renew] = useState(0);
  const redraw = useCallback(() => renew((count) => count + 1), []);
  let choice = choices.get(owner) ?? { view: "upcoming" as const, type: null, source: "all" as const, selected: today, today };
  // Someone who stayed on the day that was today then, follows the clock.
  if (choice.today !== today) choice = { ...choice, selected: choice.selected === choice.today ? today : choice.selected, today };
  choices.set(owner, choice);
  const choose = useCallback((patch: Partial<Choice>) => { choices.set(owner, { ...choices.get(owner)!, ...patch }); redraw(); }, [owner, redraw]);
  const { view, selected } = choice, month = selected.slice(0, 7);

  // ── What to load ──
  const sources = useMemo(() => ["arvio", ...(traktConnected ? ["trakt"] : []), ...(simklConnected ? ["simkl"] : []), ...(mdblistConnected ? ["mdblist"] : [])] as CalendarSource[], [traktConnected, simklConnected, mdblistConnected]);
  // With a tracker connected, that tracker's own list says better what someone follows.
  const followed = useMemo(() => !on || traktConnected || simklConnected ? [] : calendarFollowedShows(continueWatching, watchedKeys), [on, traktConnected, simklConnected, continueWatching, watchedKeys]);
  const signature = useMemo(() => on ? [...watchlist, ...followed].map((item) => `${item.mediaType}${item.id}`).sort().join(",") : "", [on, watchlist, followed]);
  const connections = [traktConnected ? traktClient.token?.access_token : null, simklConnected ? simklClient.token?.access_token : null, mdblistConnected ? mdblistClient.token?.accessToken || mdblistClient.key : null, settings.customTmdbApiKey];
  const scope = `${owner}:${calendarConnectionFingerprint([...connections, signature])}:${language}`;
  const days = useMemo(() => calendarMonthDays(asDate(`${month}-01`)).map(calendarDate), [month]);
  const period = view === "upcoming" ? upcomingPeriod(today) : { first: days[0], last: days[days.length - 1] };
  const upcomingKey = `tv1:${scope}:upcoming`, monthKey = `tv1:${scope}:${month}`, key = view === "upcoming" ? upcomingKey : monthKey;
  const resultOf = (name: string): CalendarResult | null => loaded.get(name)?.value ?? readCalendarSnapshot(name);
  const [busy, setBusy] = useState<string | null>(null);
  const [failed, setFailed] = useState<string | null>(null);
  const retry = useRef<CalendarResult | null>(null);
  const [turn, setTurn] = useState(0);
  const latest = useRef({ watchlist, followed }); latest.current = { watchlist, followed };

  useEffect(() => {
    if (!on) return undefined;
    const again = retry.current; retry.current = null;
    const have = loaded.get(key);
    if (have && !again && Date.now() - have.at < FRESH_MS) return undefined;
    const controller = new AbortController(), before = resultOf(key);
    let live = true;
    const publish = (value: CalendarResult, at: number) => {
      if (!live) return;
      loaded.set(key, { value: mergeCalendarRefresh(before, value), at });
      while (loaded.size > 8) loaded.delete(loaded.keys().next().value!);
      redraw();
    };
    setBusy(key); setFailed(null);
    const read: Record<CalendarSource, CalendarRead["read"]> = {
      arvio: async () => [...(auth?.userId && activeProfile?.id ? await applyPendingWatchlist(authClient, activeProfile.id, await pullCloudWatchlist(authClient, activeProfile.id)) : latest.current.watchlist), ...latest.current.followed],
      trakt: async (tell) => { const planned = (await traktClient.watchlist()).map(traktItemToMedia); tell?.(planned); return [...planned, ...(await traktClient.calendarWatchingShows()).map(traktItemToMedia)]; },
      simkl: async () => (await simklClient.watchlist(["plantowatch", "watching"], { throwOnError: true, resolveIds: false })).map(traktItemToMedia),
      mdblist: async () => (await mdblistClient.watchlist({ throwOnError: true })).map(traktItemToMedia)
    };
    const reads = sources.map((source): CalendarRead => ({ source, read: async (tell) => {
      const kept = lists.get(source);
      if (kept?.scope === scope && (again ? !again.failedSources.includes(source) : Date.now() - kept.at < FRESH_MS)) return kept.items;
      const items = await read[source](tell);
      if (live) lists.set(source, { scope, at: Date.now(), items });
      return items;
    } }));
    // Air times in UTC can land on a neighbouring day here.
    void loadCalendar({ sources: reads, start: addDays(period.first, -1), end: addDays(period.last, 1), language, region: calendarRegion(language), customApiKey: settings.customTmdbApiKey, signal: controller.signal, cacheScope: scope,
      episodeSeason: (item, season) => controller.signal.aborted ? Promise.resolve([]) : traktClient.calendarSeason(item.id, season, item.traktId),
      retryTitleKeys: again?.failedTitleKeys, onProgress: (value) => publish(value, 0) })
      .then((value) => {
        if (!live) return;
        publish(value, Date.now());
        saveCalendarSnapshot(key, value);
        if (view === "upcoming") refreshReminders(profile, loaded.get(key)!.value.releases);
      })
      .catch(() => { if (live) setFailed(key); })
      .finally(() => { if (live) setBusy(null); });
    return () => { live = false; controller.abort(); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [on, key, period.first, sources, turn]);

  // ── What to show ──
  const result = on ? resultOf(key) : null, upcoming = on ? resultOf(upcomingKey) : null, monthly = on && view === "month" ? result : null;
  const source: SourceId = choice.source === "all" || sources.includes(choice.source) ? choice.source : "all", { type } = choice;
  const shown = useCallback((release: Release) => (source === "all" || release.sources.includes(source)) && (!type || release.item.mediaType === type), [source, type]);
  const coming = useMemo(() => (upcoming?.releases ?? []) as Release[], [upcoming]);
  const entries = useMemo(() => ((monthly?.releases ?? []) as Release[]).filter(shown), [monthly, shown]);
  const agenda = useMemo(() => agendaOf(coming.filter(shown), watchedKeys, today, now), [coming, shown, watchedKeys, today, now]);
  const next = useMemo(() => view !== "month" ? null : [...entries, ...coming.filter(shown)].map((release) => release.date).filter((date) => date > selected).sort()[0] ?? null, [view, entries, coming, shown, selected]);
  const loading = on && (busy === key || (!result && failed !== key));
  const broken = failed === key || Boolean(result && (source === "all" ? result.failedSources.length || result.failedTitles
    : result.failedSources.includes(source) || result.failedTitleKeys?.some((title) => result.sourceTitleIds?.[source]?.includes(title))));
  const counts: Partial<Record<SourceId, number>> = { ...result?.sourceTitleCounts, ...(result ? { all: result.titleCount } : {}) };
  return {
    profile, owner, view, type, source, sources: ["all", ...sources] as SourceId[], counts, today, now, month, selected, days, entries, agenda, next, loading, broken, watched: watchedKeys, filtered: Boolean(type) || source !== "all",
    /** Everything known, for the dates of a reminder. */
    all: useMemo(() => { const ids = new Set<string>(); return [...coming, ...((monthly?.releases ?? []) as Release[])].filter((release) => !ids.has(release.id) && Boolean(ids.add(release.id))); }, [coming, monthly]),
    choose, retry: useCallback(() => { retry.current = resultOf(key); loaded.delete(key); setTurn((count) => count + 1); /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [key])
  };
}
export type Calendar = ReturnType<typeof useCalendar>;
