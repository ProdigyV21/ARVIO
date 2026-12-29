// The lists behind the Library: loaded once, kept for the profile, extended page by page.
import { useSyncExternalStore } from "react";
import { listHomeServerLibraries, loadHomeServerLibraryPage } from "@/lib/homeserver";
import { HttpError } from "@/lib/http";
import type { LibrarySort } from "@/lib/librarySort";
import { traktItemToMedia } from "@/lib/mappers";
import { mdblistClient } from "@/lib/mdblist";
import { simklClient } from "@/lib/simkl";
import { traktClient } from "@/lib/store/clients";
import { getBasicItem, loadCatalog, resolveTmdbId } from "@/lib/tmdb";
import type { AppSettings, CatalogConfig, InstalledAddon, MediaItem } from "@/lib/types";
import { weTrakrClient } from "@/lib/wetrakr";
import { catalogSources, itemKey, MINE, tracker, type Source } from "./model";
import { vodCategories, vodKey, vodLibraries, vodPage, type VodCategory } from "./vod";

export interface Shelf { items: MediaItem[]; loading: boolean; adding: boolean; more: boolean; total: number | null; error: string | null; /** When it was asked for last. */ at: number; next: number }
const EMPTY: Shelf = { items: [], loading: true, adding: false, more: false, total: null, error: null, at: 0, next: 0 };
export interface Context { profile: string; settings: AppSettings; addons: InstalledAddon[]; catalogs: CatalogConfig[]; trakt: boolean; traktReconnect: boolean; mdblist: boolean; simkl: boolean; wetrakr: boolean; mine: MediaItem[] }
interface State { trackers: Source[]; servers: Source[]; /** The servers were asked. */ asked: boolean; shelves: Record<string, Shelf>; categories: Record<string, VodCategory[]> }
const PAGE = 60, REFRESH = 5 * 60_000;

let context: Context | null = null, connected = "", served = "", owner = "", generation = 0;
let state: State = { trackers: [], servers: [], asked: false, shelves: {}, categories: {} };
let opened = "";
const listeners = new Set<() => void>();
const set = (patch: Partial<State>) => { state = { ...state, ...patch }; listeners.forEach((listener) => listener()); };
export const useLibrary = () => useSyncExternalStore((listener) => { listeners.add(listener); return () => { listeners.delete(listener); }; }, () => state);
const shelfOf = (key: string) => state.shelves[key];
const put = (key: string, patch: Partial<Shelf>) => set({ shelves: { ...state.shelves, [key]: { ...(shelfOf(key) ?? EMPTY), ...patch } } });
type Row = Record<string, any>;

/** Every list of the profile; called again when a connection or a setting changes. */
export function openLibrary(next: Context) {
  context = next;
  if (owner !== next.profile) { owner = next.profile; connected = served = ""; generation++; set({ trackers: [], servers: [], asked: false, shelves: {}, categories: {} }); }
  const links = JSON.stringify([next.trakt, next.traktReconnect, next.mdblist, next.simkl, next.wetrakr]);
  if (links !== connected) { connected = links; dropShelves("tracker_"); void loadTrackers(); }
  const home = JSON.stringify([next.settings.homeServers, next.settings.iptvPlaylists]);
  if (home !== served) { served = home; void loadServers(); }
}
export const sourcesIn = (section: string, catalogs: CatalogConfig[]): Source[] => {
  const own = state.trackers.filter((source) => source.kind === "tracker" && source.own);
  if (section === "watchlists") return [MINE, ...state.trackers.filter((source) => source.kind === "tracker" && !source.own)];
  return section === "lists" ? [...own, ...catalogSources(catalogs, own)] : section === "servers" ? state.servers : [];
};
function dropShelves(prefix: string) { set({ shelves: Object.fromEntries(Object.entries(state.shelves).filter(([key]) => !key.startsWith(prefix))) }); }

