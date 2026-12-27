import type { MediaType } from "./types";

/**
 * What a catalog made by the assistant shows. It is an ordinary TMDB catalog whose `sourceRef`
 * says it all, so it syncs like any other row and needs no Premium to load:
 *
 *  - `tmdb:titles:t1399,m603`: these titles in this order (t = series, m = film)
 *  - `tmdb:discover:tv?with_genres=18&sort_by=popularity.desc`: a live TMDB list. Film and series
 *    parts are joined by "|"; `limit` on the first part caps the whole list and the date "today"
 *    means the day it is loaded. `sort_by=trending.day` (or `.week`) is TMDB's trending list
 *    instead; TMDB cannot filter that one, so `keepsTrending` does.
 *
 * `hide_watched=1` on the first part, or `hide_watched` as the last title, leaves out what the
 * profile has already seen; LazyRail and CategoryViewAll do that, as only they know.
 *
 * Written by resolver-worker/src/assistantCatalogs.ts and read by the Android app too
 * (data/model/AssistantCatalogRef.kt).
 */
export type AssistantCatalogRef = { hideWatched?: true } & (
  | { kind: "titles"; refs: Array<{ type: MediaType; id: number }> }
  | { kind: "discover"; parts: Array<{ mediaType: MediaType; sortBy: string; params: Record<string, string> }>; limit?: number });

const TITLES = "tmdb:titles:";
const DISCOVER = "tmdb:discover:";
const HIDE_WATCHED = "hide_watched";
export const MAX_ASSISTANT_TITLES = 200;
/** The only TMDB filters a synced reference may set. */
const PARAMS = new Set([
  "include_adult", "with_genres", "without_genres", "with_keywords", "with_companies", "with_networks",
  "with_people", "with_original_language", "with_origin_country", "vote_average.gte", "vote_count.gte",
  "with_runtime.gte", "with_runtime.lte", "primary_release_date.gte", "primary_release_date.lte", "first_air_date.gte", "first_air_date.lte"
]);

export function parseAssistantCatalogRef(sourceRef: string | undefined, today = localDate()): AssistantCatalogRef | null {
  const raw = sourceRef?.trim() ?? "";
  if (raw.startsWith(TITLES)) {
    const entries = new Set(raw.slice(TITLES.length).split(",").map((entry) => entry.trim()).filter((entry) => /^[tm][1-9]\d{0,8}$/.test(entry)));
    return {
      kind: "titles",
      refs: [...entries].slice(0, MAX_ASSISTANT_TITLES).map((entry) => ({ type: entry[0] === "t" ? "tv" : "movie", id: Number(entry.slice(1)) })),
      ...(raw.endsWith(`,${HIDE_WATCHED}`) ? { hideWatched: true } : {})
    };
  }
  if (!raw.startsWith(DISCOVER)) return null;
  let limit: number | undefined;
  let hideWatched = false;
  const parts: Extract<AssistantCatalogRef, { kind: "discover" }>["parts"] = [];
  for (const part of raw.slice(DISCOVER.length).split("|").slice(0, 2)) {
    const [mediaType, search = ""] = part.split("?", 2);
    if (mediaType !== "movie" && mediaType !== "tv") return null;
    const query = new URLSearchParams(search);
    const cap = Number(query.get("limit"));
    if (Number.isInteger(cap) && query.has("limit")) limit = Math.min(MAX_ASSISTANT_TITLES, Math.max(1, cap));
    if (query.get(HIDE_WATCHED) === "1") hideWatched = true;
    const sortBy = query.get("sort_by") ?? "";
    parts.push({
      mediaType,
      sortBy: /^([a-z_]+\.(asc|desc)|trending\.(day|week))$/.test(sortBy) ? sortBy : "popularity.desc",
      params: Object.fromEntries([...query]
        .filter(([key, value]) => PARAMS.has(key) && value.trim())
        .map(([key, value]) => [key, value === "today" && key.endsWith("_date.lte") ? today : value]))
    });
  }
  return { kind: "discover", parts, limit, ...(hideWatched ? { hideWatched } : {}) };
}

/** Whether this row leaves out what the profile has already seen. */
export function hidesWatched(catalog: { sourceRef?: string } | null | undefined): boolean {
  return Boolean(catalog?.sourceRef?.includes(HIDE_WATCHED) && parseAssistantCatalogRef(catalog.sourceRef)?.hideWatched);
}

/** TMDB ranks about this many pages before its trending list becomes noise; the server looks as far. */
export const TRENDING_PAGES = 25;

interface TrendingTitle { genre_ids?: number[]; original_language?: string; release_date?: string; first_air_date?: string; vote_average?: number; vote_count?: number }

/** The filters of a trending list, applied by hand as the server did for the preview (keeps() there). */
export function keepsTrending(title: TrendingTitle, params: Record<string, string>): boolean {
  const list = (value: string) => value.split(/[,|]/).map(Number);
  const { with_genres: genres, without_genres: excluded, with_original_language: language } = params;
  const has = (id: number) => title.genre_ids?.includes(id) ?? false;
  const date = title.release_date || title.first_air_date || "";
  const from = params["primary_release_date.gte"] ?? params["first_air_date.gte"];
  const to = params["primary_release_date.lte"] ?? params["first_air_date.lte"];
  return (!genres || (genres.includes("|") ? list(genres).some(has) : list(genres).every(has))) &&
    (!excluded || !list(excluded).some(has)) &&
    (!language || title.original_language === language) &&
    (!from || date >= from) &&
    (!to || (date !== "" && date <= to)) &&
    (title.vote_average ?? 0) >= Number(params["vote_average.gte"] ?? 0) &&
    (title.vote_count ?? 0) >= Number(params["vote_count.gte"] ?? 0);
}

function localDate() {
  const now = new Date();
  return [now.getFullYear(), now.getMonth() + 1, now.getDate()].map((part) => String(part).padStart(2, "0")).join("-");
}
