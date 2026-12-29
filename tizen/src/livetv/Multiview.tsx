// Up to four channels or games on one screen (Android's MultiviewOverlay.kt and MultiviewPicker.kt).
// A Samsung app gets one video decoder ("Simultaneous Video Playback" is for signage screens only),
// so the highlighted tile plays, with sound, and the others show their logo and what is on.
import { useEffect, useMemo, useRef, useState } from "react";
import { audioAfterRemoval, MULTIVIEW_MAX_TILES } from "@/lib/multiview";
import type { IptvChannel } from "@/lib/types";
import { F, focusElement, Overlay } from "~/ui/focus";
import { Icon, Spinner, useDebounced, useT } from "~/ui/kit";
import type { IconName } from "~/ui/icons";
import type { LiveStatus } from "./livePlayer";
import { Logo } from "./Search";

export const CAPACITY = MULTIVIEW_MAX_TILES;
export interface Tile {
  key: string; title: string; channel: IptvChannel;
  /** The other channels of the same game, best first. */ alternates?: IptvChannel[];
  /** A second line for the picker. */ subtitle?: string;
  /** Asks a sports add-on for its streams; the tile has nothing to play until then. */ resolve?: () => Promise<IptvChannel[]>;
}
export const channelTile = (channel: IptvChannel, subtitle?: string): Tile => ({ key: `channel:${channel.id}`, title: channel.name, channel, subtitle });

/** null: there is no room. A channel or game that is already there leaves the list as it is. */
export function withTile(tiles: Tile[], tile: Tile, playing?: Tile | null): Tile[] | null {
  // The first one brings the playing channel along, so both stand side by side at once.
  const list = !tiles.length && playing && playing.channel.id !== tile.channel.id ? [playing] : tiles;
  if (list.some((own) => own.key === tile.key || own.channel.id === tile.channel.id)) return list;
  return list.length >= CAPACITY ? null : [...list, tile];
}

interface Cell { x: number; y: number; width: number; height: number }
const cell = (x: number, y: number, width: number, height: number): Cell => ({ x, y, width, height });
export const cellsOf = (count: number): Cell[] => count <= 1 ? [cell(0, 0, 1, 1)] : count === 2 ? [cell(0, .25, .5, .5), cell(.5, .25, .5, .5)]
  : count === 3 ? [cell(0, 0, 2 / 3, 1), cell(2 / 3, 0, 1 / 3, .5), cell(2 / 3, .5, 1 / 3, .5)] : [cell(0, 0, .5, .5), cell(.5, 0, .5, .5), cell(0, .5, .5, .5), cell(.5, .5, .5, .5)];
export const boxOf = (count: number, index: number) => {
  const own = cellsOf(count)[index] ?? cell(0, 0, 1, 1);
  return { x: Math.round(own.x * 1920) + 6, y: Math.round(own.y * 1080) + 6, width: Math.round(own.width * 1920) - 12, height: Math.round(own.height * 1080) - 12 };
};
/** The nearest tile in that direction, or the same one at an edge. */
export function neighbour(index: number, key: "left" | "right" | "up" | "down", count: number): number {
  const cells = cellsOf(count), from = cells[index];
  if (!from) return 0;
  let best = index, low = Infinity;
  cells.forEach((own, at) => {
    const dx = own.x + own.width / 2 - from.x - from.width / 2, dy = own.y + own.height / 2 - from.y - from.height / 2;
    const [along, across] = key === "left" ? [-dx, dy] : key === "right" ? [dx, dy] : key === "up" ? [-dy, dx] : [dy, dx];
    const score = along + 2 * Math.abs(across);
    if (at !== index && along > .01 && score < low) { low = score; best = at; }
  });
  return best;
}
export const cellCount = (tiles: number) => Math.max(1, Math.min(MULTIVIEW_MAX_TILES, tiles + (tiles < CAPACITY ? 1 : 0)));

export interface Catalog { channels: IptvChannel[]; favorites: IptvChannel[]; group: IptvChannel[]; nowTitle: (id: string) => string | undefined }

