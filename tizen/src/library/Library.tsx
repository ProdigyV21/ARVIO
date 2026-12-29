// The Library (Android's WatchlistScreen.kt): watchlists, own lists, home servers and the calendar.
// One element holds the focus; the page paints where it is.
import { useEffect, useLayoutEffect, useMemo, useRef, useState, type ReactNode } from "react";
import type { LibrarySort } from "@/lib/librarySort";
import { useAppPick } from "@/lib/store";
import type { MediaItem, MediaType } from "@/lib/types";
import { requestPlayOnOpen } from "@/lib/playIntent";
import { requestSettings } from "@/lib/sourceSetup";
import { useKidsFilter } from "@/lib/useKids";
import { weTrakrClient } from "@/lib/wetrakr";
import { Month } from "~/calendar/Month";
import { FilterSheet } from "~/calendar/Sheets";
import { Upcoming, type PaneHandle } from "~/calendar/Upcoming";
import { useCalendar } from "~/calendar/useCalendar";
import type { Release } from "~/calendar/agenda";
import { CollectionBackdrop, CollectionSpotlight, usePreview } from "~/collections/Spotlight";
import { CardGrid } from "~/ui/CardGrid";
import { F, focusElement, focusRoot, useKeys } from "~/ui/focus";
import { reveal } from "~/ui/Glide";
import type { IconName } from "~/ui/icons";
import { Icon, Img, sized, Spinner, useAccent, useStable, useT } from "~/ui/kit";
import { MediaCard, useKindDate } from "~/ui/MediaCard";
import { HOLD_STEP_MS } from "~/ui/motion";
import { nav, useNav, usePage } from "~/ui/nav";
import { isLight } from "~/ui/Oled";
import { TextModal } from "~/ui/TextModal";
import { toast } from "~/ui/Toast";
import { focusBar } from "~/ui/TopBar";
import { Drawer } from "./Drawer";
import { arrange, columnsFor, MINE, SECTIONS, type Section, type Source } from "./model";
import { coverOf, extendShelf, openLibrary, openShelf, shelfKey, sourcesIn, useLibrary, type Want } from "./state";

type Zone = "tabs" | "back" | "sources" | "categories" | "grid" | "retry" | "button" | "calendar";
/** Where the page was, for a visit to another page and back. */
interface View { section: Section; opened: string | null; chosen: Partial<Record<Section, string>>; category: string | null; query: string; sort: LibrarySort; type: MediaType | null }
const START: View = { section: "watchlists", opened: null, chosen: {}, category: null, query: "", sort: "added", type: null };
let kept: { profile: string; view: View; cards: Record<string, number>; scrolls: Record<string, { current: number }> } | null = null;

const WIDTH = 1816, GAP = 24;

/** A small flat button whose focus is painted (OledControl). */
const Pill = ({ label, on, chosen = false, compact = false, icon, trailing, wide }: { label: string; on: boolean; chosen?: boolean; compact?: boolean; icon?: IconName; trailing?: IconName; wide?: number }) =>
  <span data-t="" className={`oled ${chosen ? "is-chosen" : ""} ${compact ? "is-compact" : ""} ${on ? "is-on" : ""}`} style={wide ? { maxWidth: wide * 2 } : undefined}>
    {label === "⌕" ? <Icon name="search" size={20} /> : <>{icon && <Icon name={icon} size={18} />}<b>{label}</b>{trailing && <Icon name={trailing} size={16} />}</>}
  </span>;

/** A row of chips that starts at the left and scrolls no further than the chosen one needs. */
function Chips({ zone, at, children }: { zone: Zone; at: number; children: ReactNode }) {
  const box = useRef<HTMLDivElement>(null), line = useRef<HTMLDivElement>(null), scroll = useRef(0);
  useLayoutEffect(() => {
    const row = line.current!, chip = row.children[at] as HTMLElement | undefined, view = box.current!.clientWidth;
    if (chip) scroll.current = Math.max(0, Math.min(Math.max(0, row.scrollWidth - view), reveal(scroll.current, chip.offsetLeft, chip.offsetLeft + chip.offsetWidth, view)));
    row.style.transform = `translate3d(${-scroll.current}px,0,0)`;
  });
  return <div ref={box} className="lib-chips" data-zone={zone}><div ref={line} className="lib-chips-in">{children}</div></div>;
}