async function loadTrackers() {
  const { trakt, traktReconnect, mdblist, simkl, wetrakr } = context!, turn = generation, links = connected;
  const base = {
    wetrakr: wetrakr ? [["planning", "Watchlist"], ["watching", "Watching"], ["watched", "Watched"], ["hold", "On hold"], ["dropped", "Dropped"]].map(([key, title]) => tracker("WeTrakr", key, title)) : [],
    trakt: trakt || traktReconnect ? [tracker("Trakt", "watchlist", "Watchlist")] : [],
    simkl: simkl ? [["watching", "Watching"], ["plantowatch", "Plan to watch"], ["completed", "Completed"], ["hold", "On hold"], ["dropped", "Dropped"]].map(([key, title]) => tracker("Simkl", key, title)) : []
  };
  const own: Record<"wetrakr" | "trakt" | "mdblist", Source[]> = { wetrakr: [], trakt: [], mdblist: [] };
  const show = () => { if (turn === generation && links === connected) set({ trackers: [...base.wetrakr, ...own.wetrakr, ...base.trakt, ...own.trakt, ...own.mdblist, ...base.simkl] }); };
  show();
  await Promise.all([
    wetrakr && (weTrakrClient as any).call("sync/lists").then(({ data }: { data: Row[] | Row }) => {
      const rows = (Array.isArray(data) ? data : data?.lists ?? data?.data ?? []) as Row[];
      own.wetrakr = rows.filter((list) => Number(list.id) > 0 && !list.locked).map((list) => tracker("WeTrakr", `list:${list.id}`, String(list.name ?? list.title ?? "WeTrakr"), true));
      show();
    }).catch(() => undefined),
    trakt && traktClient.userLists().then((lists) => {
      own.trakt = (lists as Row[]).map((list) => tracker("Trakt", String(list.ids?.trakt ?? list.ids?.slug ?? ""), String(list.name ?? "").trim(), true)).filter((source) => source.title && source.kind === "tracker" && source.list);
      show();
    }).catch(() => undefined),
    mdblist && mdblists().then((lists) => { own.mdblist = lists; show(); }).catch(() => { own.mdblist = [tracker("MDBList", "status", "MDBList", true)]; show(); })
  ]);
}
const mdblists = () => ((mdblistClient as any).request("lists/user", {}) as Promise<Row[]>).then((lists) => lists.map((list) => tracker("MDBList", String(list.id), String(list.name ?? list.slug ?? "MDBList"), true, list.user_name && list.slug ? `${list.user_name}/${list.slug}` : undefined)));

async function loadServers() {
  const { homeServers, iptvPlaylists } = context!.settings, turn = generation, home = served;
  const iptv = vodLibraries(iptvPlaylists).map((library): Source => ({ kind: "iptv", id: `iptv_${vodKey(library)}`, title: library.name, subtitle: "IPTV", library }));
  const usable = homeServers.some((server) => server.enabled && server.url);
  set({ servers: iptv, asked: !usable });
  if (!usable) return;
  const libraries = await listHomeServerLibraries(homeServers).catch(() => []);
  if (turn !== generation || home !== served) return;
  set({ servers: [...libraries.map((library): Source => ({ kind: "server", id: `server_${library.value}`, title: library.libraryName, subtitle: library.serverName, library })), ...iptv], asked: true });
}

export interface Want { source: Source; sort: LibrarySort; query: string; category: string | null }
/** Only servers and IPTV search and sort themselves; other lists are arranged on the screen. */
export const shelfKey = ({ source, sort, query, category }: Want) => source.kind === "server" ? `${source.id}|${sort}|${query.trim().toLowerCase()}` : source.kind === "iptv" ? `${source.id}|${category ?? ""}|${query.trim().toLowerCase()}` : source.id;

function problem(source: Source, error: unknown): string {
  const lost = error instanceof HttpError && (error.status === 401 || error.status === 403), away = error instanceof HttpError ? error.status >= 500 || error.status === 429 : error instanceof TypeError;
  if (source.kind === "tracker" && source.subtitle === "Trakt") return context?.traktReconnect || lost ? "Your Trakt authorization expired or was revoked. Connect Trakt again to resume syncing." : away ? "Trakt could not be reached right now. Try again in a few minutes." : "Could not load this list from Trakt. Try again.";
  if (source.kind === "tracker" && source.subtitle === "MDBList") return lost ? "MDBList no longer accepts this connection. Connect MDBList again to resume syncing." : away ? "MDBList could not be reached right now. Try again in a few minutes." : "Could not load this list from MDBList. Try again.";
  if (source.kind === "server" || source.kind === "iptv") return error instanceof Error && error.message ? error.message : "Home Server connection failed";
  return error instanceof Error && error.message ? error.message : "Failed to refresh";
}

