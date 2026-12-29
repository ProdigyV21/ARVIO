// What a folder's page lists (Android's ServiceHome.kt and ServiceGenreFilter.kt): a row for every
// list in the folder, or, for a streaming service without lists of its own, Top 10s, new titles,
// originals and genres made of TMDB queries on that service.
import { loadCollectionSource } from "@/lib/tmdb";
import type { CatalogConfig, CollectionSourceConfig, HomeServerConfig, InstalledAddon, MediaItem, MediaType } from "@/lib/types";

export type Filter = "all" | "series" | "movies";
export const FILTERS: Filter[] = ["all", "series", "movies"];
export const typeOf = (filter: Filter): MediaType | null => filter === "series" ? "tv" : filter === "movies" ? "movie" : null;
export interface RowPlan {
  id: string; catalog: CatalogConfig; sources: CollectionSourceConfig[];
  /** Movies and series in turn, instead of one source after the other. */
  mixed: boolean; limit: number; ranked: boolean;
  /** "%1$s" stands for the service. Null: the list has no name of its own. */
  title: string | null;
  /** The tab its grid opens on; null for a Top 10, which ends at ten. */
  tab: MediaType | null; lead: boolean;
}

export const kindOf = (source: CollectionSourceConfig) => String(source.kind ?? "").toUpperCase();
const typeName = (source: CollectionSourceConfig) => String(source.mediaType ?? "").trim().toLowerCase();
const isSeries = (type: string) => ["series", "tv", "show", "anime"].includes(type);
const isMovie = (type: string) => type === "movie" || type === "film";
/** Add-on types that are neither ("Live Docs") may hold both. */
export function sourceHolds(source: CollectionSourceConfig, type: MediaType): boolean {
  const name = typeName(source);
  if (!name) return kindOf(source) !== "TMDB_COLLECTION" || type === "movie";
  return type === "tv" ? isSeries(name) || !isMovie(name) : isMovie(name) || !isSeries(name);
}
const sourcesOf = (catalog: CatalogConfig) => catalog.collectionSources ?? [];
const nameOf = (catalog: CatalogConfig) => catalog.title || catalog.name;

/** Every source is a watch-provider query, so a genre applies to the whole page. */
export const takesGenres = (catalog: CatalogConfig) => sourcesOf(catalog).length > 0 && sourcesOf(catalog).every((source) => kindOf(source) === "TMDB_WATCH_PROVIDER");
const isCustom = (catalog: CatalogConfig) => Boolean(catalog.packId?.startsWith("usercol_") && catalog.collectionRailKey) && !catalog.isPreinstalled;
export const isListFolder = (catalog: CatalogConfig) => sourcesOf(catalog).length >= 2 && !takesGenres(catalog) && (isCustom(catalog) || sourcesOf(catalog).some((source) => source.title?.trim()));
export const hasRows = (catalog: CatalogConfig) => takesGenres(catalog) || isListFolder(catalog);

const EMPTY = /^(none|null|undefined|n\/a)?$/i;
/** "Latest · None" reads "Latest". */
export const cleanTitle = (title?: string | null) => title?.split("·").map((part) => part.trim()).filter((part) => !EMPTY.test(part)).join(" · ") || null;

