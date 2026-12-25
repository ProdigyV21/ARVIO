// Charts and playlists for the Music home, from Deezer's public catalogue API (names, covers and
// track lists only). Songs never stream from here: each one carries a match placeholder that the
// player resolves in the user's own sources when it starts. Used by app/api/music/deezer.
import { chartRows, type ChartRow } from "./chartCatalog";
import { CHART_SHELF_PREFIX, matchUri, normalizeMusicText } from "./text";
import type { MusicAlbum, MusicShelf, MusicTrack } from "./types";

export const DEEZER_API = "https://api.deezer.com";
const QUOTA_ERROR = 4;
const MIN_TRACKS = 8;
const MAX_PER_ROW = 20;
const MIN_ROW = 3;
/** Deezer lists exact titles first, so the editors' playlists sit deeper in the results. */
const ROW_SEARCH = 100;
const MAX_TRACKS = 300;
/** Rows built per language per day; the rest of the catalogue is reached through search. */
const MAX_ROWS = 30;

type Json = Record<string, unknown>;
const obj = (value: unknown): Json => (value && typeof value === "object" && !Array.isArray(value) ? value as Json : {});
const list = (value: unknown): Json[] => (Array.isArray(value) ? value.filter((v) => v && typeof v === "object") as Json[] : []);
const str = (value: unknown) => (typeof value === "string" && value ? value : typeof value === "number" ? String(value) : null);
const num = (value: unknown) => (typeof value === "number" && Number.isFinite(value) ? value : typeof value === "string" && value.trim() && Number.isFinite(Number(value)) ? Number(value) : null);

export function parsePlaylist(o: Json): MusicAlbum {
  return {
    id: `playlist:${str(o.id) ?? ""}`,
    name: str(o.title) ?? "",
    artist: str(obj(o.user).name) ?? str(obj(o.creator).name) ?? "",
    artistId: null,
    coverUrl: str(o.picture_xl) ?? str(o.picture_big) ?? str(o.picture_medium),
    trackCount: num(o.nb_tracks)
  };
}

export function parseTrack(o: Json): MusicTrack {
  const album = obj(o.album);
  const title = str(o.title_short) ?? str(o.title) ?? "";
  const artist = str(obj(o.artist).name) ?? "";
  const seconds = num(o.duration) ?? 0;
  return {
    id: `deezer:${str(o.id) ?? ""}`,
    title,
    artist,
    album: str(album.title) ?? "",
    albumId: null,
    durationSec: seconds,
    coverUrl: str(album.cover_xl) ?? str(album.cover_big) ?? str(album.cover_medium),
    streamUrl: matchUri(title, artist, seconds)
  };
}

/** Deezer's own account with the daily top 100 per country. */
const CHARTS_USER = 637006841;
/** Deezer editors whose name does not say so, and Deezer's year-end lists. */
const EDITORS = new Set([1687950, 4036701362]);
/** The official Top 40 and the record labels' playlist teams. */
const CURATORS = new Set([537654895, 665194731, 643790541, 198225115, 594680711]);

export type PlaylistOwner = "charts" | "editor" | "curator" | "user";
export interface FoundPlaylist { album: MusicAlbum; owner: PlaylistOwner; fans: number }

/**
 * Who made a playlist. Anyone can call a playlist "Top Netherlands" or themselves "Deezer Charts",
 * so the charts account goes by id; editors are named like "Rod - Deezer Rock Editor".
 */
export function playlistOwner(o: Json): PlaylistOwner {
  const user = Object.keys(obj(o.user)).length ? obj(o.user) : obj(o.creator);
  const id = num(user.id);
  if (id === CHARTS_USER) return "charts";
  if (id !== null && CURATORS.has(id)) return "curator";
  return (id !== null && EDITORS.has(id)) || /\bDeezer\b.*\bEdit(or|rice)\b|\bEdit(or|rice)\b.*\bDeezer\b/i.test(str(user.name) ?? "") ? "editor" : "user";
}

const found = (o: Json): FoundPlaylist => ({ album: parsePlaylist(o), owner: playlistOwner(o), fans: num(o.fans) ?? 0 });
const titleKey = (name: string) => normalizeMusicText(name) || name.trim().toLowerCase();

