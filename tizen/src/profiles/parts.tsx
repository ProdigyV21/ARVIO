// The pieces every profile screen is made of: the light, the picture, the buttons and the rows.
import { useEffect, useLayoutEffect, useRef, useState, type CSSProperties, type ReactNode } from "react";
import type { Profile } from "@/lib/types";
import { F } from "~/ui/focus";
import { Avatar, Icon } from "~/ui/kit";
import type { IconName } from "~/ui/icons";

/** `#rrggbb` or `hsl(h s% l%)` with a transparency. */
export function withAlpha(color: string, alpha: number): string {
  if (color.startsWith("hsl(")) return `${color.slice(0, -1)} / ${alpha})`;
  const [r, g, b] = [1, 3, 5].map((at) => parseInt(color.slice(at, at + 2), 16));
  return `rgba(${r}, ${g}, ${b}, ${alpha})`;
}

/** The coloured light of a profile behind its picture. x and y are fractions of the screen. */
export function Glow({ color, x, y, strength = 0.55 }: { color: string; x: number; y: number; strength?: number }) {
  const [layers, setLayers] = useState<Array<{ key: number; color: string }>>([{ key: 0, color }]);
  const count = useRef(0);
  useEffect(() => {
    setLayers((current) => current[current.length - 1].color === color ? current : [...current.slice(-1), { key: ++count.current, color }]);
    const timer = window.setTimeout(() => setLayers((current) => current.length > 1 ? current.slice(-1) : current), 300);
    return () => window.clearTimeout(timer);
  }, [color]);
  return <div className="profile-glow" style={{ opacity: strength, transform: `translate(${Math.round(x * 1920)}px, ${Math.round(y * 1080)}px)` }}>
    {layers.map((layer) => <i key={layer.key} className={layer.key ? "is-new" : ""} style={{ background: `radial-gradient(closest-side, ${layer.color}, ${withAlpha(layer.color, 0.4)} 37%, ${withAlpha(layer.color, 0.13)} 69%, ${withAlpha(layer.color, 0)})` }} />)}
  </div>;
}

/** A profile's picture at any size; the letter grows with it. */
export function Picture({ profile, size, className = "", letter = 0.42 }: { profile: Profile; size: number; className?: string; letter?: number }) {
  return <div className={`profile-picture ${className}`} style={{ width: size * 2, height: size * 2, borderRadius: size * 2 * 0.16 }}><div className="avatar-visual"><Avatar profile={profile} letter={size * letter} /></div></div>;
}

export function Pill({ label, icon, onOk, primary, danger, off, auto, start, className = "", style }: { label: string; icon?: IconName; onOk: () => void; primary?: boolean; danger?: boolean; off?: boolean; auto?: boolean; start?: boolean; className?: string; style?: CSSProperties }) {
  // One that is off keeps its place in the focus order, so a remote never gets lost.
  return <F className={`profile-pill ${primary ? "is-primary" : ""} ${danger ? "is-danger" : ""} ${off ? "is-off" : ""} ${className}`} style={style} auto={auto} start={start} onOk={() => { if (!off) onOk(); }}>
    {icon && <Icon name={icon} size={18} />}<span>{label}</span>
  </F>;
}

export interface Row { id: string; title: string; value?: string; hint?: string; danger?: boolean; onOk: () => void }
/** Rows that belong together, in one rounded block. */
export function RowGroup({ rows, focused }: { rows: Row[]; focused: string }) {
  return <div className="profile-rows">
    {rows.map((row) => <F key={row.id} data-row-id={row.id} className={`profile-row ${row.danger ? "is-danger" : ""}`} auto={row.id === focused} onOk={row.onOk}>
      <span className="grow"><b>{row.title}</b>{row.hint && <small>{row.hint}</small>}</span>
      {row.value && <em>{row.value}</em>}
    </F>)}
  </div>;
}

/** The remote's OK from the previous screen must not press anything here: false for a moment. */
export function useReady(reason: unknown, ms = 300): () => boolean {
  const from = useRef(0);
  useLayoutEffect(() => { from.current = performance.now() + ms; }, [reason, ms]);
  return () => performance.now() >= from.current;
}

export const Heading = ({ children, large }: { children: ReactNode; large?: boolean }) => <h2 className={`profile-heading ${large ? "is-large" : ""}`}>{children}</h2>;
