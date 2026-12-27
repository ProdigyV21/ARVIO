/*
 * One change stamp per item in the lists every device edits: watched marks, music and followed
 * teams. A positive time means "added or edited then", a negative one "removed then". The server
 * keeps the newest per item, so a device that is behind cannot undo what another one did.
 *
 *   itemChangesByProfile: { "<profileId>": { "<item key>": <epoch ms> } }
 *
 * Same keys as the server (_item-changes.js) and the Android app (ItemChangeMerge.kt).
 */
export type ItemChanges = Record<string, number>;
export type ItemKey = (item: unknown) => string;

export interface SyncedList {
  /** The list's place in the synced value; none when the value is the list itself. */
  field?: string;
  keyOf: ItemKey;
  /** The latest addition is shown first. */
  newestFirst?: boolean;
}

const isObject = (value: unknown): value is Record<string, unknown> =>
  Boolean(value) && typeof value === "object" && !Array.isArray(value);
const idKey = (prefix: string, field = "id"): ItemKey => (item) =>
  isObject(item) && typeof item[field] === "string" && item[field] ? `${prefix}:${item[field]}` : "";

export const watchedMovieChangeKey = (tmdbId: number) => `wm:${tmdbId}`;
export const watchedEpisodeChangeKey = (episodeKey: string) => `we:${episodeKey}`;

export const MUSIC_COLLECTION_LISTS: SyncedList[] = [
  { field: "favoriteTracks", keyOf: idKey("mt"), newestFirst: true },
  { field: "favoriteAlbums", keyOf: idKey("ma"), newestFirst: true },
  { field: "playlists", keyOf: idKey("mp") }
];
export const MUSIC_ADDON_LISTS: SyncedList[] = [{ keyOf: idKey("md", "baseUrl") }];
export const SPORTS_FOLLOW_LISTS: SyncedList[] = [{
  keyOf: (follow) => isObject(follow) && follow.kind && typeof follow.name === "string" && follow.name.trim()
    ? `sf:${follow.kind}:${follow.name.trim().toLowerCase()}` : "",
  newestFirst: true
}];

function listOf(value: unknown, list: SyncedList): unknown[] {
  const found = list.field ? (isObject(value) ? value[list.field] : undefined) : value;
  return Array.isArray(found) ? found : [];
}

/** What was added, edited or removed between two versions of a synced value. */
export function itemChangesBetween(before: unknown, after: unknown, lists: SyncedList[], now = Date.now()): ItemChanges {
  const changes: ItemChanges = {};
  for (const list of lists) {
    const old = new Map(listOf(before, list).map((item) => [list.keyOf(item), item]));
    const next = new Map(listOf(after, list).map((item) => [list.keyOf(item), item]));
    for (const [key, item] of next) {
      if (key && (!old.has(key) || JSON.stringify(old.get(key)) !== JSON.stringify(item))) changes[key] = now;
    }
    for (const key of old.keys()) if (key && !next.has(key)) changes[key] = -now;
  }
  return changes;
}

/**
 * The account's current value with only this browser's own changes put in, so everything else
 * another device changed meanwhile stays as that device left it.
 */
export function withItemChanges(stored: unknown, local: unknown, changes: ItemChanges, lists: SyncedList[]): unknown {
  const merged = lists.map((list) => {
    const mine = new Map(listOf(local, list).map((item) => [list.keyOf(item), item]));
    const kept: unknown[] = [];
    const present = new Set<string>();
    for (const item of listOf(stored, list)) {
      const key = list.keyOf(item);
      if (changes[key] < 0) continue;
      present.add(key);
      kept.push(changes[key] > 0 ? mine.get(key) ?? item : item);
    }
    const added = [...mine].filter(([key]) => changes[key] > 0 && !present.has(key)).map(([, item]) => item);
    return list.newestFirst ? [...added, ...kept] : [...kept, ...added];
  });
  if (!lists[0]?.field) return merged[0];
  return {
    ...(isObject(local) ? local : {}),
    ...(isObject(stored) ? stored : {}),
    ...Object.fromEntries(lists.map((list, index) => [list.field, merged[index]]))
  };
}

/** Writes the stamps into the account document. An upload with this field is one that knows stamps. */
export function recordItemChanges(root: Record<string, unknown>, profileId: string, changes: ItemChanges) {
  const all = isObject(root.itemChangesByProfile) ? root.itemChangesByProfile : {};
  const own = isObject(all[profileId]) ? all[profileId] : {};
  root.itemChangesByProfile = { ...all, [profileId]: { ...own, ...changes } };
}
