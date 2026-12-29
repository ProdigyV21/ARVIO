// The Search page (Android's SearchScreen.kt): the bar, recent searches, the Discover filters and
// the rows or the grid below them. One element holds the focus; the page paints where it is.
import { memo, useEffect, useLayoutEffect, useMemo, useRef, useState, type ReactNode } from "react";
import { kidsLevelOf, regionOf } from "@/lib/kids";
import { useAppPick } from "@/lib/store";
import { ownAiKey } from "@/lib/subtitleAi";
import type { MediaItem } from "@/lib/types";
import { useKidsFilter } from "@/lib/useKids";
import { Assistant } from "~/assistant/Assistant";
import { useAssistantOffered } from "~/assistant/offer";
import { CardGrid } from "~/ui/CardGrid";
import { F, focusElement, focusRoot, useKeys } from "~/ui/focus";
import { Glide, reveal } from "~/ui/Glide";
import { Icon, Spinner, useAccent, useStable, useT, type T } from "~/ui/kit";
import { MediaCard, useKindYear } from "~/ui/MediaCard";
import { HOLD_STEP_MS } from "~/ui/motion";
import { nav, useNav } from "~/ui/nav";
import { focusBar } from "~/ui/TopBar";
import { chipsOf, ChipStrip, FilterPanel, FilterRow, panelOf, shapeOf, type FilterId } from "./Filters";
import { hasFilters, itemKey, KINDS, spotIn, stepIn, type Spot } from "./model";
import { askAi, askYouTube, chooseKind, clearFilters, clearRecent, loadGrid, openSearch, remember, search, searchAgain, setFilters, type as typeQuery, useSearch, type State } from "./state";

type Zone = "input" | "recent" | "filters" | "panel" | "results";
type Action = "ai" | "tonight" | "assistant" | "youtube";
interface Card { key: string; item: MediaItem; action?: Action; title?: string; sub?: string }
interface Lane { id: string; title: string; wide: boolean; cards: Card[]; lines: 1 | 2 }

/** Where the remote was, for a visit to another page and back. */
interface Place { zone: Zone; onClear: boolean; recent: number; chip: number; row: number; columns: Record<string, number>; card: number }
const START: Place = { zone: "input", onClear: false, recent: 0, chip: 0, row: 0, columns: {}, card: 0 };
let kept: { profile: string; place: Place; scroll: Record<string, number>; grid: { current: number }; /** The assistant was open: coming back from a setting finds it again. */ asking: boolean } | null = null;

const COLUMNS = 7;
const stub = (action: Action): MediaItem => ({ id: 0, title: "", mediaType: "movie", image: "", overview: "" }) as unknown as MediaItem & { action: Action };

/** The two drawings of the cards that ask something (ai_search_card.xml, youtube_search_card.xml). */
const ActionArt = ({ youtube }: { youtube: boolean }) => <svg className="cover" viewBox="0 0 320 180" preserveAspectRatio="xMidYMid slice">
  <path fill="#1C1C1E" d="M0 0h320v180H0z" />
  <path fill="none" stroke="#fff" strokeWidth="10" d="M108,82a42,42 0,1 0,84 0a42,42 0,1 0,-84 0" /><path fill="none" stroke="#fff" strokeWidth="14" strokeLinecap="round" d="M182,114L212,144" />
  {youtube ? <path fill="#FF3B30" d="M138,62L174,82L138,102Z" /> : <><path fill="#34C759" d="M150,56C153,74 156,79 174,82C156,85 153,90 150,108C147,90 144,85 126,82C144,79 147,74 150,56Z" /><path fill="#34C759" d="M226,40C227.5,47 229,48.5 236,50C229,51.5 227.5,53 226,60C224.5,53 223,51.5 216,50C223,48.5 224.5,47 226,40Z" /></>}
</svg>;

const action = (kind: Action, title: string, sub: string): Card => ({ key: kind, item: stub(kind), action: kind, title, sub });
const cardsOf = (items: MediaItem[]): Card[] => items.map((item) => ({ key: itemKey(item), item }));

