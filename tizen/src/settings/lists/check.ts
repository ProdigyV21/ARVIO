// Tries a TV list before it is kept, and tells what is in it (Android's IptvSourceTest.kt).
import { buildXtreamPlayerApiUrl, fetchXtreamJson, loadIptvSnapshot, normalizeIptvInput, playlistProxyHeaders, xtreamInfoFromUrl } from "@/lib/iptv";
import { playlistErrorCause } from "@/lib/iptvGuide";
import type { IptvPlaylistEntry, StalkerPortalEntry } from "@/lib/types";
import { askAccount } from "./status";

export type Problem = { kind: "refused" | "not-a-list" | "paused" | "unreachable" | "no-channels" } | { kind: "ended"; until?: number };
export interface Contents { channels: number; groups: number; films?: number; series?: number; guideDays?: number; hasGuide?: boolean; until?: number; streams?: number }

const PROBLEMS: Record<string, "refused" | "not-a-list" | "paused" | "unreachable" | "no-channels"> = { "not-found": "not-a-list", html: "not-a-list", auth: "refused", paused: "paused", empty: "no-channels" };
const COUNT_MS = 20_000, DAY = 86_400_000;
const inTime = <V,>(work: Promise<V>) => Promise.race([work.catch(() => undefined), new Promise<undefined>((done) => window.setTimeout(done, COUNT_MS))]);

export async function checkList(list: IptvPlaylistEntry | null, portal: StalkerPortalEntry | null, userAgent?: string): Promise<{ problem: Problem } | { contents: Contents }> {
  const login = list ? xtreamInfoFromUrl(list.m3uUrl) : null;
  let account: Awaited<ReturnType<typeof askAccount>> = null, first: Problem | null = null;
  if (login) {
    try { account = await askAccount(login, userAgent); if (account?.refused) first = { kind: "refused" }; else if (account?.ended) first = { kind: "ended", until: account.until && account.until <= Date.now() ? account.until : undefined }; }
    catch (error) { const cause = playlistErrorCause(error instanceof Error ? error.message : ""); if (cause === "auth" || cause === "paused") first = { kind: PROBLEMS[cause] as "refused" }; }
    if (first && !list!.backupUrls?.length) return { problem: first };
  }
  let snapshot;
  try {
    snapshot = await loadIptvSnapshot(list ? [{ ...list, enabled: true, importLiveTv: true }] : [], [], [], [], [], { freshPortals: true, stalkerPortals: portal ? [{ ...portal, enabled: true, importLiveTv: true }] : [], userAgent });
  } catch (error) { snapshot = { channels: [], allChannels: [], playlistErrors: [{ message: error instanceof Error ? error.message : "" }] }; }
  const channels = snapshot.allChannels ?? snapshot.channels;
  if (!channels.length) return { problem: first ?? { kind: snapshot.playlistErrors?.[0] ? PROBLEMS[playlistErrorCause(snapshot.playlistErrors[0].message)] ?? "unreachable" : "no-channels" } };
  const contents: Contents = { channels: channels.length, groups: new Set(channels.map((channel) => channel.group)).size };
  if (!login || !account) return { contents: list ? { ...contents, hasGuide: Boolean(list.epgUrl || list.epgUrls?.length) || Boolean((globalThis as { arvioListGuides?: Map<string, string[]> }).arvioListGuides?.get(list.m3uUrl)?.length) } : contents };
  const ask = <V,>(action: string, more = "") => inTime(fetchXtreamJson<V>(buildXtreamPlayerApiUrl(login.baseUrl, login.username, login.password, action) + more, playlistProxyHeaders(userAgent)));
  const count = async (action: string) => { const answer = await ask<unknown>(action); return answer && typeof answer === "object" ? Object.keys(answer).length : undefined; };
  const guide = async () => {
    for (const channel of channels.filter((item) => item.tvgId && /\d+(?=\.\w+$|$)/.test(item.streamUrl)).slice(0, 3)) {
      const answer = await ask<{ epg_listings?: Array<{ stop_timestamp?: unknown }> }>("get_simple_data_table", `&stream_id=${/(\d+)(?:\.\w+)?$/.exec(channel.streamUrl)![1]}`);
      const last = Math.max(0, ...(answer?.epg_listings ?? []).map((entry) => Number(entry.stop_timestamp) * 1000 || 0));
      if (last > Date.now()) return Math.max(1, Math.round((last - Date.now()) / DAY));
    }
    return undefined;
  };
  const films = await count("get_vod_streams"), series = await count("get_series");
  return { contents: { ...contents, films, series, guideDays: await guide(), until: account.until, streams: account.streams } };
}

