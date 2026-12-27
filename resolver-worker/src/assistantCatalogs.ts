// Turns the assistant's description of a catalog ("romance series, 2010 to
// 2014, best rated first") into titles from TMDB and a `sourceRef` the apps can
// load later without the assistant:
//
//   tmdb:titles:t1399,m603        a fixed list in this order (t = series, m = film)
//   tmdb:discover:tv?with_genres=18&sort_by=popularity.desc
//                                 a live TMDB list; film and series parts joined by "|",
//                                 "limit=20" on the first part caps the whole list and
//                                 the date "today" means the day it is loaded
//   tmdb:discover:tv?with_genres=16&sort_by=trending.day
//                                 what is trending on TMDB today (or trending.week). TMDB cannot
//                                 filter that list, so whoever loads it keeps what matches (keeps())
//
// "hide_watched=1" on the first part of a live list, or "hide_watched" as the last entry of a
// fixed one, asks the app to leave out what the profile has seen. Only the app knows that.
//
// The model only names things (genres, people, keywords); every id comes from TMDB.

export type CatalogSpec = {
  title: string;
  media: "movie" | "tv" | "both";
  genres: string[];
  genre_match: "all" | "any";
  exclude_genres: string[];
  keywords: string[];
  people: string[];
  companies: string[];
  networks: string[];
  language: string;
  country: string;
  year_from: number;
  year_to: number;
  min_rating: number;
  sort: CatalogSort;
  limit: number;
  /** Length of a film, or of an episode, in minutes; 0 is no bound. */
  runtime_min: number;
  runtime_max: number;
  hide_watched: boolean;
  /** "titles": suggestions to open now. "row": a proposed row for Home. */
  show: "row" | "titles";
  titles: Array<{ title: string; year: number; media: "movie" | "tv"; why: string }>;
};

export const CATALOG_SORTS = ["trending_today", "trending_week", "popularity", "imdb_rating", "tmdb_rating", "most_votes", "newest", "oldest", "as_listed"] as const;
export type CatalogSort = (typeof CATALOG_SORTS)[number];

type Media = "movie" | "tv";
type Item = {
  id: number;
  media: Media;
  title: string;
  year: number;
  poster: string;
  votes: number;
  tmdb: number;
  popularity: number;
  date: string;
  genres: number[];
  language: string;
  imdb?: number;
  why?: string;
};

export type ResolvedCatalog = {
  title: string;
  media: CatalogSpec["media"];
  sort: CatalogSort;
  /** False for a fixed list, true when TMDB keeps it up to date. */
  live: boolean;
  show: CatalogSpec["show"];
  hideWatched: boolean;
  sourceRef: string;
  count: number;
  /** `why` is the assistant's reason for a title it suggested itself. */
  preview: Array<{ id: number; type: Media; title: string; year: number; poster: string; rating: string; why?: string }>;
  notFound: string[];
};

export type CatalogDeps = {
  tmdbKey: string;
  /** The app language ("nl-NL"), for the titles in the preview. */
  locale?: string;
  /** How many titles may be looked up on IMDb for one catalog. */
  imdbLookups?: number;
  fetcher?: typeof fetch;
};

export const MAX_CATALOG_TITLES = 100;
export const DEFAULT_IMDB_LOOKUPS = 100;
// The apps load at most this many titles of one TMDB catalog.
const MAX_LIVE_TITLES = 200;
// TMDB ranks about this many titles before the trending list becomes noise; the apps look as far.
export const TRENDING_PAGES = 25;
const PREVIEW_TITLES = 12;
// More when the titles themselves are the answer, or when the app drops the ones already seen.
const PREVIEW_SUGGESTIONS = 30;
const TMDB = "https://api.themoviedb.org/3";
const IMDB_RATINGS = "https://api.agregarr.org/api/ratings";
const TIMEOUT_MS = 12_000;

const MOVIE_GENRES: Record<string, number> = {
  action: 28, adventure: 12, animation: 16, comedy: 35, crime: 80, documentary: 99, drama: 18, family: 10751, fantasy: 14,
  history: 36, horror: 27, music: 10402, mystery: 9648, romance: 10749, "science fiction": 878, thriller: 53, war: 10752, western: 37
};
// TMDB has fewer genres for series; the missing ones are found by keyword below.
const TV_GENRES: Record<string, number> = {
  action: 10759, adventure: 10759, animation: 16, comedy: 35, crime: 80, documentary: 99, drama: 18, family: 10751, kids: 10762,
  mystery: 9648, news: 10763, reality: 10764, "science fiction": 10765, fantasy: 10765, soap: 10766, "talk show": 10767, war: 10768, western: 37
};
const TV_GENRE_KEYWORDS: Record<string, string> = {
  romance: "romance", horror: "horror", thriller: "thriller", history: "historical", music: "music"
};
export const GENRES = [...new Set([...Object.keys(MOVIE_GENRES), ...Object.keys(TV_GENRES)])].sort();

