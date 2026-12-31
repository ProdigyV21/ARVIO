// play.arvio.tv (resolver-worker/src/playPage.ts): one player on a page without https,
// so the browser's own player may load a http:// channel or film there, straight from
// its host. The address travels behind the "#", which browsers do not send anywhere.
import { config } from "./config";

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

/** Asks that, and keeps the address for the window when it can play it, also when the player has moved on. */
export async function checkBlockedChannel(url: string) {
  const asked = generation;
  const verdict = await blockedChannel(url);
  // Chrome's own player can do nothing with a playlist that no page may read; Safari's can.
  const helps = verdict === "pieces" || (verdict === "closed" && !/Chrom(e|ium)\//.test(navigator.userAgent));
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
