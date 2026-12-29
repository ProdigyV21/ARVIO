// Continue Watching for people without an ARVIO account: kept on this TV, in the same list the
// store shows on Home. With an account, or a connected tracker, the store does this itself.
// The same goes for what they marked as watched.
import { cwCacheKeyFor, readCachedList, saveCachedList } from "@/lib/store/listCache";
import { authClient } from "@/lib/store";
import { loadStored, saveStored } from "@/lib/storage";
import { mediaWatchKey } from "@/lib/store/watchHistory";
import type { Category, MediaItem } from "@/lib/types";

const watchedKey = (profile: string | null) => `arvio.tv.watched.v1:${profile ?? "no-profile"}`;
/** The store tells and asks these (scripts/patches.mjs). */
Object.assign(globalThis, {
  arvioWatched(key: string, watched: boolean, profile: string | null) {
    if (authClient.session) return;
    const others = loadStored<string[]>(watchedKey(profile), []).filter((entry) => entry !== key);
    saveStored(watchedKey(profile), watched ? [...others, key] : others);
  },
  arvioWatchedKeys: (profile: string | null) => authClient.session ? [] : loadStored<string[]>(watchedKey(profile), [])
});

interface Next { season: number; episodeNumber: number; name?: string; still?: string | null }
interface Inside { setWatchedKeys: (update: (keys: Set<string>) => Set<string>) => void; setContinueWatching: (update: (items: MediaItem[]) => MediaItem[]) => void; setCategories: (update: (rows: Category[]) => Category[]) => void }

export function saveLocalProgress(profile: string | null, item: MediaItem, episode: { season: number; episode: number } | null, position: number, duration: number, next: Next | null = null) {
  if (!(duration > 0)) return;
  const share = position / duration;
  // Android's limits: under 3 % and a minute does not count, from 90 % it is finished.
  if (share < .03 && position < 60) return;
  const { cast, related, ...slim } = item;
  void cast; void related;
  const entry: MediaItem = { ...slim, subtitle: episode ? `S${episode.season} E${episode.episode}` : "Movie", seasonNumber: episode?.season ?? null, episodeNumber: episode?.episode ?? null, progress: Math.round(share * 100), resumePositionSeconds: Math.round(position), durationSeconds: Math.round(duration), activityAt: Date.now(), timeRemainingLabel: `${Math.max(1, Math.ceil((duration - position) / 60))}m left` };
  // A finished episode makes place for the next one.
  const follows: MediaItem | null = next ? { ...slim, subtitle: `S${next.season} E${next.episodeNumber}`, seasonNumber: next.season, episodeNumber: next.episodeNumber, episodeTitle: next.name, progress: 0, timeRemainingLabel: undefined, resumePositionSeconds: 0, durationSeconds: 0, activityAt: Date.now() } : null;
  const done = share >= .9;
  const change = (items: MediaItem[]) => {
    const mine = (other: MediaItem) => other.id === item.id && other.mediaType === item.mediaType;
    // Without a next episode at hand, an entry that already points to it stays.
    const others = items.filter((other) => !mine(other) || (done && !follows && episode !== null && !(other.seasonNumber === episode.season && other.episodeNumber === episode.episode)));
    return done ? (follows ? [follows, ...others] : others) : [entry, ...others];
  };
  const key = cwCacheKeyFor(profile);
  saveCachedList(key, change(readCachedList(key)), 20);
  const store = (globalThis as { arvioStore?: Inside }).arvioStore;
  if (done) {
    const watched = mediaWatchKey(item, episode?.season, episode?.episode);
    saveStored(watchedKey(profile), [...loadStored<string[]>(watchedKey(profile), []).filter((other) => other !== watched), watched]);
    store?.setWatchedKeys((keys) => new Set([...Array.from(keys), watched]));
  }
  store?.setContinueWatching(change);
  store?.setCategories((rows) => { const row = rows.find((category) => category.id === "continue_watching"); const items = change(row?.items ?? []); return items.length ? [{ id: "continue_watching", title: "Continue Watching", items }, ...rows.filter((category) => category !== row)] : rows.filter((category) => category !== row); });
}