/** TMDB networks of each service's own series, by watch-provider id. */
const ORIGINALS: Record<number, string> = { 8: "213", 337: "2739", 350: "2552", 9: "1024", 1899: "3186|49", 15: "453", 2303: "4330", 2616: "4330", 386: "3353", 43: "318", 34: "6219", 520: "4353", 283: "1112" };
const GENRE_ROWS: Array<[key: string, label: string, movie: number | null, series: number | null]> = [
  ["action", "Action", 28, 10759], ["comedy", "Comedy", 35, 35], ["crime", "Crime", 80, 80], ["drama", "Drama", 18, 18], ["scifi", "Sci-Fi & Fantasy", 878, 10765],
  ["thriller", "Thriller", 53, 9648], ["kids", "Kids", 10751, 10762], ["animation", "Animation", 16, 16], ["documentary", "Documentary", 99, 99],
  ["horror", "Horror", 27, null], ["reality", "Reality", null, 10764], ["romance", "Romance", 10749, null]
];
const MOVIE_GENRES: Record<number, string> = { 28: "Action", 12: "Adventure", 16: "Animation", 35: "Comedy", 80: "Crime", 99: "Documentary", 18: "Drama", 10751: "Family", 14: "Fantasy", 36: "History", 27: "Horror", 10402: "Music", 9648: "Mystery", 10749: "Romance", 878: "Sci-Fi", 53: "Thriller", 10752: "War", 37: "Western" };
const SERIES_GENRES: Record<number, string> = { 10759: "Action & Adventure", 16: "Animation", 35: "Comedy", 80: "Crime", 99: "Documentary", 18: "Drama", 10751: "Family", 10762: "Kids", 9648: "Mystery", 10763: "News", 10764: "Reality", 10765: "Sci-Fi & Fantasy", 10766: "Soap", 10767: "Talk", 10768: "War & Politics", 37: "Western" };
const MOVIE_ORDER = [28, 12, 16, 35, 80, 99, 18, 10751, 14, 36, 27, 10402, 9648, 10749, 878, 53, 10752, 37];
const SERIES_ORDER = [10759, 16, 35, 80, 99, 18, 10751, 10762, 9648, 10763, 10764, 10765, 10766, 10767, 10768, 37];
export const genresOn = (type: MediaType) => (type === "tv" ? SERIES_ORDER : MOVIE_ORDER).map((id) => ({ id, label: (type === "tv" ? SERIES_GENRES : MOVIE_GENRES)[id] }));
export const genreName = (id: number, type: MediaType) => (type === "tv" ? SERIES_GENRES : MOVIE_GENRES)[id] ?? null;

