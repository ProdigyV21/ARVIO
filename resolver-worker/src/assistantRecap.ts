// "Where was I in this series?": the episode descriptions from TMDB up to the last episode the
// member has seen, and nothing after it. The assistant writes its recap from these alone, so it
// cannot give away what is still to come.

import { tmdb, type CatalogDeps } from "./assistantCatalogs.ts";

/** The last episode seen; episode 0 is "nothing of this season yet". */
export type RecapWish = { title: string; year: number; season: number; episode: number };

const MAX_CHARS = 24_000;
// TMDB answers at most 20 extra parts in one call.
const MAX_SEASONS = 20;

/** Lines for the data block, or empty when TMDB has no descriptions for this series. */
export async function recapData(wish: RecapWish, deps: Pick<CatalogDeps, "tmdbKey" | "fetcher">): Promise<string> {
  const page = await tmdb("/search/tv", { query: wish.title, include_adult: "false" }, deps);
  const found = (Array.isArray(page?.results) ? page.results : []) as Array<{ id: number; first_air_date?: string }>;
  const series = found.find((row) => wish.year && Math.abs(Number(row.first_air_date?.slice(0, 4)) - wish.year) <= 1) ?? found[0];
  if (!Number.isInteger(series?.id)) return "";
  const seasons = Array.from({ length: Math.min(MAX_SEASONS, wish.season) }, (_, index) => wish.season - index);
  const details = await tmdb(`/tv/${series.id}`, { append_to_response: seasons.map((season) => `season/${season}`).join(",") }, deps);

  // Newest first, so a long series loses its oldest episodes and not where the member is now.
  const lines: string[] = [];
  let left = MAX_CHARS;
  for (const season of seasons) {
    const episodes = (details?.[`season/${season}`]?.episodes ?? []) as Array<{ episode_number?: number; name?: string; overview?: string }>;
    const seen = episodes.filter((row) => Number(row.episode_number) > 0 && (season < wish.season || Number(row.episode_number) <= wish.episode));
    for (const row of seen.reverse()) {
      const overview = String(row.overview ?? "").replace(/[\p{Cc}<>]+/gu, " ").trim();
      if (!overview) continue;
      const line = `S${season}E${row.episode_number} ${String(row.name ?? "").replace(/[\p{Cc}<>]+/gu, " ")}: ${overview}`;
      if (line.length > left) return written(wish, details, lines);
      left -= line.length;
      lines.unshift(line);
    }
  }
  return written(wish, details, lines);
}

function written(wish: RecapWish, details: Record<string, any> | null, lines: string[]) {
  const seen = wish.episode ? `up to and including S${wish.season}E${wish.episode}` : `before season ${wish.season}`;
  return lines.length ? [`Episode descriptions of ${String(details?.name ?? wish.title)}, ${seen}:`, ...lines].join("\n") : "";
}
