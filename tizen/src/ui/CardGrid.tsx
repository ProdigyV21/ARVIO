// A grid of cards with a painted focus: only the lines near the screen exist, and it scrolls no
// further than the chosen card needs.
import { useRef, type ReactNode } from "react";
import { Glide, reveal, useBox } from "./Glide";

export function CardGrid({ count, columns, at, cell, line, gap, pad, held = false, anchor = false, scroll, children, before, after, className = "" }: {
  count: number; columns: number; at: number;
  /** All in screen pixels: width of a column with its gap, height of a line, room between lines, room around. */
  cell: number; line: number; gap: number; pad: { top: number; bottom: number; left: number };
  held?: boolean; /** The line in focus is always the first one on screen. */ anchor?: boolean; scroll: { current: number }; children: (index: number) => ReactNode;
  /** Something above the first line that scrolls along, and whether the focus is on it. */
  before?: { node: ReactNode; height: number; focused: boolean };
  /** Something below the last line, and whether the focus is on it. */
  after?: { node: ReactNode; height: number; focused: boolean }; className?: string;
}) {
  const box = useRef<HTMLDivElement>(null);
  const { height } = useBox(box);
  const pitch = line + gap, lead = before ? before.height + gap : 0, lines = Math.ceil(count / columns);
  const top = before?.focused ? 0 : lead + (after?.focused ? lines * pitch : Math.floor(at / columns) * pitch);
  const bottom = top + (before?.focused ? 0 : after?.focused ? after.height : line);
  if (anchor) scroll.current = top;
  else if (height) scroll.current = Math.max(0, reveal(scroll.current, top, bottom, height - pad.top - pad.bottom));
  const to = scroll.current;
  const from = Math.max(0, Math.floor((to - lead - pad.top) / pitch) - 1), last = Math.min(lines - 1, Math.ceil((to - lead + height) / pitch) + 1);
  const cells: number[] = [];
  for (let index = from * columns; index < Math.min(count, (last + 1) * columns); index++) cells.push(index);
  return <div ref={box} className={`cgrid ${className}`}>
    <Glide to={to} held={held} className="cgrid-in">
      {before && <div className="cgrid-before" style={{ left: pad.left, right: pad.left, top: pad.top }}>{before.node}</div>}
      {cells.map((index) => <div key={index} className="cgrid-cell" style={{ left: pad.left + (index % columns) * cell, top: pad.top + lead + Math.floor(index / columns) * pitch }}>{children(index)}</div>)}
      {after && <div className="cgrid-after" style={{ top: pad.top + lead + lines * pitch }}>{after.node}</div>}
    </Glide>
  </div>;
}