/** Trusted makers first (those that answer the query before their other lists), then everyone else; one per title. */
export function rankPlaylists(query: string, playlists: FoundPlaylist[]): FoundPlaylist[] {
  const words = normalizeMusicText(query).split(" ").filter(Boolean);
  const rank = (p: FoundPlaylist) => {
    if (p.owner === "user") return 2;
    const title = normalizeMusicText(p.album.name);
    return words.every((word) => title.includes(word)) ? 0 : 1;
  };
  const titles = new Set<string>();
  return playlists.map((p, index) => ({ p, index, rank: rank(p) }))
    .sort((a, b) => a.rank - b.rank || a.index - b.index)
    .map((entry) => entry.p)
    .filter((p) => !titles.has(titleKey(p.album.name)) && titles.add(titleKey(p.album.name)));
}

/** The country's current chart, then its year lists, newest first. */
export function countryCharts(row: ChartRow, charts: FoundPlaylist[]): FoundPlaylist[] {
  const names = [row.query, row.chart ?? row.query].map((name) => name.toLowerCase());
  const year = (p: FoundPlaylist) => {
    const [, name, suffix] = /^(.*?)(?: (\d{4}))?$/.exec(p.album.name.trim().toLowerCase()) ?? [];
    return names.includes(name) ? Number(suffix ?? 9999) : 0;
  };
  return charts.filter((p) => year(p) > 0).sort((a, b) => year(b) - year(a));
}

/** The current charts to browse: worldwide, the user's own country, then the most followed ones. */
export function chartsOfTheWorld(row: ChartRow, charts: FoundPlaylist[]): FoundPlaylist[] {
  const own = row.chart ? countryCharts({ ...row, query: row.chart }, charts)[0]?.album.id : undefined;
  const lead = (p: FoundPlaylist) => (p.album.name === "Top Worldwide" ? 0 : p.album.id === own ? 1 : 2);
  return charts.filter((p) => /^Top /.test(p.album.name) && !/\d{4}$|\b(women|femmes|mujeres|mulheres|songcatcher)\b/i.test(p.album.name))
    .sort((a, b) => lead(a) - lead(b) || b.fans - a.fans);
}

const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

/** Deezer answers errors with HTTP 200 and an "error" object; a quota error is worth one retry. */
async function get(path: string, query: Record<string, string>, revalidate: number): Promise<Json> {
  const url = new URL(`${DEEZER_API}/${path}`);
  for (const [k, v] of Object.entries(query)) url.searchParams.set(k, v);
  for (let attempt = 0; attempt < 2; attempt++) {
    const response = await fetch(url, { headers: { accept: "application/json" }, next: { revalidate }, signal: AbortSignal.timeout(8000) } as RequestInit);
    if (!response.ok) throw new Error(`HTTP ${response.status}`);
    const body = obj(await response.json());
    const error = body.error ? obj(body.error) : null;
    if (!error) return body;
    if (attempt === 0 && num(error.code) === QUOTA_ERROR) { await sleep(1500); continue; }
    throw new Error(str(error.message) ?? "Charts unavailable");
  }
  throw new Error("Charts unavailable");
}

async function pool<T, R>(items: T[], size: number, run: (item: T) => Promise<R>): Promise<R[]> {
  const out: R[] = new Array(items.length);
  let next = 0;
  await Promise.all(Array.from({ length: Math.min(size, items.length) }, async () => {
    while (next < items.length) {
      const index = next++;
      out[index] = await run(items[index]);
    }
  }));
  return out;
}

async function findPlaylists(query: string, limit: number, revalidate: number): Promise<FoundPlaylist[]> {
  const body = await get("search/playlist", { q: query, limit: String(limit) }, revalidate);
  return list(body.data).filter((p) => (num(p.nb_tracks) ?? 0) >= MIN_TRACKS).map(found);
}

/** What the user searched for, in Deezer's order; lists that repeat an earlier title go last. */
export async function searchPlaylists(query: string, revalidate = 3600): Promise<MusicAlbum[]> {
  const playlists = await findPlaylists(query, 25, revalidate);
  const best = new Set(rankPlaylists(query, playlists).map((p) => p.album.id));
  return [...playlists.filter((p) => best.has(p.album.id)), ...playlists.filter((p) => !best.has(p.album.id))].map((p) => p.album);
}

