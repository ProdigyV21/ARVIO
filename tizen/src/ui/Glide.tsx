// Something that slides to a place, in screen pixels: a row, a grid, a list in a panel.
import { useEffect, useLayoutEffect, useRef, useState, type CSSProperties, type ReactNode, type RefObject } from "react";
import { RailMotion } from "./motion";

export function Glide({ to, axis = "y", held = false, jump = false, className = "", style, children }: { to: number; axis?: "x" | "y"; held?: boolean; jump?: boolean; className?: string; style?: CSSProperties; children: ReactNode }) {
  const box = useRef<HTMLDivElement>(null);
  const place = (at: number) => { if (box.current) box.current.style.transform = axis === "x" ? `translate3d(${-at}px,0,0)` : `translate3d(0,${-at}px,0)`; };
  const motion = useRef<RailMotion | null>(null);
  if (!motion.current) motion.current = new RailMotion(to, 27.5, place);
  useLayoutEffect(() => { place(motion.current!.position); });
  useEffect(() => { if (motion.current!.goal !== to) { if (jump || Math.abs(motion.current!.position - to) > 4000) motion.current!.jump(to); else motion.current!.to(to, held); } }, [to, held, jump]);
  useEffect(() => () => motion.current!.stop(), []);
  return <div ref={box} className={className} style={style}>{children}</div>;
}

/** The size an element has on screen, kept up to date. */
export function useBox(ref: RefObject<HTMLElement | null>): { width: number; height: number } {
  const [box, setBox] = useState({ width: 0, height: 0 });
  useLayoutEffect(() => {
    const element = ref.current;
    if (!element) return undefined;
    const read = () => setBox((old) => old.width === element.clientWidth && old.height === element.clientHeight ? old : { width: element.clientWidth, height: element.clientHeight });
    read();
    const watch = new ResizeObserver(read);
    watch.observe(element);
    return () => watch.disconnect();
  }, [ref]);
  return box;
}

/** The scroll that shows [from, to] inside a window of `view`, moving no further than needed. */
export function reveal(scroll: number, from: number, to: number, view: number): number {
  if (from < scroll) return from;
  if (to > scroll + view) return Math.min(from, to - view);
  return scroll;
}
