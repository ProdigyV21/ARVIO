"use client";
import { premiumAllows } from "@/lib/premiumGate";
import { useTranslation } from "@/lib/i18n";


import { useEffect, useMemo, useRef, useState, type CSSProperties, type KeyboardEvent as ReactKeyboardEvent } from "react";
import { X, Tv, ChevronRight, ExternalLink, Play, Puzzle, RefreshCw, Bell, BellRing, Star, Trophy, LayoutGrid } from "lucide-react";
import { MultiviewOverlay } from "@/components/livetv/MultiviewOverlay";
import { addMultiviewTile, multiviewCapacity, type MultiviewTile } from "@/lib/multiview";
import { SportsEventCard, EventArtwork } from "@/components/livetv/SportsEventCard";
import { useAppPick } from "@/lib/store";
import { isIllustrated, isPlayableSportsStream, sportsAddonChannel, sportsOverviewRows, sportsStartPlan, sportsWatchChannels, SPORTS_COMING_DAYS, SPORTS_PAST_DAYS, startsOnClick } from "@/lib/sportsPage";
import { guideSports, isOnAir, isConfirmedLive, hasSportsChannels, availableEventChannels, sportsChannelSummary, type SportsGuideEvent } from "@/lib/sportsGuide";
import { sportsChannelKey, sportsBroadcasterKeys } from "@/lib/sportsCatalogue";
import { channelListName } from "@/lib/iptvChannelEdits";
import type { InstalledAddon, IptvChannel, IptvNowNext } from "@/lib/types";
import { cachedSportsMetadata, loadSportsDay, loadSportsGame, loadSportsMetadata, type SportsEventArtwork } from "@/lib/sportsArtwork";
import { channelMemoryKeys, gameDetailsEmpty, isNetworkEvent, parseSportsGameDetails, sportsNetworkEvents, standingsAround, withRememberedFirst, type SportsGameDetails } from "@/lib/sportsExtras";
import { eventTeams, followKey, followOptions, followsTeam, isFinished, isReminded, localDateKey, localDayStart, matchesSportsFilter, SPORTS_ROW_MINE, sportsDayRows, sportsEventsForDay, sportsFilterOptions, utcDaysFor, withAutoReminders, withReminder, type SportsFilter } from "@/lib/sportsFollows";
import { setSportsFailover, useSportsPreferences } from "@/lib/sportsPreferences";
import { authClient } from "@/lib/store/clients";
import { attachSportsAddonSources, loadSportsAddonEvents, resolveSportsAddon, type SportsAddonEvent, type SportsAddonStream } from "@/lib/sportsAddons";
import { VirtualList } from "@/components/ui/VirtualList";
import { ChannelLogo } from "@/components/livetv/ChannelLogo";
import { channelPlaylistId } from "@/lib/stalkerPortals";
import { uiLocales } from "@/lib/uiLocale";

const NO_ADDONS: InstalledAddon[] = [];
const NO_ARTWORK: SportsEventArtwork[] = [];

/** Arrow keys inside the day and filter chips; Down from the filters goes to the first card. */
function chipKeys(event: ReactKeyboardEvent<HTMLButtonElement>) {
  const row = event.currentTarget.parentElement;
  const chips = row ? [...row.querySelectorAll<HTMLButtonElement>("button")] : [];
  const index = chips.indexOf(event.currentTarget);
  const rtl = getComputedStyle(event.currentTarget).direction === "rtl";
  const sideways = event.key === "ArrowLeft" || event.key === "ArrowRight";
  if (sideways) {
    const next = chips[index + ((event.key === "ArrowRight") !== rtl ? 1 : -1)];
    if (!next) return;
    event.preventDefault(); event.stopPropagation(); next.focus(); next.scrollIntoView({ block: "nearest", inline: "nearest" });
    return;
  }
  if (event.key !== "ArrowUp" && event.key !== "ArrowDown") return;
  const rows = row?.parentElement ? [...row.parentElement.querySelectorAll<HTMLElement>(".tv-sports-chip-row")] : [];
  const rowIndex = row ? rows.indexOf(row) : -1;
  const target = event.key === "ArrowUp" ? rows[rowIndex - 1]?.querySelector<HTMLButtonElement>(".is-selected")
    : rows[rowIndex + 1]?.querySelector<HTMLButtonElement>(".is-selected") ?? row?.closest(".tv-sports")?.querySelector<HTMLButtonElement>(".tv-event-card");
  if (!target) return;
  event.preventDefault(); event.stopPropagation(); target.focus({ preventScroll: true }); target.scrollIntoView({ block: "nearest", inline: "nearest" });
}

