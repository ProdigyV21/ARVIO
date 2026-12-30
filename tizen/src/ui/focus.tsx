// The remote. A key goes to the focused element and the elements around it, then to the open
// screens and dialogs (the newest first), and what nobody wants moves the focus to the nearest
// element in that direction.
import { useEffect, useLayoutEffect, useRef, useState, type CSSProperties, type HTMLAttributes, type ReactNode, type Ref } from "react";
import { keyOf, type TvKey } from "~/platform/tv";
import { jumps } from "./motion";

export interface Press { key: TvKey; repeat: boolean; digit?: number }
/** true: handled, nothing else sees this key. */
export type KeyHandler = (press: Press) => boolean | void;

const LONG_PRESS_MS = 500;
interface Layer { level: number; handler: { current: KeyHandler } }
const layers: Layer[] = [];
const elementKeys = new WeakMap<Element, { current: KeyHandler | undefined }>();
interface Actions { onOk?: () => void; onLong?: () => void; onLeave?: () => void }
const elementActions = new WeakMap<Element, { current: Actions }>();

/** Keys for a whole screen or dialog. A higher level goes first (dialog over screen). */
export function useKeys(handler: KeyHandler, active = true, level = 0) {
  const latest = useRef(handler);
  latest.current = handler;
  useLayoutEffect(() => {
    if (!active) return undefined;
    const layer: Layer = { level, handler: latest };
    let at = layers.length;
    while (at > 0 && layers[at - 1].level > level) at--;
    layers.splice(at, 0, layer);
    return () => { layers.splice(layers.indexOf(layer), 1); };
  }, [active, level]);
}

// ── Moving ──