function lanesOf(state: State, options: { wide: boolean; assistant: boolean; ownAi: boolean; kids: boolean; filter: <V extends MediaItem>(items: V[]) => V[]; t: T }): Lane[] {
  const { wide, assistant, ownAi, kids, filter, t } = options;
  const lane = (id: string, title: string, items: MediaItem[]): Lane => ({ id, title, wide, cards: cardsOf(items), lines: 2 });
  const query = state.query.trim();
  if (!query) {
    const rows = (state.browse[state.filters.kind] ?? []).map((row) => lane(row.id, t(row.title), filter(row.items))).filter((row) => row.cards.length);
    if (assistant && rows.length) rows.splice(1, 0, { id: "s_ai", title: t("Assistant"), wide, lines: 2, cards: [action("tonight", t("What should I watch tonight?"), t("A few picks to start right away")), action("assistant", t("Ask the assistant"), t("Films, TV, catalogs and settings"))] });
    return rows;
  }
  if (state.ai) return [];
  const items = filter(state.items ?? []), people = state.people.map((person) => ({ ...person, items: filter(person.items) })).filter((person) => person.items.length);
  if (state.loading && !items.length && !people.length) return [];
  const lanes: Lane[] = [];
  if (items.length) lanes.push(lane("s_all", `${t("Top results")} (${items.length})`, items));
  if (assistant || ownAi) lanes.push({ id: "s_ai", title: t("AI"), wide, lines: 2, cards: [action("ai", t(assistant ? "Ask the assistant" : "Search with AI"), t("for \"%1$s\"", query))] });
  const { status, items: videos } = state.youtube;
  const forQuery = t("for \"%1$s\"", query);
  lanes.push({
    id: "s_yt", title: t("YouTube"), wide: true, lines: 1,
    cards: status === "loaded" && videos.length ? videos.map((item) => ({ key: itemKey(item), item, sub: item.subtitle ?? "" }))
      : [status === "loading" ? action("youtube", t("Searching YouTube…"), forQuery) : status === "loaded" ? action("youtube", t("No YouTube videos"), forQuery) : status === "failed" ? action("youtube", t("YouTube didn't answer"), t("Press to try again")) : action("youtube", t(kids ? "Search YouTube Kids" : "Search YouTube"), forQuery)]
  });
  const movies = items.filter((item) => item.mediaType === "movie"), shows = items.filter((item) => item.mediaType === "tv");
  if (movies.length) lanes.push(lane("s_m", `${t("Movies")} (${movies.length})`, movies));
  if (shows.length) lanes.push(lane("s_t", `${t("TV Shows")} (${shows.length})`, shows));
  people.forEach((person) => lanes.push(lane(`person_${person.id}`, person.name, person.items)));
  return lanes;
}

const VIEW = 876 * 2;
const LaneRow = memo(function LaneRow({ lane, at, current, focused, held, scrolls }: { lane: Lane; at: number; current: boolean; focused: boolean; held: boolean; scrolls: Record<string, number> }) {
  const kindYear = useKindYear();
  const width = lane.wide ? 420 : 210, slot = width + 36;
  if (current) scrolls[lane.id] = reveal(scrolls[lane.id] ?? 0, at * slot, at * slot + width, VIEW);
  const to = Math.max(0, Math.min(scrolls[lane.id] ?? 0, Math.max(0, lane.cards.length * slot)));
  const from = Math.max(0, Math.floor(to / slot) - 1), last = Math.min(lane.cards.length - 1, Math.ceil((to + 1840) / slot) + 1);
  const shown: ReactNode[] = [];
  for (let index = from; index <= last; index++) {
    const card = lane.cards[index];
    shown.push(<div key={card.key} className="slane-card" style={{ left: index * slot }}>
      <MediaCard item={card.item} width={width / 2} wide={lane.wide} focused={focused && index === at} title={card.title} sub={card.sub ?? kindYear(card.item)} lines={lane.lines} art={card.action ? <ActionArt youtube={card.action === "youtube"} /> : undefined} />
    </div>);
  }
  return <><h2 className={focused ? "is-on" : ""}>{lane.title}</h2><Glide axis="x" to={to} held={held} className="slane-cards">{shown}</Glide></>;
});

