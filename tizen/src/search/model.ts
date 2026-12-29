// The rules of Search and Discover (Android's SearchViewModel, SearchRanking, DiscoverFilters),
// without network or React.
import { ALL_GENRES, MOVIE_GENRES, remapGenreId, TV_GENRES, type Decade, type Genre } from "@/lib/searchModel";
import type { MediaItem } from "@/lib/types";

export type Kind = "movies" | "tv" | "anime";
export type Sort = "popular" | "rated" | "newest";
export interface Rating { min: number | null; max: number | null; votes: number | null }
export interface Filters { kind: Kind; genres: number[]; matchAll: boolean; sort: Sort; rating: Rating; decade: Decade | null; year: number | null; age: string | null; language: string | null; hideWatched: boolean }
export const NO_RATING: Rating = { min: null, max: null, votes: null };
export const START_FILTERS: Filters = { kind: "movies", genres: [], matchAll: true, sort: "popular", rating: NO_RATING, decade: null, year: null, age: null, language: null, hideWatched: false };

const ANIME_GENRES = [28, 12, 35, 18, 14, 27, 10749, 878, 9648].map((id) => ALL_GENRES.find((genre) => genre.id === id)!);
export const genresOf = (kind: Kind): Genre[] => kind === "movies" ? MOVIE_GENRES : kind === "tv" ? TV_GENRES : ANIME_GENRES;
export const KINDS: Kind[] = ["movies", "tv", "anime"];
export const LANGUAGES = [["ja", "Japanese"], ["ko", "Korean"], ["hi", "Hindi"]] as const;
export const VOTES = [null, 50, 100, 500, 1000];
export const RATINGS = [10, 9, 8, 7, 6, 5, 4, 3, 2, 1];
const AGES: Record<string, string[]> = { US: ["G", "PG", "PG-13", "R", "NC-17"], DE: ["0", "6", "12", "16", "18"], GB: ["U", "PG", "12A", "15", "18"], FR: ["U", "10", "12", "16", "18"], NL: ["AL", "6", "9", "12", "16"] };
export const agesIn = (region: string): string[] => AGES[region] ?? [];

export const ratingSet = (rating: Rating) => rating.min !== null || rating.max !== null || rating.votes !== null;
/** Anything Clear filters would undo; the kind always has a value, so it isn't one. */
export const hasFilters = (filters: Filters) => filters.genres.length > 0 || filters.sort !== "popular" || ratingSet(filters.rating) || filters.decade !== null || filters.year !== null || filters.age !== null || filters.language !== null || filters.hideWatched;

export function withKind(filters: Filters, kind: Kind): Filters {
  const allowed = genresOf(kind);
  const genres = filters.genres.map((id) => remapGenreId(id, kind === "tv" ? "tv" : "movie")).filter((id, index, all) => all.indexOf(id) === index && allowed.some((genre) => genre.id === id));
  return { ...filters, kind, genres, age: kind === "movies" ? filters.age : null };
}
export const withFloor = (rating: Rating, min: number | null): Rating => ({ ...rating, min, max: min !== null && rating.max !== null && rating.max < min ? min : rating.max });
export const withCeiling = (rating: Rating, max: number | null): Rating => ({ ...rating, max, min: max !== null && rating.min !== null && rating.min > max ? max : rating.min });
export const withDecade = (filters: Filters, decade: Decade | null): Filters => ({ ...filters, decade, year: decade && filters.year !== null && filters.year >= decade.start && filters.year <= decade.end ? filters.year : null });

