// Small shared pieces: texts, icons, pictures, dialogs.
import { useCallback, useEffect, useLayoutEffect, useRef, useState, type CSSProperties, type ReactNode } from "react";
import { useLanguage, useTranslation } from "@/lib/i18n";
import { ACCENTS } from "~/data/accents";
import { pictureBase } from "@/lib/avatars";
import { avatarGradient, avatarSrc, colorToCss, customAvatarSrc } from "@/lib/profiles";
import { useAppSelector } from "@/lib/store";
import { tmdbSized } from "@/lib/mediaImages";
import type { Profile } from "@/lib/types";
import { asset } from "~/platform/net";
import { icons, type IconName } from "./icons";
import { F, Overlay } from "./focus";

export type T = (text: string, ...values: Array<string | number>) => string;

/** Fills the placeholders of an Android text: %s, %d, %1$s, %2$d. */
export function fill(text: string, values: Array<string | number>): string {
  let next = 0;
  return text.replace(/%(?:(\d+)\$)?(?:0?(\d+))?([sd%])/g, (all, place, width, kind) => {
    if (kind === "%") return "%";
    const value = values[place ? Number(place) - 1 : next++];
    return value === undefined ? all : width ? String(value).padStart(Number(width), "0") : String(value);
  });
}

/** Translates the Android app's English text. */
export function useT(): T {
  const translate = useTranslation();
  return useCallback((text, ...values) => { const found = translate(text); return values.length || found.includes("%%") ? fill(found, values) : found; }, [translate]);
}

const FAMILY: Record<string, string> = {};
export function Icon({ name, size = 24, color, className, style }: { name: IconName; size?: number; color?: string; className?: string; style?: CSSProperties }) {
  void FAMILY;
  return <svg className={`icon ${className ?? ""}`} viewBox="0 0 24 24" width={size * 2} height={size * 2} style={{ fill: color, ...style }} dangerouslySetInnerHTML={{ __html: icons[name] }} />;
}

/** A TMDB picture in the smallest size that fills `width` screen pixels. */
export function sized(url: string | null | undefined, width: number, kind: "poster" | "backdrop" | "logo" | "still" | "profile" = "poster"): string {
  if (!url) return "";
  const steps = kind === "backdrop" ? [300, 780, 1280] : kind === "logo" ? [92, 185, 300, 500] : kind === "still" ? [185, 300, 500] : kind === "profile" ? [185, 632] : [185, 342, 500, 780];
  // A little under the slot still looks sharp, and saves a TV a lot of memory.
  const step = steps.find((candidate) => candidate >= width * 0.9);
  return asset(tmdbSized(url, step ?? steps[steps.length - 1]));
}

/** Fades in once loaded; shows nothing (or `fallback`) when it fails. */
export function Img({ src, className = "", style, fallback = null, onFail, onReady }: { src: string | null | undefined; className?: string; style?: CSSProperties; fallback?: ReactNode; onFail?: () => void; onReady?: () => void }) {
  const [state, setState] = useState<{ src: string; ok: boolean } | null>(null);
  const image = useRef<HTMLImageElement>(null);
  useLayoutEffect(() => { if (src && image.current?.complete && image.current.naturalWidth) setState({ src, ok: true }); }, [src]);
  const current = state && state.src === src ? state : null;
  if (!src || (current && !current.ok)) return <>{fallback}</>;
  return <>
    {!current && fallback}
    <img ref={image} key={src} src={src} alt="" decoding="async" className={`${className} fades ${current ? "is-in" : ""}`} style={style}
      onLoad={() => { setState({ src, ok: true }); onReady?.(); }} onError={() => { setState({ src, ok: false }); onFail?.(); }} />
  </>;
}

