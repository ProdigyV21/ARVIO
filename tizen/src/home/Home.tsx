import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import { requestPlayOnOpen } from "@/lib/playIntent";
import { useAppPick } from "@/lib/store";
import { usePrefs } from "~/data/prefs";
import { tvHomeStyleOf } from "@/lib/tvHomeStyle";
import type { CatalogConfig, MediaItem } from "@/lib/types";
import { loadFacts, peekFacts, useFacts } from "~/data/facts";
import { refreshHomeRows, useHomeRows, type HomeRow } from "~/data/homeRows";
import { useOpenLive } from "~/livetv/open";
import { F, focusElement, focusRoot, useKeys } from "~/ui/focus";
import { useAccent, useStable, useT } from "~/ui/kit";
import { HOLD_STEP_MS, RailMotion } from "~/ui/motion";
import { nav, useNav } from "~/ui/nav";
import { toast } from "~/ui/Toast";
import { focusBar } from "~/ui/TopBar";
import { Billboard, useBillboard } from "./Billboard";
import { CardMenu, type MenuFor } from "./CardMenu";
import { ClassicHero } from "./ClassicHero";
import { Backdrop, CinematicHero, type HeroShown } from "./Hero";
import { Trailer, useTrailer } from "./Trailer";
import { countOf, onAir, Rail, sizeOf, type RailHandle } from "./Rows";
import { useHomeVideo, type HomeVideo } from "./useHomeVideo";

const itemAt = (row: HomeRow | undefined, column: number): MediaItem | null => row ? row.items[Math.min(column, row.items.length - 1)] ?? null : null;

