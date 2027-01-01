// Remembers which route played a live channel, so the next tune starts there
// instead of failing over the same dead routes first (a provider without CORS
// refuses the direct attempts every single time).
//
// Kept per channel, and per provider host once two different channels of that
// host needed the same route. Only a hint: planLiveAttempts still builds the
// whole ladder, the remembered attempt is merely tried first, and a remembered
// route that fails is forgotten. No URLs are stored, only short hashes.
import type { LiveAttempt } from "./liveTvPlayback";

type RouteHint = Pick<LiveAttempt, "route" | "variant" | "transport" | "hlsEngine">;
type Entry = RouteHint & { at: number; /** Hosts: the different channels that agreed. */ channels?: string[] };

const STORAGE_KEY = "arvio.web.liveRoutes";
const LIMIT = 200;
/** The usual order is tried again after this long: a direct route is free and may work by now. */
export const LIVE_ROUTE_TTL_MS = 3 * 24 * 60 * 60 * 1000;
const HOST_AGREEMENT = 2;

let entries: Map<string, Entry> | null = null;

function hash(value: string) {
  let first = 0x811c9dc5;
  let second = 0x1000193;
  for (let index = 0; index < value.length; index += 1) {
    const code = value.charCodeAt(index);
    first = Math.imul(first ^ code, 0x01000193);
    second = Math.imul(second ^ code, 0x5bd1e995);
  }
  return (first >>> 0).toString(36) + (second >>> 0).toString(36);
}

/** The query is left out: portals put a new token there for every tune. */
export function keysOf(url: string) {
  try {
    const parsed = new URL(url);
    const id = parsed.searchParams.get("stream") ?? parsed.searchParams.get("id") ?? parsed.searchParams.get("channel") ?? "";
    return { channel: `c:${hash(`${parsed.host}${parsed.pathname}?${id}`)}`, host: `h:${hash(parsed.host)}` };
  } catch { return null; }
}

function load() {
  if (entries) return entries;
  entries = new Map();
  try {
    const saved: unknown = JSON.parse(window.localStorage.getItem(STORAGE_KEY) ?? "[]");
    if (Array.isArray(saved)) for (const row of saved) {
      if (Array.isArray(row) && typeof row[0] === "string" && row[1] && typeof row[1].route === "string" && typeof row[1].at === "number") entries.set(row[0], row[1]);
    }
  } catch { /* storage unavailable or damaged: start empty */ }
  return entries;
}

function save(map: Map<string, Entry>) {
  while (map.size > LIMIT) map.delete(map.keys().next().value!);
  try { window.localStorage.setItem(STORAGE_KEY, JSON.stringify([...map])); } catch { /* storage unavailable */ }
}

const same = (a: RouteHint, b: RouteHint) => a.route === b.route && a.variant === b.variant && a.transport === b.transport && a.hlsEngine === b.hlsEngine;
const hintOf = ({ route, variant, transport, hlsEngine }: RouteHint): RouteHint => ({ route, variant, transport, ...(hlsEngine ? { hlsEngine } : {}) });

function hintFor(url: string, now: number): RouteHint | null {
  const keys = keysOf(url);
  if (!keys) return null;
  const map = load();
  const fresh = (entry: Entry | undefined) => entry && now >= entry.at && now - entry.at < LIVE_ROUTE_TTL_MS ? entry : null;
  const channel = fresh(map.get(keys.channel));
  if (channel) return channel;
  const host = fresh(map.get(keys.host));
  return host && (host.channels?.length ?? 0) >= HOST_AGREEMENT ? host : null;
}

/** The attempts with the remembered route first; the others keep their order. */
export function preferKnownRoute(url: string, attempts: LiveAttempt[], now = Date.now()): LiveAttempt[] {
  const hint = hintFor(url, now);
  const index = hint ? attempts.findIndex((attempt) => same(attempt, hint)) : -1;
  return index > 0 ? [attempts[index], ...attempts.slice(0, index), ...attempts.slice(index + 1)] : attempts;
}

/** A channel played over this attempt. */
export function rememberLiveRoute(url: string, attempt: LiveAttempt, now = Date.now()) {
  const keys = keysOf(url);
  if (!keys) return;
  const map = load();
  const put = (key: string, channels?: string[]) => {
    const old = map.get(key);
    // A known route that works again keeps its date, so that it does expire.
    const at = old && same(old, attempt) && now >= old.at && now - old.at < LIVE_ROUTE_TTL_MS ? old.at : now;
    map.delete(key);
    map.set(key, { ...hintOf(attempt), at, ...(channels ? { channels } : {}) });
  };
  const host = map.get(keys.host);
  const agreed = host && same(host, attempt) ? host.channels ?? [] : [];
  put(keys.channel);
  put(keys.host, agreed.includes(keys.channel) ? agreed : [...agreed, keys.channel].slice(-HOST_AGREEMENT));
  save(map);
}

/** The remembered route did not play: back to the usual order next time. */
export function forgetLiveRoute(url: string, attempt: LiveAttempt) {
  const keys = keysOf(url);
  if (!keys) return;
  const map = load();
  let changed = false;
  for (const key of [keys.channel, keys.host]) {
    const entry = map.get(key);
    if (entry && same(entry, attempt)) changed = map.delete(key) || changed;
  }
  if (changed) save(map);
}

/** Tests only. */
export function resetLiveRouteMemory() { entries = null; }
