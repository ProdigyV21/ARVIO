// Lyrics from LRCLIB (Android's MusicLyrics.kt): with times when it has them, plain otherwise.
import { primaryArtist } from "@/lib/music/taste";
import type { MusicTrack } from "@/lib/music/types";

export interface LyricLine { at: number; text: string }
export interface Lyrics { synced: LyricLine[]; plain: string | null; instrumental: boolean }
const NONE: Lyrics = { synced: [], plain: null, instrumental: false };
export const isEmpty = (lyrics: Lyrics) => !lyrics.synced.length && !lyrics.plain && !lyrics.instrumental;

/** The lines of an LRC text; times in seconds. */
export function parseLrc(text: string): LyricLine[] {
  const offset = Number(text.match(/\[offset:\s*([+-]?\d+)\s*]/i)?.[1] ?? 0), lines: LyricLine[] = [];
  for (const raw of text.split(/\r?\n/)) {
    let rest = raw.trim();
    const times: number[] = [];
    for (let match = rest.match(/^\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]/); match; match = rest.match(/^\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]/)) {
      times.push(Number(match[1]) * 60_000 + Number(match[2]) * 1000 + Number((match[3] ?? "").padEnd(3, "0").slice(0, 3)));
      rest = rest.slice(match[0].length).trimStart();
    }
    for (const time of times) lines.push({ at: Math.max(0, time - offset) / 1000, text: rest.trim() });
  }
  return lines.map((line, index) => ({ line, index })).sort((a, b) => a.line.at - b.line.at || a.index - b.index).map(({ line }) => line);
}
export function lineAt(lines: LyricLine[], position: number): number {
  let low = 0, high = lines.length - 1, found = -1;
  while (low <= high) { const middle = (low + high) >> 1; if (lines[middle].at <= position) { found = middle; low = middle + 1; } else high = middle - 1; }
  return found;
}

type Answer = { syncedLyrics?: string | null; plainLyrics?: string | null; instrumental?: boolean; duration?: number };
const read = (answer: Answer): Lyrics => ({ synced: answer.syncedLyrics ? parseLrc(answer.syncedLyrics) : [], plain: answer.plainLyrics?.trim() ? answer.plainLyrics : null, instrumental: answer.instrumental === true });
const cleanTitle = (title: string) => title.replace(/\s*[([](feat\.?|ft\.?|featuring|with)\s[^)\]]*[)\]]/gi, "").replace(/\s+-\s+.*(remaster|version|edit|mix|live|mono|stereo).*$/i, "").trim() || title;
async function ask(path: string, params: Record<string, string>): Promise<unknown> {
  const query = Object.entries(params).filter(([, value]) => value.trim()).map(([name, value]) => `${name}=${encodeURIComponent(value)}`).join("&");
  const response = await fetch(`https://lrclib.net/api/${path}?${query}`, { headers: { accept: "application/json" } });
  if (response.status === 404) return null;
  if (!response.ok) throw new Error(`Lyrics: HTTP ${response.status}`);
  return response.json().catch(() => null);
}

const known = new Map<string, Lyrics>();
export async function findLyrics(track: MusicTrack): Promise<Lyrics> {
  const key = `${track.artist}\u0000${track.title}\u0000${track.durationSec}`, had = known.get(key);
  if (had) return had;
  const song = { track_name: cleanTitle(track.title), artist_name: primaryArtist(track.artist) };
  let found: Lyrics | null = null;
  if (track.durationSec > 0) {
    const exact = await ask("get", { ...song, album_name: track.album, duration: String(track.durationSec) });
    if (exact && typeof exact === "object") found = read(exact as Answer);
  }
  if (!found || isEmpty(found)) {
    const list = await ask("search", song);
    const rank = (answer: Answer) => answer.syncedLyrics ? 2 : answer.plainLyrics ? 1 : 0;
    const fits = (Array.isArray(list) ? list as Answer[] : []).filter((answer) => answer && (track.durationSec <= 0 || (typeof answer.duration === "number" && Math.abs(answer.duration - track.durationSec) <= 4)));
    const best = fits.sort((a, b) => rank(b) - rank(a))[0];
    found = best ? read(best) : NONE;
  }
  known.set(key, found);
  if (known.size > 50) known.delete(known.keys().next().value!);
  return found;
}