// Written into a live list instead of a date, so "newest" keeps moving; the apps fill it in too.
const TODAY = "today";
const TALK = [10767, 10763];
// Filters a trending list cannot have, because its rows do not say.
const NOT_IN_TRENDING = ["with_keywords", "with_companies", "with_networks", "with_people", "with_origin_country", "with_runtime.gte", "with_runtime.lte"];

export async function resolveCatalog(spec: CatalogSpec, deps: CatalogDeps): Promise<ResolvedCatalog> {
  const notFound: string[] = [];
  const medias: Media[] = spec.media === "both" ? ["movie", "tv"] : [spec.media];
  const limit = clamp(spec.limit || 40, 1, MAX_CATALOG_TITLES);

  let items: Item[];
  let discover: string[] = [];
  let total = 0;
  if (spec.titles.length) {
    items = await ofLength(await namedTitles(spec, deps, notFound), spec, deps);
  } else {
    const parts = await Promise.all(medias.map((media) => find(spec, media, deps, notFound)));
    // The apps show a mixed live list in turns, film and series; so does the preview.
    items = parts.length > 1 ? interleave(parts.map((part) => part.items)) : parts[0].items;
    total = parts.reduce((sum, part) => sum + part.total, 0);
    discover = parts.flatMap((part) => (part.query ? [`${part.media}?${part.query}`] : []));
    if (parts.some((part) => !part.query)) discover = [];
  }
  items = unique(items);

  // A live list keeps following TMDB; what TMDB cannot sort or filter by becomes a fixed list.
  const live = discover.length > 0 && spec.sort !== "imdb_rating";
  if (spec.sort === "imdb_rating") {
    items = await byImdbRating(items, spec, deps);
    if (spec.min_rating) items = items.filter((item) => (item.imdb ?? 0) >= spec.min_rating);
  } else if (!live) {
    items = sorted(items, spec.sort);
  }
  if (!live || spec.limit) items = items.slice(0, limit);
  const marks = [...(spec.limit ? [`limit=${limit}`] : []), ...(spec.hide_watched ? ["hide_watched=1"] : [])];
  return {
    title: spec.title.trim().slice(0, 60),
    media: spec.media,
    sort: spec.sort,
    live,
    show: spec.show,
    hideWatched: spec.hide_watched,
    sourceRef: live
      ? `tmdb:discover:${discover.join("|")}`.replace("?", `?${marks.map((mark) => `${mark}&`).join("")}`)
      : `tmdb:titles:${[...items.map((item) => `${item.media === "tv" ? "t" : "m"}${item.id}`), ...(spec.hide_watched && items.length ? ["hide_watched"] : [])].join(",")}`,
    count: live && !spec.limit ? Math.min(total, MAX_LIVE_TITLES) : items.length,
    preview: items.slice(0, spec.show === "titles" || spec.hide_watched ? PREVIEW_SUGGESTIONS : PREVIEW_TITLES).map((item) => ({
      id: item.id,
      type: item.media,
      title: item.title,
      year: item.year,
      poster: item.poster,
      rating: (spec.sort === "imdb_rating" ? item.imdb ?? 0 : item.tmdb).toFixed(1),
      ...(item.why ? { why: item.why } : {})
    })),
    notFound: [...new Set(notFound)]
  };
}