/** Every chart Deezer keeps itself. The account also lists playlists it follows, so the owner is checked. */
async function officialCharts(): Promise<FoundPlaylist[]> {
  const charts: FoundPlaylist[] = [];
  for (let index = 0; index < 400;) {
    const body = await get(`user/${CHARTS_USER}/playlists`, { limit: "100", index: String(index) }, 21600);
    const page = list(body.data);
    charts.push(...page.filter((p) => (num(p.nb_tracks) ?? 0) >= MIN_TRACKS).map(found).filter((p) => p.owner === "charts"));
    index += page.length;
    if (!page.length || !str(body.next)) break;
  }
  return charts;
}

export async function homeShelves(language: string, date: string, country?: string | null): Promise<MusicShelf[]> {
  const rows = chartRows(language, date, country).slice(0, MAX_ROWS);
  const charts = await officialCharts().catch(() => [] as FoundPlaylist[]);
  const results = await pool(rows, 5, async (row) => {
    if (row.key === "charts" && charts.length) return { row, playlists: chartsOfTheWorld(row, charts) };
    const official = row.key === "country" ? countryCharts(row, charts) : [];
    try {
      const ids = new Set(official.map((p) => p.album.id));
      const others = rankPlaylists(row.query, await findPlaylists(row.query, ROW_SEARCH, 21600));
      return { row, playlists: [...official, ...others.filter((p) => !ids.has(p.album.id))] };
    } catch { return official.length ? { row, playlists: official } : null; }
  });
  // A playlist, or another one of the same name, shows once, in the first row that has it.
  const seen = new Set<string>();
  const shelves: MusicShelf[] = [];
  for (const entry of results) {
    if (!entry) continue;
    const fresh = entry.playlists.filter((p) => !seen.has(p.album.id) && !seen.has(titleKey(p.album.name))).slice(0, MAX_PER_ROW);
    if (fresh.length < MIN_ROW) continue;
    for (const p of fresh) seen.add(p.album.id).add(titleKey(p.album.name));
    shelves.push({ key: CHART_SHELF_PREFIX + entry.row.key, title: entry.row.title, albums: fresh.map((p) => p.album) });
  }
  if (!shelves.length) throw new Error("Charts unavailable");
  return shelves;
}

export async function playlistTracks(id: string): Promise<MusicTrack[]> {
  const tracks: MusicTrack[] = [];
  let index = 0;
  while (tracks.length < MAX_TRACKS) {
    const body = await get(`playlist/${id}/tracks`, { limit: "100", index: String(index) }, 21600);
    const page = list(body.data);
    tracks.push(...page.map(parseTrack));
    index += page.length;
    if (!page.length || !str(body.next)) break;
  }
  const seen = new Set<string>();
  return tracks.filter((t) => !seen.has(t.id) && seen.add(t.id));
}

/** A mix card: plays Deezer's radio of that artist (similar songs); the page labels it. */
function parseMix(o: Json): MusicAlbum {
  return { id: `mix:${str(o.id) ?? ""}`, name: str(o.name) ?? "", artist: "", artistId: null, coverUrl: str(o.picture_xl) ?? str(o.picture_big) ?? str(o.picture_medium) };
}

/**
 * For "Because you listened to ...": the artist's own mix and those of the artists Deezer lists
 * as related. Null when Deezer has no artist of exactly that name.
 */
export async function artistMixes(name: string): Promise<{ name: string; mixes: MusicAlbum[] } | null> {
  const wanted = normalizeMusicText(name);
  const found = list((await get("search/artist", { q: name, limit: "5" }, 86400)).data)
    .find((a) => normalizeMusicText(str(a.name) ?? "") === wanted);
  const id = found ? str(found.id) : null;
  if (!found || !id) return null;
  const related = list((await get(`artist/${id}/related`, { limit: "20" }, 86400)).data);
  const seen = new Set<string>();
  const mixes = [found, ...related].map(parseMix).filter((m) => !seen.has(m.id) && seen.add(m.id));
  return { name: str(found.name) ?? name, mixes };
}

export async function mixTracks(artistId: string): Promise<MusicTrack[]> {
  const tracks = list((await get(`artist/${artistId}/radio`, { limit: "50" }, 21600)).data).map(parseTrack);
  const seen = new Set<string>();
  return tracks.filter((t) => !seen.has(t.id) && seen.add(t.id));
}