function ListCard({ source, focused }: { source: Source; focused: boolean }) {
  const t = useT();
  const [cover, setCover] = useState<string | null>(null);
  useEffect(() => { let active = true; void coverOf(source).then((url) => { if (active) setCover(url); }); return () => { active = false; }; }, [source]);
  return <div className={`lib-list ${focused ? "is-on" : ""}`}>
    <i />
    <div className="lib-list-art">{cover && <Img src={sized(cover, 590, "backdrop")} className="cover" />}</div>
    <div className="lib-list-text"><b>{t(source.title)}</b><span>{source.subtitle ?? t("Personal list")}</span></div>
  </div>;
}

export function Library({ hidden }: { hidden: boolean }) {
  const t = useT(), accent = useAccent(), kindDate = useKindDate();
  const { settings, activeProfile, addons, catalogConfigs, watchlist, traktConnected, traktReconnect, mdblistConnected, simklConnected, toggleWatchlist, openDetails } = useAppPick(
    "settings", "activeProfile", "addons", "catalogConfigs", "watchlist", "traktConnected", "traktReconnect", "mdblistConnected", "simklConnected", "toggleWatchlist", "openDetails");
  const { bar, barFocused } = useNav();
  const [, go] = usePage();
  const kids = useKidsFilter();
  const profile = activeProfile?.id ?? "local", wetrakr = weTrakrClient.isConnected;
  useLayoutEffect(() => { openLibrary({ profile, settings, addons, catalogs: catalogConfigs, trakt: traktConnected, traktReconnect, mdblist: mdblistConnected, simkl: simklConnected, wetrakr, mine: watchlist }); },
    [profile, settings, addons, catalogConfigs, traktConnected, traktReconnect, mdblistConnected, simklConnected, wetrakr, watchlist]);
  const library = useLibrary();

  if (kept?.profile !== profile) kept = { profile, view: START, cards: {}, scrolls: {} };
  const aimed = nav.get().libraryAt;
  if (aimed) kept.view = { ...START, section: aimed };
  useEffect(() => nav.aimLibrary(null), []);
  const memory = kept;
  const [view, setViewNow] = useState(memory.view);
  const setView = (patch: Partial<View>) => setViewNow((old) => { const next = { ...old, ...patch }; memory.view = next; return next; });
  const { section, query, sort, type } = view;
  const [spot, setSpot] = useState<{ zone: Zone; tab: number; at: number }>({ zone: "tabs", tab: SECTIONS.findIndex((entry) => entry.id === view.section), at: 0 });
  /** Another filter must not pull the focus out of the row above. */
  const filtered = useRef(false);
  const [drawer, setDrawer] = useState(false), [typing, setTyping] = useState(false);
  const [, renew] = useState(0);

  const sources = useMemo(() => sourcesIn(section, catalogConfigs), [section, catalogConfigs, library]);
  const overview = section === "lists" && !view.opened, calendar = section === "calendar", servers = section === "servers";
  const source: Source | null = section === "watchlists" ? sources.find((entry) => entry.id === view.chosen.watchlists) ?? MINE
    : section === "lists" ? sources.find((entry) => entry.id === view.opened) ?? null : sources.find((entry) => entry.id === view.chosen.servers) ?? sources[0] ?? null;
  // Servers are asked once someone stops typing.
  const want: Want | null = source && { source, sort, query, category: source.kind === "iptv" ? view.category : null };
  const wanted = want ? shelfKey(want) : "";
  const shelf = want ? library.shelves[wanted] : undefined;
  useEffect(() => { if (want && !hidden) void openShelf(want); /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [wanted, hidden, Boolean(shelf)]);
  const mine = source?.kind === "mine";
  const raw = mine ? watchlist : shelf?.items;
  const items = useMemo(() => {
    const all = kids.filter(raw ?? []);
    return servers ? all.filter((item) => !type || item.mediaType === type) : arrange(all, { query, type, sort, mine });
  }, [raw, kids, servers, type, query, sort, mine]);
  const lists = useMemo(() => overview ? sources.filter((entry) => entry.title.toLowerCase().includes(query.toLowerCase())) : [], [overview, sources, query]);
  const loading = !mine && !overview && (servers && !library.asked && !source ? true : Boolean(source) && (!shelf || shelf.loading));
  const error = shelf?.error ?? null, more = Boolean(shelf?.more), adding = Boolean(shelf?.adding);

  const poster = settings.cardLayoutMode === "poster";
  const columns = columnsFor(poster, overview), width = (WIDTH - GAP * (columns - 1)) / columns;
  const scope = overview ? "lists" : `${section}:${wanted}:${query}:${sort}:${type ?? ""}`;
  const scroll = memory.scrolls[scope] ??= { current: 0 };
  const count = overview ? lists.length : items.length;
  const card = Math.max(0, Math.min(memory.cards[scope] ?? 0, count - 1));
  const setCard = (at: number) => { memory.cards[scope] = at; renew((n) => n + 1); };
  const agenda = useCalendar(calendar), pane = useRef<PaneHandle>(null);
  const [coming, setComing] = useState<MediaItem | null>(null), [filtering, setFiltering] = useState(false);
  const preview = usePreview(calendar ? coming : overview || !items.length ? null : items[card], scope);

  // ---- The rows above the cards
  type Control = { id: "clear" | "search" | "new" | "filters" | "upcoming" | "month" | "filter"; node: (on: boolean) => ReactNode };
  const calendarPill = (id: "upcoming" | "month" | "filter", label: string, chosen: boolean): Control => ({ id, node: (on) => <span key={id} data-t="" className={`cal-pill ${chosen ? "is-chosen" : ""} ${on ? "is-on" : ""}`}>{t(label)}</span> });
  const controls: Control[] = calendar ? [calendarPill("upcoming", "Coming up", agenda.view === "upcoming"), calendarPill("month", "Month", agenda.view === "month"), calendarPill("filter", "Filter", agenda.filtered)] : [
    ...(query ? [{ id: "clear" as const, node: (on: boolean) => <Pill key="clear" label={`"${query}"`} chosen trailing="close" wide={220} on={on} /> }] : []),
    { id: "search", node: (on) => <Pill key="search" label="⌕" on={on} /> },
    ...(overview ? [{ id: "new" as const, node: (on: boolean) => <Pill key="new" label={`+ ${t("New list")}`} on={on} /> }] : []),
    { id: "filters", node: (on) => <Pill key="filters" label={t("Filters")} on={on} /> }
  ];
  const showSources = !overview && !calendar && !view.opened && (sources.length > 1 || (servers && sources.length > 0));
  const chips = showSources ? [...sources, ...(servers ? [null] : [])] : [];
  const categories = servers && source?.kind === "iptv" ? library.categories[source.id] ?? [] : [];
  const nothing = !calendar && !loading && count === 0;
  const offline = nothing && servers && !sources.length && !error;
  const button = overview && nothing ? (query ? t("Clear search") : `+ ${t("New list")}`) : offline ? t("Connect server") : nothing && error ? t("Retry") : null;
  const retry = !overview && count > 0 && Boolean(error);

  const zones: Zone[] = ["tabs", ...(view.opened ? ["back" as const] : []), ...(chips.length ? ["sources" as const] : []), ...(categories.length ? ["categories" as const] : []),
    ...(count ? ["grid" as const] : []), ...(retry ? ["retry" as const] : []), ...(button ? ["button" as const] : []), ...(calendar ? ["calendar" as const] : [])];
  const zone: Zone = zones.includes(spot.zone) ? spot.zone : spot.zone === "grid" || spot.zone === "button" || spot.zone === "retry" ? count ? "grid" : button ? "button" : view.opened ? "back" : "tabs" : "tabs";
  const lengths: Partial<Record<Zone, number>> = { tabs: SECTIONS.length + controls.length, sources: chips.length, categories: categories.length + 1 };
  const at = zone === "tabs" ? Math.min(spot.tab, SECTIONS.length + controls.length - 1) : Math.min(spot.at, (lengths[zone] ?? 1) - 1);

  const live = !hidden && !barFocused;
  const on = (name: Zone, index = 0) => live && zone === name && (name === "grid" ? card : at) === index;

  // More of a list, before its end comes in sight.
  useEffect(() => { if (want && !hidden && more && !adding && !loading && !error && (items.length === 0 || card + columns * 2 >= items.length - 16)) void extendShelf(want); });

  const holder = useRef<HTMLDivElement>(null), page = useRef<HTMLDivElement>(null), held = useRef(false), last = useRef(0);
  const focusPage = useStable(() => focusElement(holder.current));
  useEffect(() => { if (!hidden && !drawer && !typing && !filtering && focusRoot() === document.body && !barFocused) focusPage(); /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [hidden, drawer, typing, filtering]);

  // ---- Moving
  const step = (repeat: boolean, change: () => void) => {
    const now = performance.now();
    if (repeat && now - last.current < HOLD_STEP_MS - 10) return;
    held.current = repeat;
    last.current = now;
    change();
  };
  const rowOf = (name: Zone) => Array.from(page.current!.querySelectorAll<HTMLElement>(`[data-zone="${name}"] [data-t]`));
  const place = () => { const element = zone === "grid" ? page.current!.querySelector(".is-here") : rowOf(zone)[at]; return element?.getBoundingClientRect() ?? null; };
  /** The item of a row that is nearest to where the focus comes from. */
  const nearest = (name: Zone, from: DOMRect | null) => {
    let best = 0, least = Infinity;
    rowOf(name).forEach((element, index) => {
      const box = element.getBoundingClientRect(), gap = from ? Math.max(0, box.left - from.right, from.left - box.right) * 10 + Math.abs(box.left + box.right - from.left - from.right) / 2 : index;
      if (gap < least) { least = gap; best = index; }
    });
    return best;
  };
  const enter = (name: Zone, from: DOMRect | null) => {
    if (name === "tabs") {
      const target = nearest("tabs", from);
      // Up comes back to the open section, not to the tab that happens to be above.
      setSpot({ zone: "tabs", tab: target < SECTIONS.length ? SECTIONS.findIndex((entry) => entry.id === section) : target, at: 0 });
      nav.showBar();
    } else if (name === "grid") {
      if (from && zone !== "retry") { const column = Math.max(0, Math.min(columns - 1, Math.floor(((from.left + from.right) / 2 - 52) / (width + GAP)))); if (Math.floor(card / columns) === 0) setCard(Math.min(count - 1, column)); }
      setSpot((old) => ({ ...old, zone: "grid" }));
    } else setSpot((old) => ({ ...old, zone: name, at: nearest(name, from) }));
  };
  const toTab = (next: Section) => { setSpot({ zone: "tabs", tab: SECTIONS.findIndex((entry) => entry.id === next), at: 0 }); nav.showBar(); };
  const settingsAt = (name: string) => { requestSettings(name); nav.aimSettings(name); go("settings"); };
  const refresh = () => { if (want) void openShelf(want, true); };
  const closeList = () => { setView({ opened: null, query: "" }); setSpot((old) => ({ ...old, zone: "grid" })); };
  const remove = (item: MediaItem) => { void toggleWatchlist(item).then(() => toast(t("Removed from watchlist"), "success"), () => toast(t("Failed to remove from watchlist"), "error")); };

  const press = () => {
    if (zone === "tabs") {
      if (at < SECTIONS.length) { const next = SECTIONS[at].id; filtered.current = false; if (next !== section || view.opened) setView({ section: next, opened: null, query: "", type: null, chosen: { ...view.chosen, watchlists: undefined } }); return; }
      const control = controls[at - SECTIONS.length].id;
      if (control === "clear") { setView({ query: "" }); setSpot((old) => ({ ...old, tab: SECTIONS.length })); }
      else if (control === "search") setTyping(true);
      else if (control === "filter") { filtered.current = true; setFiltering(true); }
      else if (control === "upcoming" || control === "month") { filtered.current = false; agenda.choose({ view: control }); }
      else if (control === "new") settingsAt("catalogs");
      else setDrawer(true);
    } else if (zone === "back") closeList();
    else if (zone === "sources") { const next = chips[at]; if (!next) settingsAt("home_server"); else setView({ chosen: { ...view.chosen, [section]: next.id }, category: null }); }
    else if (zone === "categories") setView({ category: at === 0 ? null : categories[at - 1].id });
    else if (zone === "retry") refresh();
    else if (zone === "button") { if (!overview) { if (offline) settingsAt("home_server"); else refresh(); } else if (query) setView({ query: "" }); else settingsAt("catalogs"); }
    else if (overview) { const list = lists[card]; if (list) setView({ opened: list.id, query: "" }); }
    else if (items[card]) void openDetails(items[card]);
  };

  useKeys((event) => {
    const { key, repeat } = event;
    if (focusRoot() !== document.body) return false;
    if (barFocused) { if (key === "down") { focusPage(); toTab(section); return true; } return false; }
    if (key === "back") { if (!view.opened) return false; closeList(); return true; }
    if (zone === "calendar") return pane.current?.key(event) ?? false;
    if (key === "ok") { press(); return true; }
    if (key === "okLong") { if (zone === "grid" && mine && items[card]) { remove(items[card]); return true; } return false; }
    if (key !== "up" && key !== "down" && key !== "left" && key !== "right") return false;
    const index = zones.indexOf(zone);
    if (zone === "grid") {
      if (key === "left" || key === "right") step(repeat, () => { const next = card + (key === "left" ? -1 : 1); if (next >= 0 && next < count && Math.floor(next / columns) === Math.floor(card / columns)) setCard(next); });
      else if (key === "up" && card < columns) { if (!repeat) enter(zones[index - 1], place()); }
      else if (key === "down" && Math.floor(card / columns) === Math.floor((count - 1) / columns)) { if (retry) enter("retry", null); }
      else step(repeat, () => setCard(Math.min(count - 1, card + (key === "up" ? -columns : columns))));
      return true;
    }
    if (key === "left" || key === "right") {
      const next = at + (key === "left" ? -1 : 1);
      if (next >= 0 && next < (lengths[zone] ?? 1)) step(repeat, () => setSpot((old) => zone === "tabs" ? { ...old, zone, tab: next } : { ...old, zone, at: next }));
      return true;
    }
    if (key === "up" && index === 0) { focusBar(); return true; }
    const next = zones[index + (key === "up" ? -1 : 1)];
    if (next === "calendar") { nav.hideBar(); setSpot((old) => ({ ...old, zone: next })); }
    else if (next) { if (key === "down") nav.hideBar(); enter(next, place()); }
    return true;
  }, !hidden && !drawer && !typing && !filtering, 0);

  // ---- The page
  const total = servers && !type ? shelf?.total ?? null : null, shown = overview ? sources.length : total ?? count;
  const countText = overview ? `${shown} ${t(shown === 1 ? "list" : "lists")}` : `${shown}${total === null && more ? "+" : ""} ${t(shown === 1 && !more ? "title" : "titles")}`;
  const cardWidth = width - 24, line = overview ? 10 + Math.round(width / 2.2) + 20 + 42 + 31 + 20 : 24 + Math.round(cardWidth * (poster ? 1.5 : 9 / 16)) + 84;
  const name = source ? t(source.title) : "";
  let content: ReactNode;
  if (calendar) {
    const Pane = agenda.view === "month" ? Month : Upcoming;
    content = <Pane key={agenda.view === "month" ? "month" : `${agenda.source}${agenda.type}`} calendar={agenda} focused={live && zone === "calendar"} hidden={hidden} handle={pane} onUp={() => toTab("calendar")} onPreview={setComing}
      onEnter={() => { if (barFocused || filtered.current) return; nav.hideBar(); setSpot((old) => ({ ...old, zone: "calendar" })); }}
      onOpen={(release: Release, play) => { const item = { ...release.item, ...(release.kind === "episode" ? { seasonNumber: release.season, episodeNumber: release.episode, episodeTitle: release.episodeTitle } : {}) }; if (play) requestPlayOnOpen(item); void openDetails(item); }} />;
  }
  else if (overview && nothing) content = <div className="lib-none">
    <i><Icon name={query ? "search" : "bookmarkBorder"} size={32} color={accent} /></i>
    <h3>{t(query ? "No matching lists" : "No lists yet")}</h3>
    <p>{query ? t("No lists found matching \"%1$s\"", query) : t("Your custom catalogs and personal lists appear here.")}</p>
    <Pill label={button!} chosen={!query} on={on("button")} />
  </div>;
  else if (loading && !count) content = <div className="lib-wait"><Spinner size={40} /></div>;
  else if (nothing) content = <div className="lib-message"><div>
    <h3>{t(offline ? "No server connected" : error ? "Library unavailable" : "No titles found")}</h3>
    <p>{offline ? t("Connect a home server to browse its libraries.") : t(error ?? "Choose a source or add titles to your watchlist.")}</p>
  </div>{button && <Pill label={button} on={on("button")} />}</div>;
  else content = <CardGrid key={scope} anchor={!overview} count={count} columns={columns} at={card} cell={width + GAP} line={line} gap={36} pad={{ top: 16, bottom: 32, left: 0 }} held={held.current} scroll={scroll}
    after={adding ? { focused: false, height: 96, node: <div className="lib-adding"><Spinner size={24} stroke={4} /></div> } : retry ? { focused: zone === "retry", height: 80, node: <Pill label={t("Could not update this source. Retry")} on={on("retry")} /> } : undefined}>
    {(index) => overview ? <div className={index === card ? "is-here" : ""} style={{ width }}><ListCard source={lists[index]} focused={on("grid", index)} /></div>
      : <div className={`lib-card ${index === card ? "is-here" : ""}`}><MediaCard item={items[index]} width={cardWidth / 2} wide={!poster} lines={1} focused={on("grid", index)} sub={kindDate(items[index])} /></div>}
  </CardGrid>;

  return <div ref={page} className="page lib-page" style={{ ["--accent" as string]: accent, ["--ring" as string]: accent, ["--on-accent" as string]: isLight(accent) ? "#000" : "#fff", ...(hidden ? { visibility: "hidden" as const } : {}) }}>
    {(calendar ? coming : !overview && count > 0) && <CollectionBackdrop preview={preview} />}
    <F className="lib-holder" elementRef={holder} auto={!hidden} />
    <div className={`lib-slide ${bar || barFocused ? "" : "is-up"}`}>
      <div className="lib-tabs" data-zone="tabs">
        {SECTIONS.map((entry, index) => <span key={entry.id} data-t="" className={`lib-tab ${entry.id === section ? "is-open" : ""} ${on("tabs", index) ? "is-on" : ""}`}><b>{t(entry.label)}</b><i /></span>)}
        <span className="grow" />
        {!calendar && <span className="lib-count">{countText}</span>}
        {calendar ? <><span className="cal-switch">{controls.slice(0, 2).map((control, index) => control.node(on("tabs", SECTIONS.length + index)))}</span>{controls[2].node(on("tabs", SECTIONS.length + 2))}</>
          : controls.map((control, index) => control.node(on("tabs", SECTIONS.length + index)))}
      </div>
      {view.opened && <div className="lib-opened" data-zone="back"><Pill label={`‹ ${t("My lists")}`} on={on("back")} /><span>{name}</span></div>}
      {chips.length > 0 && <Chips zone="sources" at={zone === "sources" ? at : Math.max(0, chips.findIndex((entry) => entry?.id === source?.id))}>
        {chips.map((entry, index) => entry ? <Pill key={entry.id} compact chosen={entry.id === source?.id} on={on("sources", index)}
          label={entry.kind === "iptv" ? `${entry.title} · ${t(entry.library.mediaType === "movie" ? "Movies" : "Series")}` : entry.kind === "tracker" ? `${entry.subtitle} · ${t(entry.title)}` : t(entry.title)}
          icon={entry.kind === "server" || entry.kind === "iptv" ? entry.library.mediaType === "movie" ? "movieO" : "tv" : undefined} /> : <Pill key="connect" compact label={`+ ${t("Connect server")}`} on={on("sources", index)} />)}
      </Chips>}
      {categories.length > 0 && <Chips zone="categories" at={zone === "categories" ? at : Math.max(0, categories.findIndex((entry) => entry.id === view.category) + 1)}>
        {[null, ...categories].map((entry, index) => <Pill key={entry?.id ?? " all"} compact wide={260} chosen={(entry?.id ?? null) === view.category} label={entry?.name ?? t("All")} on={on("categories", index)} />)}
      </Chips>}
      {!calendar && !overview && count > 0 && <CollectionSpotlight title={name} preview={preview} compact className="lib-spot" />}
      <div className="lib-content" data-zone="button">{content}</div>
    </div>
    {typing && <TextModal title={t("Search library")} value={query} onClose={() => setTyping(false)} onDone={(text) => {
      const next = text.trim();
      // The focus stays on the search button when the words appear before it.
      if (Boolean(next) !== Boolean(query)) setSpot((old) => ({ ...old, tab: old.tab + (next ? 1 : -1) }));
      setView({ query: next });
      setTyping(false);
    }} />}
    {filtering && <FilterSheet calendar={agenda} onClose={() => setFiltering(false)} />}
    {drawer && <Drawer sort={sort} type={type} types={!overview} onSort={(next) => setView({ sort: next })} onType={(next) => setView({ type: next })} onReset={() => setView({ sort: "added", type: null })} onRefresh={refresh} onClose={() => setDrawer(false)} />}
  </div>;
}
