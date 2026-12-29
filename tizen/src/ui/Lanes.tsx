// A page like the video Home: rows that move under a large headline, with the focused row always
// right below it (Android's RowUnderHero). The News and Music pages are made of it.
import { memo, useEffect, useImperativeHandle, useLayoutEffect, useRef, useState, type ReactNode, type Ref } from "react";
import { HOLD_STEP_MS, RailMotion } from "./motion";
import { useStable } from "./kit";

export interface Lane {
  id: string; title?: ReactNode;
  /** What makes a card itself again when the row changes. */
  keys: string[];
  /** Screen pixels; without it every card is as wide as it likes. */
  width?: number;
  /** From the top of the row to its cards, and from there to the next row. */
  head: number; height: number;
  gap?: number;
  /** The remote is on something further into the card than its left side. */
  inset?: number;
  card: (index: number, focused: boolean) => ReactNode;
}
export interface Spot { lane: string; key: string }
const START = 72, VIEW = 1920;

interface LaneHandle { places(): number[] }
/** Where a row stands: the focused card's left side at 30% of the screen, like every list on Android TV. */
const LaneView = memo(function LaneView({ lane, at, focused, dimmed, held, still, start, handle }: { start: number; lane: Lane; at: number; focused: boolean; dimmed: boolean; held: boolean; still: boolean; handle: Ref<LaneHandle> }) {
  const strip = useRef<HTMLDivElement>(null);
  const { width, gap = 24, inset = 0, keys } = lane;
  const [edges, setEdges] = useState<number[]>([]);
  useLayoutEffect(() => {
    if (width !== undefined) return;
    const next = Array.from(strip.current!.children, (child) => (child as HTMLElement).offsetLeft);
    const last = strip.current!.lastElementChild as HTMLElement | null;
    if (last) next.push(last.offsetLeft + last.offsetWidth + gap);
    if (next.join() !== edges.join()) setEdges(next);
  });
  const leftOf = (index: number) => width !== undefined ? index * (width + gap) : edges[index] ?? 0;
  const total = width !== undefined ? keys.length * (width + gap) - gap : (edges[edges.length - 1] ?? 0) - gap;
  // A row that nobody touched stays at its beginning.
  const wanted = useRef(0);
  if (at >= 0) wanted.current = at;
  const goal = Math.max(0, Math.min(start * 2 + total - VIEW, start + inset + leftOf(Math.min(wanted.current, keys.length - 1)) - VIEW * 0.3));
  const slot = (width ?? 240) + gap;
  const [near, setNear] = useState(goal);
  const nearNow = useRef(goal);
  const place = (position: number) => {
    if (Math.abs(position - nearNow.current) >= slot) { nearNow.current = position; setNear(position); }
    if (strip.current) strip.current.style.transform = `translate3d(${start - position}px,0,0)`;
  };
  const latest = useRef(place);
  latest.current = place;
  const motion = useRef<RailMotion | null>(null);
  if (!motion.current) motion.current = new RailMotion(goal, 27.5, (position) => latest.current(position));
  useLayoutEffect(() => { latest.current(motion.current!.position); });
  useLayoutEffect(() => { if (motion.current!.goal !== goal) { if (still) motion.current!.jump(goal); else motion.current!.to(goal, held); } }, [goal, held, still]);
  useEffect(() => () => motion.current!.stop(), []);
  useImperativeHandle(handle, () => ({
    places: () => keys.map((_, index) => start - motion.current!.goal + leftOf(index) + (width ?? (leftOf(index + 1) - gap - leftOf(index))) / 2)
  }));
  const from = width === undefined ? 0 : Math.max(0, Math.floor((near - start) / slot) - 1), to = width === undefined ? keys.length - 1 : Math.min(keys.length - 1, Math.ceil((near + VIEW) / slot) + 1);
  const shown: number[] = [];
  for (let index = from; index <= to; index++) shown.push(index);
  return <div className={`lane ${dimmed ? "is-dimmed" : ""}`} style={{ height: lane.head + lane.height }}>
    {lane.title !== undefined && <div className="lane-title">{lane.title}</div>}
    <div ref={strip} className={`lane-strip ${width === undefined ? "is-loose" : ""}`} style={{ top: lane.head }}>
      {shown.map((index) => <div key={keys[index]} className="lane-card" style={width !== undefined ? { left: index * slot, width } : { marginRight: gap }}>{lane.card(index, focused && index === at)}</div>)}
    </div>
  </div>;
});