/** Changes from one picture to the next with a crossfade; the old one stays until the new one is there. */
export function CrossImage({ src, className = "", ms = 420 }: { src: string | null | undefined; className?: string; ms?: number }) {
  const [shown, setShown] = useState<{ now: string; before: string | null }>({ now: src || "", before: null });
  useEffect(() => {
    if (!src) { setShown((state) => state.now ? { now: "", before: null } : state); return undefined; }
    if (src === shown.now) return undefined;
    let active = true;
    const image = new Image();
    image.onload = () => { if (active) setShown((state) => ({ now: src, before: state.now || null })); };
    image.src = src;
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [src]);
  return <div className={`cross ${className}`}>
    {shown.before && <img key={`b${shown.before}`} src={shown.before} alt="" />}
    {shown.now && <img key={shown.now} src={shown.now} alt="" style={{ animation: shown.before ? `fade-in ${ms}ms cubic-bezier(.4,0,.2,1)` : undefined }} />}
  </div>;
}

export function ImdbBadge({ rating, size = 13 }: { rating: string; size?: number }) {
  return <span className="imdb" style={{ fontSize: size * 2 }}><img src="logos/logo_imdb_rectangle.svg" alt="" style={{ height: size * 2.15 }} />{rating}</span>;
}

export function Avatar({ profile, letter = 13 }: { profile: Profile; letter?: number }) {
  const images = useAppSelector((state) => state.avatarImages);
  const custom = customAvatarSrc(profile, images);
  if (custom) return <img className="avatar" src={custom} alt="" />;
  const base = pictureBase(profile.avatarId ?? 0);
  if (base) return <img className="avatar" style={{ background: base }} src={asset(avatarSrc(profile.avatarId))} alt="" />;
  if (profile.avatarId > 0) {
    const [from, to] = avatarGradient(profile.avatarId);
    return <span className="avatar" style={{ background: `linear-gradient(180deg, ${from}, ${to})` }}><img src={asset(avatarSrc(profile.avatarId))} alt="" /></span>;
  }
  return <span className="avatar" style={{ background: colorToCss(profile.avatarColor), fontSize: letter * 2 }}>{profile.name.charAt(0).toUpperCase() || "?"}</span>;
}

/** Material's waiting circle; `ring` is the app's own (LoadingIndicator): a quarter of a circle on a faint ring. */
export function Spinner({ size = 40, stroke = size >= 36 ? 4 : 2, ring = false, className = "" }: { size?: number; stroke?: number; ring?: boolean; className?: string }) {
  const circle = { cx: size / 2, cy: size / 2, r: (size - stroke) / 2, fill: "none", stroke: "currentColor", strokeWidth: stroke, strokeLinecap: "round" as const, pathLength: 100 };
  return <svg className={`spinner ${ring ? "is-ring" : ""} ${className}`} viewBox={`0 0 ${size} ${size}`} width={size * 2} height={size * 2}>
    {ring && <circle {...circle} strokeOpacity=".2" />}
    <circle {...circle} className="spinner-arc" />
  </svg>;
}

/** The profile's accent colour; white unless one was chosen. */
export function useAccent(): string {
  const name = useAppSelector((state) => state.settings.accentColor);
  return !name || name === "arctic" ? "#ffffff" : ACCENTS[name] ?? "#ffffff";
}

export function timeText(at: number | Date, format: string): string {
  const date = new Date(at), hours = date.getHours(), minutes = String(date.getMinutes()).padStart(2, "0");
  return format === "12h" ? `${hours % 12 || 12}:${minutes} ${hours < 12 ? "AM" : "PM"}` : `${String(hours).padStart(2, "0")}:${minutes}`;
}
export function useClockFormat(): string { return useAppSelector((state) => state.settings.clockFormat); }

/** The time now, renewed every minute (or every `every` ms). */
export function useNow(every = 0): number {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    let timer = 0;
    const plan = () => { timer = window.setTimeout(() => { setNow(Date.now()); plan(); }, every || 60_000 - (Date.now() % 60_000) + 30); };
    plan();
    return () => window.clearTimeout(timer);
  }, [every]);
  return now;
}

export function useDate() {
  const language = useLanguage();
  return useCallback((value: string | number | Date | null | undefined, options: Intl.DateTimeFormatOptions = { day: "numeric", month: "short", year: "numeric" }) => {
    if (value === null || value === undefined || value === "") return "";
    const date = typeof value === "string" && /^\d{4}-\d\d-\d\d$/.test(value) ? new Date(`${value}T00:00:00`) : new Date(value);
    if (Number.isNaN(date.getTime())) return "";
    try { return new Intl.DateTimeFormat(language, options).format(date); } catch { return date.toDateString(); }
  }, [language]);
}

