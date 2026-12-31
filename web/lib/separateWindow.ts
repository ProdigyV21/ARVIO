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
export const blockedCopies = () => copies;
export const forgetBlockedCopies = () => { copies = []; };
export function rememberBlockedCopy(urls: string[]) { copies = [...new Set([...copies, ...urls])]; }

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