/** The titles for one media type, and the TMDB query behind them when one query says it all. */
async function find(spec: CatalogSpec, media: Media, deps: CatalogDeps, notFound: string[]) {
  const params = await discoverParams(spec, media, deps, notFound);
  // TMDB cannot filter series by cast, so those come from the person's own credits.
  if (media === "tv" && spec.people.length) return { media, items: await ofLength(await seriesWith(spec, deps, notFound), spec, deps), query: "", total: 0 };
  // Nothing the user asked for could be found: better no titles than unrelated ones.
  if (!params) return { media, items: [], query: "", total: 0 };

  const query = new URLSearchParams(params);
  if (params.sort_by.startsWith("trending.")) {
    // The list shifts while its pages are read, so a title can be on two of them.
    const items = unique(await trending(media, params.sort_by.slice("trending.".length), deps)).filter((item) => keeps(item, params));
    return { media, items, query: query.toString(), total: items.length };
  }
  if (spec.sort === "imdb_rating") query.set("sort_by", "vote_count.desc");
  // TMDB's length filter lets through films that are half an hour too long, so the lengths are
  // checked here. A live list would get those films back, so this becomes a fixed one.
  const checked = hasLength(spec) && spec.sort !== "imdb_rating";
  const wanted = spec.sort === "imdb_rating" ? (deps.imdbLookups ?? DEFAULT_IMDB_LOOKUPS) / (spec.media === "both" ? 2 : 1) : clamp(spec.limit || (spec.show === "titles" || spec.hide_watched ? 40 : 20), 1, MAX_CATALOG_TITLES);
  const pages = Math.ceil((checked ? Math.min(MAX_CATALOG_TITLES, wanted * 2) : wanted) / 20);
  const results = await Promise.all(
    Array.from({ length: pages }, (_, index) => tmdb(`/discover/${media}`, { ...Object.fromEntries(query), page: String(index + 1) }, deps))
  );
  const items = results.flatMap((page) => rows(page?.results, media));
  if (checked) return { media, items: await ofLength(unique(items), spec, deps), query: "", total: 0 };
  return { media, items, query: query.toString(), total: Number(results[0]?.total_results) || 0 };
}

/** Everything trending on TMDB in this window ("day" or "week"), most looked at first. */
async function trending(media: Media, window: string, deps: CatalogDeps): Promise<Item[]> {
  const pages = await Promise.all(Array.from({ length: TRENDING_PAGES }, (_, index) => tmdb(`/trending/${media}/${window}`, { page: String(index + 1) }, deps)));
  return pages.flatMap((page) => rows(page?.results, media));
}

/** The filters of a live list, applied by hand. The apps do the same for a trending row. */
function keeps(item: Item, params: Record<string, string>): boolean {
  const list = (value: string) => value.split(/[,|]/).map(Number);
  const { with_genres: genres, without_genres: excluded, with_original_language: language } = params;
  const from = params["primary_release_date.gte"] ?? params["first_air_date.gte"];
  const to = params["primary_release_date.lte"] ?? params["first_air_date.lte"];
  return (!genres || list(genres)[genres.includes("|") ? "some" : "every"]((id) => item.genres.includes(id))) &&
    (!excluded || !list(excluded).some((id) => item.genres.includes(id))) &&
    (!language || item.language === language) &&
    (!from || item.date >= from) &&
    (!to || (item.date !== "" && item.date <= to)) &&
    item.tmdb >= Number(params["vote_average.gte"] ?? 0) &&
    item.votes >= Number(params["vote_count.gte"] ?? 0);
}