export function Multiview({ tiles, audio, status, candidates, catalog, onTiles, onAudio, onFullscreen, onClose }: {
  tiles: Tile[]; audio: number; status: LiveStatus; /** Games to add; for channels there is the catalog. */ candidates: Tile[]; catalog: Catalog | null;
  onTiles: (tiles: Tile[], audio: number) => void; onAudio: (index: number) => void; onFullscreen: (tile: Tile) => void; onClose: () => void;
}) {
  const t = useT();
  const canAdd = tiles.length < CAPACITY, count = cellCount(tiles.length);
  const [cursor, setCursor] = useState(audio);
  const [menu, setMenu] = useState<number | null>(null);
  // -1 adds one; otherwise the tile that is swapped.
  const [picking, setPicking] = useState<number | null>(null);
  const at = Math.min(cursor, count - 1);
  const select = (index: number) => { setCursor(index); if (index < tiles.length) onAudio(index); };
  const addLabel = t(catalog ? "Add channel" : "Add game");
  const chosen = menu !== null ? tiles[menu] : undefined;
  return <Overlay className="multi" onClose={onClose} onKey={(press) => press.key !== "back" && !["up", "down", "left", "right", "ok"].includes(press.key)}>
    <F className="multi-keys" auto onKey={(press) => {
      const { key } = press;
      if (key === "left" || key === "right" || key === "up" || key === "down") { select(neighbour(at, key, count)); return true; }
      return key === "okLong";
    }} onOk={() => { if (at >= tiles.length) setPicking(-1); else setMenu(at); }} />
    {cellsOf(count).map((own, index) => {
      const tile = tiles[index], box = boxOf(count, index), plays = index === audio;
      return <div key={tile?.key ?? "add"} className={`multi-cell ${index === at ? "is-on" : ""} ${tile && plays && status !== "failed" ? "is-video" : ""}`} style={{ left: box.x, top: box.y, width: box.width, height: box.height }}>
        {tile ? <>
          {!plays && <div className="multi-still"><Logo channel={tile.channel} className="multi-logo" /><p>{tile.subtitle ?? catalog?.nowTitle(tile.channel.id)}</p></div>}
          {plays && status === "loading" && <Spinner size={28} className="multi-wait" />}
          {plays && status === "failed" && <div className="multi-failed">{t("This channel did not start.")}</div>}
          <span className="multi-name">{plays && tiles.length > 1 && <Icon name="volumeUp" size={14} />}<b>{tile.title}</b></span>
        </> : <div className="multi-add"><Icon name="add" size={40} /><span>{addLabel}</span></div>}
      </div>;
    })}
    {tiles.length <= 1 && at === 0 && <div className="multi-hint">{t(catalog ? "Add up to %1$d channels. Arrows pick the channel you hear, OK for options." : "Add up to %1$d games. Arrows pick the game you hear, OK for options.", CAPACITY)}</div>}

    {menu !== null && chosen && <Overlay className="scrim" onClose={() => setMenu(null)}><div className="multi-menu" data-group="" data-lock="all">
      <h3>{chosen.title}</h3>
      {([
        ["Watch full screen", "fullscreen", () => onFullscreen(chosen)], [catalog ? "Swap channel" : "Swap game", "swapHoriz", () => setPicking(menu)],
        ...(canAdd ? [[catalog ? "Add channel" : "Add game", "add", () => setPicking(-1)]] : []),
        ["Remove from multiview", "close", () => onTiles(tiles.filter((_, index) => index !== menu), audioAfterRemoval(audio, menu, tiles.length - 1))],
        ["Close multiview", "close", onClose]
      ] as Array<[string, IconName, () => void]>).map(([label, icon, run], index) => <F key={label} className="multi-row" auto={index === 0} onOk={() => { setMenu(null); run(); }}><Icon name={icon} size={18} />{t(label)}</F>)}
    </div></Overlay>}
    {picking !== null && <MultiviewPicker candidates={candidates} catalog={catalog} present={new Set(tiles.map(({ key }) => key))} onClose={() => setPicking(null)} onPick={(tile) => {
      setPicking(null);
      if (picking >= 0) onTiles(tiles.map((old, index) => index === picking ? tile : old), audio);
      else { setCursor(tiles.length); onTiles([...tiles, tile], tiles.length); }
    }} />}
  </Overlay>;
}

const LIMIT = 300;
const fold = (value: string) => value.toLowerCase().normalize("NFD").replace(/[\u0300-\u036f]/g, "");
/** Every word must be in the name; names that start with the query come first. */
export function pickerSearch<V>(items: V[], query: string, text: (item: V) => string): V[] {
  const wanted = fold(query).trim(), words = wanted.split(" ").filter(Boolean), found: V[][] = [[], [], []];
  if (!words.length) return [];
  for (const item of items) {
    const name = fold(text(item));
    if (!words.every((word) => name.includes(word))) continue;
    found[name.startsWith(wanted) ? 0 : name.includes(` ${wanted}`) ? 1 : 2].push(item);
    if (found[0].length >= LIMIT) break;
  }
  return found[0].concat(found[1], found[2]).slice(0, LIMIT);
}