// ── What is typed ──
export interface Draft { kind: "login" | "link" | "portal"; address: string; user: string; password: string; mac: string; guide: string; backups: string; name: string; live: boolean; films: boolean; series: boolean }
export const emptyDraft = (kind: Draft["kind"] = "login"): Draft => ({ kind, address: "", user: "", password: "", mac: "", guide: "", backups: "", name: "", live: true, films: true, series: true });
export const partsOf = (kind: Draft["kind"]) => (kind === "login" ? ["address", "user", "password"] : kind === "link" ? ["address"] : ["address", "mac"]) as Array<"address" | "user" | "password" | "mac">;
const withScheme = (address: string) => !address.trim() || /^[a-z]+:\/\//i.test(address.trim()) ? address.trim() : `http://${address.trim()}`;
const serverOf = (address: string) => withScheme(address).split("?")[0].replace(/\/+$/, "").replace(/\/(get|player_api|xmltv)\.php$/i, "").replace(/\/+$/, "");
const lines = (text: string) => text.split(/[\n,]+/).map((line) => line.trim()).filter(Boolean);

export function draftOf(list: IptvPlaylistEntry | null, portal: StalkerPortalEntry | null): Draft {
  const source = (list ?? portal)!, base = { ...emptyDraft(), name: source.name, live: source.importLiveTv !== false, films: source.importVod !== false, series: source.importSeries !== false, backups: ((source.backupUrls as string[] | undefined) ?? []).join("\n") };
  if (portal) return { ...base, kind: "portal", address: portal.portalUrl, mac: portal.macAddress };
  const login = xtreamInfoFromUrl(list!.m3uUrl);
  // The guide of the provider itself is left out: only one the viewer chose is shown.
  const own = [list!.epgUrl, ...(list!.epgUrls ?? [])].filter((url): url is string => Boolean(url) && !/xmltv\.php/i.test(url!));
  return login ? { ...base, kind: "login", address: login.baseUrl, user: login.username, password: login.password, guide: own[0] ?? "" } : { ...base, kind: "link", address: list!.m3uUrl, guide: list!.epgUrl ?? "" };
}
export function listOf(draft: Draft, id: string, was?: IptvPlaylistEntry): IptvPlaylistEntry {
  const m3uUrl = draft.kind === "login" ? normalizeIptvInput(`${serverOf(draft.address)} ${draft.user.trim()} ${draft.password.trim()}`) : withScheme(draft.address);
  const guides = lines(draft.guide), backupUrls = lines(draft.backups).map(withScheme);
  const old = was && draftOf(was, null).guide === draft.guide && was.m3uUrl === m3uUrl;
  return { ...was, id, name: draft.name.trim(), m3uUrl, enabled: was?.enabled ?? true, importLiveTv: draft.live, importVod: draft.films, importSeries: draft.series, backupUrls, ...(old ? {} : { epgUrl: guides[0] ?? guideOf(draft), epgUrls: guides }) };
}
const guideOf = (draft: Draft) => draft.kind === "login" ? `${serverOf(draft.address)}/xmltv.php?username=${encodeURIComponent(draft.user.trim())}&password=${encodeURIComponent(draft.password.trim())}` : "";
export const portalOf = (draft: Draft, id: string, was?: StalkerPortalEntry): StalkerPortalEntry => ({ ...was, id, name: draft.name.trim(), portalUrl: withScheme(draft.address).replace(/\/+$/, ""), macAddress: draft.mac.trim().toUpperCase().replace(/-/g, ":"), enabled: was?.enabled ?? true, importLiveTv: draft.live, importVod: draft.films, importSeries: draft.series, backupUrls: lines(draft.backups).map(withScheme) });
/** Its site, with a number when another list has that name. */
export function nameFor(host: string, used: string[]): string {
  const base = host.replace(/^www\./, "");
  if (!base) return "";
  for (let at = 1; ; at++) { const name = at === 1 ? base : `${base} ${at}`; if (!used.some((other) => other.toLowerCase() === name.toLowerCase())) return name; }
}
