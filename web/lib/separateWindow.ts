// play.arvio.tv (resolver-worker/src/playPage.ts): one player on a page without https,
// so the browser's own player may load a http:// channel or film there, straight from
// its host. The address travels behind the "#", which browsers do not send anywhere.
import { config } from "./config";
import { keysOf } from "./liveRouteMemory";

const PAGE = "http://play.arvio.tv/";

let live = false;
let playsHttps = false;
let asked: Promise<boolean> | undefined;

/** Whether the page is there: the Worker that serves it names it in its /health. */
export function separateWindowReady(): Promise<boolean> {
  const worker = (config.resolverUrl || "").replace(/\/+$/, "");
  if (config.selfHosted || !/^https?:/.test(worker)) return Promise.resolve(false);
  return asked ??= fetch(`${worker}/health`, { cache: "no-store" })
    .then((response) => response.ok ? response.json() as Promise<{ features?: string[] }> : null)
    .then((health) => {
      playsHttps = !!health?.features?.includes("play-page-https");
      return live = !!health?.features?.includes("play-page");
    })
    .catch(() => { asked = undefined; return false; });
}

// A channel moves on to its other copies ("RTL 4 HD", "RTL 4 FHD") when one is blocked. The last
// copy is not always the one the window can play, so the earlier ones go along.
let copies: string[] = [];
let generation = 0;
const listeners = new Set<() => void>();
const setCopies = (next: string[]) => { copies = next; listeners.forEach((listener) => listener()); };
export const blockedCopies = () => copies;
export const subscribeBlockedCopies = (listener: () => void) => { listeners.add(listener); return () => { listeners.delete(listener); }; };
export function forgetBlockedCopies() { generation++; if (copies.length) setCopies([]); }
export function rememberBlockedCopy(url: string) { if (!copies.includes(url)) setCopies([...copies, url]); }

const PROBE_TIMEOUT_MS = 15_000;
const entriesOf = (list: string) => list.split(/\r?\n/).map((line) => line.trim()).filter((line) => line && !line.startsWith("#"));

/**
 * Why a page got no video from an https:// channel whose server is up.
 * "pieces": the playlist opens, its pieces lead to http://. The window can load those.
 * "closed": the server answers, but not to a web page. null: neither.
 */
export async function blockedChannel(url: string): Promise<"pieces" | "closed" | null> {
  const signal = AbortSignal.timeout(PROBE_TIMEOUT_MS);
  const ask = (address: string, init: RequestInit) => fetch(address, { cache: "no-store", signal, ...init });
  const answers = (address: string) => ask(address, { mode: "no-cors" }).then((response) => { void response.body?.cancel(); return true; }, () => false);
  let base = url;
  for (let depth = 0; depth < 2; depth++) {
    let entry: string | undefined;
    try {
      const response = await ask(base, {});
      if (!response.ok) return null;
      if (!/\.m3u8$/i.test(new URL(base).pathname) && !/mpegurl/i.test(response.headers.get("content-type") ?? "")) { void response.body?.cancel(); return null; }
      entry = entriesOf(await response.text())[0];
      base = response.url || base;
    } catch { return await answers(base) ? "closed" : null; }
    if (!entry) return null;
    const next = new URL(entry, base);
    if (next.protocol === "http:") return "pieces";
    if (/\.m3u8$/i.test(next.pathname)) { base = next.href; continue; }
    const moved = await ask(next.href, { redirect: "manual" }).then((response) => response.type === "opaqueredirect", () => null);
    // A redirect that cannot be followed at all, not even blindly, goes to http://.
    if (await answers(next.href)) return moved === null ? "closed" : null;
    return moved ? "pieces" : null;
  }
  return null;
}

/** The same from a piece of the playlist that just failed: without asking for the playlist again. */
async function blockedPiece(piece: string): Promise<"pieces" | null> {
  if (/^http:/i.test(piece)) return "pieces";
  const signal = AbortSignal.timeout(PROBE_TIMEOUT_MS);
  const redirects = await fetch(piece, { cache: "no-store", signal, redirect: "manual" }).then((response) => response.type === "opaqueredirect", () => false);
  // A redirect that cannot be followed at all, not even blindly, goes to http://.
  if (!redirects) return null;
  return fetch(piece, { cache: "no-store", signal, mode: "no-cors" }).then((response) => { void response.body?.cancel(); return null; }, () => "pieces" as const);
}