/** TMDB discover parameters, or null when a name that defines the catalog does not exist on TMDB. */
async function discoverParams(spec: CatalogSpec, media: Media, deps: CatalogDeps, notFound: string[]): Promise<Record<string, string> | null> {
  const genreIds = media === "movie" ? MOVIE_GENRES : TV_GENRES;
  const wanted = spec.genres.map((genre) => genre.toLowerCase());
  const genres = [...new Set(wanted.map((genre) => genreIds[genre]).filter(Boolean))];
  const genreWords = media === "tv" ? wanted.filter((genre) => !genreIds[genre]).map((genre) => TV_GENRE_KEYWORDS[genre]).filter(Boolean) : [];
  const [genreKeywords, keywords, companies, networks, people] = await Promise.all([
    ids("keyword", genreWords, deps, []),
    ids("keyword", spec.keywords, deps, notFound),
    ids("company", [...spec.companies, ...(media === "movie" ? spec.networks : [])], deps, notFound),
    media === "tv" ? networkIds(spec.networks, deps, notFound) : [],
    media === "movie" ? ids("person", spec.people, deps, notFound) : []
  ]);
  if (spec.genres.length && !genres.length && !genreKeywords.length) return null;
  if (spec.keywords.length && !keywords.length && !genres.length && !genreKeywords.length) return null;
  if ((spec.companies.length || (media === "movie" && spec.networks.length)) && !companies.length) return null;
  if (media === "tv" && spec.networks.length && !networks.length) return null;
  if (media === "movie" && spec.people.length && people.length < spec.people.length) return null;

  const date = media === "movie" ? "primary_release_date" : "first_air_date";
  const excluded = spec.exclude_genres.map((genre) => genreIds[genre.toLowerCase()]).filter((id) => id && !genres.includes(id));
  const join = spec.genre_match === "any" ? "|" : ",";
  const params: Record<string, string> = {
    include_adult: "false",
    sort_by: {
      trending_today: "trending.day",
      trending_week: "trending.week",
      popularity: "popularity.desc",
      imdb_rating: "vote_count.desc",
      as_listed: "popularity.desc",
      tmdb_rating: "vote_average.desc",
      most_votes: "vote_count.desc",
      newest: `${date}.desc`,
      oldest: `${date}.asc`
    }[spec.sort]
  };
  if (genres.length) params.with_genres = genres.join(join);
  if (excluded.length) params.without_genres = [...new Set(excluded)].join(",");
  // TMDB joins keywords with "and" or "or", never both: a genre we look up by keyword must hold.
  if (genreKeywords.length) params.with_keywords = [...genreKeywords, ...keywords.slice(0, 1)].join(join);
  else if (keywords.length) params.with_keywords = keywords.join("|");
  if (companies.length) params.with_companies = companies.join("|");
  if (networks.length) params.with_networks = networks.join("|");
  if (people.length) params.with_people = people.join(",");
  if (/^[a-z]{2}$/.test(spec.language)) params.with_original_language = spec.language;
  if (/^[A-Z]{2}$/.test(spec.country)) params.with_origin_country = spec.country;
  if (spec.year_from) params[`${date}.gte`] = `${spec.year_from}-01-01`;
  if (spec.year_to) params[`${date}.lte`] = `${spec.year_to}-12-31`;
  else if (spec.sort === "newest") params[`${date}.lte`] = TODAY;
  if (spec.min_rating && spec.sort !== "imdb_rating") params["vote_average.gte"] = String(spec.min_rating);
  // Without a floor, "best rated" is a list of titles with a single vote.
  const floor = { tmdb_rating: 200, imdb_rating: 10, newest: 5, oldest: 20, popularity: 0, most_votes: 0, as_listed: 0, trending_today: 0, trending_week: 0 }[spec.sort];
  if (floor || spec.min_rating) params["vote_count.gte"] = String(Math.max(floor, spec.min_rating ? 20 : 0));
  // TMDB has length 0 for titles it does not know the length of; those are not "short".
  if (spec.runtime_min || spec.runtime_max) params["with_runtime.gte"] = String(Math.max(1, spec.runtime_min));
  if (spec.runtime_max) params["with_runtime.lte"] = String(spec.runtime_max);
  if (params.sort_by.startsWith("trending.") && NOT_IN_TRENDING.some((name) => params[name])) params.sort_by = "popularity.desc";
  return params;
}

async function seriesWith(spec: CatalogSpec, deps: CatalogDeps, notFound: string[]): Promise<Item[]> {
  const people = await ids("person", spec.people, deps, notFound);
  if (!people.length || people.length < spec.people.length) return [];
  const credits = await Promise.all(people.map((id) => tmdb(`/person/${id}/tv_credits`, {}, deps)));
  const lists = credits.map((credit) => unique(rows([...(credit?.cast ?? []), ...(credit?.crew ?? [])], "tv")));
  const wanted = spec.genres.map((genre) => TV_GENRES[genre.toLowerCase()]).filter(Boolean);
  const excluded = spec.exclude_genres.map((genre) => TV_GENRES[genre.toLowerCase()]).filter(Boolean);
  return lists[0].filter((item) =>
    lists.every((list) => list.some((other) => other.id === item.id)) &&
    // Guest spots on talk shows are in everyone's credits and in nobody's catalog.
    (wanted.length ? wanted[spec.genre_match === "any" ? "some" : "every"]((id) => item.genres.includes(id)) : !item.genres.some((id) => TALK.includes(id))) &&
    !item.genres.some((id) => excluded.includes(id)) &&
    (!spec.year_from || item.year >= spec.year_from) &&
    (!spec.year_to || (item.year > 0 && item.year <= spec.year_to)) &&
    (!spec.min_rating || spec.sort === "imdb_rating" || item.tmdb >= spec.min_rating)
  );
}