async function trackerRows(source: Extract<Source, { kind: "tracker" }>): Promise<MediaItem[]> {
  const { subtitle, list } = source;
  if (subtitle === "Trakt") {
    if (context!.traktReconnect || !traktClient.isConnected) throw new HttpError(401, "");
    return (await (list === "watchlist" ? traktClient.watchlist() : traktClient.listItems(list)) as unknown[]).map(traktItemToMedia);
  }
  if (subtitle === "Simkl") return (await simklClient.library(list as Parameters<typeof simklClient.library>[0])).map(traktItemToMedia);
  if (subtitle === "WeTrakr") {
    if (!list.startsWith("list:")) return (await weTrakrClient.library(list)).map(traktItemToMedia);
    const { data } = await (weTrakrClient as any).call(`sync/lists/${list.slice(5)}/items?limit=100`);
    return ((Array.isArray(data) ? data : data?.items ?? []) as Row[]).filter((row) => row.movie || row.show).map(traktItemToMedia);
  }
  if (list === "status") {
    // Fails again while MDBList is away; once it answers the real lists take this one's place.
    await mdblists();
    void loadTrackers();
    return [];
  }
  const rows = await (mdblistClient as any).request(`lists/${list}/items?limit=1000&unified=true`, {}) as Row[] | { movies?: Row[]; shows?: Row[] };
  const all = Array.isArray(rows) ? rows : [...(rows.movies ?? []), ...(rows.shows ?? [])];
  return all.map((row): MediaItem => ({ id: Number(row.ids?.tmdb ?? row.id) || 0, title: String(row.title ?? ""), year: row.release_year ? String(row.release_year) : "", mediaType: /show|tv/i.test(String(row.mediatype ?? "")) ? "tv" : "movie", imdbId: row.ids?.imdb ?? row.imdb_id ?? null, subtitle: "" } as MediaItem));
}
const unique = (items: MediaItem[]) => { const seen = new Set<string>(); return items.filter((item) => { const key = `${itemKey(item)}${item.id ? "" : item.title}`; return seen.has(key) ? false : Boolean(seen.add(key)); }); };

/** Pictures and dates for a service's bare list, a page at a time, for as long as it is the open one. */
async function dress(key: string, turn: number) {
  const { language } = context!.settings;
  for (let from = 0; from < (shelfOf(key)?.items.length ?? 0); from += PAGE) {
    if (turn !== generation || opened !== key) return;
    const page = shelfOf(key).items.slice(from, from + PAGE), full = new Map<MediaItem, MediaItem>();
    let cursor = 0;
    await Promise.all(Array.from({ length: 6 }, async () => {
      while (cursor < page.length) {
        const item = page[cursor++];
        if (item.image || item.backdrop) continue;
        const id = item.id > 0 ? item.id : await resolveTmdbId(item).catch(() => null);
        const found = id ? await getBasicItem(item.mediaType, id, language) : null;
        if (found) full.set(item, { ...item, ...found, activityAt: item.activityAt });
      }
    }));
    if (turn !== generation) return;
    if (full.size) put(key, { items: shelfOf(key).items.map((item) => full.get(item) ?? item) });
  }
}

const running = new Map<string, number>();
async function read(want: Want, offset: number, force: boolean): Promise<{ items: MediaItem[]; more: boolean; next: number; total: number | null }> {
  const { source, sort, query } = want, { settings, addons } = context!;
  if (source.kind === "server") {
    const page = await loadHomeServerLibraryPage(settings.homeServers, source.library.value, { offset, limit: PAGE, sort, search: query.trim(), libraryMediaType: source.library.mediaType, throwOnError: true });
    return { items: page.items, more: page.hasMore && page.items.length > 0, next: offset + page.items.length, total: page.total };
  }
  if (source.kind === "iptv") {
    const page = await vodPage(source.library, { category: want.category, query, offset, language: settings.language, force });
    return { items: page.items, more: page.next !== null, next: page.next ?? 0, total: page.total };
  }
  if (source.kind === "catalog") {
    // Catalogs have no pages of their own: a longer one is asked, and its new end is what counts.
    const row = await loadCatalog({ ...source.catalog, enabled: true }, settings.language, addons, settings.homeServers, { limit: offset + PAGE });
    const items = (row?.items ?? []).slice(offset);
    return { items, more: Boolean(row?.hasMore) && items.length > 0, next: offset + items.length, total: null };
  }
  return { items: unique(await trackerRows(source as Extract<Source, { kind: "tracker" }>)), more: false, next: 0, total: null };
}