// Which channels only the window could play, so that the button is there at once the next
// time. Per channel, and per provider once two of its channels needed it. Short hashes, no addresses.
const KNOWN_KEY = "arvio.web.windowChannels";
const KNOWN_TTL_MS = 14 * 24 * 60 * 60 * 1000;
const KNOWN_LIMIT = 200;
type Known = Record<string, { at: number; channels?: string[] }>;
function readKnown(): Known {
  try {
    const saved: unknown = JSON.parse(window.localStorage.getItem(KNOWN_KEY) ?? "{}");
    return saved && typeof saved === "object" && !Array.isArray(saved) ? saved as Known : {};
  } catch { return {}; }
}
function writeKnown(known: Known) {
  const rows = Object.entries(known).filter(([, entry]) => Date.now() - entry.at < KNOWN_TTL_MS).sort((a, b) => a[1].at - b[1].at).slice(-KNOWN_LIMIT);
  try { window.localStorage.setItem(KNOWN_KEY, JSON.stringify(Object.fromEntries(rows))); } catch { /* storage unavailable */ }
}
function rememberWindowChannel(url: string) {
  const keys = keysOf(url);
  if (!keys) return;
  const known = readKnown();
  const channels = [...new Set([...known[keys.host]?.channels ?? [], keys.channel])].slice(-2);
  writeKnown({ ...known, [keys.channel]: { at: Date.now() }, [keys.host]: { at: Date.now(), channels } });
}
/** It played inside the app after all: no longer offered beforehand. */
export function forgetWindowChannel(url: string) {
  const keys = keysOf(url);
  const known = readKnown();
  if (!keys || (!known[keys.channel] && !known[keys.host])) return;
  const { [keys.channel]: _channel, [keys.host]: _host, ...rest } = known;
  writeKnown(rest);
}
export function knownWindowChannel(url: string) {
  const keys = keysOf(url);
  if (!keys || !/^https:/i.test(url)) return false;
  const known = readKnown();
  const fresh = (key: string) => known[key] && Date.now() - known[key].at < KNOWN_TTL_MS ? known[key] : null;
  return !!fresh(keys.channel) || (fresh(keys.host)?.channels?.length ?? 0) >= 2;
}

/** Offers the window while the channel is still being tried, when it was the only way before. */
export async function offerKnownWindow(url: string) {
  const asked = generation;
  if (knownWindowChannel(url) && await separateWindowReady() && asked === generation) rememberBlockedCopy(url);
}

// The player asks as soon as a piece fails and its error card asks again: one answer for both.
const CHECK_TTL_MS = 30_000;
const checks = new Map<string, { at: number; verdict: Promise<"pieces" | "closed" | null> }>();

/** Asks that, and keeps the address for the window when it can play it, also when the player has moved on. */
export async function checkBlockedChannel(url: string, piece?: string) {
  const asked = generation;
  let check = checks.get(url);
  if (!check || Date.now() - check.at > CHECK_TTL_MS) {
    check = { at: Date.now(), verdict: piece ? blockedPiece(piece) : blockedChannel(url) };
    checks.clear();
    checks.set(url, check);
  }
  const verdict = await check.verdict.catch(() => null);
  // Not settled: whoever asks next looks again.
  if (!verdict && checks.get(url) === check) checks.delete(url);
  // Chrome's own player can do nothing with a playlist that no page may read; Safari's can.
  const helps = verdict === "pieces" || (verdict === "closed" && !/Chrom(e|ium)\//.test(navigator.userAgent));
  if (helps) rememberWindowChannel(url);
  if (helps && asked === generation) rememberBlockedCopy(url);
  return verdict;
}

/**
 * A link that plays these addresses (in order) in a window of its own; null when that would not help.
 * `piecesBlocked`: also an https:// playlist, for a channel whose playlist opens but whose pieces lead to http://.
 */
export function separateWindowUrl(urls: string[], title: string, failed: string, nativeHls: boolean, piecesBlocked = false) {
  if (!live) return null;
  const playable = urls.filter((url) => {
    try {
      const { protocol, pathname } = new URL(url);
      if (piecesBlocked && protocol === "https:") return playsHttps && nativeHls && /\.m3u8$/i.test(pathname);
      return protocol === "http:" && (/\.(mp4|m4v|webm)$/i.test(pathname) || (nativeHls && !/\.(ts|mkv|avi|mpd)$/i.test(pathname)));
    } catch { return false; }
  });
  return playable.length ? `${PAGE}#${encodeURIComponent(JSON.stringify({ title, urls: playable, failed }))}` : null;
}