type Row = { key: string; title: string; subtitle?: string; channel?: IptvChannel; icon?: IconName; more?: boolean; run: () => void };
function MultiviewPicker({ candidates, catalog, present, onPick, onClose }: { candidates: Tile[]; catalog: Catalog | null; present: Set<string>; onPick: (tile: Tile) => void; onClose: () => void }) {
  const t = useT();
  const [query, setQuery] = useState("");
  const typed = useDebounced(query.trim(), 200);
  // The lists stay as they were when the window opened: a guide that comes in must not move the rows.
  const [own] = useState(() => catalog && { ...catalog, groups: Array.from(catalog.channels.reduce((all, { group }) => { const name = group?.trim(); return name ? all.set(name, (all.get(name) ?? 0) + 1) : all; }, new Map<string, number>())) });
  const [tab, setTab] = useState<"favorites" | "group" | "groups">(own?.favorites.length ? "favorites" : own?.group.length ? "group" : "groups");
  const [open, setOpen] = useState<string | null>(null);
  const input = useRef<HTMLInputElement>(null), list = useRef<HTMLDivElement>(null), field = useRef<HTMLDivElement>(null);
  const rows = useMemo<Row[]>(() => {
    const channel = (entry: IptvChannel): Row => ({ key: `channel:${entry.id}`, title: entry.name, subtitle: own?.nowTitle(entry.id), channel: entry, run: () => onPick(channelTile(entry, own?.nowTitle(entry.id))) });
    const game = (tile: Tile): Row => ({ key: tile.key, title: tile.title, subtitle: tile.subtitle ?? (tile.channel.name !== tile.title ? tile.channel.name : undefined), run: () => onPick(tile) });
    const all = !own ? (typed ? pickerSearch(candidates, typed, (tile) => `${tile.title} ${tile.channel.name}`) : candidates).map(game)
      : typed ? pickerSearch(own.channels, typed, ({ name }) => name).map(channel)
      : tab === "favorites" ? own.favorites.map(channel) : tab === "group" ? own.group.slice(0, LIMIT).map(channel)
      : open !== null ? [{ key: "back", title: open, subtitle: t("Back to all groups"), icon: "arrowBack" as const, run: () => setOpen(null) }, ...own.channels.filter(({ group }) => group?.trim() === open).slice(0, LIMIT).map(channel)]
      : own.groups.map(([name, count]): Row => ({ key: `group:${name}`, title: name, subtitle: t("%1$d channels", count), icon: "folder", more: true, run: () => setOpen(name) }));
    return all.filter(({ key }) => !present.has(key));
  }, [candidates, own, typed, tab, open]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { if (list.current) { list.current.scrollTop = 0; focusElement(list.current.querySelector("[data-f]") ?? field.current, true); } else focusElement(field.current); }, [open]);
  const chip = (id: typeof tab, label: string) => <F className={`multi-chip ${tab === id ? "is-chosen" : ""}`} onOk={() => { setTab(id); setOpen(null); }}>{label}</F>;
  return <Overlay className="scrim" onClose={() => { if (open !== null && !query.trim()) setOpen(null); else onClose(); }}><div className="multi-picker">
    <h3>{t(own ? "Add a channel" : "Live games")}</h3>
    <F className="multi-field" elementRef={field} onOk={() => input.current?.focus()}>
      <Icon name="search" size={18} />
      <input ref={input} value={query} tabIndex={-1} spellCheck={false} autoComplete="off" placeholder={t(own ? "Search all channels" : "Search games")} onChange={(event) => setQuery(event.target.value)} />
    </F>
    {own && !query.trim() && <div className="multi-chips" data-group="" data-lock="x">
      {own.favorites.length > 0 && chip("favorites", t("Favorites (%1$d)", own.favorites.length))}
      {own.group.length > 0 && chip("group", t("This group"))}
      {chip("groups", t("All groups (%1$d)", own.groups.length))}
    </div>}
    {rows.length ? <div ref={list} className="multi-list" data-scroll="y" data-edge="0" data-group="">
      {rows.map((row) => <F key={row.key} className="multi-item" onOk={row.run}>
        {row.channel ? <Logo channel={row.channel} /> : row.icon && <Icon name={row.icon} size={22} />}
        <span className="grow"><b>{row.title}</b>{row.subtitle && <small>{row.subtitle}</small>}</span>
        {row.more && <Icon name="chevronRight" size={24} />}
      </F>)}
    </div> : <><p>{query.trim() ? t("Nothing found for “%1$s”.", query.trim()) : t(own ? "No channels here yet." : "No other live games with a channel right now.")}</p>
      <F className="multi-row" onOk={onClose}><Icon name="close" size={18} />{t("Close")}</F></>}
  </div></Overlay>;
}