/** Titles the model listed itself; TMDB decides whether they exist. */
async function namedTitles(spec: CatalogSpec, deps: CatalogDeps, notFound: string[]): Promise<Item[]> {
  const found = await Promise.all(spec.titles.slice(0, MAX_NAMED_TITLES).map(async (wanted): Promise<Item | null> => {
    const page = await tmdb(`/search/${wanted.media}`, { query: wanted.title, include_adult: "false" }, deps);
    const results = rows(page?.results, wanted.media);
    const near = results.filter((item) => !wanted.year || Math.abs(item.year - wanted.year) <= 1);
    const match = near[0] ?? (wanted.year ? null : results[0]);
    if (!match) notFound.push(wanted.title);
    return match && { ...match, why: wanted.why };
  }));
  return found.filter((item): item is Item => Boolean(item));
}
export const MAX_NAMED_TITLES = 30;

const hasLength = (spec: CatalogSpec) => spec.runtime_min > 0 || spec.runtime_max > 0;

/** Whether TMDB's page of a title says it is as long as asked for; an unknown length is not. */
function fits(details: Record<string, any> | null, media: Media, spec: CatalogSpec): boolean {
  if (!hasLength(spec)) return true;
  const minutes = Number(media === "movie" ? details?.runtime : details?.episode_run_time?.[0] ?? details?.last_episode_to_air?.runtime) || 0;
  return minutes > 0 && minutes >= spec.runtime_min && (!spec.runtime_max || minutes <= spec.runtime_max);
}

/** Only titles as long as asked for. A search result does not say how long it is, so each one is looked up. */
async function ofLength(items: Item[], spec: CatalogSpec, deps: CatalogDeps): Promise<Item[]> {
  if (!hasLength(spec)) return items;
  const kept = await Promise.all(items.slice(0, MAX_CATALOG_TITLES).map(async (item) => fits(await tmdb(`/${item.media}/${item.id}`, {}, deps), item.media, spec)));
  return items.filter((_, index) => kept[index]);
}

async function byImdbRating(items: Item[], spec: CatalogSpec, deps: CatalogDeps): Promise<Item[]> {
  const candidates = sorted(items, "most_votes").slice(0, deps.imdbLookups ?? DEFAULT_IMDB_LOOKUPS);
  const imdbIds = await Promise.all(candidates.map(async (item) => {
    // With a length to check, one call brings both.
    const details = hasLength(spec) ? await tmdb(`/${item.media}/${item.id}`, { append_to_response: "external_ids" }, deps) : null;
    if (!fits(details, item.media, spec)) return "";
    const external = details ? details.external_ids : await tmdb(`/${item.media}/${item.id}/external_ids`, {}, deps);
    return typeof external?.imdb_id === "string" && /^tt\d+$/.test(external.imdb_id) ? external.imdb_id as string : "";
  }));
  const known = imdbIds.filter(Boolean);
  if (!known.length) return [];
  const ratings = new Map<string, number>();
  for (let at = 0; at < known.length; at += 100) {
    const response = await (deps.fetcher ?? fetch)(`${IMDB_RATINGS}?${known.slice(at, at + 100).map((id) => `id=${id}`).join("&")}`, {
      headers: { accept: "application/json" },
      signal: AbortSignal.timeout(TIMEOUT_MS)
    }).catch(() => null);
    const list = response?.ok ? await response.json<Array<{ imdbId?: string; rating?: unknown }>>().catch(() => []) : [];
    for (const row of Array.isArray(list) ? list : []) {
      const rating = Number(row?.rating);
      if (row?.imdbId && rating > 0) ratings.set(row.imdbId, rating);
    }
  }
  return candidates
    .map((item, index) => ({ ...item, imdb: ratings.get(imdbIds[index]) }))
    .filter((item) => item.imdb)
    .sort((a, b) => b.imdb! - a.imdb! || b.votes - a.votes);
}

function sorted(items: Item[], sort: CatalogSort): Item[] {
  if (sort === "as_listed") return items;
  const key: (item: Item) => number = {
    // Only a fixed list gets here: a trending one is live and keeps TMDB's order.
    trending_today: (item: Item) => item.popularity,
    trending_week: (item: Item) => item.popularity,
    popularity: (item: Item) => item.popularity,
    imdb_rating: (item: Item) => item.imdb ?? 0,
    tmdb_rating: (item: Item) => item.tmdb,
    most_votes: (item: Item) => item.votes,
    newest: (item: Item) => Date.parse(item.date) || -Infinity,
    oldest: (item: Item) => -(Date.parse(item.date) || Infinity)
  }[sort];
  return [...items].sort((a, b) => key(b) - key(a));
}

