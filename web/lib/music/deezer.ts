// Charts and playlists for the Music home, from Deezer's public catalogue API (names, covers and
// track lists only). Songs never stream from here: each one carries a match placeholder that the
// player resolves in the user's own sources when it starts. Used by app/api/music/deezer.
import { chartCountry, chartRows, type ChartRow } from "./chartCatalog";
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
  const owner = str(obj(o.user).name) ?? str(obj(o.creator).name) ?? "";
  return {
    id: `playlist:${str(o.id) ?? ""}`,
    name: str(o.title) ?? "",
    // Some accounts are called by their e-mail address, others "anonymous".
    artist: /@|^anonymous$/i.test(owner.trim()) ? "" : owner,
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
/** Makers to trust whose name does not say so: two Deezer accounts, the Dutch Top 40, Topsify (2x), Digster, uDiscover. */
const TRUSTED = new Set([1687950, 4036701362, 537654895, 665194731, 643790541, 198225115, 594680711]);
/** Makers who work for one part of the world, by name, and the countries they are for. */
const REGIONS: Array<[RegExp, string]> = [
  [/benelux|nederland/i, "NL BE LU SR AW CW"],
  [/deutschland|germany/i, "DE AT CH LU LI"],
  [/fran[c\u00e7]/i, "FR BE CH LU MC CA DZ MA TN SN CI"],
  [/bra[sz]il/i, "BR PT"],
  [/latam/i, "ES MX AR CO CL PE EC VE UY BO PY GT HN CR SV NI PA DO PR"],
  [/denmark/i, "DK"],
  [/balkan/i, "RS HR BA SI ME MK"],
  [/japan/i, "JP"]
];
/** With this many playlists from trusted makers a row does without everyone else's. */
const ENOUGH_TRUSTED = 4;

export interface FoundPlaylist { album: MusicAlbum; charts: boolean; trusted: boolean; fans: number }

/**
 * Anyone can call a playlist "Top Netherlands" or themselves "Deezer Charts", so the charts
 * account goes by id. Editors are named like "Rod - Deezer Rock Editor"; the "Deezer Artist
 * Editor" only makes one-artist lists ("100% ..."), which search returns for any similar word.
 */
export function foundPlaylist(o: Json): FoundPlaylist {
  const user = Object.keys(obj(o.user)).length ? obj(o.user) : obj(o.creator);
  const id = num(user.id), name = str(user.name) ?? "";
  const editor = /\bdeezer\b/i.test(name) && /\bedit(or|ora|ores|rice)\b/i.test(name) && !/\bartist\b/i.test(name);
  return { album: parsePlaylist(o), charts: id === CHARTS_USER, trusted: id === CHARTS_USER || (id !== null && TRUSTED.has(id)) || editor, fans: num(o.fans) ?? 0 };
}

const titleKey = (name: string) => normalizeMusicText(name) || name.trim().toLowerCase();

function onePerTitle(playlists: FoundPlaylist[]): FoundPlaylist[] {
  const titles = new Set<string>();
  return playlists.filter((p) => !titles.has(titleKey(p.album.name)) && titles.add(titleKey(p.album.name)));
}

/**
 * The search results worth a place in a row: trusted makers first, one playlist per title, and
 * other people's playlists only when there are few trusted ones. Search is fuzzy, so in the rows
 * about one country a playlist must answer the query or come from that country's editors.
 * lead: playlists that go first whatever the search said.
 */
export function rankPlaylists(row: ChartRow, country: string, playlists: FoundPlaylist[], lead: FoundPlaylist[] = []): FoundPlaylist[] {
  const words = normalizeMusicText(row.query).split(" ").filter(Boolean);
  const national = row.key === "country", local = national || row.key.startsWith("local");
  const rank = (p: FoundPlaylist): number | null => {
    const title = normalizeMusicText(p.album.name);
    const matches = words.every((word) => title.includes(word));
    if (!p.trusted) return matches ? 3 : local ? null : 5;
    const region = REGIONS.find(([pattern]) => pattern.test(p.album.artist))?.[1].split(" ");
    if (region && !region.includes(country)) return local ? null : 4;
    if (matches) return 0;
    if (!local) return 2;
    return region && !national ? 1 : null;
  };
  const ranked = playlists.map((p, index) => ({ p, index, rank: rank(p) }))
    .filter((entry): entry is { p: FoundPlaylist; index: number; rank: number } => entry.rank !== null)
    .sort((a, b) => a.rank - b.rank || a.index - b.index);
  const trusted = onePerTitle([...lead, ...ranked.filter((entry) => entry.rank <= 2).map((entry) => entry.p)]);
  return trusted.length >= ENOUGH_TRUSTED ? trusted : onePerTitle([...lead, ...ranked.map((entry) => entry.p)]);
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
    const response = await fetch(url, { headers: { accept: "application/json" }, ...(attempt ? { cache: "no-store" } : { next: { revalidate } }), signal: AbortSignal.timeout(8000) } as RequestInit);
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
  return list(body.data).filter((p) => (num(p.nb_tracks) ?? 0) >= MIN_TRACKS).map(foundPlaylist);
}

/** What the user searched for, in Deezer's order; lists that repeat an earlier title go last. */
export async function searchPlaylists(query: string, revalidate = 3600): Promise<MusicAlbum[]> {
  const playlists = await findPlaylists(query, 25, revalidate);
  const best = new Set(onePerTitle([...playlists.filter((p) => p.trusted), ...playlists.filter((p) => !p.trusted)]).map((p) => p.album.id));
  return [...playlists.filter((p) => best.has(p.album.id)), ...playlists.filter((p) => !best.has(p.album.id))].map((p) => p.album);
}

/** Every chart Deezer keeps itself. The account also lists playlists it follows, so the owner is checked. */
async function officialCharts(): Promise<FoundPlaylist[]> {
  const charts: FoundPlaylist[] = [];
  for (let index = 0; index < 400;) {
    const body = await get(`user/${CHARTS_USER}/playlists`, { limit: "100", index: String(index) }, 21600);
    const page = list(body.data);
    charts.push(...page.filter((p) => (num(p.nb_tracks) ?? 0) >= MIN_TRACKS).map(foundPlaylist).filter((p) => p.charts));
    index += page.length;
    if (!page.length || !str(body.next)) break;
  }
  return charts;
}

/** complete: false when a request failed, so rows may be missing and the answer should not be kept for long. */
export async function homeShelves(language: string, date: string, country?: string | null): Promise<{ shelves: MusicShelf[]; complete: boolean }> {
  const rows = chartRows(language, date, country).slice(0, MAX_ROWS);
  const home = chartCountry(language, country);
  let complete = true;
  const failed = () => { complete = false; return [] as FoundPlaylist[]; };
  const charts = await officialCharts().catch(failed);
  const results = await pool(rows, 5, async (row) => {
    if (row.key === "charts" && charts.length) return { row, lead: chartsOfTheWorld(row, charts), playlists: [] };
    const playlists = await findPlaylists(row.query, ROW_SEARCH, 21600).catch(failed);
    // Some year lists of a country are an editor's rather than the charts account's.
    return { row, lead: row.key === "country" ? countryCharts(row, [...charts, ...playlists.filter((p) => p.trusted)]) : [], playlists };
  });
  // A playlist, or another one of the same name, shows once, in the first row that has it.
  const seen = new Set<string>();
  const unseen = (p: FoundPlaylist) => !seen.has(p.album.id) && !seen.has(titleKey(p.album.name));
  const shelves: MusicShelf[] = [];
  for (const { row, lead, playlists } of results) {
    const fresh = rankPlaylists(row, home, playlists.filter(unseen), lead.filter(unseen)).slice(0, MAX_PER_ROW);
    if (fresh.length < MIN_ROW) continue;
    for (const p of fresh) seen.add(p.album.id).add(titleKey(p.album.name));
    shelves.push({ key: CHART_SHELF_PREFIX + row.key, title: row.title, albums: fresh.map((p) => p.album) });
  }
  if (!shelves.length) throw new Error("Charts unavailable");
  return { shelves, complete };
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
