// The web app reaches many services through its own server (`/api/...`), because
// a browser may not. An installed Samsung app may (config.xml: <access origin="*">),
// so most of those requests go straight to the service; the rest go to web.arvio.tv.
import { answerTracker } from "./trackers";
import { charsetFromContentType, decodeSubtitleBytes, normalizeSubtitleText } from "@/lib/playerSubtitles";

export const WEB_ORIGIN = process.env.ARVIO_WEB_ORIGIN as string;
const RESOLVER = process.env.NEXT_PUBLIC_ARVIO_RESOLVER_URL as string;
const nativeFetch = window.fetch.bind(window);
/** Set for tests: `?server=http://localhost:4174` answers every hosted request. */
const local = window.location.protocol.startsWith("http");

/** Files that are part of the app: `/avatars/12.webp` or `avatars/12.webp`. */
export function asset(path: string): string {
  return /^(?:[a-z]+:|\/\/)/i.test(path) ? path : path.replace(/^\/+/, "");
}

/** Reads a file of the app itself; fetch() refuses file:// addresses. */
function readLocal(path: string): Promise<Response> {
  if (local) return nativeFetch(asset(path));
  return new Promise((resolve, reject) => {
    const request = new XMLHttpRequest();
    request.open("GET", asset(path).split("?")[0]);
    request.responseType = "arraybuffer";
    request.onload = () => resolve(new Response(request.response, { status: request.status || (request.response ? 200 : 404) }));
    request.onerror = () => reject(new TypeError("Failed to read an app file"));
    request.send();
  });
}

// A page may not set these; only then is a request passed through web.arvio.tv.
const FORBIDDEN = /^(cookie|user-agent|referer|origin|host)$/i;
const isLocalNetwork = (host: string) => /^(localhost|127\.|10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.|\[?f[cd])|\.local$/i.test(host);

function direct(target: string, encodedHeaders: string | null, init: RequestInit, headers: Headers, json: boolean): Promise<Response> | null {
  let extra: Record<string, string> = {};
  try { extra = encodedHeaders ? JSON.parse(atob(encodedHeaders)) : {}; } catch { /* unreadable headers: go without */ }
  const needsServer = Object.keys(extra).some((name) => /^cookie$/i.test(name) || (/^(referer|origin)$/i.test(name)));
  if (needsServer && !isLocalNetwork(new URL(target).hostname)) return null;
  const merged = new Headers(headers);
  for (const [name, value] of Object.entries(extra)) if (!FORBIDDEN.test(name)) merged.set(name, value);
  // As the web app's own server does it; Jellyfin refuses a report that does not say it is JSON.
  if (json && !merged.has("content-type")) merged.set("content-type", "application/json");
  return nativeFetch(target, { ...init, headers: merged, credentials: "omit", mode: "cors" });
}

async function subtitle(url: string, signal?: AbortSignal | null): Promise<Response> {
  const response = await nativeFetch(url, { signal, credentials: "omit" });
  if (!response.ok) return response;
  const { text } = decodeSubtitleBytes(new Uint8Array(await response.arrayBuffer()), charsetFromContentType(response.headers.get("content-type")));
  return new Response(normalizeSubtitleText(text), { headers: { "content-type": "text/vtt; charset=utf-8" } });
}

const STATIC = /^\/(avatars|badges|data|i18n|images|logos|packs|fonts|drawable)\/|^\/packs\.json$/;

async function tvFetch(input: RequestInfo | URL, init: RequestInit = {}): Promise<Response> {
  const request = input instanceof Request ? input : null;
  const raw = request ? request.url : String(input);
  const url = new URL(raw, "file:///");
  const own = url.protocol === "file:" || (local && url.origin === window.location.origin);
  const relay = url.origin === RESOLVER && (url.pathname === "/proxy" || url.pathname === "/subtitle");
  if (!own && !relay) return nativeFetch(input, init);

  const headers = new Headers(init.headers ?? request?.headers);
  const method = (init.method ?? request?.method ?? "GET").toUpperCase();
  const path = url.pathname.replace(/^\/[A-Z]:/i, "");
  if (relay || path === "/api/proxy") {
    const target = url.searchParams.get("url") ?? "";
    if (relay && url.pathname === "/subtitle") return subtitle(target, init.signal);
    const answer = direct(target, url.searchParams.get("headers") ?? url.searchParams.get("h"), { ...init, method }, headers, !relay && method === "POST");
    if (answer) return answer;
    return nativeFetch(relay ? raw : `${WEB_ORIGIN}/api/proxy${url.search}`, { ...init, method });
  }
  if (path === "/api/subtitle") return subtitle(url.searchParams.get("url") ?? "", init.signal);
  const tracker = path.match(/^\/api\/(simkl|wetrakr)(\/.*)$/);
  if (tracker) {
    const answer = await answerTracker(tracker[1] as "simkl" | "wetrakr", tracker[2], url.searchParams, method, headers, typeof init.body === "string" ? init.body : undefined);
    if (answer) return answer;
  }
  if (path.startsWith("/api/")) return nativeFetch(`${WEB_ORIGIN}${path}${url.search}`, { ...init, method, headers, credentials: "omit" });
  if (STATIC.test(path)) return readLocal(path);
  return new Response("", { status: 404 });
}

window.fetch = tvFetch as typeof window.fetch;

// Shared web components name app files as `/logos/x.svg`; from file:// that is the root of the disk.
const setAttribute = HTMLImageElement.prototype.setAttribute;
HTMLImageElement.prototype.setAttribute = function (name: string, value: string) {
  setAttribute.call(this, name, name === "src" && /^\/(?!\/)/.test(value) ? asset(value) : value);
};