/** Shows a list: from memory when it is there, asked again when `force`d or five minutes old. */
export async function openShelf(want: Want, force = false) {
  const { source } = want, key = shelfKey(want), turn = generation;
  opened = key;
  if (source.kind === "mine") return;
  const known = shelfOf(key);
  if (known && !force && (known.loading || known.at > Date.now() - REFRESH)) { if (source.kind === "tracker" && !known.loading) void dress(key, turn); return; }
  const ticket = (running.get(key) ?? 0) + 1;
  running.set(key, ticket);
  put(key, { loading: true, adding: false, error: null, at: Date.now() });
  if (source.kind === "iptv" && !state.categories[source.id]) void vodCategories(source.library).then((list) => { if (turn === generation) set({ categories: { ...state.categories, [source.id]: list } }); });
  try {
    const page = await read(want, 0, force);
    if (turn !== generation || running.get(key) !== ticket) return;
    // A picture that was found before stays while its list is read again.
    const before = new Map((shelfOf(key)?.items ?? []).map((item) => [itemKey(item), item]));
    const items = page.items.map((item) => item.image || item.backdrop ? item : { ...before.get(itemKey(item)), ...item, image: before.get(itemKey(item))?.image ?? item.image, backdrop: before.get(itemKey(item))?.backdrop ?? item.backdrop } as MediaItem);
    put(key, { items, more: page.more, next: page.next, total: page.total, loading: false, error: null });
    if (source.kind === "tracker") void dress(key, turn);
    else trim();
  } catch (error) {
    if (turn !== generation || running.get(key) !== ticket) return;
    put(key, { loading: false, error: problem(source, error) });
  }
}
function trim() {
  const keys = Object.keys(state.shelves).filter((key) => /^(server|iptv)_/.test(key));
  if (keys.length > 16) { const old = keys.sort((a, b) => state.shelves[a].at - state.shelves[b].at).find((key) => key !== opened)!; const { [old]: _, ...shelves } = state.shelves; void _; set({ shelves }); }
}
export async function extendShelf(want: Want) {
  const key = shelfKey(want), shelf = shelfOf(key), turn = generation, ticket = running.get(key);
  if (!shelf || !shelf.more || shelf.loading || shelf.adding || shelf.error) return;
  put(key, { adding: true });
  try {
    const page = await read(want, shelf.next, false);
    if (turn !== generation || running.get(key) !== ticket) return;
    const now = shelfOf(key), there = new Set(now.items.map(itemKey));
    put(key, { items: [...now.items, ...page.items.filter((item) => !there.has(itemKey(item)))], more: page.more && page.next > shelf.next, next: page.next, total: page.total ?? now.total, adding: false });
  } catch (error) {
    if (turn === generation && running.get(key) === ticket) put(key, { adding: false, error: problem(want.source, error) });
  }
}

// ---- A picture for a list on the overview
const covers = new Map<string, Promise<string | null>>();
let waiting = Promise.resolve();
export function coverOf(source: Source): Promise<string | null> {
  if (source.kind === "catalog" && source.catalog.collectionCoverImageUrl) return Promise.resolve(source.catalog.collectionCoverImageUrl);
  const first = shelfOf(source.id)?.items[0];
  if (first?.backdrop || first?.image) return Promise.resolve(first.backdrop || first.image || null);
  const key = `${owner}|${source.id}`;
  let cover = covers.get(key);
  if (!cover) {
    // One after another: a page of lists must not ask for everything at once.
    cover = waiting.then(async () => {
      const { settings, addons } = context!;
      let item: MediaItem | undefined;
      if (source.kind === "catalog") item = (await loadCatalog({ ...source.catalog, enabled: true }, settings.language, addons, settings.homeServers, { limit: 1 }))?.items[0];
      else if (source.kind === "tracker") {
        const bare = (await trackerRows(source))[0], id = bare && (bare.id > 0 ? bare.id : await resolveTmdbId(bare));
        item = bare && id ? await getBasicItem(bare.mediaType, id, settings.language) ?? undefined : undefined;
      }
      return item?.backdrop || item?.image || null;
    });
    covers.set(key, cover);
    waiting = cover.then(() => undefined, () => { covers.delete(key); });
  }
  return cover.catch(() => null);
}