/** TMDB ids for names, in order; names it does not know go to [notFound]. */
async function ids(kind: "keyword" | "company" | "person", names: string[], deps: CatalogDeps, notFound: string[]): Promise<number[]> {
  const found = await Promise.all(names.map(async (name) => {
    const page = await tmdb(`/search/${kind}`, { query: name }, deps);
    const results = (Array.isArray(page?.results) ? page.results : []) as Array<{ id: number; name?: string }>;
    const exact = results.find((row) => row.name?.toLowerCase() === name.toLowerCase());
    const match = exact ?? results[0];
    if (!match) notFound.push(name);
    return match?.id;
  }));
  return [...new Set(found.filter((id): id is number => Number.isInteger(id)))];
}

// TMDB has no search for networks. These are the ones people ask for by name.
const NETWORKS: Record<string, number> = {
  netflix: 213, hbo: 49, "hbo max": 3186, max: 3186, "prime video": 1024, "amazon prime video": 1024, amazon: 1024, "disney+": 2739, "disney plus": 2739,
  hulu: 453, "apple tv+": 2552, "apple tv": 2552, "paramount+": 4330, "paramount plus": 4330, peacock: 3353, showtime: 67, starz: 318, amc: 174, fx: 88,
  abc: 2, nbc: 6, cbs: 16, fox: 19, "the cw": 71, cw: 71, "bbc one": 4, "bbc two": 332, bbc: 4, "channel 4": 26, itv: 9, syfy: 77, "adult swim": 80,
  "cartoon network": 56, "discovery": 64, "national geographic": 43, "history": 65, "comedy central": 47, mtv: 33, "usa network": 30, tnt: 41
};

function networkIds(names: string[], deps: CatalogDeps, notFound: string[]): number[] {
  return names.flatMap((name) => {
    const id = NETWORKS[name.toLowerCase()];
    if (!id) notFound.push(name);
    return id ? [id] : [];
  });
}

export async function tmdb(path: string, params: Record<string, string>, deps: CatalogDeps): Promise<Record<string, any> | null> {
  const url = new URL(`${TMDB}${path}`);
  if (deps.locale) url.searchParams.set("language", deps.locale);
  for (const [key, value] of Object.entries(params)) url.searchParams.set(key, value === TODAY && key.endsWith("_date.lte") ? new Date().toISOString().slice(0, 10) : value);
  url.searchParams.set("api_key", deps.tmdbKey);
  try {
    const response = await (deps.fetcher ?? fetch)(url.toString(), {
      headers: { accept: "application/json" },
      signal: AbortSignal.timeout(TIMEOUT_MS),
      cf: { cacheEverything: true, cacheTtl: 21_600 }
    } as RequestInit);
    return response.ok ? await response.json() : null;
  } catch {
    return null;
  }
}

function rows(value: unknown, media: Media): Item[] {
  return (Array.isArray(value) ? value : []).flatMap((row) => {
    const title = String((media === "movie" ? row?.title : row?.name) ?? "").trim();
    if (!Number.isInteger(row?.id) || !title || row.adult) return [];
    const date = String((media === "movie" ? row.release_date : row.first_air_date) ?? "");
    return [{
      id: row.id,
      media,
      title,
      year: Number(date.slice(0, 4)) || 0,
      poster: typeof row.poster_path === "string" ? row.poster_path : "",
      votes: Number(row.vote_count) || 0,
      tmdb: Number(row.vote_average) || 0,
      popularity: Number(row.popularity) || 0,
      date,
      genres: Array.isArray(row.genre_ids) ? row.genre_ids : [],
      language: String(row.original_language ?? "")
    }];
  });
}

function interleave(lists: Item[][]): Item[] {
  return Array.from({ length: Math.max(...lists.map((list) => list.length)) }, (_, at) => lists.flatMap((list) => list[at] ?? [])).flat();
}

function unique(items: Item[]): Item[] {
  const seen = new Set<string>();
  return items.filter((item) => {
    const key = `${item.media}${item.id}`;
    return seen.has(key) ? false : (seen.add(key), true);
  });
}

function clamp(value: number, low: number, high: number) {
  return Math.min(high, Math.max(low, Math.floor(value)));
}
