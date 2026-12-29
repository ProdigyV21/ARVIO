// Chart songs carry only a title and an artist (Android's MusicMatch.kt): the song itself is looked
// for in the viewer's own sources. What was found and what was not is remembered for a while.
import { useSyncExternalStore } from "react";
import { CHARTS_KEY, type CompositeMusicSource } from "@/lib/music/sources";
import { matchScore, MATCH_SCHEME, MATCH_THRESHOLD, placeholderParams } from "@/lib/music/text";
import type { MusicTrack } from "@/lib/music/types";

export class NotInSources extends Error { constructor(readonly title: string) { super(`Not in your sources: ${title}`); } }
export interface Song { title: string; artist: string; durationSec: number }

const MISS_TTL_MS = 10 * 60_000, AHEAD_AT_ONCE = 6;
const keyOf = (title: string, artist: string) => `${artist}\u0000${title}`;
let owner: CompositeMusicSource | null = null;
let hits = new Map<string, MusicTrack>(), misses = new Map<string, number>(), running = new Map<string, Promise<MusicTrack | null>>();
let missing: ReadonlySet<string> = new Set();
const listeners = new Set<() => void>();
function setMissing(next: ReadonlySet<string>) { missing = next; listeners.forEach((listener) => listener()); }
const subscribe = (listener: () => void) => { listeners.add(listener); return () => { listeners.delete(listener); }; };
/** Chart songs that none of the sources has; their rows are dimmed. */
export const useMissing = () => useSyncExternalStore(subscribe, () => missing);
export const missingNow = () => missing;

export const isPlaceholder = (url: string | null | undefined) => Boolean(url?.startsWith(`${MATCH_SCHEME}:`));
export const isMissing = (all: ReadonlySet<string>, track: MusicTrack) => all.size > 0 && isPlaceholder(track.streamUrl) && all.has(keyOf(track.title, track.artist));
export function songOf(track: MusicTrack): Song | null {
  if (!isPlaceholder(track.streamUrl)) return null;
  const params = placeholderParams(track.streamUrl);
  return { title: params.get("t") ?? track.title, artist: params.get("a") ?? track.artist, durationSec: Number(params.get("d")) || track.durationSec };
}

export const unreachable = (error: unknown) => !navigator.onLine || /could not reach/i.test(error instanceof Error ? error.message : "");

async function search(source: CompositeMusicSource, song: Song): Promise<MusicTrack | null> {
  const query = [song.artist, song.title].filter((part) => part.trim()).join(" ");
  const asked: Array<Promise<MusicTrack[] | { error: unknown }>> = [];
  for (let index = 0; source.source(index); index++) {
    if (source.sourceKey(index) === CHARTS_KEY) continue;
    asked.push(source.source(index).search(query)
      .then((found) => found.tracks.map((track) => ({ ...track, id: `${source.sourceKey(index)}~${track.id}`, albumId: track.albumId ? `${source.sourceKey(index)}~${track.albumId}` : null })))
      .catch((error: unknown) => ({ error })));
  }
  const answers = await Promise.all(asked);
  const failures = answers.filter((answer): answer is { error: unknown } => !Array.isArray(answer));
  // A source that cannot be reached says nothing about the song.
  if (failures.length && failures.length === answers.length && failures.some(({ error }) => unreachable(error))) throw failures[0].error;
  let best: MusicTrack | null = null, top = 0;
  for (const answer of answers) for (const track of Array.isArray(answer) ? answer : []) {
    if (isPlaceholder(track.streamUrl)) continue;
    const score = matchScore(song, track);
    if (score > top) { best = track; top = score; }
  }
  return top >= MATCH_THRESHOLD ? best : null;
}

const trim = (map: Map<string, unknown>, max: number) => { while (map.size > max) map.delete(map.keys().next().value!); };
export async function find(source: CompositeMusicSource, song: Song): Promise<MusicTrack> {
  if (owner !== source) {
    owner = source;
    hits = new Map(); misses = new Map(); running = new Map();
    if (missing.size) setMissing(new Set());
  }
  const key = keyOf(song.title, song.artist), hit = hits.get(key), miss = misses.get(key);
  if (hit) return hit;
  if (miss !== undefined) {
    if (Date.now() - miss < MISS_TTL_MS) throw new NotInSources(song.title);
    misses.delete(key);
    setMissing(new Set(Array.from(missing).filter((entry) => entry !== key)));
  }
  let lookup = running.get(key);
  if (!lookup) {
    const mine = running;
    lookup = search(source, song).then((found) => {
      if (running === mine) {
        if (found) { hits.set(key, found); trim(hits, 200); }
        else { misses.set(key, Date.now()); trim(misses, 500); setMissing(new Set(missing).add(key)); }
      }
      return found;
    }).finally(() => mine.delete(key));
    running.set(key, lookup);
  }
  const found = await lookup;
  if (!found) throw new NotInSources(song.title);
  return found;
}

const isAvailable = (source: CompositeMusicSource, song: Song) => find(source, song).then(() => true, (error) => !(error instanceof NotInSources));
let turn = 0;
/** Looks these songs up before they are needed, a few at a time; a newer call takes the place of an older one. */
export async function lookAhead(source: CompositeMusicSource, songs: Song[], own = false): Promise<void> {
  const mine = own ? -1 : ++turn, waiting = songs.slice();
  await Promise.all(Array.from({ length: AHEAD_AT_ONCE }, async () => {
    for (let song = waiting.shift(); song && (own || mine === turn); song = waiting.shift()) await isAvailable(source, song);
  }));
}
/** The place of the first song that can play; null stands for a song that needs no lookup. */
export async function firstAvailable(source: CompositeMusicSource, songs: Array<Song | null>, batch = 8, limit = 120): Promise<number | null> {
  for (let from = 0; from < Math.min(limit, songs.length); from += batch) {
    const checks = songs.slice(from, Math.min(limit, from + batch)).map((song) => song ? isAvailable(source, song) : Promise.resolve(true));
    for (let index = 0; index < checks.length; index++) if (await checks[index]) return from + index;
  }
  return null;
}
