// A page of cards under the title in focus, with tabs and genres that scroll along
// (Android's CollectionItemsGrid).
import { useEffect, useRef, useState, type ReactNode } from "react";
import type { MediaItem, MediaType } from "@/lib/types";
import { CardGrid } from "~/ui/CardGrid";
import { F, focusElement, focusRoot, useKeys } from "~/ui/focus";
import { useBox } from "~/ui/Glide";
import { Spinner, useAccent, useStable, useT } from "~/ui/kit";
import { MediaCard, useKindDate } from "~/ui/MediaCard";
import { HOLD_STEP_MS } from "~/ui/motion";
import { CollectionBackdrop, CollectionSpotlight, usePreview } from "./Spotlight";

export interface Tabs { types: MediaType[]; type: MediaType; onType: (type: MediaType) => void; genres: Array<{ id: number; label: string }>; genre: number | null; onGenre: (genre: number | null) => void }
type Zone = "tabs" | "genres" | "grid";
const LEFT = 84, GAP = 24;
const Chip = ({ label, set, on }: { label: ReactNode; set: boolean; on: boolean }) => <span data-t="" className={`col-chip ${set ? "is-set" : ""} ${on ? "is-on" : ""}`}>{label}</span>;

/** The grid is made anew for another list; the head's height is kept outside it. */
function Head({ onHeight, children }: { onHeight: (height: number) => void; children: ReactNode }) {
  const box = useRef<HTMLDivElement>(null), { height } = useBox(box);
  useEffect(() => { if (height) onHeight(height); }, [height, onHeight]);
  return <div ref={box}>{children}</div>;
}

