// Whether this page can read a film straight from its host. Add-ons mark some
// sources with request headers a browser cannot send (Referer, User-Agent), but
// many of those hosts answer without them. Such a source then plays from the
// viewer's own connection instead of through the relay.
//
// Reading, not just playing: the answer has to hold for hls.js and for
// repackaging too, so everything is asked with fetch (CORS applies).
import { isInsecureForPage } from "./liveTvPlayback";

/** A host that does not answer in this time goes through the relay: starting must not get slower. */
const BUDGET_MS = 2500;
/** A host that refused this page is not asked again for this long. */
const REFUSED_MS = 15 * 60_000;
const MAX_PLAYLIST_BYTES = 2 * 1024 * 1024;
const MIN_FILE_BYTES = 10 * 1024 * 1024;

const refused = new Map<string, number>();

const isPlaylist = (response: Response, url: string) =>
  /mpegurl/i.test(response.headers.get("content-type") ?? "") || /\.m3u8?$/i.test(new URL(url).pathname);
/** An error or login page with status 200 is no film. */
const isDocument = (response: Response) => /^\s*(?:text\/html|application\/(?:json|xhtml))/i.test(response.headers.get("content-type") ?? "");

function firstEntry(playlist: string, base: string) {
  const line = playlist.split(/\r?\n/).find((entry) => entry.trim() && !entry.startsWith("#"));
  return line ? new URL(line.trim(), base).toString() : null;
}

async function readable(url: string, hls: boolean, signal: AbortSignal, pageProtocol: string, depth = 0): Promise<boolean> {
  if (isInsecureForPage(url, pageProtocol)) return false;
  const response = await fetch(url, { signal, credentials: "omit", ...(hls ? {} : { headers: { Range: "bytes=0-1" } }) });
  const drop = () => void response.body?.cancel().catch(() => undefined);
  if (!response.ok || isDocument(response)) { drop(); return false; }
  const finalUrl = response.url || url;
  if (!isPlaylist(response, finalUrl)) {
    drop();
    // The first segment of a playlist only has to arrive. A film is read in ranges.
    if (depth) return true;
    if (hls || response.status !== 206) return false;
    const total = Number(response.headers.get("content-range")?.match(/\/(\d+)\s*$/)?.[1] ?? NaN);
    return !(total < MIN_FILE_BYTES);
  }
  // Asked as a file, but it is a playlist: read all of it.
  if (!hls) { drop(); return readable(url, true, signal, pageProtocol, depth); }
  if (Number(response.headers.get("content-length") ?? 0) > MAX_PLAYLIST_BYTES || depth > 2) { drop(); return false; }
  const next = firstEntry(await response.text(), finalUrl);
  // A variant playlist or the first segment: often on another host with its own rules.
  return next ? readable(next, /\.m3u8?$/i.test(new URL(next).pathname), signal, pageProtocol, depth + 1) : false;
}

/** True when the page itself can read this film. Never throws; a slow or refusing host is false. */
export async function readableFromPage(url: string, options: { hls?: boolean; signal?: AbortSignal; pageProtocol?: string; budgetMs?: number } = {}): Promise<boolean> {
  let host: string;
  try { host = new URL(url).host; } catch { return false; }
  if (options.signal?.aborted || Date.now() < (refused.get(host) ?? 0)) return false;
  const controller = new AbortController();
  const abort = () => controller.abort();
  options.signal?.addEventListener("abort", abort, { once: true });
  const timer = setTimeout(abort, options.budgetMs ?? BUDGET_MS);
  let answer = false;
  try {
    answer = await readable(url, !!options.hls, controller.signal, options.pageProtocol ?? (typeof location === "undefined" ? "https:" : location.protocol));
  } catch { /* no CORS, no connection or too slow */ }
  finally {
    clearTimeout(timer);
    options.signal?.removeEventListener("abort", abort);
  }
  if (!answer && !options.signal?.aborted) refused.set(host, Date.now() + REFUSED_MS);
  return answer;
}

/** Tests only. */
export function resetDirectPlayback() { refused.clear(); }
