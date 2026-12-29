// Covers or songs with a painted focus: only the lines near the screen exist, and the line in focus
// stands at 30% of the screen, as in every list on Android TV.
import { useRef, useState, type ReactNode } from "react";
import type { MusicAlbum, MusicTrack } from "@/lib/music/types";
import type { IconName } from "~/ui/icons";
import { F, focusElement } from "~/ui/focus";
import { Glide, useBox } from "~/ui/Glide";
import { Icon, useStable, useT } from "~/ui/kit";
import { HOLD_STEP_MS } from "~/ui/motion";
import { albumCard, heightOfSong, songLine, useSongs, type SongProps } from "./parts";
import { places } from "./places";

type Part = "row" | "menu";
interface Props {
  /** The list's name for the focus, and the key under which its place is remembered. */
  part: string; memory: string;
  count: number; columns?: number;
  /** All in screen pixels: a column with its gap, each line, the room between lines and around. */
  cell?: number; height: (line: number) => number; gap?: number; pad: { top: number; bottom: number; left: number };
  /** Every line has a button at its end. */
  button?: boolean; /** Holding OK does nothing: the button is not a menu. */ still?: boolean;
  onOk: (index: number) => void; onMenu?: (index: number) => void; onLeft?: () => void;
  children: (index: number, part: Part | null) => ReactNode; auto?: boolean;
}
export function List({ part, memory, count, columns = 1, cell = 0, height, gap = 0, pad, button = false, still = false, onOk, onMenu, onLeft, children, auto }: Props) {
  const box = useRef<HTMLDivElement>(null);
  const { height: view } = useBox(box);
  const [, renew] = useState(0);
  const [focused, setFocused] = useState(false), [side, setSide] = useState<Part>("row");
  const held = useRef(false), last = useRef(0), touched = useRef(places.has(memory));
  const at = Math.max(0, Math.min(places.get(memory) ?? 0, count - 1)), lines = Math.ceil(count / columns), line = Math.floor(at / columns);
  const tops: number[] = [];
  let bottom = pad.top;
  for (let index = 0; index < lines; index++) { tops.push(bottom); bottom += height(index) + gap; }
  const end = bottom - gap + pad.bottom, size = height(line) ?? 0;
  const goal = touched.current && view ? Math.max(0, Math.min(end - view, tops[line] - (view * 0.7 < size ? view - size : view * 0.3))) : 0;
  const go = useStable((next: number, repeat: boolean) => {
    held.current = repeat; last.current = performance.now(); touched.current = true;
    places.set(memory, next);
    renew((turn) => turn + 1);
  });
  const shown: number[] = [];
  for (let index = 0; index < lines; index++) if (tops[index] + height(index) > goal - 600 && tops[index] < goal + view + 600) for (let column = 0; column < columns && index * columns + column < count; column++) shown.push(index * columns + column);
  return <F className="m-list" data-part={part} auto={auto} elementRef={box} onOk={() => { if (side === "menu") onMenu?.(at); else onOk(at); }}
    onFocus={() => { setFocused(true); if (!touched.current) go(at, false); }} onBlur={() => setFocused(false)}
    onKey={(press) => {
      const { key, repeat } = press;
      if (key === "okLong" || key === "menu") { if (onMenu && !still) onMenu(at); return true; }
      if (key !== "up" && key !== "down" && key !== "left" && key !== "right") return false;
      if (repeat && performance.now() - last.current < HOLD_STEP_MS - 10) return true;
      if (key === "left" || key === "right") {
        if (button) { if (key === "right") setSide("menu"); else if (side === "menu") setSide("row"); else if (!repeat) onLeft?.(); return true; }
        const next = at + (key === "right" ? 1 : -1);
        if (Math.floor(next / columns) === line && next >= 0 && next < count) go(next, repeat);
        else if (key === "left" && !repeat) onLeft?.();
        return true;
      }
      if (key === "up" && line === 0) return repeat;
      if (key === "down" && line === lines - 1) return true;
      go(Math.min(count - 1, at + (key === "down" ? columns : -columns)), repeat);
      return true;
    }}>
    <Glide to={goal} held={held.current} className="m-list-in">
      {shown.map((index) => <div key={index} className="m-list-cell" style={{ top: tops[Math.floor(index / columns)], left: pad.left + (index % columns) * cell, ...(columns === 1 ? { right: pad.left } : {}) }}>{children(index, focused && index === at ? side : null)}</div>)}
    </Glide>
  </F>;
}

/** A grid of albums or artists: `width` is the width of a cover in dp. */
export function Grid({ count, columns, width, two = true, ...rest }: Omit<Props, "height" | "cell" | "gap" | "pad" | "button"> & { width: number; /** Some cards have a second line. */ two?: boolean }) {
  return <List {...rest} count={count} columns={columns} cell={(width + 20) * 2} height={() => (width + 10 + 17.6 + (two ? 15.2 : 0)) * 2} gap={44} pad={{ top: 24, bottom: 96, left: 0 }} />;
}
export const AlbumGrid = ({ albums, ...rest }: Omit<Parameters<typeof Grid>[0], "count" | "children"> & { albums: MusicAlbum[] }) =>
  <Grid {...rest} count={albums.length}>{(index, focused) => albumCard(albums[index], rest.width, Boolean(focused))}</Grid>;

export function Songs({ tracks, onPlay, onMenu, icon = "more", number, artist, cover, plain = false, ...rest }: {
  part: string; memory: string; tracks: MusicTrack[]; onPlay: (index: number) => void; onMenu: (index: number) => void; onLeft?: () => void; auto?: boolean;
  icon?: IconName; number?: (track: MusicTrack, index: number) => number; artist?: (track: MusicTrack) => boolean; cover?: boolean; /** Nothing here counts as playing or missing. */ plain?: boolean;
}) {
  const t = useT(), look = useSongs();
  const props = (index: number): Omit<SongProps, "focused"> => ({ track: tracks[index], ...(plain ? { playing: false, moving: false, missing: false } : look(tracks[index])), number: number?.(tracks[index], index), artist: artist?.(tracks[index]) ?? true, cover });
  const heights = tracks.map((_, index) => heightOfSong(props(index)));
  return <List {...rest} count={tracks.length} height={(index) => heights[index] ?? 0} pad={{ top: 0, bottom: 96, left: 0 }} button still={icon !== "more"} onOk={onPlay} onMenu={onMenu}>
    {(index, part) => <div className="m-line" style={{ height: heights[index] }}>{songLine(t, { ...props(index), focused: part })}<span className={`m-round ${part === "menu" ? "is-focused" : ""}`} style={{ width: 88, height: 88 }}><Icon name={icon} size={22} /></span></div>}
  </List>;
}
export const focusPart = (part: string) => focusElement(document.querySelector(`.music [data-part="${part}"]`), true);