/** Calls the newest version of a function without being a new one each time. */
export function useStable<A extends unknown[], R>(action: (...args: A) => R): (...args: A) => R {
  const latest = useRef(action);
  latest.current = action;
  return useCallback((...args: A) => latest.current(...args), []);
}

export function useDebounced<V>(value: V, ms: number): V {
  const [held, setHeld] = useState(value);
  useEffect(() => { const timer = window.setTimeout(() => setHeld(value), ms); return () => window.clearTimeout(timer); }, [value, ms]);
  return held;
}

// ── Buttons and dialogs ──

export function Button({ label, icon, onOk, auto, start, primary, danger, off, className = "" }: { label: string; icon?: IconName; onOk?: () => void; auto?: boolean; start?: boolean; primary?: boolean; danger?: boolean; off?: boolean; className?: string }) {
  return <F className={`button ${primary ? "is-primary" : ""} ${danger ? "is-danger" : ""} ${className}`} onOk={onOk} auto={auto} start={start} off={off}>{icon && <Icon name={icon} size={18} />}<span>{label}</span></F>;
}

export function Dialog({ title, text, children, onClose, className = "", actions, level }: { title?: ReactNode; text?: ReactNode; children?: ReactNode; onClose: () => void; className?: string; level?: number; actions?: ReactNode }) {
  return <Overlay onClose={onClose} className="scrim" level={level}>
    <div className={`dialog ${className}`}>
      {title && <h2>{title}</h2>}
      {text && <p>{text}</p>}
      {children}
      {actions && <div className="dialog-actions">{actions}</div>}
    </div>
  </Overlay>;
}

export interface Choice<V = string> { value: V; label: string; detail?: string; icon?: IconName }
/** A list to pick one thing from (Android's selection dialog). */
export function Picker<V>({ title, text, choices, value, onPick, onClose, level }: { title: string; text?: string; choices: Array<Choice<V>>; value?: V; onPick: (value: V) => void; onClose: () => void; level?: number }) {
  return <Dialog title={title} text={text} onClose={onClose} className="picker" level={level}>
    <div className="picker-list" data-scroll="y" data-group="" data-lock="all">
      {choices.map((choice, index) => {
        const chosen = choice.value === value;
        return <F key={index} className={`picker-row ${chosen ? "is-chosen" : ""}`} start={chosen} onOk={() => { onClose(); onPick(choice.value); }}>
          {choice.icon && <Icon name={choice.icon} size={18} />}
          <span className="grow"><b>{choice.label}</b>{choice.detail && <small>{choice.detail}</small>}</span>
          {chosen && <Icon name="check" size={18} />}
        </F>;
      })}
    </div>
  </Dialog>;
}

/** A text field that a remote can use: OK opens the TV's keyboard. */
export function TextField({ value, onChange, onDone, placeholder, type = "text", auto, start, icon, className = "", mono }: { value: string; onChange: (value: string) => void; onDone?: (value: string) => void; placeholder?: string; type?: "text" | "password" | "email" | "url" | "number"; auto?: boolean; start?: boolean; icon?: IconName; className?: string; mono?: boolean }) {
  const input = useRef<HTMLInputElement>(null);
  const done = useStable((key: string) => { if (key !== "imeCancel" && key !== "back" && key !== "up" && key !== "down") onDone?.(input.current?.value ?? value); });
  useEffect(() => {
    const field = input.current!;
    const leave = (event: Event) => done((event as CustomEvent<string>).detail);
    field.addEventListener("tv-leave", leave);
    return () => field.removeEventListener("tv-leave", leave);
  }, [done]);
  return <F className={`field ${className}`} auto={auto} start={start} onOk={() => input.current?.focus()}>
    {icon && <Icon name={icon} size={18} />}
    <input ref={input} value={value} type={type === "url" || type === "email" ? "text" : type} placeholder={placeholder} className={mono ? "mono" : ""} spellCheck={false} autoComplete="off" onChange={(event) => onChange(event.target.value)} tabIndex={-1} />
  </F>;
}