const dayText = (date: Date) => `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
const yearsBefore = (years: number) => { const date = new Date(); date.setFullYear(date.getFullYear() - years); return dayText(date); };
const discover = (type: "movie" | "series", sortBy: string, params: Record<string, string>): CollectionSourceConfig => ({ kind: "TMDB_DISCOVER", mediaType: type, sortBy, discoverParams: params });

function serviceRows(service: CatalogConfig): RowPlan[] {
  const providers = sourcesOf(service).map((source) => source.tmdbWatchProviderId).filter((id, index, all): id is number => Boolean(id) && all.indexOf(id) === index);
  if (!providers.length) return [];
  const base = { with_watch_providers: providers.join("|"), watch_region: sourcesOf(service).find((source) => source.watchRegion?.trim())?.watchRegion ?? "US" };
  const today = dayText(new Date()), popular = yearsBefore(3), wide = yearsBefore(5);
  const movies = (since: string) => ({ "primary_release_date.gte": since, "primary_release_date.lte": today, "vote_count.gte": "20" });
  const series = (since: string) => ({ "first_air_date.gte": since, "first_air_date.lte": today, "vote_count.gte": "20" });
  const row = (id: string, title: string, tab: MediaType | null, sources: CollectionSourceConfig[], more: Partial<RowPlan> = {}): RowPlan => ({ id, title, tab, sources, catalog: service, mixed: sources.length > 1, limit: 20, ranked: false, lead: false, ...more });
  const rows = [
    row("ranked_service_top10_series", "Top 10 series on %1$s", null, [discover("series", "popularity.desc", { ...base, ...series(popular) })], { limit: 10, ranked: true, lead: true }),
    row("ranked_service_top10_movies", "Top 10 movies on %1$s", null, [discover("movie", "popularity.desc", { ...base, ...movies(popular) })], { limit: 10, ranked: true, lead: true }),
    row("service_new", "New on %1$s", "movie", [discover("movie", "primary_release_date.desc", { ...base, "vote_count.gte": "10", "primary_release_date.lte": today }), discover("series", "first_air_date.desc", { ...base, "vote_count.gte": "10", "first_air_date.lte": today })])
  ];
  // By network and without the provider: a network's shows are on its service even where the availability data lags.
  const own = providers.map((id) => ORIGINALS[id]).find(Boolean);
  if (own) rows.push(row("service_originals", "%1$s Originals", "tv", [discover("series", "popularity.desc", { with_networks: own, ...series(wide) })]));
  rows.push(row("service_top_rated_series", "Top rated series", "tv", [discover("series", "vote_average.desc", { ...base, "vote_count.gte": "300" })]));
  rows.push(row("service_top_rated_movies", "Top rated movies", "movie", [discover("movie", "vote_average.desc", { ...base, "vote_count.gte": "500" })]));
  for (const [key, label, movie, tv] of GENRE_ROWS) rows.push(row(`service_genre_${key}`, label, movie ? "movie" : "tv", [
    ...(movie ? [discover("movie", "popularity.desc", { ...base, ...movies(wide), with_genres: String(movie) })] : []),
    ...(tv ? [discover("series", "popularity.desc", { ...base, ...series(wide), with_genres: String(tv) })] : [])
  ]));
  return rows;
}

/** The page's rows; a filter keeps each row's sources of that kind and drops rows left with none. */
export function rowsOf(folder: CatalogConfig, filter: Filter): RowPlan[] {
  const all = isListFolder(folder) ? sourcesOf(folder).map((source, index): RowPlan => ({
    id: `folder_catalog_${index}`, title: cleanTitle(source.title), catalog: folder, sources: [source], mixed: false, limit: 20, ranked: /top 10/i.test(source.title ?? ""), lead: false,
    tab: sourceHolds(source, "movie") ? "movie" : "tv"
  })) : serviceRows(folder);
  const type = typeOf(filter);
  if (!type) return all;
  return all.map((row) => ({ ...row, sources: row.sources.filter((source) => sourceHolds(source, type)), mixed: false, tab: row.tab && type })).filter((row) => row.sources.length > 0);
}

/** A list without a name is told apart by its genre, else by its kind of title. */
export function unnamedTitle(row: RowPlan, items: MediaItem[]): string {
  const source = row.sources[0], genre = Number(source?.discoverParams?.with_genres);
  const named = genre ? genreName(genre, isMovie(typeName(source)) ? "movie" : "tv") : null;
  return named ?? (items.filter((item) => item.mediaType === "movie").length * 2 >= items.length ? "Movies" : "Series");
}

// ---- The grid

/** A built-in service is a folder of ready-made lists, which know no genres: its grid asks for everything on that service. */
export function gridCatalog(catalog: CatalogConfig): CatalogConfig {
  if (String(catalog.collectionGroup).toUpperCase() !== "SERVICE" || takesGenres(catalog)) return catalog;
  const found = new Map<string, [string, string | undefined]>();
  for (const { discoverParams } of sourcesOf(catalog)) if (discoverParams?.with_watch_providers) found.set(`${discoverParams.with_watch_providers} ${discoverParams.watch_region}`, [discoverParams.with_watch_providers, discoverParams.watch_region]);
  if (found.size !== 1) return catalog;
  const [providers, region] = Array.from(found.values())[0];
  const sources = providers.split(/[|,]/).map((part) => Number(part.trim())).filter((id) => id > 0).flatMap((id) => ["movie", "series"].map((type): CollectionSourceConfig =>
    ({ kind: "TMDB_WATCH_PROVIDER", mediaType: type, tmdbWatchProviderId: id, watchRegion: region, sortBy: "popularity.desc" })));
  return sources.length ? { ...catalog, collectionSources: sources } : catalog;
}

/** One tab's sources: of its kind, narrowed to a genre, and a service's titles from new to old. */
export function tabSources(catalog: CatalogConfig, type: MediaType, genre: number | null): CollectionSourceConfig[] {
  const sources = sourcesOf(catalog).filter((source) => sourceHolds(source, type));
  const result: CollectionSourceConfig[] = [], done = new Set<string>();
  for (const source of sources) {
    if (kindOf(source) !== "TMDB_WATCH_PROVIDER") { result.push(source); continue; }
    const series = isSeries(typeName(source)), region = source.watchRegion?.trim() || "US", scope = `${series}${region}`;
    if (done.has(scope)) continue;
    done.add(scope);
    // Together in one query, so that they are sorted before they come in pages.
    const ids = sources.filter((other) => kindOf(other) === "TMDB_WATCH_PROVIDER" && isSeries(typeName(other)) === series && (other.watchRegion?.trim() || "US") === region).map((other) => other.tmdbWatchProviderId).filter((id, index, all) => id && all.indexOf(id) === index);
    const wanted = genre ?? source.tmdbGenreId;
    result.push(discover(series ? "series" : "movie", series ? "first_air_date.desc" : "primary_release_date.desc", {
      with_watch_providers: ids.join("|"), watch_region: region, ...(wanted ? { with_genres: String(wanted) } : {}), [series ? "first_air_date.lte" : "primary_release_date.lte"]: dayText(new Date()), "vote_count.gte": "10"
    }));
  }
  return result;
}

const addonOf = (source: CollectionSourceConfig, addons: InstalledAddon[]) => {
  const on = addons.filter((addon) => addon.enabled !== false), wanted = source.addonId?.trim();
  return on.find((addon) => Boolean(wanted) && (addon.id === wanted || (addon as { manifest?: { id?: string } }).manifest?.id === wanted))
    ?? on.find((addon) => (addon.catalogs ?? []).some((entry) => entry.id === source.addonCatalogId && entry.type.toLowerCase() === String(source.addonCatalogType ?? "").toLowerCase()));
};
/** Add-ons that a page needs and that are not there. */
export const missingAddons = (sources: CollectionSourceConfig[], addons: InstalledAddon[]) => sources
  .filter((source) => kindOf(source) === "ADDON_CATALOG" && source.addonCatalogType?.trim() && source.addonCatalogId?.trim() && !addonOf(source, addons))
  .map((source) => source.addonId?.trim() || `${source.addonCatalogType}/${source.addonCatalogId}`).filter((name, index, all) => all.indexOf(name) === index);
/** The name an add-on gives its list. */
export function addonTitle(source: CollectionSourceConfig, addons: InstalledAddon[]): string | null {
  if (kindOf(source) !== "ADDON_CATALOG") return null;
  const name = addonOf(source, addons)?.catalogs?.find((entry) => entry.id === source.addonCatalogId && entry.type.toLowerCase() === String(source.addonCatalogType ?? "").toLowerCase())?.name?.trim();
  const genre = cleanTitle(source.addonGenre);
  return name ? cleanTitle(genre && genre.toLowerCase() !== "all" ? `${name} · ${genre}` : name) : null;
}

// ---- Loading

const PAGED = ["TMDB_DISCOVER", "TMDB_GENRE", "TMDB_KEYWORD", "TMDB_WATCH_PROVIDER"];
export interface Loading { language: string; addons: InstalledAddon[]; servers: HomeServerConfig[] }
export interface Page { items: MediaItem[]; more: boolean; failed: boolean }
export const itemKey = (item: MediaItem) => `${item.mediaType}:${item.id}`;

/** Each call brings the next titles. A source that fails keeps its place and gets one more try. */
export function pagesOf(sources: CollectionSourceConfig[], mixed: boolean, type: MediaType | null, { language, addons, servers }: Loading): () => Promise<Page> {
  const states = sources.map((source) => ({ source: type && !source.mediaType ? { ...source, mediaType: type } : source, page: 1, done: false, tries: 0 }));
  const seen = new Set<string>();
  return async () => {
    let failed = false;
    const turn = states.filter((state) => !state.done).sort((a, b) => a.page - b.page).slice(0, 6);
    const lists: MediaItem[][] = [];
    for (let from = 0; from < turn.length; from += 3) lists.push(...await Promise.all(turn.slice(from, from + 3).map(async (state) => {
      const paged = PAGED.includes(kindOf(state.source));
      try {
        const found = await loadCollectionSource(state.source, language, addons, servers, paged ? { page: state.page, pageLimit: 1 } : undefined);
        state.page++;
        state.done = !paged || found.length < 20 || state.page > 500;
        return found.filter((item) => item.id !== 0 && (!type || item.mediaType === type));
      } catch {
        failed = true;
        state.done = ++state.tries > 1;
        return [];
      }
    })));
    let items = lists.flat();
    if (mixed) {
      const movies = items.filter((item) => item.mediaType === "movie"), series = items.filter((item) => item.mediaType === "tv");
      items = [];
      for (let index = 0; index < Math.max(movies.length, series.length); index++) items.push(...movies.slice(index, index + 1), ...series.slice(index, index + 1));
    }
    return { items: items.filter((item) => !seen.has(itemKey(item)) && Boolean(seen.add(itemKey(item)))), more: states.some((state) => !state.done), failed };
  };
}
export const titleOf = nameOf;