export function Search({ hidden }: { hidden: boolean }) {
  const t = useT(), accent = useAccent(), kindYear = useKindYear();
  const { settings, activeProfile, addons, isSeen, openDetails } = useAppPick("settings", "activeProfile", "addons", "isSeen", "openDetails");
  const profile = activeProfile?.id ?? "local", region = regionOf(settings.language);
  const kids = useKidsFilter(), level = kidsLevelOf(activeProfile), offered = useAssistantOffered();
  const { bar, barFocused } = useNav();
  const key = useMemo(() => ownAiKey(settings), [settings]);
  useLayoutEffect(() => { openSearch(profile, { language: settings.language, region, offered, ownKey: key, kids: level, addons, seen: isSeen }); }, [profile, settings.language, region, offered, key, level, addons, isSeen]);
  const state = useSearch();
  const { query, filters, recent, grid, ai } = state;

  if (kept?.profile !== profile) kept = { profile, place: START, scroll: {}, grid: { current: 0 }, asking: false };
  const memory = kept;
  const [place, setPlaceNow] = useState<Place>(memory.place);
  const move = (patch: Partial<Place>) => setPlaceNow((old) => { const next = { ...old, ...patch }; memory.place = next; return next; });
  const [panelId, setPanelId] = useState<FilterId | null>(null);
  const [spot, setSpot] = useState<Spot>({ section: 0, entry: 0 });
  const [list, setList] = useState<{ key: string; at: number } | null>(null);
  const [typing, setTyping] = useState(false);
  const [assistant, setAssistantNow] = useState<{ question: string | null } | null>(memory.asking ? { question: null } : null);
  const setAssistant = (next: { question: string | null } | null) => { memory.asking = Boolean(next); setAssistantNow(next); };
  /** Go to the results as soon as they are there. */
  const [wanting, setWanting] = useState(false);
  const input = useRef<HTMLInputElement>(null), holder = useRef<HTMLDivElement>(null);
  const opened = useRef(performance.now()), held = useRef(false), lastStep = useRef(0);

  // "input" and "filters" are left out of a return: only the results are gone back to.
  useLayoutEffect(() => { if (memory.place.zone !== "results") move({ zone: "input", onClear: false }); /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, []);

  const wide = settings.cardLayoutMode !== "poster";
  const lanes = useMemo(() => lanesOf(state, { wide, assistant: offered, ownAi: Boolean(key), kids: Boolean(level), filter: kids.filter, t }), [state, wide, offered, key, level, kids.filter, t]);
  const filtered = !query && hasFilters(filters);
  const gridItems = useMemo(() => filtered ? kids.filter(grid.items) : ai ? kids.filter(ai.items) : [], [filtered, grid.items, ai, kids]);
  const isGrid = filtered || Boolean(ai);
  const more = filtered && (grid.failed || grid.paused);
  const slots = gridItems.length + (more ? 1 : 0);
  const columns = filtered ? COLUMNS : wide ? 3 : 6;
  const canEnter = isGrid ? slots > 0 : lanes.length > 0;
  const chips = chipsOf(filters, region, t);
  const panel = panelId ? panelOf(panelId, filters, region, (next) => setFilters(next), t) : null;
  const shapes = panel?.sections.map(shapeOf) ?? [];
  const at = spotIn(shapes, spot);
  const field = panel?.sections[at.section]?.fields?.[at.entry];
  const row = Math.max(0, Math.min(place.row, lanes.length - 1)), lane = lanes[row] as Lane | undefined;
  const columnOf = (target: Lane | undefined) => Math.max(0, Math.min(place.columns[target?.id ?? ""] ?? 0, (target?.cards.length ?? 1) - 1));
  const column = columnOf(lane), card = Math.max(0, Math.min(place.card, slots - 1));
  const chip = Math.min(place.chip, chips.length - 1);
  const zone: Zone = place.zone === "recent" && (query || !recent.length) ? query ? "input" : "filters" : place.zone === "filters" && query ? "input" : place.zone;

  // Another question or another filter starts at the beginning of its answer.
  const asked = `${query.trim()}|${JSON.stringify(filters)}|${ai ? "ai" : ""}`, before = useRef(asked);
  if (before.current !== asked) { before.current = asked; memory.scroll = {}; memory.grid.current = 0; }
  useLayoutEffect(() => { if (memory.place !== START) move({ row: 0, columns: {}, card: 0 }); /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [asked]);
  const shownOnce = useRef(false);
  useLayoutEffect(() => { shownOnce.current = true; }, []);

  useEffect(() => { if (wanting && !state.loading) { setWanting(false); if (canEnter) { move({ zone: "results", onClear: false }); nav.hideBar(); } } }, [wanting, state.loading, canEnter]);
  useEffect(() => { if (filtered && place.zone === "results" && card >= gridItems.length - columns * 2) void loadGrid(); });

  const focusPage = useStable(() => focusElement(holder.current));
  useEffect(() => { if (!hidden && !assistant && focusRoot() === document.body && !barFocused) focusPage(); /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [hidden, assistant]);

  // The TV's keyboard: "done" searches and goes to the results.
  const leave = useStable((how: string) => {
    setTyping(false);
    if (how !== "imeDone" && how !== "ok") return;
    void search();
    remember();
    setWanting(true);
  });
  useEffect(() => {
    const element = input.current!;
    const left = (event: Event) => leave((event as CustomEvent<string>).detail);
    element.addEventListener("tv-leave", left);
    return () => element.removeEventListener("tv-leave", left);
  }, [leave]);

  const press = (target: Card) => {
    remember();
    if (target.action === "youtube") return void askYouTube();
    if (target.action === "tonight") return setAssistant({ question: target.title! });
    if (target.action === "assistant") return setAssistant({ question: null });
    if (target.action === "ai") return offered ? setAssistant({ question: query.trim() }) : void askAi();
    return void openDetails(target.item);
  };
  const step = (repeat: boolean, change: () => void) => {
    const now = performance.now();
    if (repeat && now - lastStep.current < HOLD_STEP_MS - 10) return;
    held.current = repeat;
    lastStep.current = now;
    change();
  };
  const toInput = () => { move({ zone: "input", onClear: false }); nav.showBar(); };
  const toFilters = (keep = false) => move({ zone: "filters", chip: keep ? chip : Math.max(0, chips.findIndex((entry) => entry.on)) });
  const toResults = () => { if (canEnter) move({ zone: "results" }); };
  const pressChip = () => {
    const { id, off } = chips[chip];
    if (off) return;
    if (id === "type") chooseKind(KINDS[(KINDS.indexOf(filters.kind) + 1) % KINDS.length]);
    else if (id === "watched") setFilters({ ...filters, hideWatched: !filters.hideWatched });
    else if (id === "clear") { move({ chip: Math.max(0, chip - 1) }); clearFilters(); }
    else { setPanelId(id); setSpot({ section: 0, entry: 0 }); setList(null); move({ zone: "panel" }); }
  };
  const closePanel = () => { setPanelId(null); setList(null); move({ zone: "filters" }); };

  useKeys((event) => {
    const { key: name, repeat } = event;
    if (focusRoot() !== document.body) return false;
    if (barFocused) { if (name === "down") { focusPage(); toInput(); return true; } return false; }
    const direction = name === "up" || name === "down" || name === "left" || name === "right" ? name : null;
    if (zone === "panel" && panel) {
      const options = list && field?.key === list.key ? field.options : null;
      if (options) {
        if (name === "back") setList(null);
        else if (name === "ok") { options[list!.at]?.pick(); setList(null); }
        else if (name === "up" || name === "down") step(repeat, () => setList({ ...list!, at: Math.max(0, Math.min(options.length - 1, list!.at + (name === "up" ? -1 : 1))) }));
        return Boolean(direction) || name === "back" || name === "ok";
      }
      if (name === "back") { closePanel(); return true; }
      if (name === "ok") {
        if (field) setList({ key: field.key, at: Math.max(0, field.options.findIndex((option) => option.on)) });
        else { setSpot(at); panel.sections[at.section]?.options?.[at.entry]?.pick(); }
        return true;
      }
      if (direction) { step(repeat, () => { const next = stepIn(shapes, at, direction); if (next) setSpot(next); else closePanel(); }); return true; }
      return false;
    }
    if (name === "back") { if (zone === "input") return false; toInput(); return true; }
    if (direction === "down") nav.hideBar();
    if (zone === "input") {
      if (name === "up") { focusBar(); return true; }
      if (name === "left" || name === "right") { move({ onClear: name === "right" && Boolean(query) }); return true; }
      if (name === "down") {
        if (!query && recent.length) move({ zone: "recent" });
        else if (!query) toFilters();
        else if (canEnter) toResults();
        else if (state.loading) setWanting(true);
        return true;
      }
      if (name === "ok") {
        if (place.onClear && query) { setWanting(false); typeQuery(""); move({ onClear: false }); }
        // The press that opened this page must not open the keyboard as well.
        else if (performance.now() - opened.current > 150) { setTyping(true); input.current?.focus(); }
        return true;
      }
      return false;
    }
    if (zone === "recent") {
      const last = recent.length, now = Math.min(place.recent, last);
      if (name === "left" || name === "right") step(repeat, () => move({ recent: Math.max(0, Math.min(last, now + (name === "left" ? -1 : 1))) }));
      else if (name === "up") toInput();
      else if (name === "down") toFilters();
      else if (name === "ok") {
        if (now === last) { clearRecent(); toFilters(); }
        else { move({ zone: "input", onClear: false }); searchAgain(recent[now]); setWanting(true); }
      } else return false;
      return true;
    }
    if (zone === "filters") {
      if (name === "left" || name === "right") step(repeat, () => move({ chip: Math.max(0, Math.min(chips.length - 1, chip + (name === "left" ? -1 : 1))) }));
      else if (name === "up") { if (recent.length) move({ zone: "recent" }); else toInput(); }
      else if (name === "down") toResults();
      else if (name === "ok") pressChip();
      else return false;
      return true;
    }
    if (!direction && name !== "ok") return false;
    if (isGrid) {
      if (name === "ok") { if (card >= gridItems.length) void loadGrid(); else if (gridItems[card]) press({ key: "", item: gridItems[card] }); }
      else if (name === "up" && card < columns) { if (query) toInput(); else toFilters(true); }
      else step(repeat, () => {
        if (name === "left" && card % columns > 0) move({ card: card - 1 });
        else if (name === "right" && card % columns < columns - 1) move({ card: Math.min(slots - 1, card + 1) });
        else if (name === "up") move({ card: card - columns });
        else if (name === "down") move({ card: Math.min(slots - 1, card + columns) });
      });
      return true;
    }
    if (name === "ok") { const target = lane?.cards[column]; if (target) press(target); return true; }
    if (name === "up" && row === 0) { if (query) toInput(); else toFilters(true); return true; }
    step(repeat, () => {
      const go = (next: number) => { const target = lanes[next]; if (!target || !lane) return; move({ row: next, columns: { ...place.columns, [lane.id]: column, [target.id]: Math.min(place.columns[target.id] ?? column, target.cards.length - 1) } }); };
      if (name === "up") go(row - 1);
      else if (name === "down") go(row + 1);
      else if (lane) move({ columns: { ...place.columns, [lane.id]: Math.max(0, Math.min(lane.cards.length - 1, column + (name === "left" ? -1 : 1))) } });
    });
    return true;
  }, !hidden && !assistant, 0);

  const live = !barFocused && !hidden && !assistant;
  const inResults = zone === "results" && live;
  const nothing = Boolean(query.trim()) && !ai && !state.loading && !(state.items?.length || state.people.length);
  const message = nothing ? state.error ? t("Error loading content") : `${t("No results found for")} "${query.trim()}"` : null;
  const heights = lanes.map((entry) => entry.wide ? 464 : 586), offsets: number[] = [];
  heights.reduce((sum, height) => { offsets.push(sum); return sum + height; }, 0);

  let content: ReactNode = null;
  const middle = (node: ReactNode) => <div className="search-middle">{node}</div>;
  if (query.trim() && state.loading && !lanes.length) content = middle(<Spinner ring size={48} />);
  else if (ai && !gridItems.length) content = middle(<p>{ai.failed ? t("AI search didn't answer. Check the AI key in Settings, or try again.") : t("AI found no titles for \"%1$s\"", query.trim())}</p>);
  else if (filtered && !gridItems.length && !more) content = middle(grid.loading ? <Spinner ring size={48} /> : <p>{t("No results found")}</p>);
  else if (isGrid) {
    const poster = filtered || !wide, cardWidth = poster ? 105 : 210;
    content = <>
      {ai && <p className="search-reading"><Icon name="autoAwesome" size={16} />{ai.reading}</p>}
      <CardGrid count={gridItems.length} columns={columns} at={card} cell={(1744 + 36) / columns} line={(poster ? 315 : 236) + 16 + (filtered ? 40 : 80) + 28} gap={52} pad={{ top: 48, bottom: 48, left: 48 }} held={held.current} scroll={memory.grid}
        after={more ? { focused: card >= gridItems.length, height: 104, node: <p className={`search-more ${inResults && card >= gridItems.length ? "is-on" : ""}`}>{grid.failed ? `${t("Could not load titles")} · ${t("Retry")}` : t("Load more")}</p> } : grid.loading && filtered ? { focused: false, height: 160, node: <div className="search-more is-wait"><Spinner ring size={32} /></div> } : undefined}>
        {(index) => <MediaCard item={gridItems[index]} width={cardWidth} wide={!poster} logo={false} lines={filtered ? 1 : 2} focused={inResults && index === card} sub={kindYear(gridItems[index])} />}
      </CardGrid>
    </>;
  } else if (!query.trim() && state.browsing && !lanes.length) content = middle(<Spinner ring size={48} />);
  else if (lanes.length) content = <>
    {message && <p className="search-nothing">{message}</p>}
    <div className="slanes"><Glide to={offsets[row] ?? 0} held={held.current} className="slanes-in">
      {lanes.map((entry, index) => index < row - 1 || offsets[index] > (offsets[row] ?? 0) + 1080 ? null : <section key={entry.id} className={`slane ${zone === "results" && index > row ? "is-faint" : ""}`} style={{ top: 22 + offsets[index], height: heights[index] }}>
        <LaneRow lane={entry} at={columnOf(entry)} current={index === row && zone === "results"} focused={inResults && index === row} held={held.current} scrolls={memory.scroll} />
      </section>)}
    </Glide></div>
  </>;
  else if (message) content = middle(<p>{message}</p>);

  const onInput = (zone === "input" && live) || typing;
  return <div className="page search-page" style={{ ["--accent" as string]: accent, ...(hidden ? { visibility: "hidden" as const } : {}) }}>
    <div className={`search-slide ${bar || barFocused ? "" : "is-up"}`}>
      <div className="search-top">
        <F className={`sbar ${onInput ? "is-on" : ""}`} elementRef={holder} auto={!hidden}>
          <Icon name="search" size={22} />
          <input ref={input} value={query} placeholder={t("Search")} spellCheck={false} autoComplete="off" tabIndex={-1} onChange={(event) => { setWanting(false); typeQuery(event.target.value); }} />
          {query && <span className={`sbar-clear ${place.onClear && zone === "input" && live && !typing ? "is-on" : ""}`}><Icon name="close" size={18} /></span>}
        </F>
      </div>
      {!query && recent.length > 0 && <ChipStrip at={place.recent + 1} focused={zone === "recent"} className="search-recent">
        <span className="recent-label"><Icon name="history" size={15} />{t("Recent")}</span>
        {[...recent, null].map((entry, index) => <span key={entry ?? " clear"} className={`schip is-recent ${zone === "recent" && live && index === Math.min(place.recent, recent.length) ? "is-on" : ""}`}><b>{entry ?? t("Clear")}</b></span>)}
      </ChipStrip>}
      {!query && <FilterRow chips={chips} filters={filters} at={chip} focused={(zone === "filters" || zone === "panel") && live} t={t} />}
      {!query && panel && <FilterPanel panel={panel} spot={at} list={list} />}
      <div className="search-content">{content}</div>
    </div>
    {assistant && <Assistant question={assistant.question} hidden={hidden} onClose={() => setAssistant(null)} />}
  </div>;
}
