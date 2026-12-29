// Continue Watching for people without an ARVIO account: kept on this TV, in the same list the
// store shows on Home. With an account, or a connected tracker, the store does this itself.
import { cwCacheKeyFor, readCachedList, saveCachedList } from "@/lib/store/listCache";
import type { Category, MediaItem } from "@/lib/types";

interface Inside { setContinueWatching: (update: (items: MediaItem[]) => MediaItem[]) => void; setCategories: (update: (rows: Category[]) => Category[]) => void }

export function saveLocalProgress(profile: string | null, item: MediaItem, episode: { season: number; episode: number } | null, position: number, duration: number) {
  if (!(duration > 0)) return;
  const share = position / duration;
  // Android's limits: under 3 % and a minute does not count, from 90 % it is finished.
  if (share < .03 && position < 60) return;
  const { cast, related, ...slim } = item;
  void cast; void related;
  const entry: MediaItem = { ...slim, subtitle: episode ? `S${episode.season} E${episode.episode}` : "Movie", seasonNumber: episode?.season ?? null, episodeNumber: episode?.episode ?? null, progress: Math.round(share * 100), resumePositionSeconds: Math.round(position), durationSeconds: Math.round(duration), activityAt: Date.now(), timeRemainingLabel: `${Math.max(1, Math.ceil((duration - position) / 60))}m left` };
  const change = (items: MediaItem[]) => { const others = items.filter((other) => !(other.id === item.id && other.mediaType === item.mediaType)); return share >= .9 ? others : [entry, ...others]; };
  const key = cwCacheKeyFor(profile);
  saveCachedList(key, change(readCachedList(key)), 20);
  const store = (globalThis as { arvioStore?: Inside }).arvioStore;
  store?.setContinueWatching(change);
  store?.setCategories((rows) => { const row = rows.find((category) => category.id === "continue_watching"); const items = change(row?.items ?? []); return items.length ? [{ id: "continue_watching", title: "Continue Watching", items }, ...rows.filter((category) => category !== row)] : rows.filter((category) => category !== row); });
}
