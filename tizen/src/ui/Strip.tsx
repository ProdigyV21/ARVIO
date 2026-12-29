// A row whose focus stays on its first place while the items glide under it.
import { useEffect, useLayoutEffect, useRef, useState, type CSSProperties, type ReactNode } from "react";
import { RailMotion } from "./motion";

export function Strip({ count, at, width, gap, height, held = false, view = 1848, free = false, children, className = "", style, keyOf }: {
  count: number; at: number; width: number; gap: number; height: number; held?: boolean;
  /** Width that is on screen; `free` lets a row that fits stay where it is. */
  view?: number; free?: boolean; children: (index: number) => ReactNode; className?: string; style?: CSSProperties; keyOf?: (index: number) => string | number;
}) {
  const slot = width + gap;
  const total = count * slot - gap;
  const goal = free ? Math.min(at * slot, Math.max(0, total - view)) / slot : at;
  const strip = useRef<HTMLDivElement>(null);
  const [near, setNear] = useState(Math.round(goal));
  const nearNow = useRef(near);
  const place = (position: number) => {
    const next = Math.round(position);
    if (next !== nearNow.current) { nearNow.current = next; setNear(next); }
    if (strip.current) strip.current.style.transform = `translate3d(${-position * slot}px,0,0)`;
  };
  const latest = useRef(place);
  latest.current = place;
  const motion = useRef<RailMotion | null>(null);
  if (!motion.current) motion.current = new RailMotion(goal, 27.5, (position) => latest.current(position), slot);
  useLayoutEffect(() => { latest.current(motion.current!.position); });
  useEffect(() => { if (motion.current!.goal !== goal) { if (Math.abs(motion.current!.position - goal) > 14) motion.current!.jump(goal); else motion.current!.to(goal, held); } }, [goal, held]);
  useEffect(() => () => motion.current!.stop(), []);
  const from = Math.max(0, near - 2), to = Math.min(count - 1, near + Math.ceil(view / slot) + 1);
  const shown: number[] = [];
  for (let index = from; index <= to; index++) shown.push(index);
  return <div className={`strip ${className}`} style={{ height, ...style }}><div ref={strip} className="strip-move">
    {shown.map((index) => <div key={keyOf ? keyOf(index) : index} className="strip-item" style={{ width, left: index * slot }}>{children(index)}</div>)}
  </div></div>;
}