export function GridPage({ scope, title, hero, description, items, loading, more, empty, poster, tabs, hidden, onNear, onOpen, onClose }: {
  /** Another list keeps its own place. */
  scope: string; title: string; hero?: string | null; description?: string | null; items: MediaItem[]; loading: boolean; more: boolean; empty: string; poster: boolean; tabs?: Tabs;
  hidden: boolean; onNear: (index: number) => void; onOpen: (item: MediaItem) => void; onClose: () => void;
}) {
  const t = useT(), accent = useAccent(), kindDate = useKindDate();
  const places = useRef<Record<string, { card: number; scroll: { current: number } }>>({});
  const place = places.current[scope] ??= { card: 0, scroll: { current: 0 } };
  const [, renew] = useState(0);
  const [spot, setSpot] = useState<{ zone: Zone; at: number }>({ zone: tabs ? "tabs" : "grid", at: Math.max(0, tabs?.types.indexOf(tabs.type) ?? 0) });
  const zone: Zone = spot.zone === "grid" && !items.length && tabs ? "tabs" : spot.zone === "genres" && !tabs?.genres.length ? "tabs" : spot.zone;
  const card = Math.max(0, Math.min(place.card, items.length - 1));
  const width = poster ? 105 : 210, columns = poster ? 7 : 4;
  const cell = (1920 - LEFT * 2 + GAP) / columns;
  const line = (poster ? 315 : 236) + (poster ? 96 : 56) + 28;
  const preview = usePreview(items[card] ?? null, scope);
  const page = useRef<HTMLDivElement>(null), holder = useRef<HTMLDivElement>(null);
  const [height, setHeight] = useState(0);
  const held = useRef(false), last = useRef(0);
  const focusPage = useStable(() => focusElement(holder.current));
  useEffect(() => { if (!hidden && focusRoot() === document.body) focusPage(); }, [hidden, focusPage]);
  useEffect(() => { if (!hidden) onNear(card + columns * 3); });

  const chips = (name: Zone) => Array.from(page.current!.querySelectorAll<HTMLElement>(`[data-zone="${name}"] [data-t]`)).map((element) => element.getBoundingClientRect());
  const middle = (box: DOMRect | undefined) => box ? (box.left + box.right) / 2 : 0;
  const nearest = (boxes: DOMRect[], x: number, among = boxes) => among.reduce((best, box) => Math.abs(middle(box) - x) < Math.abs(middle(boxes[best]) - x) ? boxes.indexOf(box) : best, boxes.indexOf(among[0]));
  const go = (next: Zone, at: number) => { if (next === "grid") { place.card = at; } setSpot({ zone: next, at }); renew((n) => n + 1); };
  const toGrid = (x: number) => { if (items.length) go("grid", Math.min(items.length - 1, Math.max(0, Math.min(columns - 1, Math.floor((x - LEFT) / cell))))); };
  useKeys(({ key, repeat }) => {
    if (focusRoot() !== document.body) return false;
    if (key === "back") { if (!repeat) onClose(); return true; }
    const now = performance.now();
    if (key === "left" || key === "right" || key === "up" || key === "down") {
      if (repeat && now - last.current < HOLD_STEP_MS - 10) return true;
      last.current = now;
      held.current = repeat;
    }
    const side = key === "left" ? -1 : key === "right" ? 1 : 0;
    if (zone === "tabs" && tabs) {
      const at = Math.min(spot.at, tabs.types.length - 1);
      if (side) { go("tabs", Math.max(0, Math.min(tabs.types.length - 1, at + side))); return true; }
      if (key === "down") { if (tabs.genres.length) go("genres", tabs.genres.findIndex((genre) => genre.id === tabs.genre) + 1); else toGrid(middle(chips("tabs")[at])); return true; }
      if (key === "ok") { tabs.onType(tabs.types[at]); return true; }
      return key === "up" || key === "okLong";
    }
    if (zone === "genres" && tabs) {
      const boxes = chips("genres"), here = boxes[spot.at], x = middle(here);
      if (side) { const next = boxes[spot.at + side]; if (next && Math.abs(next.top - here.top) < 8) go("genres", spot.at + side); return true; }
      if (key === "up" || key === "down") {
        const lines = boxes.filter((box) => key === "up" ? box.bottom <= here.top + 2 : box.top >= here.bottom - 2);
        const edge = key === "up" ? Math.max(...lines.map((box) => box.top)) : Math.min(...lines.map((box) => box.top));
        if (lines.length) go("genres", nearest(boxes, x, lines.filter((box) => Math.abs(box.top - edge) < 8)));
        else if (key === "up") go("tabs", nearest(chips("tabs"), x));
        else toGrid(x);
        return true;
      }
      if (key === "ok") { tabs.onGenre(spot.at ? tabs.genres[spot.at - 1].id : null); return true; }
      return key === "okLong";
    }
    if (!items.length) return key !== "ok";
    if (side) { const next = card + side; if (next >= 0 && next < items.length && Math.floor(next / columns) === Math.floor(card / columns)) go("grid", next); return true; }
    if (key === "down") { const lines = Math.floor((items.length - 1) / columns); if (Math.floor(card / columns) < lines) go("grid", Math.min(items.length - 1, card + columns)); return true; }
    if (key === "up") {
      if (card >= columns) { go("grid", card - columns); return true; }
      if (!tabs) return true;
      const x = LEFT + (card % columns) * cell + width;
      if (tabs.genres.length) { const boxes = chips("genres"), low = Math.max(...boxes.map((box) => box.top)); go("genres", nearest(boxes, x, boxes.filter((box) => Math.abs(box.top - low) < 8))); }
      else go("tabs", nearest(chips("tabs"), x));
      return true;
    }
    if (key === "ok") { onOpen(items[card]); return true; }
    return key === "okLong";
  }, !hidden, 3);

  const wait = loading && !items.length, count = wait ? columns * 3 : items.length;
  return <div ref={page} className="page col-page" style={{ ["--accent" as string]: accent, ...(hidden ? { visibility: "hidden" as const } : {}) }}>
    <CollectionBackdrop preview={preview} hero={hero} />
    <F className="lib-holder" elementRef={holder} auto={!hidden} />
    <CollectionSpotlight title={title} preview={preview} description={description} />
    <CardGrid key={scope} count={count} columns={columns} at={card} cell={cell} line={line} gap={poster ? 36 : 28} pad={{ top: poster ? 20 : 12, bottom: poster ? 116 : 108, left: LEFT }} held={held.current} scroll={place.scroll}
      before={tabs && { focused: zone !== "grid", height, node: <Head onHeight={setHeight}>
        <div className="col-chips" data-zone="tabs">{tabs.types.map((type, index) => <Chip key={type} label={t(type === "movie" ? "Movies" : "Series")} set={type === tabs.type} on={!hidden && zone === "tabs" && index === Math.min(spot.at, tabs.types.length - 1)} />)}</div>
        {tabs.genres.length > 0 && <div className="col-chips is-genres" data-zone="genres">{[null, ...tabs.genres].map((genre, index) => <Chip key={genre?.id ?? 0} label={t(genre?.label ?? "All Genres")} set={(genre?.id ?? null) === tabs.genre} on={!hidden && zone === "genres" && index === spot.at} />)}</div>}
      </Head> }}
      after={!wait && !items.length && !more ? { focused: false, height: 640, node: <div className="col-none">{empty}</div> } : more && !wait ? { focused: false, height: 104, node: <div className="col-more"><Spinner size={20} /></div> } : undefined}>
      {(index) => wait ? <i className="col-wait" style={{ width: width * 2, height: poster ? 315 : 236 }} /> : <MediaCard item={items[index]} width={width} wide={!poster} lines={poster ? 2 : 1} focused={!hidden && zone === "grid" && index === card} sub={kindDate(items[index])} />}
    </CardGrid>
  </div>;
}
