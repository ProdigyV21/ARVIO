import { loadStored, saveStored } from "./storage";
import type { MediaItem, MediaType } from "./types";

/**
 * What the profile watched and saved, for suggestions and recaps. Only when the profile switched
 * that on: until then the server hears nothing about it. The switch belongs to this profile in
 * this browser. The Android app's version is AssistantHistory.kt.
 */
export interface AssistantTitle {
  ref: string;
  title: string;
  year: number;
  media: "movie" | "tv";
  state: "watching" | "watched" | "watchlist";
  season: number;
  episode: number;
  /** `season` and `episode` are the next one to watch, not the one in progress. */
  next: boolean;
}

const key = (profileId: string) => `arvio.web.assistantHistory:${encodeURIComponent(profileId)}`;
export const sharesHistory = (profileId: string) => loadStored<unknown>(key(profileId), false) === true;
export const setSharesHistory = (profileId: string, on: boolean) => saveStored(key(profileId), on);

const LIMITS = { watching: 30, watched: 80, watchlist: 40 } as const;

/** Every title once, the most telling state first, and room for each kind within the server's limit. */
export function assistantTitles(lists: { watching: MediaItem[]; watched: MediaItem[]; watchlist: MediaItem[] }): AssistantTitle[] {
  const seen = new Set<string>();
  const titles = (["watching", "watched", "watchlist"] as const).flatMap((state) => lists[state]
    .filter((item) => {
      const id = `${item.mediaType}:${item.id}`;
      return (item.mediaType === "movie" || item.mediaType === "tv") && Boolean(item.title?.trim()) && !seen.has(id) && Boolean(seen.add(id));
    })
    .slice(0, LIMITS[state])
    .map((item) => ({
      title: item.title,
      year: Number(item.year?.slice(0, 4)) || 0,
      media: item.mediaType === "tv" ? "tv" as const : "movie" as const,
      state,
      season: state === "watchlist" ? 0 : item.seasonNumber ?? 0,
      episode: state === "watchlist" ? 0 : item.episodeNumber ?? 0,
      next: state === "watching" && item.badge === "Up Next"
    })));
  return titles.map((title, index) => ({ ref: `w${index + 1}`, ...title }));
}

const MAX_LOOKUPS = 40;
const LOOKUP_TIMEOUT_MS = 6_000;

/**
 * The titles behind the watched marks, last marked first, with the last episode seen of a series.
 * The marks are only ids, so the names are looked up; slow ones are left out.
 */
export async function watchedTitles(watchedKeys: ReadonlySet<string>, lookup: (type: MediaType, id: number) => Promise<MediaItem | null>): Promise<MediaItem[]> {
  const found = new Map<string, { type: MediaType; id: number; season: number; episode: number }>();
  for (const watched of [...watchedKeys].reverse()) {
    const [, type, id, season = "0", episode = "0"] = /^(movie|tv):(\d+)(?::(\d+):(\d+))?$/.exec(watched) ?? [];
    if (!type) continue;
    const known = found.get(`${type}:${id}`);
    const at = { type: type as MediaType, id: Number(id), season: Number(season), episode: Number(episode) };
    if (!known) found.set(`${type}:${id}`, at);
    else if (at.season > known.season || (at.season === known.season && at.episode > known.episode)) Object.assign(known, at);
  }
  const late = new Promise<null>((resolve) => { setTimeout(() => resolve(null), LOOKUP_TIMEOUT_MS); });
  const items = await Promise.all([...found.values()].slice(0, MAX_LOOKUPS).map(async ({ type, id, season, episode }) => {
    const item = await Promise.race([lookup(type, id).catch(() => null), late]);
    return item && { ...item, seasonNumber: season, episodeNumber: episode };
  }));
  return items.filter((item): item is NonNullable<typeof item> => Boolean(item));
}
