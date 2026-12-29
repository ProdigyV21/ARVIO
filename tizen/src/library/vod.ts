// The films and series of an Xtream playlist, browsed like a server's library
// (Android's IptvVodLibrary.kt).
import { buildXtreamPlayerApiUrl, fetchXtreamJson, playlistProxyHeaders, xtreamInfoFromUrl } from "@/lib/iptv";
import { getBasicItem, resolveTmdbId, tmdb } from "@/lib/tmdb";
import type { IptvPlaylistEntry, MediaItem, MediaType } from "@/lib/types";

export interface VodLibrary { playlist: string; name: string; url: string; mediaType: MediaType }
export interface VodCategory { id: string; name: string }
interface Seed { id: number; imdbId: string | null; title: string; category: string; added: number }
type Raw = Record<string, string | number | null | undefined>;
const PAGE = 30, FRESH = 30 * 60_000;

export function vodLibraries(playlists: IptvPlaylistEntry[]): VodLibrary[] {
  return playlists.filter((playlist) => playlist.enabled && xtreamInfoFromUrl(playlist.m3uUrl)).flatMap((playlist) => {
    const library = (mediaType: MediaType): VodLibrary => ({ playlist: playlist.id, name: playlist.name.trim() || "IPTV", url: playlist.m3uUrl, mediaType });
    return [...(playlist.importVod !== false ? [library("movie")] : []), ...(playlist.importSeries !== false ? [library("tv")] : [])];
  });
}
export const vodKey = (library: VodLibrary) => `${library.playlist}|${library.mediaType}`;

async function ask<R>(library: VodLibrary, action: string): Promise<R[]> {
  const info = xtreamInfoFromUrl(library.url)!;
  const rows = await fetchXtreamJson<R[]>(buildXtreamPlayerApiUrl(info.baseUrl, info.username, info.password, action), playlistProxyHeaders());
  return Array.isArray(rows) ? rows : [];
}

const lists = new Map<string, { at: number; seeds: Promise<Seed[]> }>();
function seedsOf(library: VodLibrary, force: boolean): Promise<Seed[]> {
  const key = `${library.url}|${library.mediaType}`, known = lists.get(key);
  if (known && !force && known.at > Date.now() - FRESH) return known.seeds;
  const seeds = ask<Raw>(library, library.mediaType === "movie" ? "get_vod_streams" : "get_series").then((rows) => {
    const found: Seed[] = [];
    for (const row of rows) {
      const title = String(row.name ?? row.title ?? "").trim();
      if (!title) continue;
      const id = Number(row.tmdb ?? row.tmdb_id), imdb = String(row.imdb ?? row.imdb_id ?? "").trim();
      found.push({ id: Number.isSafeInteger(id) && id > 0 ? id : 0, imdbId: /^tt\d+$/i.test(imdb) ? imdb : null, title, category: String(row.category_id ?? "").trim(), added: Number(row.added ?? row.last_modified) || Number(row.stream_id ?? row.series_id) || 0 });
    }
    return found.sort((a, b) => b.added - a.added);
  });
  lists.set(key, { at: Date.now(), seeds });
  seeds.catch(() => lists.delete(key));
  return seeds;
}
export async function vodCategories(library: VodLibrary): Promise<VodCategory[]> {
  const rows = await ask<Raw>(library, library.mediaType === "movie" ? "get_vod_categories" : "get_series_categories").catch(() => []);
  return rows.map((row) => ({ id: String(row.category_id ?? "").trim(), name: String(row.category_name ?? "").trim() })).filter((row) => row.id).map((row) => ({ ...row, name: row.name || row.id }));
}

const PREFIX = /^(?:de|deu|ger|en|eng|fr|fra|fre|es|esp|spa|pt|por|nl|ned|dut|pl|pol|tr|tur|ar|ara|ru|rus|ro|ron|rom|ita|ell|gre|cz|cze|hu|hun|swe|nor|dan|fin|bg|bul|hr|hrv|srp|sk|slo|slv|ua|ukr|mk|mkd|vip|multi|dual)\s*[:\-|]\s*/i;
/** A provider's name without its tags, in its own letters: what TMDB is asked. */
export function plainTitle(value: string): string {
  return value.replace(/\u2503/g, "|").replace(/^\s*\|(?:[A-Za-z0-9]{1,6}\|)+\s*/, "").trim().replace(PREFIX, "")
    .replace(/\[[^\]]*]/g, " ").replace(/\([^)]*\)/g, " ")
    .replace(/\b(?:s|season)\s*\d{1,2}\b/gi, " ").replace(/\b(?:e|ep|episode)\s*\d{1,3}\b/gi, " ")
    .replace(/\b(?:2160p|1080p|720p|480p|4k|uhd|fhd|hdr|dv|dovi|hevc|x265|x264|h264|remux|bluray|bdrip|webrip|web[- ]?dl|proper|repack|multi|dubbed|dual[- ]?audio)\b/gi, " ")
    .replace(/[^\p{L}\p{N}]+/gu, " ").trim();
}
const folded = (value: string) => plainTitle(value).normalize("NFD").replace(/\p{Mn}+/gu, "").toLowerCase();

const titles = new Map<string, Promise<number | null>>();
function byTitle(title: string, mediaType: MediaType, language: string): Promise<number | null> {
  const query = plainTitle(title), key = `${mediaType}|${query.toLowerCase()}`;
  if (!query) return Promise.resolve(null);
  let answer = titles.get(key);
  if (!answer) {
    answer = tmdb<{ results?: Array<{ id: number; media_type?: string; popularity?: number }> }>("search/multi", { query, language, page: 1 })
      .then(({ results = [] }) => results.filter((entry) => entry.media_type === mediaType).sort((a, b) => (b.popularity ?? 0) - (a.popularity ?? 0))[0]?.id ?? null);
    titles.set(key, answer);
    answer.catch(() => titles.delete(key));
  }
  return answer.catch(() => null);
}

export async function vodPage(library: VodLibrary, options: { category: string | null; query: string; offset: number; language: string; force: boolean }): Promise<{ items: MediaItem[]; total: number; next: number | null }> {
  const { category, offset, language } = options, term = folded(options.query);
  const seeds = (await seedsOf(library, options.force)).filter((seed) => (category === null || seed.category === category) && (!term || folded(seed.title).includes(term)));
  const page = seeds.slice(offset, offset + PAGE), items: Array<MediaItem | null> = [];
  let cursor = 0;
  await Promise.all(Array.from({ length: 6 }, async () => {
    while (cursor < page.length) {
      const at = cursor++, seed = page[at];
      const id = seed.id || (seed.imdbId ? await resolveTmdbId({ mediaType: library.mediaType, imdbId: seed.imdbId }).catch(() => null) : null) || await byTitle(seed.title, library.mediaType, language);
      items[at] = id ? await getBasicItem(library.mediaType, id, language) : null;
    }
  }));
  const next = offset + PAGE < seeds.length ? offset + PAGE : null;
  return { items: items.filter((item): item is MediaItem => Boolean(item)), total: seeds.length, next };
}