/** Remind me, and follow either team or the competition, from a game's sheet. */
function SportsEventActions({ event, now, reminded, followed, onToggleReminder, onToggleFollow, canAlert, scoreAlerts, onToggleScoreAlerts }: {
  event: SportsGuideEvent; now: number; reminded: boolean; followed: ReadonlySet<string>;
  onToggleReminder: (on: boolean) => void; onToggleFollow: (follow: ReturnType<typeof followOptions>[number]) => void;
  canAlert: boolean; scoreAlerts: boolean; onToggleScoreAlerts: (on: boolean) => void;
}) {
  const translateUi = useTranslation();
  const canRemind = !isFinished(event) && !isOnAir(event, now) && event.programme.startUtcMillis > now;
  const options = followOptions(event);
  if (!canRemind && !options.length && !canAlert) return null;
  return <div className="tv-event-actions">
    {canRemind && <button type="button" className={`tv-event-action${reminded ? " is-on" : ""}`} aria-pressed={reminded} onClick={() => onToggleReminder(!reminded)}>
      {reminded ? <BellRing size={18} /> : <Bell size={18} />}{reminded ? translateUi("Reminder on") : translateUi("Remind me")}</button>}
    {options.map(option => {
      const on = followed.has(followKey(option));
      return <button type="button" key={followKey(option)} className={`tv-event-action${on ? " is-on" : ""}`} aria-pressed={on} onClick={() => onToggleFollow(option)}>
        <Star size={18} fill={on ? "currentColor" : "none"} />{on ? translateUi("Following {name}", { name: option.name }) : translateUi("Follow {name}", { name: option.name })}</button>;
    })}
    {canAlert && <button type="button" className={`tv-event-action${scoreAlerts ? " is-on" : ""}`} aria-pressed={scoreAlerts} onClick={() => onToggleScoreAlerts(!scoreAlerts)}>
      <Trophy size={18} />{scoreAlerts ? translateUi("Score alerts on") : translateUi("Score alerts")}</button>}
  </div>;
}
export function SportsGuidePane({ channels, guide, onPlay, onAddSource, sourcesLoading = false, providerNames = {}, addons = NO_ADDONS, clockFormat, profileId }: {
  channels: IptvChannel[]; guide: Record<string, IptvNowNext>;
  onPlay: (channel: IptvChannel) => void;
  /** Opens the place to add channels or add-ons, offered when nothing can be watched. */
  onAddSource: (kind: "iptv" | "addons") => void;
  /** The channel list is still on its way. */
  sourcesLoading?: boolean;
  providerNames?: Record<string, string>;
  addons?: InstalledAddon[];
  clockFormat?: "12h" | "24h";
  /** Follows and reminders belong to this profile. */
  profileId?: string | null;
}) {
  const translateUi = useTranslation();
  const [artwork, setArtwork] = useState<SportsEventArtwork[]>([]);
  const [metadataLoading, setMetadataLoading] = useState(true);
  const [retry, setRetry] = useState(0);
  const [addonEvents, setAddonEvents] = useState<SportsAddonEvent[]>([]);
  const [addonLoading, setAddonLoading] = useState(false);
  useEffect(() => {
    const controller = new AbortController();
    setAddonEvents([]);
    let running = false;
    let loaded = false;
    const load = async () => {
      if (running) return;
      running = true; setAddonLoading(true);
      try {
        const refreshed = await loadSportsAddonEvents(addons, controller.signal, items => {
          if (!loaded) setAddonEvents(items);
        });
        if (!controller.signal.aborted) { setAddonEvents(refreshed); loaded = true; }
      }
      finally { running = false; if (!controller.signal.aborted) setAddonLoading(false); }
    };
    void load();
    const timer = setInterval(() => { if (!document.hidden) void load(); }, 120_000);
    return () => { controller.abort(); clearInterval(timer); };
  }, [addons, retry]);
  useEffect(() => {
    let active = true;
    let addonArt: SportsEventArtwork[] = [], metadataArt: SportsEventArtwork[] = cachedSportsMetadata();
    setArtwork(metadataArt);
    const publish = () => { if (active) setArtwork([...addonArt, ...metadataArt]); };
    const load = () => {
      setMetadataLoading(true);
      void Promise.allSettled([
        loadSportsMetadata().then(items => { metadataArt = items; publish(); }),
      ]).then(() => { if (active) setMetadataLoading(false); });
    };
    load();
    const refresh = setInterval(() => { if (!document.hidden) load(); }, 120_000);
    return () => { active = false; clearInterval(refresh); };
  }, [addons, retry]);
  const sportsPrefs = useSportsPreferences(authClient, profileId);
  const { follows, reminders, toggleFollow: onToggleFollow, updateReminders, channelMemory, rememberChannel, scoreAlerts, setScoreAlerts } = sportsPrefs;

  // null = the overview; otherwise days from today (-7..7).
  const [dayOffset, setDayOffset] = useState<number | null>(null);
  const [showPast, setShowPast] = useState(false);
  const [filter, setFilter] = useState<SportsFilter>("all");
  const [dayFixtures, setDayFixtures] = useState<{ key: string; items: SportsEventArtwork[] } | null>(null);
  const [dayLoading, setDayLoading] = useState(false);
  const [events, setEvents] = useState<SportsGuideEvent[]>([]);
  const [loading, setLoading] = useState(true);
  const [failed, setFailed] = useState(false);
  const [now, setNow] = useState(Date.now);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [showScore, setShowScore] = useState(false);
  const [showDetails, setShowDetails] = useState(false);
  const [rowLimits, setRowLimits] = useState<Record<string, number>>({});
  const [focusedOrder, setFocusedOrder] = useState<{ row: string; ids: string[] } | null>(null);
  // Rows more than a screen away drop their artwork so decoded bitmaps don't
  // pile up while scrolling (iOS Safari kills tabs that hold too much image memory).
  const [nearRows, setNearRows] = useState<Set<string>>(() => new Set());
  const dialog = useRef<HTMLDialogElement>(null);
  const origin = useRef<HTMLButtonElement | null>(null);
  const root = useRef<HTMLElement>(null);
  const entered = useRef(false);
  useEffect(() => { const timer = setInterval(() => setNow(Date.now()), 30_000); return () => clearInterval(timer); }, []);
  const scanDay = new Date(now).toDateString();
  // League networks (NBA TV, Sky Sports F1, ...) in this playlist, one tile each.
  const nowHour = Math.floor(now / 3_600_000);
  const networkEvents = useMemo(() => sportsNetworkEvents(channels, follows, Date.now()),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [channels, follows, nowHour]);
  useEffect(() => {
    setLoading(true);
    setFailed(false);
    // Only send channels with cached schedules, not the entire 100k-channel playlist.
    const worker = new Worker(new URL("./sportsGuide.worker.ts", import.meta.url));
    worker.onmessage = (event: MessageEvent<SportsGuideEvent[]>) => {
      setEvents(event.data);
      setLoading(false);
    };
    worker.onerror = () => { setFailed(true); setLoading(false); };
    const broadcasters = new Set(artwork.flatMap(item => item.fixture?.broadcasters.flatMap(b => sportsBroadcasterKeys(b.name, b.country)) ?? []));
    const scanned = channels.filter((ch) => Boolean(guide[ch.id]) || broadcasters.has(sportsChannelKey(channelListName(ch))));
    // Copy only the schedules of those channels into the worker, not the whole guide.
    const scannedGuide: Record<string, IptvNowNext> = {};
    for (const ch of scanned) if (guide[ch.id]) scannedGuide[ch.id] = guide[ch.id];
    worker.postMessage({ channels: scanned, guide: scannedGuide, now: Date.now(), artwork });
    return () => worker.terminate();
  }, [channels, guide, scanDay, retry, artwork]);
  const accessibleIds = useMemo(() => new Set(channels.map((ch) => ch.id)), [channels]);
  // Hide revoked/hidden sources immediately, including during a worker refresh.
  const visibleEvents = useMemo(() => attachSportsAddonSources(events.map((event) => ({ ...event, channels: event.channels.filter((ch) => accessibleIds.has(ch.id)),
    possibleChannels: event.possibleChannels?.filter(ch => accessibleIds.has(ch.id)),
    schedules: event.schedules ? Object.fromEntries(Object.entries(event.schedules).filter(([id]) => accessibleIds.has(id))) : undefined }))
    .filter((event) => event.fixture || event.channels.length && Object.values(event.schedules ?? { fallback: event.programme }).some(p => p.endUtcMillis > now)),
    addonEvents.filter(e => addons.some(a => a.enabled !== false && a.manifestUrl === e.installation)), now, artwork), [events, accessibleIds, now, addonEvents, addons, artwork]);
  const [failedArtwork, setFailedArtwork] = useState<Set<string>>(() => new Set());
  useEffect(() => { setFailedArtwork(new Set()); }, [artwork, retry]);
  const dayStart = dayOffset === null ? null : localDayStart(now, dayOffset);
  const dayKey = dayStart === null ? null : localDateKey(dayStart);
  useEffect(() => {
    if (dayStart === null || dayKey === null) return;
    let active = true;
    setDayLoading(true);
    void Promise.all(utcDaysFor(dayStart).map(day => loadSportsDay(day))).then(lists => {
      if (active) setDayFixtures({ key: dayKey, items: lists.flat() });
    }).finally(() => { if (active) setDayLoading(false); });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [dayKey]);
  const dayExtra = dayFixtures && dayFixtures.key === dayKey ? dayFixtures.items : NO_ARTWORK;
    const baseRows = useMemo(() => {
    if (dayKey === null) {
      const filtered = filter === "all" ? visibleEvents : visibleEvents.filter(e => matchesSportsFilter(e, filter, now));
      const networks = networkEvents.filter(e => filter === "all" || (filter !== "live" && matchesSportsFilter(e, filter, now)));
      return sportsOverviewRows(filtered, networks, follows, now, failedArtwork);
    }
    return sportsDayRows(sportsEventsForDay(visibleEvents, [...artwork, ...dayExtra], dayKey).filter(e => matchesSportsFilter(e, filter, now)), follows, now);
  }, [dayKey, filter, visibleEvents, follows, now, failedArtwork, artwork, dayExtra, networkEvents]);
  const filterSports = useMemo(() => sportsFilterOptions(dayKey === null ? visibleEvents.filter(e => hasSportsChannels(e, now))
    : sportsEventsForDay(visibleEvents, [...artwork, ...dayExtra], dayKey)), [dayKey, visibleEvents, artwork, dayExtra, now]);
  // Games of followed teams get a reminder by themselves.
  useEffect(() => {
    if (!follows.length && !reminders.length) return;
    updateReminders(current => withAutoReminders(current, visibleEvents, follows, Date.now()));
  }, [visibleEvents, follows, reminders.length, updateReminders]);
  const rows = useMemo(() => baseRows.map(row => {
    if (row.id !== focusedOrder?.row) return row;
    const rank = new Map(focusedOrder.ids.map((id, index) => [id, index]));
    return { ...row, events: [...row.events].sort((a, b) => (rank.get(a.id) ?? Infinity) - (rank.get(b.id) ?? Infinity)) };
  }), [baseRows, focusedOrder]);
  useEffect(() => {
    if (!rows.length || entered.current) return;
    entered.current = true;
    root.current?.querySelector<HTMLButtonElement>(".tv-event-card")?.focus({ preventScroll: true });
  }, [rows.length]);
  const rowKey = rows.map(row => row.id).join("|");
  useEffect(() => {
    const sections = [...(root.current?.querySelectorAll<HTMLElement>(".tv-sports-section[data-row]") ?? [])];
    if (typeof IntersectionObserver === "undefined") { setNearRows(new Set(sections.map(section => section.dataset.row!))); return; }
    const observer = new IntersectionObserver(entries => setNearRows(current => {
      const next = new Set(current);
      for (const entry of entries) { const id = (entry.target as HTMLElement).dataset.row!; if (entry.isIntersecting) next.add(id); else next.delete(id); }
      return next.size === current.size && [...next].every(id => current.has(id)) ? current : next;
    }), { rootMargin: "100% 0px" });
    sections.forEach(section => observer.observe(section));
    return () => observer.disconnect();
  }, [rowKey]);
  // Day tabs also list games known only from the schedule feed.
  const selected = visibleEvents.find((event) => event.id === selectedId) ?? rows.flatMap(row => row.events).find(event => event.id === selectedId);
  const confirmedChannels = selected ? (isOnAir(selected, now) ? availableEventChannels(selected, now) : selected.channels) : [];
  const possibleChannels = (selected?.possibleChannels ?? []).filter((ch, i, rows) => !confirmedChannels.some(match => match.id === ch.id) && rows.findIndex(other => other.id === ch.id) === i);
  const memoryKeys = selected ? channelMemoryKeys(selected) : [];
  const sourceChannels = selected ? sportsWatchChannels(selected, channelMemory, now) : [];
  const rememberedId = memoryKeys.map(key => channelMemory[key]).find(Boolean);
  // Multiview: up to four live games at once (each uses one connection of the subscription).
  const { closePlayer } = useAppPick("closePlayer");
  const [multiview, setMultiview] = useState<MultiviewTile[]>([]);
  const [multiviewOpen, setMultiviewOpen] = useState(false);
  const capacity = useMemo(() => typeof window === "undefined" ? 2 : multiviewCapacity({
    deviceMemory: (navigator as Navigator & { deviceMemory?: number }).deviceMemory, cores: navigator.hardwareConcurrency, width: window.innerWidth,
  }), []);
  const multiviewTileFor = (event: SportsGuideEvent, list: IptvChannel[]): MultiviewTile => ({
    key: `game:${event.id}`, title: event.title, channels: list.filter(ch => accessibleIds.has(ch.id)).slice(0, 5),
  });
  const multiviewCandidates = useMemo(() => multiviewOpen ? visibleEvents.filter(event => !isNetworkEvent(event) && isOnAir(event, now)).map(event =>
    multiviewTileFor(event, withRememberedFirst([...availableEventChannels(event, now), ...(event.possibleChannels ?? [])]
      .filter((ch, i, all) => all.findIndex(other => other.id === ch.id) === i), channelMemory, channelMemoryKeys(event)))).filter(tile => tile.channels.length > 0) : [],
  // eslint-disable-next-line react-hooks/exhaustive-deps
  [multiviewOpen, visibleEvents, now, channelMemory]);
  const addToMultiview = (tile: MultiviewTile) => {
    const result = addMultiviewTile(multiview, tile, capacity);
    if (result.kind === "added") setMultiview(result.tiles);
  };
  const openMultiview = (event: SportsGuideEvent) => {
    if (!premiumAllows("live", () => openMultiview(event))) return;
    closePlayer();
    addToMultiview(multiviewTileFor(event, sourceChannels));
    close();
    setMultiviewOpen(true);
  };
  // Plays the first; when it fails for good, the next one takes over (SportsLiveHost).
  const playInOrder = (event: SportsGuideEvent, list: IptvChannel[]) => {
    const queue = list.slice(0, 8);
    setSportsFailover(queue.length > 1 ? { eventId: event.id, title: event.title, channels: queue, tried: [] } : null,
      isNetworkEvent(event) ? null : event.fixture?.id ?? null);
    onPlay(queue[0]);
  };
  const playFromSheet = (event: SportsGuideEvent, ch: IptvChannel) => {
    const keys = channelMemoryKeys(event);
    if (keys.length) rememberChannel(keys, ch.id);
    close();
    playInOrder(event, [ch, ...sourceChannels.filter(other => other.id !== ch.id && accessibleIds.has(other.id))]);
  };
  // One click on a live match: its channel, or else the first playable stream of its add-ons.
  const [startingId, setStartingId] = useState<string | null>(null);
  const startRequest = useRef<AbortController | null>(null);
  useEffect(() => () => startRequest.current?.abort(), []);
  const openSheet = (event: SportsGuideEvent) => {
    // A match still looking for its stream must not start behind this window.
    startRequest.current?.abort(); setStartingId(null);
    setShowScore(false); setShowDetails(false); setSelectedId(event.id);
  };
  const startEvent = async (event: SportsGuideEvent) => {
    if (startingId === event.id) return;
    if (!premiumAllows("live", () => { void startEvent(event); })) return;
    startRequest.current?.abort();
    const controller = new AbortController(); startRequest.current = controller;
    setStartingId(null);
    const plan = sportsStartPlan(event, channelMemory, Date.now());
    const usable = (list: IptvChannel[]) => list.filter(ch => accessibleIds.has(ch.id));
    const sure = usable(plan.sure), likely = usable(plan.likely);
    if (sure.length) { playInOrder(event, [...sure, ...likely]); return; }
    if (plan.addons.length) {
      setStartingId(event.id);
      for (const source of plan.addons) {
        const streams = await resolveSportsAddon(source, addons, controller.signal).then(list => list.filter(isPlayableSportsStream), () => []);
        if (controller.signal.aborted) return;
        if (!streams.length) continue;
        setStartingId(null);
        playInOrder(event, [...streams.slice(0, 5).map((stream, index) => sportsAddonChannel(source, stream, index)), ...likely]);
        return;
      }
      setStartingId(null);
    }
    if (likely.length) playInOrder(event, likely);
    // Nothing the browser can play by itself: show what there is.
    else openSheet(event);
  };
  const close = () => { dialog.current?.close(); setSelectedId(null); origin.current?.focus({ preventScroll: true }); };
  useEffect(() => {
    if (!selectedId || dialog.current?.open) return;
    dialog.current?.showModal();
    // Virtual rows appear after ResizeObserver measures the opened dialog.
    const observer = new MutationObserver(() => focusFirst());
    const focusFirst = () => {
      const first = dialog.current?.querySelector<HTMLButtonElement>(".tv-event-source:not(:disabled), .tv-addon-source button:not(:disabled)");
      if (first) { first.focus({ preventScroll: true }); observer.disconnect(); }
      return Boolean(first);
    };
    if (!focusFirst() && dialog.current) observer.observe(dialog.current, { childList: true, subtree: true });
    // Nothing playable yet (an upcoming event): start on Close rather than nowhere.
    const fallback = window.setTimeout(() => {
      if (!dialog.current?.contains(document.activeElement) || document.activeElement === dialog.current) dialog.current?.querySelector<HTMLButtonElement>("header button")?.focus({ preventScroll: true });
    }, 400);
    return () => { observer.disconnect(); window.clearTimeout(fallback); };
  }, [selectedId]);
  const stamp = (event: SportsGuideEvent) => {
    if (isFinished(event)) return translateUi("Finished");
    if (isConfirmedLive(event, now) || (event.channelOnly && !isNetworkEvent(event) && isOnAir(event, now))) return "LIVE";
    if (isOnAir(event, now)) return isNetworkEvent(event) ? null : "ON AIR";
    const date = new Date(event.programme.startUtcMillis);
    const today = new Date(now), tomorrow = new Date(now); tomorrow.setDate(tomorrow.getDate() + 1);
    const day = date.toDateString() === today.toDateString() ? translateUi("Today") : date.toDateString() === tomorrow.toDateString() ? translateUi("Tomorrow") : new Intl.DateTimeFormat(uiLocales(), { weekday: "short", day: "numeric", month: "short" }).format(date);
    return `${day} ${new Intl.DateTimeFormat(uiLocales(), { hour: "numeric", minute: "2-digit", ...(clockFormat ? { hour12: clockFormat === "12h" } : {}) }).format(date)}`;
  };
  /** Where a click plays it: the channel or add-on, and how many more there are. */
  const playsOn = (event: SportsGuideEvent) => {
    if (isNetworkEvent(event)) return String(event.channels.length);
    if (!isOnAir(event, now)) return "";
    const plan = sportsStartPlan(event, channelMemory, now);
    const names = [...plan.sure.map(channelListName), ...plan.addons.map(source => source.addonName), ...plan.likely.map(channelListName)];
    return names.length > 1 ? `${names[0]} +${names.length - 1}` : names[0] ?? "";
  };
  return <section ref={root} className="tv-sports" aria-label={translateUi("Sports")}>
    <h2>{translateUi("Sports")}</h2>
    {(rows.length > 0 || visibleEvents.length > 0 || dayOffset !== null || filter !== "all") && <div className="tv-sports-chips">
      <div className="tv-sports-chip-row" role="tablist" aria-label={translateUi("Days")}>
        {[null, ...SPORTS_COMING_DAYS, ...(showPast ? SPORTS_PAST_DAYS : [])].map(offset => {
          const label = offset === null ? translateUi("Overview") : offset === 0 ? translateUi("Today") : offset === 1 ? translateUi("Tomorrow") : offset === -1 ? translateUi("Yesterday")
            : new Intl.DateTimeFormat(uiLocales(), { weekday: "short", day: "numeric" }).format(new Date(localDayStart(now, offset)));
          return <button type="button" role="tab" key={offset ?? "overview"} aria-selected={dayOffset === offset} className={`tv-sports-chip${dayOffset === offset ? " is-selected" : ""}`}
            onKeyDown={chipKeys} onClick={() => { setDayOffset(offset); setFocusedOrder(null); }}>{label}</button>;
        })}
        {!showPast && <button type="button" className="tv-sports-chip" onKeyDown={chipKeys} onClick={() => { setShowPast(true); setDayOffset(-1); setFocusedOrder(null); }}>{translateUi("Earlier")}</button>}
      </div>
      <div className="tv-sports-chip-row" role="tablist" aria-label={translateUi("Filter")}>
        {multiview.length > 0 && <button type="button" className="tv-sports-chip" onKeyDown={chipKeys} onClick={() => { closePlayer(); setMultiviewOpen(true); }}>
          <LayoutGrid size={14} /> {translateUi("Multiview")} ({multiview.length})</button>}
        {[["all", translateUi("All sports")], ["live", translateUi("Live now")], ...filterSports.map(sport => [sport.id, translateUi(sport.title)])].map(([id, label]) =>
          <button type="button" role="tab" key={id} aria-selected={filter === id} className={`tv-sports-chip${filter === id ? " is-selected" : ""}`}
            onKeyDown={chipKeys} onClick={() => { setFilter(id); setFocusedOrder(null); }}>{label}</button>)}
      </div>
    </div>}
    {!rows.length && (dayOffset !== null || filter !== "all") && <p className="tv-sports-none" role="status">{dayLoading || loading ? translateUi("Loading fixtures…") : translateUi("No games for this day and filter.")}</p>}
    {!rows.length && dayOffset === null && filter === "all" && <div className="tv-sports-empty" role="status"><Trophy size={32} /><p>{loading || metadataLoading || addonLoading || sourcesLoading ? translateUi("Reading sports schedule") : failed ? translateUi("Schedule unavailable") : translateUi("No sources found yet.")}</p>
      {!loading && !metadataLoading && !addonLoading && !sourcesLoading && <div className="tv-sports-empty-actions">
        <button type="button" className="secondary" onClick={() => setRetry(value => value + 1)}><RefreshCw size={18} />{translateUi("Retry")}</button>
        <button type="button" className="secondary" onClick={() => onAddSource("iptv")}><Tv size={18} />{translateUi("Add IPTV")}</button>
        <button type="button" className="secondary" onClick={() => onAddSource("addons")}><Puzzle size={18} />{translateUi("Add an addon")}</button></div>}</div>}
    {rows.map((row, rowIndex) => <section className="tv-sports-section" key={row.id} data-row={row.id} aria-label={translateUi(row.title)}>
      <div className="tv-sports-row-heading"><h3>{translateUi(row.title)}</h3></div>
      <div className="tv-sports-row" onScroll={e => {
        const element = e.currentTarget;
        if (element.scrollWidth - element.clientWidth - Math.abs(element.scrollLeft) < 600 && (rowLimits[row.id] ?? 16) < row.events.length)
          setRowLimits(current => ({ ...current, [row.id]: Math.min(row.events.length, (current[row.id] ?? 16) + 12) }));
      }}>{row.events.slice(0, rowLimits[row.id] ?? 16).map((event, index) => {
        const starts = startsOnClick(event, now);
        return <SportsEventCard key={event.id} event={event} now={now} stamp={stamp(event)} playsOn={playsOn(event)} starts={starts} starting={startingId === event.id}
          compact={!isIllustrated(event, failedArtwork)} showArtwork={nearRows.has(row.id) || rowIndex < 2} reminded={isReminded(reminders, event.id)}
          onArtworkUnavailable={() => setFailedArtwork(current => current.has(event.id) ? current : new Set([...current, event.id]))}
          onPress={() => { if (startsOnClick(event, Date.now())) void startEvent(event); else openSheet(event); }}
          onOptions={() => openSheet(event)}
          onFocus={card => {
            origin.current = card;
            // Keep the row in place under a remote or keyboard; with a mouse new live matches may move in.
            if (focusedOrder?.row !== row.id && card.matches(":focus-visible")) setFocusedOrder({ row: row.id, ids: row.events.map(e => e.id) });
            if (index >= (rowLimits[row.id] ?? 16) - 3 && (rowLimits[row.id] ?? 16) < row.events.length)
              setRowLimits(current => ({ ...current, [row.id]: Math.min(row.events.length, (current[row.id] ?? 16) + 12) }));
          }}
          onMove={(key) => {
            if (!["ArrowLeft", "ArrowRight", "ArrowUp", "ArrowDown"].includes(key.key)) return;
            key.preventDefault(); key.stopPropagation();
            const rtl = getComputedStyle(key.currentTarget).direction === "rtl";
            const backward = key.key === (rtl ? "ArrowRight" : "ArrowLeft");
            const horizontal = key.key === "ArrowLeft" || key.key === "ArrowRight";
            const nextRow = horizontal ? rowIndex : rowIndex + (key.key === "ArrowUp" ? -1 : 1);
            if (nextRow < 0) {
              const chip = root.current?.querySelector<HTMLButtonElement>(".tv-sports-chip-row:last-child .is-selected");
              chip?.focus({ preventScroll: true }); chip?.scrollIntoView({ block: "center", inline: "nearest" });
              return;
            }
            const section = root.current?.querySelectorAll(".tv-sports-row")[nextRow];
            const cards = section?.querySelectorAll<HTMLButtonElement>(".tv-event-card");
            const nextIndex = horizontal ? index + (backward ? -1 : 1) : Math.min(index, (cards?.length ?? 1) - 1);
            const next = cards?.[nextIndex];
            next?.focus({ preventScroll: true });
            next?.scrollIntoView({ block: horizontal ? "nearest" : "center", inline: "nearest", behavior: "instant" });
          }} />;
      })}</div>
    </section>)}
    <dialog ref={dialog} className="tv-event-picker" style={{ "--source-count": Math.max(1, sourceChannels.length) } as CSSProperties}
      onCancel={(event) => { event.preventDefault(); close(); }} onClick={(event) => { if (event.target === event.currentTarget) close(); }}
      // TV Back arrives as a synthetic Escape, which never fires "cancel".
      onKeyDown={(event) => { if (event.key === "Escape") { event.preventDefault(); event.stopPropagation(); close(); }
        // OK is still held from opening this window: that must not press what is focused now.
        else if (event.key === "Enter" && event.repeat) event.preventDefault(); }}>
      <header>{selected && !failedArtwork.has(selected.id) && (selected.artwork || selected.teamArtwork) && <div className="tv-event-picker-art"><EventArtwork event={selected} /></div>}<div><p>{selected ? `${stamp(selected)} · ${guideSports.find(s => s.id === selected.sportId)!.title}` : translateUi("This event is no longer in the available guide.")}</p><h2>{selected?.title ?? translateUi("Schedule changed")}</h2></div><button type="button" onClick={close} aria-label={translateUi("Close")}><X /></button></header>
      {selected?.fixture && <div className="tv-event-details"><span>{[selected.competition, selected.fixture.venue, selected.fixture.round ? `Round ${selected.fixture.round}` : undefined].filter(Boolean).join(" · ")}</span>
        {selected.fixture.homeScore !== undefined && selected.fixture.awayScore !== undefined && (isConfirmedLive(selected, now) || isFinished(selected)) && <button type="button" className="secondary" onClick={() => setShowScore(value => !value)}>{showScore ? `${selected.fixture.homeScore} : ${selected.fixture.awayScore}` : translateUi("Show score")}</button>}
        <span className="tv-event-tabs" role="group">
          <button type="button" className={`secondary${showDetails ? "" : " is-on"}`} aria-pressed={!showDetails} onClick={() => setShowDetails(false)}>{translateUi("Channels")}</button>
          <button type="button" className={`secondary${showDetails ? " is-on" : ""}`} aria-pressed={showDetails} onClick={() => setShowDetails(true)}>{translateUi("Game info")}</button>
        </span></div>}
      {selected && !isNetworkEvent(selected) && <SportsEventActions event={selected} now={now} reminded={isReminded(reminders, selected.id)} followed={new Set(follows.map(followKey))}
        onToggleReminder={on => updateReminders(current => withReminder(current, selected, on))} onToggleFollow={onToggleFollow}
        canAlert={!isFinished(selected) && followsTeam(selected, follows)} scoreAlerts={scoreAlerts} onToggleScoreAlerts={setScoreAlerts} />}
      {selected && !isNetworkEvent(selected) && isOnAir(selected, now) && sourceChannels.some(ch => accessibleIds.has(ch.id)) && <div className="tv-event-actions">
        <button type="button" className="tv-event-action" onClick={() => openMultiview(selected)}><LayoutGrid size={18} />{translateUi("Watch in multiview")}</button></div>}
      {selected?.fixture && showDetails ? <SportsGameInfo key={selected.fixture.id} fixtureId={selected.fixture.id} teams={eventTeams(selected)} showScore={showScore}
        spoilerSensitive={isFinished(selected) || isConfirmedLive(selected, now)} /> : <>
      <h3>{selected?.addonSources?.length ? translateUi("Sources") : selected && isOnAir(selected, now) ? translateUi("Channels") : translateUi("Scheduled channels")}<span>{selected ? sportsChannelSummary(selected, now) : translateUi("No channels")}</span></h3>
      {!sourceChannels.length && !selected?.addonSources?.length && <p className="tv-event-no-channels">{translateUi("No sources found yet.")}</p>}
      {sourceChannels.length > 0 && <VirtualList items={sourceChannels} estimate={72} itemKey={(ch) => ch.id} label={translateUi("Available channels")} renderItem={(ch) =>
        <button type="button" className="tv-event-source" disabled={!selected || !isOnAir(selected, now)} onClick={() => {
          if (selected && accessibleIds.has(ch.id) && isOnAir(selected, Date.now()) && (availableEventChannels(selected, Date.now()).some(channel => channel.id === ch.id) || possibleChannels.some(channel => channel.id === ch.id))) playFromSheet(selected, ch);
        }}><span className="tv-source-logo-fallback"><ChannelLogo channel={ch} size={28} /></span><span><strong>{ch.name}</strong><small>{providerNames[channelPlaylistId(ch.id)] || ch.group}{ch.id === rememberedId && sourceChannels.length > 1 ? translateUi(" · Last used") : selected && isNetworkEvent(selected) ? translateUi(" · League network") : possibleChannels.some(candidate => candidate.id === ch.id) ? translateUi(" · Possible broadcast") : translateUi(" · Guide match")}</small></span>{ch.qualityLabel && <em>{ch.qualityLabel}</em>}{ch.language && <em>{ch.language.toUpperCase()}</em>}<ChevronRight className="tv-source-arrow" size={22} /><Play className="tv-source-play" size={22} /></button>} />}
      {selected?.addonSources?.map(source => <AddonSourceRow key={`${selected.id}:${source.key}`} event={source} addons={addons} canPlay={isOnAir(selected, now) && (source.startsAt === undefined || source.startsAt <= now)} onPlay={stream => {
        if (!addons.some(a => a.enabled !== false && a.manifestUrl === source.installation)) return;
        if (stream.external) { if (premiumAllows("external")) window.open(stream.url, "_blank", "noopener,noreferrer"); }
        else onPlay(sportsAddonChannel(source, stream));
        close();
      }} />)}
      </>}
    </dialog>
    {multiviewOpen && multiview.length > 0 && <MultiviewOverlay tiles={multiview} capacity={capacity} candidates={multiviewCandidates}
      onAdd={addToMultiview}
      onRemove={index => setMultiview(current => { const next = current.filter((_, i) => i !== index); if (!next.length) setMultiviewOpen(false); return next; })}
      onFullscreen={channel => { setMultiviewOpen(false); onPlay(channel); }}
      onClose={() => setMultiviewOpen(false)} />}
  </section>;
}

/**
 * The game page beyond its channels: score per period, form, earlier meetings
 * and the table. For a live or finished game the period scores and the table
 * stay hidden until Show score; form and meetings never include this game.
 */
function SportsGameInfo({ fixtureId, teams, showScore, spoilerSensitive }: { fixtureId: string; teams: string[]; showScore: boolean; spoilerSensitive: boolean }) {
  const translateUi = useTranslation();
  const [details, setDetails] = useState<SportsGameDetails | null | undefined>(undefined);
  useEffect(() => {
    let active = true;
    void loadSportsGame(fixtureId).then(payload => { if (active) setDetails(parseSportsGameDetails(payload)); });
    return () => { active = false; };
  }, [fixtureId]);
  if (details === undefined) return <p className="tv-game-info-note" role="status">{translateUi("Loading game details…")}</p>;
  if (!details || gameDetailsEmpty(details)) return <p className="tv-game-info-note">{translateUi("No more details for this game yet.")}</p>;
  const hidden = spoilerSensitive && !showScore;
  const [home, away] = teams;
  const hiddenNote = <p className="tv-game-info-note">{translateUi("Hidden until you tap Show score.")}</p>;
  return <div className="tv-game-info" tabIndex={0} aria-label={translateUi("Game info")}>
    {details.periods.length > 0 && <section><h4>{translateUi("Score per period")}</h4>{hidden ? hiddenNote :
      <table><thead><tr><th />{details.periods.map((p, i) => <th key={i}>{p.label}</th>)}</tr></thead>
        <tbody><tr><th scope="row">{home}</th>{details.periods.map((p, i) => <td key={i}>{p.home}</td>)}</tr>
          <tr><th scope="row">{away}</th>{details.periods.map((p, i) => <td key={i}>{p.away}</td>)}</tr></tbody></table>}</section>}
    {(details.homeForm.length > 0 || details.awayForm.length > 0) && <section><h4>{translateUi("Form")}</h4>
      {([[home, details.homeForm], [away, details.awayForm]] as const).filter(([team, form]) => team && form.length).map(([team, form]) =>
        <p className="tv-game-form" key={team}><span>{team}</span>{form.map((r, i) => <b key={i} className={`is-${r.toLowerCase()}`}>{r}</b>)}</p>)}</section>}
    {details.headToHead.length > 0 && <section><h4>{translateUi("Head to head")}</h4>
      {details.headToHead.map((m, i) => <p className="tv-game-h2h" key={i}><small>{m.date}</small><span>{m.homeTeam} {m.homeScore} – {m.awayScore} {m.awayTeam}</span></p>)}</section>}
    {details.standings.length > 0 && <section><h4>{[translateUi("Standings"), details.standingsTitle].filter(Boolean).join(" · ")}</h4>{hidden ? hiddenNote :
      <table className="tv-game-table"><thead><tr><th>#</th><th /><th>P</th><th>W</th><th>D</th><th>L</th><th>+/-</th><th>Pts</th></tr></thead>
        <tbody>{standingsAround(details.standings).map(row => <tr key={`${row.rank}-${row.team}`} className={row.highlight ? "is-highlight" : undefined}>
          <td>{row.rank}</td><th scope="row">{row.team}</th>{[row.played, row.won, row.drawn, row.lost, row.difference, row.points].map((v, i) => <td key={i}>{v ?? "–"}</td>)}</tr>)}</tbody></table>}</section>}
  </div>;
}

/** A tip, locked teaser or settings link an add-on lists between its streams: readable, not something to play. */
function SportsStreamNotice({ stream }: { stream: SportsAddonStream }) {
  return <p className="tv-event-notice"><strong>{stream.name}</strong>{stream.description && <small>{stream.description}</small>}</p>;
}

function AddonSourceRow({ event, addons, canPlay, onPlay }: { event: SportsAddonEvent; addons: InstalledAddon[]; canPlay: boolean; onPlay: (stream: SportsAddonStream) => void }) {
  const translateUi = useTranslation();
  const [sources, setSources] = useState<SportsAddonStream[] | null>(null);
  const [loading, setLoading] = useState(false);
  const request = useRef<AbortController | null>(null);
  useEffect(() => () => request.current?.abort(), []);
  const load = async () => {
    request.current?.abort();
    const controller = new AbortController(); request.current = controller;
    setLoading(true);
    try { const result = await resolveSportsAddon(event, addons, controller.signal); if (!controller.signal.aborted) setSources(result); }
    catch { if (!controller.signal.aborted) setSources([]); }
    finally { if (!controller.signal.aborted) setLoading(false); }
  };
  return <div>
    <button type="button" className="tv-event-source" aria-busy={loading} onClick={() => { if (!loading) void load(); }}>
      <Tv size={24} /><span><strong>{event.addonName}</strong><small>{loading ? translateUi("Loading…") : sources?.length === 0 ? `${translateUi("No sources found yet.")} ${translateUi("Retry")}` : translateUi("Addons")}</small></span><ChevronRight size={22} />
    </button>
    {sources?.map((stream, i) => !stream.external && !isPlayableSportsStream(stream) ? <SportsStreamNotice key={i} stream={stream} /> : <button type="button" className="tv-event-source" key={i} disabled={loading || !canPlay && !stream.external} onClick={() => onPlay(stream)}>
      {stream.external ? <ExternalLink size={20} /> : <Play size={20} />}<span><strong>{stream.name}</strong><small>{[event.addonName, stream.description].filter(Boolean).join(" · ")}</small></span>
    </button>)}
  </div>;
}
