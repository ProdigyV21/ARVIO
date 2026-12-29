// Is the programme on now a film or series that can be watched from its start?
// (epgChannelAllowsVodSearch and selectConfidentEpgVodMatch in Android's EpgProgramActions.kt)
import { searchMedia } from "@/lib/tmdb";
import type { IptvChannel, IptvProgram, MediaItem } from "@/lib/types";

const NEVER = new Set("sport sports football soccer basketball tennis motorsport racing rugby hockey baseball boxing ufc mma cricket golf nfl nba mlb nhl f1 news weather shopping teleshopping".split(" "));
const MIXED = new Set("entertainment movie movies film films cinema series general".split(" "));
const words = (text: string) => text.toLowerCase().split(/[^a-z0-9]+/).filter(Boolean);
export function mayHaveFilm(channel: IptvChannel): boolean {
  if (words(channel.listName ?? channel.name).some((word) => NEVER.has(word))) return false;
  const group = words(channel.group ?? "");
  return !group.some((word) => NEVER.has(word)) || group.some((word) => MIXED.has(word));
}
const plain = (title: string) => title.trim().replace(/\s*\(?\b(?:19|20)\d{2}\b\)?\s*$/, "").toLowerCase().replace(/&/g, "and").replace(/[^a-z0-9]+/g, "");
export function filmFor(program: IptvProgram, results: MediaItem[]): MediaItem | null {
  const wanted = plain(program.title);
  if (wanted.length < 2) return null;
  const same = results.filter((item) => (item.mediaType === "movie" || item.mediaType === "tv") && plain(item.title) === wanted);
  const year = /\b(?:19|20)\d{2}\b/.exec(`${program.title} ${program.description ?? ""}`)?.[0];
  const fits = year ? same.filter((item) => String(item.year ?? "").startsWith(year)) : same;
  return fits.length === 1 ? fits[0] : null;
}
export async function findFilm(program: IptvProgram, language: string): Promise<MediaItem | null> {
  try {
    const results = await Promise.race([searchMedia(program.title, language), new Promise<MediaItem[]>((resolve) => window.setTimeout(() => resolve([]), 2500))]);
    return filmFor(program, results as MediaItem[]);
  } catch { return null; }
}