export const dayText = (at: number) => { const date = new Date(at); return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`; };
const DAY = 86_400_000;
const ANIME = "210024";
/** Anime is a kind of series: the Animation genre and TMDB's own keyword. */
const animeGenres = (genres: string) => genres ? `16,${genres}` : "16";

export type Params = Record<string, string | undefined>;
export interface Ask { type: "movie" | "tv"; params: Params }

export function gridAsk(filters: Filters, region: string, now = Date.now()): Ask {
  const movie = filters.kind === "movies";
  const field = movie ? "primary_release_date" : "first_air_date";
  const ids = filters.genres.map((id) => movie ? id : remapGenreId(id, "tv")).filter((id, index, all) => all.indexOf(id) === index);
  const genres = ids.join(filters.matchAll ? "," : "|");
  const today = dayText(now);
  const params: Params = {
    sort_by: filters.sort === "newest" ? `${field}.desc` : filters.sort === "rated" ? "vote_average.desc" : "popularity.desc",
    "vote_count.gte": String(filters.rating.votes ?? 50),
    "vote_average.gte": filters.rating.min === null ? undefined : String(filters.rating.min),
    "vote_average.lte": filters.rating.max === null ? undefined : String(filters.rating.max),
    with_original_language: filters.language ?? undefined,
    with_genres: (filters.kind === "anime" ? animeGenres(genres) : genres) || undefined,
    with_keywords: filters.kind === "anime" ? ANIME : undefined
  };
  if (movie && filters.age) { params.certification_country = region; params["certification.lte"] = filters.age; }
  if (filters.year !== null) params[movie ? "primary_release_year" : "first_air_date_year"] = String(filters.year);
  else if (filters.decade) {
    const end = `${filters.decade.end}-12-31`;
    params[`${field}.gte`] = `${filters.decade.start}-01-01`;
    params[`${field}.lte`] = end < today ? end : today;
  } else params[`${field}.lte`] = today;
  return { type: movie ? "movie" : "tv", params };
}

export interface BrowseRow { id: string; title: string; ask: Ask; page: number }
/** The rows of Discover while nothing is typed and no filter is set. */
export function browseRows(kind: Kind, now = Date.now()): BrowseRow[] {
  const movie = kind === "movies", field = movie ? "release_date" : "air_date", today = dayText(now);
  const row = (id: string, title: string, sort: string, votes: number, days = 0, page = 1): BrowseRow => ({
    id: `d_${kind}_${id}`, title, page,
    ask: { type: movie ? "movie" : "tv", params: { sort_by: sort, "vote_count.gte": String(votes), [`${field}.gte`]: days ? dayText(now - days * DAY) : undefined, [`${field}.lte`]: today, ...(kind === "anime" ? { with_genres: "16", with_keywords: ANIME } : {}) } }
  });
  return [
    row("trending", "Trending", "popularity.desc", 50),
    row("year", "Popular This Year", "popularity.desc", 20, 365),
    row("rated", "Top Rated", "vote_average.desc", 1000),
    row("new", "New Releases", "popularity.desc", 10, 90),
    row("gems", "Hidden Gems", "vote_average.desc", 200, 0, 2)
  ];
}

// ---- Order of the search results
export const plainTitle = (value: string) => value.normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase().replace(/&/g, " and ").replace(/['\u2019]/g, "").replace(/[^\p{L}\p{N}]+/gu, " ").trim();
/** "the matrix 1999" or "The Matrix (1999)". */
export function titleAndYear(query: string): { title: string; year: string } | null {
  const match = /^(.*[\p{L}\p{N}!?.'\u2019)])[\s,]+[([]?((?:18|19|20)\d{2})[)\]]?$/u.exec(query.trim());
  return match ? { title: match[1].trim(), year: match[2] } : null;
}
const NO_MATCH = 7;
const withoutArticle = (text: string) => text.replace(/^(the|an|a) /, "");
function tierOf(query: string, title: string): number {
  if (!title) return NO_MATCH;
  if (title === query) return 0;
  if (withoutArticle(title) === withoutArticle(query)) return 1;
  if (title.startsWith(`${query} `)) return 2;
  if (` ${title} `.includes(` ${query} `)) return 3;
  const words = title.split(" ");
  if (query && query.split(" ").every((word) => words.includes(word))) return 4;
  return title.startsWith(query) ? 5 : title.includes(query) ? 6 : NO_MATCH;
}
export type Found = MediaItem & { originalTitle?: string };
export const itemKey = (item: Pick<MediaItem, "mediaType" | "id">) => `${item.mediaType}:${item.id}`;
export function distinct<V extends Pick<MediaItem, "mediaType" | "id">>(items: V[]): V[] {
  const seen = new Set<string>();
  return items.filter((item) => { const key = itemKey(item); return seen.has(key) ? false : Boolean(seen.add(key)); });
}
export function ranked(query: string, items: Found[]): Found[] {
  const plain = plainTitle(query), split = titleAndYear(query), short = split && plainTitle(split.title);
  const tiers = distinct(items).map((item, index) => {
    const titles = [item.title, item.originalTitle].filter(Boolean).map((title) => plainTitle(title!));
    let tier = Math.min(...titles.map((title) => tierOf(plain, title)));
    if (split && short !== null) {
      const alone = Math.min(...titles.map((title) => tierOf(short, title)));
      tier = Math.min(tier, item.year === split.year ? alone : NO_MATCH + alone);
    }
    return { item, tier, index };
  });
  return tiers.sort((a, b) => a.tier - b.tier || a.index - b.index).map((entry) => entry.item);
}

// ---- "best horror movies", "movies like Heat": answered without AI when there is no assistant
const GENRE_WORDS: Array<[string, number]> = [["horror", 27], ["comedy", 35], ["action", 28], ["drama", 18], ["thriller", 53], ["sci-fi", 878], ["science fiction", 878], ["romance", 10749], ["animation", 16], ["anime", 16], ["documentary", 99], ["crime", 80], ["fantasy", 14], ["adventure", 12], ["mystery", 9648], ["war", 10752], ["western", 37], ["family", 10751], ["history", 36]];
const LIKE = /^(?:movies?|shows?|series|films?)\s+like\s+(.+)$/i;
const BROWSE = /^(?:top(?:\s+\d+)?(?:\s+rated)?|best|popular|trending|new|latest)(?:\s+(?:horror|comedy|action|drama|thriller|sci-fi|science fiction|romance|animation|documentary|crime|fantasy|adventure|mystery|war|western|family|history))?\s+(?:movies?|tv shows?|shows|series|films?|anime)$/i;
const capital = (text: string) => text.charAt(0).toUpperCase() + text.slice(1);
export interface Smart { reading: string; like?: string; asks: Ask[]; limit: number | null }
export function smartQuery(raw: string): Smart | null {
  const query = raw.trim().toLowerCase();
  const like = LIKE.exec(query);
  if (like) return { reading: `Similar to "${capital(like[1].trim())}"`, like: like[1].trim(), asks: [], limit: null };
  if (!BROWSE.test(query)) return null;
  const has = (word: string) => query.includes(word);
  const genre = GENRE_WORDS.find(([word]) => has(word));
  const anime = has("anime"), shows = has("show") || has("series"), films = has("movie") || has("film");
  const limit = Number(/top\s+(\d+)/.exec(query)?.[1]) || null;
  const best = has("best") || has("top rated") || limit !== null, fresh = !best && (has("new") || has("latest"));
  const types: Array<"movie" | "tv"> = anime ? ["tv"] : shows && !films ? ["tv"] : films && !shows ? ["movie"] : ["movie", "tv"];
  const asks = types.map((type): Ask => {
    const id = genre ? type === "tv" ? remapGenreId(genre[1], "tv") : genre[1] : null;
    return { type, params: {
      sort_by: best ? "vote_average.desc" : fresh ? type === "tv" ? "first_air_date.desc" : "primary_release_date.desc" : "popularity.desc",
      "vote_count.gte": best ? "500" : undefined,
      with_genres: anime ? id && id !== 16 ? `16,${id}` : "16" : id ? String(id) : undefined,
      with_keywords: anime ? ANIME : undefined
    } };
  });
  const reading = [limit ? `Top ${limit}` : best ? "Best" : fresh ? "Newest" : "Popular", genre ? capital(genre[0]) : "", anime ? "Anime" : types.length === 2 ? "Movies & Series" : types[0] === "tv" ? "Series" : "Movies"].filter(Boolean).join(" ");
  return { reading, asks, limit };
}

// ---- The focus inside a filter panel: sections of rows
export interface Spot { section: number; entry: number }
export interface Shape { count: number; columns: number }
/** One step; null when the focus leaves the panel at the top. */
export function stepIn(shapes: Shape[], at: Spot, key: "left" | "right" | "up" | "down"): Spot | null {
  const { count, columns } = shapes[at.section] ?? { count: 0, columns: 1 };
  const column = at.entry % columns;
  if (key === "left") return column > 0 ? { ...at, entry: at.entry - 1 } : at;
  if (key === "right") return column < columns - 1 && at.entry < count - 1 ? { ...at, entry: at.entry + 1 } : at;
  if (key === "down") {
    if (Math.floor(at.entry / columns) < Math.floor((count - 1) / columns)) return { ...at, entry: Math.min(count - 1, at.entry + columns) };
    const next = shapes[at.section + 1];
    return next && next.count ? { section: at.section + 1, entry: Math.min(column, next.columns - 1, next.count - 1) } : at;
  }
  if (at.entry >= columns) return { ...at, entry: at.entry - columns };
  const before = shapes[at.section - 1];
  if (!before) return null;
  const line = Math.floor((before.count - 1) / before.columns) * before.columns;
  return { section: at.section - 1, entry: Math.min(before.count - 1, line + Math.min(column, before.columns - 1)) };
}
export const spotIn = (shapes: Shape[], at: Spot): Spot => {
  const section = Math.min(at.section, shapes.length - 1);
  return { section, entry: Math.max(0, Math.min(at.entry, (shapes[section]?.count ?? 1) - 1)) };
};