// Screens shared with the web app bring plain buttons and fields; inside [data-web] those count too.
const FOCUSABLE = "[data-f]:not([data-off]), [data-web] button:not([disabled]):not([data-plain]), [data-web] input:not([disabled]):not([data-plain]):not([type=hidden]):not([type=file]), [data-web] textarea:not([disabled]), [data-web] select:not([disabled]), [data-web] a[href], [data-web] summary";
const every = (rest: string) => FOCUSABLE.split(/, (?=\[)/).map((part) => part + rest).join(", ");
type Direction = "up" | "down" | "left" | "right";
const isDirection = (key: string): key is Direction => key === "up" || key === "down" || key === "left" || key === "right";
const visible = (element: Element) => { const box = element.getBoundingClientRect(); return box.width > 0 && box.height > 0 && getComputedStyle(element).visibility !== "hidden"; };

/** The dialog or panel on top, or the page. */
export function focusRoot(): Element {
  const roots = document.querySelectorAll("[data-layer]");
  for (let index = roots.length - 1; index >= 0; index--) if (visible(roots[index])) return roots[index];
  return document.body;
}

const groupOf = (element: Element) => element.closest<HTMLElement>("[data-group]");
const remembered = new WeakMap<Element, Element>();

function within(value: number, low: number, high: number) { return value < low ? low - value : value > high ? value - high : 0; }

function score(from: DOMRect, to: DOMRect, direction: Direction): number | null {
  const horizontal = direction === "left" || direction === "right";
  const ahead = direction === "right" ? to.left - from.right : direction === "left" ? from.left - to.right : direction === "down" ? to.top - from.bottom : from.top - to.bottom;
  const size = horizontal ? Math.min(from.width, to.width) : Math.min(from.height, to.height);
  if (ahead < -size * 0.45) return null;
  const centre = horizontal ? to.left + to.width / 2 - (from.left + from.width / 2) : to.top + to.height / 2 - (from.top + from.height / 2);
  if ((direction === "right" || direction === "down") ? centre <= 1 : centre >= -1) return null;
  const middle = horizontal ? from.top + from.height / 2 : from.left + from.width / 2;
  const [low, high] = horizontal ? [to.top, to.bottom] : [to.left, to.right];
  const [fromLow, fromHigh] = horizontal ? [from.top, from.bottom] : [from.left, from.right];
  const overlap = Math.min(high, fromHigh) - Math.max(low, fromLow);
  const aside = overlap > 0 ? within(middle, low, high) * 0.35 : within(middle, low, high) * 2.5 + (horizontal ? 4000 : 0);
  return Math.max(0, ahead) + aside;
}

export function focusElement(element: Element | null | undefined, instant = false): boolean {
  if (!(element instanceof HTMLElement)) return false;
  if (typed(element) && element !== document.activeElement && element.closest("[data-web]")) pass(element);
  element.focus({ preventScroll: true });
  reveal(element, instant);
  return document.activeElement === element;
}

/** Enters a group where the user left it, on its chosen item, or on its first one. */
export function enter(container: Element | null | undefined, instant = false): boolean {
  if (!container) return false;
  const last = remembered.get(container);
  const target = (last && container.contains(last) && last.matches(FOCUSABLE) && last)
    || container.querySelector(every("[data-default]")) || container.querySelector(FOCUSABLE);
  return focusElement(target, instant);
}

export function move(direction: Direction): boolean {
  const root = focusRoot();
  const current = document.activeElement;
  if (!current || !root.contains(current) || !current.matches(`[data-f], ${FOCUSABLE}`)) return enter(root);
  const box = current.getBoundingClientRect();
  const own = groupOf(current);
  const vertical = direction === "up" || direction === "down";
  const best = (elements: Iterable<Element>) => {
    let found: Element | null = null, low = Infinity;
    for (const element of Array.from(elements)) {
      if (element === current) continue;
      const to = element.getBoundingClientRect();
      if (!to.width || !to.height) continue;
      const value = score(box, to, direction);
      if (value !== null && value < low && getComputedStyle(element).visibility !== "hidden") { found = element; low = value; }
    }
    return found;
  };
  // Inside the row or list first, then outside it, unless it keeps that direction to itself.
  let scope: HTMLElement | null = own;
  while (scope && root.contains(scope)) {
    const next = best(scope.querySelectorAll(FOCUSABLE));
    if (next) return arrive(next, own);
    const lock = scope.dataset.lock;
    if (lock === "all" || lock === (vertical ? "y" : "x")) return true;
    scope = scope.parentElement?.closest<HTMLElement>("[data-group]") ?? null;
  }
  const next = best(root.querySelectorAll(FOCUSABLE));
  return next ? arrive(next, own) : false;
}

function arrive(target: Element, from: HTMLElement | null): boolean {
  const group = groupOf(target);
  if (group && group !== from && group.dataset.keep !== undefined && !group.contains(from)) {
    for (const last of [remembered.get(group), group.querySelector(every("[data-default]"))])
      if (last && group.contains(last) && last.matches(FOCUSABLE)) return focusElement(last);
  }
  return focusElement(target);
}

// ── Scrolling: a list glides so that the focused item stays in view ──

interface Glide { x: number; y: number; frame: number }
const glides = new Map<HTMLElement, Glide>();
export function glideTo(element: HTMLElement, target: { x?: number; y?: number }, instant = false) {
  const maxX = element.scrollWidth - element.clientWidth, maxY = element.scrollHeight - element.clientHeight;
  const current = glides.get(element);
  const glide = current ?? { x: element.scrollLeft, y: element.scrollTop, frame: 0 };
  if (target.x !== undefined) glide.x = Math.max(0, Math.min(maxX, target.x));
  if (target.y !== undefined) glide.y = Math.max(0, Math.min(maxY, target.y));
  if (instant || jumps.on) {
    if (current) cancelAnimationFrame(current.frame);
    glides.delete(element);
    element.scrollLeft = glide.x;
    element.scrollTop = glide.y;
    return;
  }
  if (current) return;
  glides.set(element, glide);
  let x = element.scrollLeft, y = element.scrollTop, last = performance.now();
  const step = (now: number) => {
    // Critically damped, like the Android lists: quick start, soft landing, about 300 ms.
    const part = 1 - Math.exp(-Math.min(64, now - last) / 62);
    last = now;
    x += (glide.x - x) * part;
    y += (glide.y - y) * part;
    const done = Math.abs(glide.x - x) < 0.6 && Math.abs(glide.y - y) < 0.6;
    element.scrollLeft = done ? glide.x : x;
    element.scrollTop = done ? glide.y : y;
    if (done) glides.delete(element);
    else glide.frame = requestAnimationFrame(step);
  };
  glide.frame = requestAnimationFrame(step);
}

/** data-scroll="y" | "x"; data-edge keeps that many px free; data-anchor puts the item at that place (0 to 1),
 *  data-pivot at 30%. */
function reveal(element: HTMLElement, instant: boolean) {
  let scroller = element.parentElement?.closest<HTMLElement>("[data-scroll]") ?? null;
  while (scroller) {
    const vertical = scroller.dataset.scroll === "y";
    const area = scroller.getBoundingClientRect();
    const subject = (vertical ? element.closest<HTMLElement>("[data-row]") : null) ?? element;
    const box = (scroller.contains(subject) ? subject : element).getBoundingClientRect();
    const pending = glides.get(scroller);
    const position = vertical ? scroller.scrollTop : scroller.scrollLeft;
    const goal = pending ? (vertical ? pending.y : pending.x) : position;
    // Where the item will be once a running glide has ended.
    const start = (vertical ? box.top - area.top : box.left - area.left) - (goal - position);
    const size = vertical ? box.height : box.width, room = vertical ? area.height : area.width;
    const edge = Number(scroller.dataset.edge ?? 48);
    let next = goal;
    // Android TV's own rule for a list: the item begins at 30% of it, or ends where the list ends.
    if (scroller.dataset.pivot !== undefined) next = goal + start - (room * 0.7 < size && size <= room ? room - size : room * 0.3);
    else if (scroller.dataset.anchor !== undefined) next = goal + start - (room - size) * Number(scroller.dataset.anchor);
    else if (size + edge * 2 > room) next = goal + start - edge;
    else if (start < edge) next = goal + start - edge;
    else if (start + size > room - edge) next = goal + start + size - room + edge;
    if (Math.abs(next - goal) > 0.5) glideTo(scroller, vertical ? { y: next } : { x: next }, instant);
    scroller = scroller.parentElement?.closest<HTMLElement>("[data-scroll]") ?? null;
  }
}

// ── Keys ──

type Field = HTMLInputElement | HTMLTextAreaElement;
const typed = (element: Element | null): element is Field =>
  element instanceof HTMLTextAreaElement || (element instanceof HTMLInputElement && !/^(checkbox|radio|range|button|color)$/.test(element.type));
/** A field someone is typing in. One that was only walked onto stays read-only, so the TV's keyboard waits for OK. */
const isField = (element: Element | null): element is Field => typed(element) && !element.dataset.passing;
const pass = (field: Field) => { if (!field.readOnly) { field.dataset.passing = "1"; field.readOnly = true; } };
const unpass = (field: Field) => { if (field.dataset.passing) { delete field.dataset.passing; field.readOnly = false; } };

/** What OK and Left/Right do on a plain web element. */
function plain(element: Element | null, press: Press): boolean {
  if (!(element instanceof HTMLElement) || element.matches("[data-f]") || !element.matches(FOCUSABLE)) return false;
  if (press.key === "ok") {
    if (typed(element)) { unpass(element); element.blur(); element.focus(); }
    else element.click();
    return true;
  }
  if (element instanceof HTMLInputElement && element.type === "range" && (press.key === "left" || press.key === "right")) {
    const before = element.value;
    if (press.key === "left") element.stepDown(); else element.stepUp();
    if (element.value === before) return false;
    const next = element.value;
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")!.set!.call(element, next);
    element.dispatchEvent(new Event("input", { bubbles: true }));
    return true;
  }
  return false;
}

function dispatch(press: Press): boolean {
  for (let element = document.activeElement; element; element = element.parentElement) {
    if (elementKeys.get(element)?.current?.(press)) return true;
  }
  if (plain(document.activeElement, press)) return true;
  for (let index = layers.length - 1; index >= 0; index--) if (layers[index]?.handler.current(press)) return true;
  if (isDirection(press.key)) return move(press.key);
  const actions = document.activeElement ? elementActions.get(document.activeElement)?.current : undefined;
  if (press.key === "ok" && actions?.onOk) { actions.onOk(); return true; }
  if (press.key === "okLong" && actions?.onLong) { actions.onLong(); return true; }
  return false;
}

let okTimer = 0;
let okHandled = true;
let backTimer = 0;
let backHandled = true;

export function installKeys() {
  // The TV's keyboard makes the page lower and brings the input into view, but not the frame around it.
  window.addEventListener("resize", () => window.setTimeout(() => {
    if (isField(document.activeElement)) document.activeElement.closest("[data-f]")?.scrollIntoView({ block: "nearest" });
  }, 120));
  document.addEventListener("keydown", (event) => {
    const key = keyOf(event);
    const field = isField(document.activeElement) ? document.activeElement : null;
    if (field) {
      // Typing: only leaving the field is ours, the rest belongs to the TV's keyboard.
      const leaves = key === "imeDone" || key === "imeCancel" || event.keyCode === 10009 || event.key === "Escape" || (key === "ok" && !(field instanceof HTMLTextAreaElement)) || key === "up" || key === "down";
      if (!leaves) return;
      event.preventDefault();
      const wrapper = field.closest<HTMLElement>("[data-f]");
      field.dispatchEvent(new CustomEvent("tv-leave", { detail: key, bubbles: true }));
      field.blur();
      okHandled = true;
      if (wrapper) focusElement(wrapper);
      if (key === "up" || key === "down") dispatch({ key, repeat: false });
      return;
    }
    if (!key) return;
    event.preventDefault();
    // Back works on release, so that holding it can mean something else (Home, Live TV).
    if (key === "back") {
      if (event.repeat || !backHandled) return;
      backHandled = false;
      backTimer = window.setTimeout(() => { if (!backHandled && dispatch({ key: "backLong", repeat: false })) backHandled = true; }, LONG_PRESS_MS);
      return;
    }
    if (key === "ok") {
      if (event.repeat || !okHandled) return;
      okHandled = false;
      okTimer = window.setTimeout(() => { if (!okHandled && dispatch({ key: "okLong", repeat: false })) okHandled = true; }, LONG_PRESS_MS);
      return;
    }
    dispatch({ key, repeat: event.repeat, digit: key === "digit" ? Number(event.key) || event.keyCode - 48 : undefined });
  }, true);
  document.addEventListener("keyup", (event) => {
    if (keyOf(event) === "back" && !backHandled) {
      window.clearTimeout(backTimer);
      backHandled = true;
      dispatch({ key: "back", repeat: false });
      return;
    }
    if (event.keyCode !== 13) return;
    window.clearTimeout(okTimer);
    if (okHandled) return;
    okHandled = true;
    dispatch({ key: "ok", repeat: false });
  }, true);
  document.addEventListener("focusin", (event) => {
    const target = event.target as Element;
    if (!target.matches?.(`[data-f], ${FOCUSABLE}`)) return;
    for (let group = groupOf(target); group; group = group.parentElement?.closest<HTMLElement>("[data-group]") ?? null) remembered.set(group, target);
  });
  // Focus fell on the page because its element went away: put it back into the open screen.
  let check = 0;
  document.addEventListener("focusout", (event) => {
    if (typed(event.target as Element)) unpass(event.target as Field);
    window.clearTimeout(check);
    check = window.setTimeout(() => { if (document.activeElement === document.body) enter(focusRoot(), true); }, 90);
  });
}

// ── Elements ──

export interface FProps extends Omit<HTMLAttributes<HTMLDivElement>, "onKeyDown"> {
  onOk?: () => void;
  onLong?: () => void;
  onKey?: KeyHandler;
  /** Takes the focus when it appears. */
  auto?: boolean;
  /** Where the focus starts in its group. */
  start?: boolean;
  off?: boolean;
  elementRef?: Ref<HTMLDivElement>;
  children?: ReactNode;
  style?: CSSProperties;
  [data: `data-${string}`]: unknown;
}

/** Something the remote can land on. */
export function F({ onOk, onLong, onKey, auto, start, off, elementRef, children, ...rest }: FProps) {
  const own = useRef<HTMLDivElement | null>(null);
  const actions = useRef<Actions>({});
  actions.current = { onOk, onLong };
  const keys = useRef(onKey);
  keys.current = onKey;
  useLayoutEffect(() => {
    const element = own.current!;
    elementActions.set(element, actions);
    elementKeys.set(element, keys);
    if (auto) focusElement(element, true);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  return (
    <div {...rest} data-f="" {...(off ? { "data-off": "" } : {})} {...(start ? { "data-default": "" } : {})} tabIndex={-1}
      ref={(element) => { own.current = element; if (typeof elementRef === "function") elementRef(element); else if (elementRef) (elementRef as { current: HTMLDivElement | null }).current = element; }}
      onClick={() => { focusElement(own.current); actions.current.onOk?.(); }}>
      {children}
    </div>
  );
}

/** Listens to the keys of everything inside it. */
export function Keys({ onKey, children, ...rest }: { onKey: KeyHandler } & HTMLAttributes<HTMLDivElement> & { [data: `data-${string}`]: unknown }) {
  const own = useRef<HTMLDivElement>(null);
  const keys = useRef<KeyHandler | undefined>(onKey);
  keys.current = onKey;
  useLayoutEffect(() => { elementKeys.set(own.current!, keys); }, []);
  return <div {...rest} ref={own}>{children}</div>;
}

const openers = new WeakMap<Element, { opener: Element; layer: Element | null }>();
/** A dialog or panel: keeps the focus inside, gives it back when it closes, and closes with Back. */
export function Overlay({ onClose, className = "", level = 10, children, onKey }: { onClose: () => void; className?: string; level?: number; children: ReactNode; onKey?: KeyHandler }) {
  const own = useRef<HTMLDivElement>(null);
  useKeys((press) => {
    if (onKey?.(press)) return true;
    if (press.key === "back") { onClose(); return true; }
    if (isDirection(press.key)) { move(press.key); return true; }
    const actions = document.activeElement ? elementActions.get(document.activeElement)?.current : undefined;
    if (press.key === "ok") actions?.onOk?.();
    if (press.key === "okLong" && actions?.onLong) actions.onLong();
    else if (press.key === "okLong") return false;
    return true;
  }, true, level);
  // Read while rendering: an item inside with `auto` takes the focus before any effect runs.
  const [opener] = useState(() => document.activeElement);
  useEffect(() => {
    if (opener) openers.set(own.current!, { opener, layer: opener.closest("[data-layer]") });
    if (!own.current?.contains(document.activeElement)) enter(own.current, true);
    const layer = own.current!;
    return () => { window.setTimeout(() => {
      // Opened from a window that made place for this one: back to what opened that one.
      let from = openers.get(layer);
      while (from && !from.opener.isConnected && from.layer) from = openers.get(from.layer);
      const before = from?.opener;
      if (before?.isConnected && (document.activeElement === document.body || !document.activeElement)) focusElement(before, true);
    }, 0); };
  }, [opener]);
  return <div ref={own} data-layer="" className={`overlay ${className}`}>{children}</div>;
}

export { isDirection, type Direction };