export function Home({ hidden, onFolder, onViewAll }: { hidden: boolean; onFolder: (folder: CatalogConfig) => void; onViewAll: (row: HomeRow) => void }) {
  const t = useT();
  const { titleColors, liteMode, channelPreviews } = usePrefs();
  const { settings, openDetails, iptvSnapshot, loadIptvGuide } = useAppPick("settings", "openDetails", "iptvSnapshot", "loadIptvGuide");
  const live = useOpenLive();
  const style = tvHomeStyleOf(settings);
  const accent = useAccent();
  const { bar, barFocused } = useNav();
  const { rows, load } = useHomeRows();
  const slides = useBillboard(style === "cards" && !hidden, rows);
  const hasBillboard = style === "cards" && slides.length > 0;

  // Where the focus is: a row by its id, so that rows arriving above it change nothing.
  const [rowId, setRowId] = useState<string | null>(null);
  const [onBillboard, setOnBillboard] = useState(true);
  const billboard = hasBillboard && (onBillboard || !rowId);
  const [columns, setColumns] = useState<Record<string, number>>({});
  const touched = useRef(false);
  /** Someone moved since Home opened: until then nothing plays. */
  const [moved, setMoved] = useState(false);
  const index = Math.max(0, rows.findIndex((row) => row.id === rowId));
  const row = rows[index];
  const columnOf = (target: HomeRow) => Math.min(columns[target.id] ?? 0, Math.max(0, countOf(target) - 1));
  const column = row ? columnOf(row) : 0;
  const held = useRef(false);
  const lastStep = useRef(0);
  const [menu, setMenu] = useState<MenuFor | null>(null);
  const rail = useRef<RailHandle>(null);
  const sentinel = useRef<HTMLDivElement>(null);

  // Until someone moves, the focus stays on the first row, also when that row arrives late.
  useEffect(() => { if (!touched.current && rows.length && rowId !== rows[0].id) setRowId(rows[0].id); }, [rows, rowId]);
  useEffect(() => { rows.slice(Math.max(0, index - 1), index + 5).forEach((near) => load(near, columnOf(near))); });
  useEffect(() => { if (row?.kind === "channels") void loadIptvGuide(row.channels.slice(Math.max(0, column - 4), column + 12)); }, [row, column, loadIptvGuide]);
  useEffect(() => { if (row) for (let ahead = 1; ahead <= 2; ahead++) { const next = row.items[column + ahead]; if (next && row.kind === "titles") void loadFacts(next, settings.language); } }, [row, column, settings.language]);

  // Fresh every 10 minutes; back to the start after 10 idle minutes.
  const toStart = useStable(() => { touched.current = false; setMoved(false); setColumns({}); setRowId(rows[0]?.id ?? null); setOnBillboard(true); nav.showBar(); });
  const lastKey = useRef(Date.now());
  useEffect(() => {
    const seen = () => { lastKey.current = Date.now(); setIdle(false); };
    window.addEventListener("keydown", seen, true);
    const timer = window.setInterval(() => { if (document.hidden) return; refreshHomeRows(); if (!hidden && Date.now() - lastKey.current > 600_000) { toStart(); setIdle(true); } }, 600_000);
    return () => { window.removeEventListener("keydown", seen, true); window.clearInterval(timer); };
  }, [hidden, toStart]);

  // Trailers that play by themselves. After the idle reset nobody may be there: then none starts.
  const [idle, setIdle] = useState(false);
  const rests = !hidden && !menu && !barFocused && !billboard && !idle;
  const resting = rests && row?.kind === "titles" ? row.items[column] ?? null : null;
  const preview = useTrailer(resting, true);
  // Classic plays it in the opened card, or behind the title for upright cards and when cards may not.
  const inCard = style !== "classic" || (settings.trailerInCards && !row?.poster);
  const roomForCard = style === "classic" && inCard && settings.trailerAutoPlay && !liteMode && row?.kind === "titles" && column < row.items.length;
  const [stopped, setStopped] = useState<unknown>(null);
  const [filmOn, setFilmOn] = useState(false);
  const behind = preview && !inCard && stopped !== preview ? preview : null;

  // Vertical place of the rows.
  const sizes = rows.map((entry, at) => { const size = sizeOf(entry, style); return roomForCard && at === index ? { ...size, total: 568 } : size; });
  const offsets: number[] = [];
  sizes.reduce((top, size) => { offsets.push(top); return top + size.total; }, 0);
  const rowsTop = style === "cards_hero" ? 497 : style === "classic" ? 1080 - (roomForCard ? 568 : 476) : hasBillboard ? 0 : 176;
  const boardHeight = 764 + 28;
  const lift = style === "cards" ? (billboard ? 176 : (bar || barFocused ? 176 : 48) - boardHeight * (hasBillboard ? 1 : 0)) : rowsTop;
  const goal = lift - (billboard ? 0 : offsets[index] ?? 0);
  const list = useRef<HTMLDivElement>(null);
  const motion = useRef<RailMotion | null>(null);
  const put = (position: number) => { if (list.current) list.current.style.transform = `translate3d(0,${position}px,0)`; };
  if (!motion.current) motion.current = new RailMotion(goal, 27.5, put);
  useLayoutEffect(() => put(motion.current!.position));
  useEffect(() => { if (touched.current) motion.current!.to(goal, held.current); else motion.current!.jump(goal); }, [goal]);
  useEffect(() => () => motion.current!.stop(), []);

  const focusPage = useStable(() => focusElement(sentinel.current));
  useEffect(() => { if (!hidden && focusRoot() === document.body && !barFocused && !menu) focusPage(); /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [hidden, menu]);

  const activate = useStable((play = false) => {
    if (!row) return;
    if (row.kind === "collections") return onFolder(row.folders[column]);
    if (row.kind === "channels") return live.fromHome(row.channels[column]);
    const item = row.items[column];
    if (!item) return row.viewAll ? onViewAll(row) : undefined;
    if (play) requestPlayOnOpen(item);
    void openDetails(item);
  });
  const step = (repeat: boolean, change: () => void) => {
    const now = performance.now();
    if (repeat && now - lastStep.current < HOLD_STEP_MS - 10) return;
    held.current = repeat;
    lastStep.current = now;
    touched.current = true;
    setMoved(true);
    change();
  };
  useKeys((press) => {
    if (focusRoot() !== document.body) return false;
    const { key, repeat } = press;
    if (filmOn && behind && /^(up|down|left|right|ok|back)$/.test(key)) { if (!repeat) setStopped(behind); return true; }
    if (barFocused) {
      if (key === "down" || key === "ok") { focusPage(); if (key === "down" && !hasBillboard) return true; return true; }
      return false;
    }
    if (key === "backLong") { toStart(); return true; }
    if (key === "back") {
      if (hasBillboard && !billboard) { setOnBillboard(true); nav.showBar(); return true; }
      nav.showBar(); focusBar(); return true;
    }
    if (billboard) {
      if (key === "up") { focusBar(); return true; }
      if (key === "down") { step(repeat, () => { setOnBillboard(false); if (!rowId && rows[0]) setRowId(rows[0].id); nav.hideBar(); }); return true; }
      return false;
    }
    if (!row) { if (key === "up") focusBar(); return key === "down"; }
    if (key === "left") { step(repeat, () => { if (column > 0) setColumns((all) => ({ ...all, [row.id]: column - 1 })); }); return true; }
    if (key === "right") { step(repeat, () => { if (column < countOf(row) - 1) setColumns((all) => ({ ...all, [row.id]: column + 1 })); }); return true; }
    if (key === "down") { step(repeat, () => { if (index < rows.length - 1) { setRowId(rows[index + 1].id); nav.hideBar(); } }); return true; }
    if (key === "up") {
      if (index === 0) { if (!repeat) { if (hasBillboard) { setOnBillboard(true); nav.showBar(); } else focusBar(); } return true; }
      step(repeat, () => { setRowId(rows[index - 1].id); if (index - 1 === 0 && !hasBillboard) nav.showBar(); });
      return true;
    }
    if (key === "ok") { activate(); return true; }
    if (key === "play" || key === "playpause") { activate(true); return true; }
    if (key === "okLong" || key === "menu") {
      const item = row.items[column];
      if (item && item.id > 0) setMenu({ item, box: rail.current?.box() ?? null, continuing: row.kind === "continue" });
      return true;
    }
    return false;
  }, !hidden, 0);

  // The title above the rows follows the focused card; at "View all" it stays on the last title.
  const item = itemAt(row, column);
  const shown = useMemo<HeroShown | null>(() => {
    if (!row) return null;
    if (row.kind === "collections") { const folder = row.folders[column]; return folder ? { item: null, title: folder.name, overview: folder.collectionDescription ?? "", backdrop: folder.collectionHeroImageUrl || folder.collectionCoverImageUrl } : null; }
    if (row.kind === "channels") {
      const channel = row.channels[column];
      return channel ? { item: null, live: true, title: channel.name, subtitle: channel.group ?? "", overview: onAir(iptvSnapshot.nowNext[channel.id], Date.now()), backdrop: channel.logo || null, logo: null } : null;
    }
    return item ? { item, title: item.title, overview: item.overview, backdrop: item.backdrop } : null;
  }, [row, column, item, iptvSnapshot]);
  const facts = useFacts(shown?.item, 120);

  // In an open card the video fills the card, otherwise the whole screen behind the rows.
  const inOpen = row?.kind === "channels" && style !== "classic";
  const channel = row?.kind === "channels" ? row.channels[column] : null;
  const folder = row?.kind === "collections" ? row.folders[column] : null;
  const clip = (folder as { collectionHeroVideoUrl?: string | null } | null)?.collectionHeroVideoUrl;
  const wanted: HomeVideo | null = hidden || !moved || billboard || barFocused || menu ? null
    : channel ? channelPreviews ? { id: channel.id, channel } : null
      : folder && clip ? { id: folder.id, clip } : null;
  const picture = useHomeVideo(wanted, () => {
    if (!inOpen) return { x: 0, y: 0, width: 1920, height: 1080 };
    const card = rail.current?.box();
    return card ? { x: card.left + 8, y: card.top + 8, width: card.width - 16, height: card.height - 16 } : null;
  });
  const hole = inOpen ? picture?.box ?? null : null;
  const backdrop = shown?.backdrop || (shown?.item && facts?.backdrop) || null;
  const lightFacts = peekFacts(shown?.item, settings.language);

  if (!rows.length) return <div className="page home is-empty" hidden={hidden}><F className="sentinel" elementRef={sentinel} auto />{!hidden && <p className="home-wait">{t("Still loading your catalogue…")}</p>}</div>;
  return (
    <div className={`page home is-${style}`} data-home-ready="" style={hidden ? { visibility: "hidden" } : undefined}>
      {hole && <div className="home-hole" style={{ left: hole.x, top: hole.y, width: hole.width, height: hole.height }} />}
      {style === "cards" && picture && !inOpen && <div className="home-clip-shade" />}
      {style !== "cards" && <Backdrop hole={hole} video={Boolean(picture) && !inOpen} url={backdrop} look={style === "classic" ? "classic" : "hero"} light={style === "cards_hero" && !settings.oledBlack && titleColors && !liteMode && !filmOn && shown?.item ? { logo: lightFacts?.logo, image: shown.item.image } : null}>{behind && <Trailer key={behind.id} preview={behind} large onPlaying={setFilmOn} />}</Backdrop>}
      <F className="sentinel" elementRef={sentinel} auto={!hidden} />
      {style === "cards_hero" && shown && <CinematicHero shown={shown} />}
      {style === "classic" && shown && <ClassicHero shown={shown} compact={roomForCard} />}
      <div className={`home-rows is-${style}`} style={style === "classic" ? { top: rowsTop } : undefined}>
        <div ref={list} className="home-list" style={style === "classic" ? { top: -rowsTop } : undefined}>
          {hasBillboard && <Billboard slides={slides} focused={billboard && !barFocused && !hidden} onMenu={(target) => setMenu({ item: target, box: null })} />}
          {rows.map((entry, at) => Math.abs(at - index) > 3 || at < index - 2 ? null : <div key={entry.id} className="home-row" style={{ top: offsets[at] + (hasBillboard ? boardHeight : 0) }}>
            <Rail handle={at === index ? rail : undefined} row={entry} at={columnOf(entry)} held={held.current} focused={at === index && !billboard && !barFocused && !hidden}
              dimmed={style === "cards_hero" ? at !== index : !billboard && at !== index} style={style} accent={accent} playing={at === index && inOpen ? picture?.id : undefined} preview={at === index && inCard ? preview : null} />
          </div>)}
        </div>
      </div>
      {menu && <CardMenu menu={menu} onClose={() => setMenu(null)} onOpen={(target) => void openDetails(target)} />}
    </div>
  );
}
void toast;
