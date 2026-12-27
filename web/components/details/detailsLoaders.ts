import { getDetails, getReviews, getSeasonEpisodes } from "@/lib/tmdb";
import type { ProviderPriorityConfig } from "@/lib/metadata/types";
import { fetchReviewPage, type ReviewTarget } from "@/lib/reviews";
import type { EpisodeInfo, MediaItem, ReviewPage } from "@/lib/types";
import { cleanReviewText } from "./detailsText";

// One in-flight request per key. Opening a series used to fire tv/{id} three
// times in the same millisecond (store.openDetails, the details view mount and
// its re-run when the hydrated item replaced the shallow one) and every season
// and per-episode rating request twice; the cache in tmdb.ts only helps once a
// response has landed. Sharing the pending promise collapses those into one.

export function createInFlight<K, V>() {
  const pending = new Map<K, Promise<V>>();
  return (key: K, run: () => Promise<V>): Promise<V> => {
    const existing = pending.get(key);
    if (existing) return existing;
    const task = run().finally(() => { if (pending.get(key) === task) pending.delete(key); });
    pending.set(key, task);
    return task;
  };
}

const detailsInFlight = createInFlight<string, MediaItem>();
const seasonInFlight = createInFlight<string, EpisodeInfo[]>();

function configKey(config?: ProviderPriorityConfig) {
  return config ? JSON.stringify(config) : "";
}

export function loadDetails(item: MediaItem, config?: ProviderPriorityConfig) {
  return detailsInFlight(`${item.mediaType}:${item.id}:${configKey(config)}`, () => getDetails(item, config));
}

export function loadSeasonEpisodes(
  tvId: number,
  season: number,
  language = "en-US",
  config?: ProviderPriorityConfig,
  context?: Parameters<typeof getSeasonEpisodes>[4]
) {
  // Same key as tmdb.ts's own season cache: the metadata context (which only
  // enriches names/stills) changes when the shallow item is swapped for the
  // hydrated one, and must not start a second identical season fetch.
  const key = `${tvId}:${season}:${language}`;
  return seasonInFlight(key, () => getSeasonEpisodes(tvId, season, language, config, context));
}

// Reviews never change while details are open: each page is asked for once per
// session (bounded). The translated page replaces the one it came from.
const reviewsInFlight = createInFlight<string, ReviewPage>();
const reviewsCache = new Map<string, ReviewPage>();
export type ReviewRequest = ReviewTarget & { language: string };
const reviewKey = ({ mediaType, id, season, episode, language }: ReviewRequest) => [mediaType, id, season ?? "", episode ?? "", language].join(":");

function keepReviews(key: string, page: ReviewPage) {
  reviewsCache.delete(key);
  reviewsCache.set(key, page);
  if (reviewsCache.size > 50) reviewsCache.delete(reviewsCache.keys().next().value!);
  return page;
}

export function loadReviews(request: ReviewRequest): Promise<ReviewPage> {
  const key = reviewKey(request);
  const hit = reviewsCache.get(key);
  if (hit) return Promise.resolve(hit);
  return reviewsInFlight(key, async () => {
    const page = await fetchReviewPage(request, request.language, false);
    if (page) return keepReviews(key, page);
    // ARVIO's server can't be reached (or a self-hosted copy has none): TMDB's own reviews.
    const reviews = request.season == null ? (await getReviews(request)).map((review) => ({ ...review, content: cleanReviewText(review.content) })) : [];
    return { reviews, summary: null, points: null, pending: false };
  });
}

/** The page in the interface language. It is asked for once: what stays behind keeps its own language. */
export function translateReviews(request: ReviewRequest, page: ReviewPage): Promise<ReviewPage> {
  const key = reviewKey(request);
  return reviewsInFlight(`${key}:translate`, async () => {
    const translated = await fetchReviewPage(request, request.language, true);
    return keepReviews(key, { ...(translated?.reviews.length ? translated : page), pending: false });
  });
}