export interface LanesHandle {
  /** false: there is nothing further that way. */
  move(direction: "up" | "down" | "left" | "right", repeat: boolean): boolean;
}
/** `spot` null keeps the cursor on the first card, whichever that becomes. `start` is the room beside the
 *  rows, `lift` what the list goes up by once the remote is in it, `after` stands below the last row. */
export function Lanes({ lanes, spot, onSpot, focused, top, handle, allLit = false, start = START, lift = 0, after }: { lanes: Lane[]; spot: Spot | null; onSpot: (spot: Spot) => void; focused: boolean; top: number; handle: Ref<LanesHandle>; allLit?: boolean; start?: number; lift?: number; after?: ReactNode }) {
  const { lane: laneAt, card: cardAt } = resolve(lanes, spot);
  const views = useRef(new Map<string, LaneHandle | null>());
  const touched = useRef<Record<string, number>>({});
  const held = useRef(false), last = useRef(0), moving = useRef(false);
  const lane = lanes[laneAt] as Lane | undefined;
  if (lane) touched.current[lane.id] = cardAt;
  const offsets: number[] = [];
  lanes.reduce((sum, entry) => { offsets.push(sum); return sum + entry.head + entry.height; }, 0);
  const goal = -(offsets[laneAt] ?? 0) - lift, lifted = useRef(lift);
  const list = useRef<HTMLDivElement>(null);
  const put = (position: number) => { if (list.current) list.current.style.transform = `translate3d(0,${position}px,0)`; };
  const motion = useRef<RailMotion | null>(null);
  if (!motion.current) motion.current = new RailMotion(goal, 27.5, put);
  useLayoutEffect(() => put(motion.current!.position));
  // Rows that come or grow above the cursor do not move the page: only the viewer does.
  useLayoutEffect(() => { if (motion.current!.goal === goal) return; if (moving.current || lifted.current !== lift) motion.current!.to(goal, held.current); else motion.current!.jump(goal); moving.current = false; lifted.current = lift; }, [goal, lift]);
  useEffect(() => () => motion.current!.stop(), []);
  const move = useStable((direction: "up" | "down" | "left" | "right", repeat: boolean) => {
    if (!lane) return false;
    const now = performance.now();
    if (repeat && now - last.current < HOLD_STEP_MS - 10) return true;
    held.current = repeat;
    if (direction === "left" || direction === "right") {
      const next = cardAt + (direction === "right" ? 1 : -1);
      if (next < 0 || next >= lane.keys.length) return false;
      last.current = now; moving.current = true;
      onSpot({ lane: lane.id, key: lane.keys[next] });
      return true;
    }
    const target = lanes[laneAt + (direction === "down" ? 1 : -1)];
    if (!target) return false;
    // The card right above or below, by what is on the screen.
    const from = views.current.get(lane.id)?.places()[cardAt] ?? VIEW * 0.3, places = views.current.get(target.id)?.places() ?? [];
    let best = 0;
    places.forEach((place, index) => { if (Math.abs(place - from) < Math.abs(places[best] - from)) best = index; });
    last.current = now; moving.current = true;
    onSpot({ lane: target.id, key: target.keys[best] ?? target.keys[0] });
    return true;
  });
  useImperativeHandle(handle, () => ({ move }), [move]);
  return <div className="lanes" style={{ top }}><div ref={list} className="lanes-list">
    {lanes.map((entry, index) => {
      const near = index >= laneAt - 2 && offsets[index] < (offsets[laneAt] ?? 0) + 1500;
      if (!near) return null;
      return <div key={entry.id} className="lanes-row" style={{ top: offsets[index] }}>
        <LaneView lane={entry} start={start} at={index === laneAt ? cardAt : touched.current[entry.id] ?? -1} focused={focused && index === laneAt} dimmed={!allLit && index !== laneAt} held={held.current} still={!moving.current && index !== laneAt} handle={(view) => { views.current.set(entry.id, view); }} />
      </div>;
    })}
    {after && <div className="lanes-row" style={{ top: lanes.reduce((sum, entry) => sum + entry.head + entry.height, 0) }}>{after}</div>}
  </div></div>;
}

/** The spot as numbers; what is gone gives way to what stands in its place. */
const lastLane = new WeakMap<Spot, number>();
export function resolve(lanes: Lane[], spot: Spot | null): { lane: number; card: number } {
  if (!spot) return { lane: 0, card: 0 };
  const found = lanes.findIndex((lane) => lane.id === spot.lane);
  if (found >= 0) lastLane.set(spot, found);
  const lane = found >= 0 ? found : Math.max(0, Math.min(lastLane.get(spot) ?? 0, lanes.length - 1));
  return { lane, card: found >= 0 ? Math.max(0, lanes[found].keys.indexOf(spot.key)) : 0 };
}
