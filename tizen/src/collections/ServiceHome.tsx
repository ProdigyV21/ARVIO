// A folder's page, drawn like Home: its name and filters where Home has its menu, a big card, and a
// row for each of its lists (Android's ServiceHomeScreen.kt).
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import { requestPlayOnOpen } from "@/lib/playIntent";
import { useAppPick } from "@/lib/store";
import type { CatalogConfig, MediaItem } from "@/lib/types";
import { useKidsFilter } from "@/lib/useKids";
import { loadFacts, peekFacts, useFacts } from "~/data/facts";
import type { HomeRow } from "~/data/homeRows";
import { TitleLight } from "~/home/Hero";
import { MetaLine } from "~/home/Meta";
import { Trailer, useTrailer } from "~/home/Trailer";
import { countOf, Rail, sizeOf } from "~/home/Rows";
import { F, focusElement, focusRoot, useKeys } from "~/ui/focus";
import { CrossImage, Icon, Img, sized, useAccent, useStable, useT } from "~/ui/kit";
import { HOLD_STEP_MS, RailMotion } from "~/ui/motion";
import type { GridWish } from "./Folder";
import { addonTitle, FILTERS, itemKey, pagesOf, rowsOf, titleOf, typeOf, unnamedTitle, type Filter, type Page, type RowPlan } from "./service";

const MOST = 500, BOARD = 764 + 28;
interface Loaded { plan: RowPlan; items: MediaItem[]; name: string | null; more: boolean; busy: boolean; failed: boolean; next: () => Promise<Page> }
interface Sheet { rows: Loaded[]; at: number; done: number; lead: MediaItem | null }

