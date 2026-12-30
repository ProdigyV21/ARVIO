// Scroll position of the page (the window) per browser history entry: a new
// page opens at the top, Back and Forward return to where that page was left.

const positions = new Map<string, number>();
const MAX_ENTRIES = 60;
/** How long Back keeps trying to reach the old place while rows are still loading. */
const RESTORE_MS = 4000;
let scrollY = 0;
let settledAt = 0;
let stopRestore: (() => void) | null = null;

/** Follows the window; call once while the app view is mounted. */
export function trackPageScroll(): () => void {
  // The browser would restore too early, before the page behind Back has rendered.
  if ("scrollRestoration" in history) history.scrollRestoration = "manual";
  const onScroll = () => { scrollY = window.scrollY; };
  onScroll();
  window.addEventListener("scroll", onScroll, { passive: true });
  return () => { window.removeEventListener("scroll", onScroll); stopRestore?.(); };
}

/** The last position the user saw; still the old page's one right after a page switch. */
export const lastPageScroll = () => scrollY;

/** True while the app itself moves the page (page switch, Back), not the user. */
export const pageScrollIsAutomatic = () => stopRestore !== null || Date.now() < settledAt;

function moveTo(top: number) {
  settledAt = Date.now() + 250;
  window.scrollTo({ top, left: 0, behavior: "instant" });
}

export function openPageAtTop() {
  stopRestore?.();
  moveTo(0);
}

export function savePageScroll(entry: string, top: number) {
  positions.delete(entry);
  positions.set(entry, top);
  if (positions.size > MAX_ENTRIES) positions.delete(positions.keys().next().value!);
}

/** Back to the saved place; waits for the page to be tall enough, and gives way to the user. */
export function restorePageScroll(entry: string) {
  stopRestore?.();
  const top = positions.get(entry) ?? 0;
  const started = Date.now();
  const inputs = ["wheel", "touchstart", "pointerdown", "keydown"];
  let timer = 0;
  const stop = () => {
    window.clearTimeout(timer);
    inputs.forEach((name) => window.removeEventListener(name, stop, true));
    stopRestore = null;
  };
  stopRestore = stop;
  inputs.forEach((name) => window.addEventListener(name, stop, { capture: true, passive: true }));
  const step = () => {
    const reachable = document.documentElement.scrollHeight - window.innerHeight;
    moveTo(Math.min(top, Math.max(0, reachable)));
    if (reachable >= top || Date.now() - started > RESTORE_MS) stop();
    else timer = window.setTimeout(step, 60);
  };
  step();
}
