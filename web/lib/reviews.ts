import { config } from "./config";
import type { MediaItem, ReviewPage } from "./types";

/** Whose reviews: a film, a whole series, or one episode. */
export type ReviewTarget = Pick<MediaItem, "mediaType" | "id" | "imdbId"> & { season?: number; episode?: number };

// The first translation of a title takes a few seconds.
const TIMEOUT_MS = 45_000;

/**
 * The reviews ARVIO's server picked, the same ones the app shows. Null when it
 * can't be reached or the title has no IMDb id. With `translate` it also
 * translates what isn't in `language` yet.
 */
export async function fetchReviewPage(target: ReviewTarget, language: string, translate: boolean): Promise<ReviewPage | null> {
  const imdbId = target.imdbId?.trim() ?? "";
  if (!config.resolverUrl || !/^tt\d{5,10}$/.test(imdbId)) return null;
  const episode = target.season != null && target.episode != null ? `/${target.season}/${target.episode}` : "";
  const query = new URLSearchParams({ lang: language, ...(translate ? { translate: "1" } : {}) });
  try {
    const response = await fetch(`${config.resolverUrl.replace(/\/+$/, "")}/reviews/${target.mediaType === "tv" ? "show" : "movie"}/${imdbId}${episode}?${query}`, {
      signal: AbortSignal.timeout(TIMEOUT_MS)
    });
    if (!response.ok) return null;
    const page = await response.json();
    if (!Array.isArray(page?.reviews)) return null;
    return {
      reviews: page.reviews.map(({ text, date, ...review }: { text: string; date: string; id: string; author: string }) => ({ ...review, content: text, createdAt: date })),
      summary: page.summary ?? null,
      points: page.points ?? null,
      pending: Boolean(page.pending)
    };
  } catch {
    return null;
  }
}