function useSheets(folder: CatalogConfig) {
  const { settings, addons } = useAppPick("settings", "addons");
  const [filter, setFilter] = useState<Filter>("all"), [, renew] = useState(0);
  const sheets = useRef<Partial<Record<Filter, Sheet>>>({}), alive = useRef(true);
  useEffect(() => { alive.current = true; return () => { alive.current = false; }; }, []);
  const changed = () => { if (alive.current) renew((n) => n + 1); };
  const add = async (row: Loaded) => {
    row.busy = true;
    const page = await row.next().catch(() => ({ items: [], more: false, failed: true }));
    row.items = [...row.items, ...page.items].slice(0, row.plan.tab ? undefined : row.plan.limit);
    row.more = Boolean(row.plan.tab) && page.more && (page.items.length > 0 || page.failed);
    row.failed = page.failed;
    row.busy = false;
  };
  /** The first Top 10 title with a picture; in a folder the first list's. It then stays put. */
  const pickLead = (sheet: Sheet) => {
    const full = sheet.rows.filter((row) => row.items.length > 0), tops = full.filter((row) => row.plan.lead), done = sheet.done === sheet.rows.length;
    const from = tops.length ? tops : done ? full : sheet.rows[0]?.items.length && sheet.rows[0].plan.id.startsWith("folder_") ? [sheet.rows[0]] : [];
    return from.flatMap((row) => row.items).find((item) => item.backdrop) ?? null;
  };
  const start = (wanted: Filter) => {
    const context = { language: settings.language, addons, servers: settings.homeServers };
    const sheet: Sheet = { at: 0, done: 0, lead: null, rows: rowsOf(folder, wanted).map((plan) => ({ plan, items: [], name: plan.title ?? addonTitle(plan.sources[0], addons), more: false, busy: true, failed: false, next: pagesOf(plan.sources, plan.mixed, typeOf(wanted), context) })) };
    sheets.current[wanted] = sheet;
    const work = async () => {
      while (alive.current && sheet.at < sheet.rows.length) {
        await add(sheet.rows[sheet.at++]);
        sheet.done++;
        sheet.lead ??= pickLead(sheet);
        changed();
      }
    };
    void work(); void work(); void work();
  };
  const sheet = sheets.current[filter];
  useEffect(() => { if (!sheets.current[filter]) { start(filter); changed(); } /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [filter]);
  return {
    filter, setFilter, sheet, loading: !sheet || sheet.done < sheet.rows.length,
    retry: () => { start(filter); changed(); },
    grow: (id: string) => { const row = sheet?.rows.find((entry) => entry.plan.id === id); if (row && row.more && !row.busy && row.items.length < MOST) void add(row).then(changed); }
  };
}

const LABELS: Record<Filter, string> = { all: "All", series: "TV Shows", movies: "Movies" };

export function ServiceHome({ folder, hidden, onGrid, onClose }: { folder: CatalogConfig; hidden: boolean; onGrid: (wish: GridWish) => void; onClose: () => void }) {
  const t = useT(), accent = useAccent(), kids = useKidsFilter(), service = titleOf(folder);
  const { settings, openDetails } = useAppPick("settings", "openDetails");
  const { filter, setFilter, sheet, loading, retry, grow } = useSheets(folder);
  const rows = useMemo(() => (sheet?.rows ?? []).flatMap((row): HomeRow[] => {
    const items = kids.filter(row.items);
    if (!items.length) return [];
    const title = row.name ? t(row.name, `${service}\u200E`) : `${service} · ${t(unnamedTitle(row.plan, row.items))}`;
    return [{ id: row.plan.id, title, items, kind: "titles", folders: [], channels: [], poster: true, ranked: row.plan.ranked || /top 10/i.test(title), catalog: null, loading: false,
      viewAll: Boolean(row.plan.tab) && items.length >= 15 && (!row.more || row.items.length >= MOST) }];
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }), [sheet, sheet?.done, sheet?.rows.reduce((sum, row) => sum + row.items.length + Number(row.more) * 1e6, 0), kids, service, settings.language]);
  const lead = useMemo(() => { const kept = sheet?.lead; return kept && kids.filter([kept]).length ? kept : loading && !kept ? null : rows.flatMap((row) => row.items).find((item) => item.backdrop) ?? null; }, [sheet?.lead, kids, rows, loading]);
  const nothing = !loading && !rows.length, board = !nothing && (loading || Boolean(lead));

  const [zone, setZone] = useState<"head" | "board" | "rows">("board");
  const [head, setHead] = useState(0), [button, setButton] = useState(0);
  const [rowId, setRowId] = useState<string | null>(null), [columns, setColumns] = useState<Record<string, number>>({});
  const index = Math.max(0, rows.findIndex((row) => row.id === rowId)), row = rows[index] as HomeRow | undefined;
  const columnOf = (target: HomeRow) => Math.min(columns[target.id] ?? 0, Math.max(0, countOf(target) - 1));
  const column = row ? columnOf(row) : 0;
  const onRows = zone === "rows" && Boolean(row), onBoard = zone !== "head" && !onRows;
  const focus = onRows ? row!.items[Math.min(column, row!.items.length - 1)] : lead;
  const held = useRef(false), last = useRef(0), moved = useRef(false);

  useEffect(() => { if (onRows && column + 12 > row!.items.length) grow(row!.id); });
  useEffect(() => { if (onRows) for (let ahead = 1; ahead <= 2; ahead++) { const next = row!.items[column + ahead]; if (next) void loadFacts(next, settings.language); } /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [row, column, onRows]);

  // ---- The rows' place
  const offsets: number[] = [];
  rows.reduce((top, entry) => { offsets.push(top); return top + sizeOf(entry, "cards").total; }, 0);
  const lift = board ? BOARD : 0, goal = onRows ? -lift - offsets[index] : 0;
  const list = useRef<HTMLDivElement>(null), motion = useRef<RailMotion | null>(null);
  const put = (position: number) => { if (list.current) list.current.style.transform = `translate3d(0,${position}px,0)`; };
  if (!motion.current) motion.current = new RailMotion(goal, 27.5, put);
  useLayoutEffect(() => put(motion.current!.position));
  // Rows that arrive above the focus must not slide the page.
  useLayoutEffect(() => { if (motion.current!.goal !== goal) { if (moved.current) motion.current!.to(goal, held.current); else motion.current!.jump(goal); } moved.current = false; }, [goal]);
  useEffect(() => () => motion.current!.stop(), []);

  const holder = useRef<HTMLDivElement>(null);
  const focusPage = useStable(() => focusElement(holder.current));
  useEffect(() => { if (!hidden && focusRoot() === document.body) focusPage(); }, [hidden, focusPage]);
  const step = (repeat: boolean, change: () => void) => {
    const now = performance.now();
    if (repeat && now - last.current < HOLD_STEP_MS - 10) return;
    last.current = now; held.current = repeat; moved.current = true;
    change();
  };
  const toRow = (at: number) => { setRowId(rows[at].id); setZone("rows"); };
  const toHead = () => { setHead(FILTERS.indexOf(filter)); setZone("head"); };
  const open = (item: MediaItem, play: boolean) => { if (play) requestPlayOnOpen(item); void openDetails(item); };
  useKeys(({ key, repeat }) => {
    if (focusRoot() !== document.body) return false;
    if (repeat && (key === "ok" || key === "back")) return true;
    const side = key === "left" ? -1 : key === "right" ? 1 : 0;
    if (key === "okLong" || key === "backLong") return true;
    if (key === "back") { if (onRows && board && lead) step(false, () => { setZone("board"); setButton(0); }); else onClose(); return true; }
    if (zone === "head") {
      if (side) step(repeat, () => setHead(Math.max(0, Math.min(FILTERS.length, head + side))));
      else if (key === "down") step(repeat, () => { if (board || !rows.length) setZone("board"); else toRow(0); });
      else if (key === "ok") {
        const wanted = FILTERS[head];
        if (!wanted) onGrid({ id: `grid:${filter}`, title: service, sources: null, mixed: String(folder.collectionGroup).toUpperCase() === "GENRE", tab: filter === "series" ? "tv" : "movie" });
        else if (wanted !== filter) { setColumns({}); setRowId(null); setButton(0); setFilter(wanted); }
      }
      return true;
    }
    if (onBoard) {
      if (side) setButton(side > 0 ? 1 : 0);
      else if (key === "up") step(repeat, toHead);
      else if (key === "down") { if (rows.length) step(repeat, () => toRow(0)); }
      else if (key === "ok") { if (nothing) retry(); else if (lead) open(lead, button === 0); }
      else return false;
      return true;
    }
    if (side) { step(repeat, () => { const next = column + side; if (next >= 0 && next < countOf(row!)) setColumns((all) => ({ ...all, [row!.id]: next })); }); return true; }
    if (key === "up") { step(repeat, () => { if (index > 0) toRow(index - 1); else if (board && lead) { setZone("board"); setButton(0); } else toHead(); }); return true; }
    if (key === "down") { step(repeat, () => { if (index < rows.length - 1) toRow(index + 1); }); return true; }
    if (key === "ok") {
      const item = row!.items[column];
      if (item) open(item, false);
      else { const plan = sheet!.rows.find((entry) => entry.plan.id === row!.id)!.plan; onGrid({ id: `${plan.id}:${filter}`, title: row!.title, sources: plan.sources, mixed: plan.mixed, tab: plan.tab ?? "movie" }); }
      return true;
    }
    return false;
  }, !hidden, 2);

  // Trailers, as on Home: the big card's while it has the focus, a card's after the profile's delay.
  const boardFilm = useTrailer(lead, onBoard && !hidden, 500);
  const cardFilm = useTrailer(onRows ? row!.items[column] ?? null : null, onRows && !hidden && settings.trailerInCards);
  const facts = useFacts(lead, 0), light = peekFacts(focus, settings.language);
  const pill = (at: number, label: string, icon: "play" | "info") => <span className={`svc-button ${(onBoard && !hidden ? button === at : at === 0) ? "is-on" : ""}`}><Icon name={icon} size={at ? 22 : 24} /><b>{t(label)}</b></span>;
  return <div className="page svc-page" style={hidden ? { visibility: "hidden" } : undefined}>
    {!settings.oledBlack && focus && <TitleLight logo={light?.logo} image={focus.image || focus.backdrop} />}
    <F className="lib-holder" elementRef={holder} auto={!hidden} />
    <header className="svc-head">
      <h1>{service}</h1>
      {FILTERS.map((entry, at) => <span key={entry} className={`svc-filter ${entry === filter ? "is-set" : ""} ${zone === "head" && head === at ? "is-on" : ""}`}>{t(LABELS[entry])}</span>)}
      <span className={`svc-filter is-grid ${zone === "head" && head === FILTERS.length ? "is-on" : ""}`}><Icon name="tune" size={18} />{t("Filter")}</span>
    </header>
    {nothing ? <div className="svc-none"><h2>{t(sheet?.rows.some((entry) => entry.failed) ? "Failed to load collection" : "Nothing to show here yet.")}</h2><span className={`svc-filter ${zone === "head" ? "" : "is-on"}`}>{t("Retry")}</span></div>
      : <div className="svc-rows"><div ref={list} className="home-list">
        {board && <div className={`billboard is-service ${onBoard && !hidden ? "is-focused" : ""}`}><div className="billboard-face">
          {lead && <>
            <CrossImage src={sized(lead.backdrop || lead.image, 1280, "backdrop")} />
            {boardFilm && <Trailer key={boardFilm.id} preview={boardFilm} large />}
            <div className="billboard-shade" />
            <div className="billboard-info" key={itemKey(lead)}>
              <Img key={facts?.logo ?? "none"} src={facts?.logo ? sized(facts.logo, 680, "logo") : null} className="billboard-logo" fallback={<h1>{lead.title}</h1>} />
              <MetaLine item={lead} facts={facts} size={15} />
              <p className="billboard-text">{lead.overview || facts?.overview}</p>
              <div className="svc-buttons">{pill(0, "Play", "play")}{pill(1, "More Info", "info")}</div>
            </div>
          </>}
        </div></div>}
        {rows.map((entry, at) => at > index + 3 || at < index - 2 ? null : <div key={`${filter}${entry.id}`} className="home-row" style={{ top: lift + offsets[at] }}>
          <Rail row={entry} at={columnOf(entry)} held={held.current} focused={onRows && at === index && !hidden} dimmed={onRows && at !== index} style="cards" accent={accent} preview={at === index ? cardFilm : null} />
        </div>)}
      </div></div>}
  </div>;
}
