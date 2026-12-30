// Per-item merges for the lists that used to be "last writer wins as a whole":
// watched marks, music likes/playlists/pins/addons, followed teams and plugins.
//
// Clients write one change stamp per item they add, edit or remove:
//
//   itemChangesByProfile: { "<profileId>": { "<item key>": <epoch ms> } }
//
// A positive stamp means "added or edited then", a negative one "removed then".
// Plugins belong to the account, so their stamps live under the profile "*".
// The newest stamp per item wins, so a device that is behind can no longer erase
// what another device added. An upload without `itemChangesByProfile` comes from
// an app version that does not know stamps: for items without a stamp it keeps
// replacing the list, as it always did, but it cannot undo a stamped change.
//
// Same rules in the app (ItemChangeMerge.kt) and on the web (lib/itemChanges.ts).

const FIELD = "itemChangesByProfile";
const ACCOUNT = "*";
const DAY_MS = 24 * 60 * 60 * 1000;
const KEEP_ADDED_MS = 180 * DAY_MS;
const KEEP_REMOVED_MS = 365 * DAY_MS;
const MAX_STAMPS = 3000;

const hasOwn = (value, key) => Object.prototype.hasOwnProperty.call(value, key);
const isObject = (value) => Boolean(value) && typeof value === "object" && !Array.isArray(value);
const object = (value) => (isObject(value) ? value : {});

function parsedJson(value) {
  if (typeof value !== "string") return undefined;
  try { return JSON.parse(value); } catch { return undefined; }
}

const idKey = (prefix, field = "id") => (item) =>
  (isObject(item) && typeof item[field] === "string" && item[field] ? `${prefix}:${item[field]}` : "");

const WATCHED = [
  {
    field: "localWatchedMoviesByProfile",
    keyOf: (id) => (Number.isSafeInteger(Number(id)) && Number(id) > 0 ? `wm:${Number(id)}` : ""),
    sort: (list) => [...list].sort((a, b) => Number(a) - Number(b))
  },
  {
    field: "localWatchedEpisodesByProfile",
    keyOf: (key) => (typeof key === "string" && key ? `we:${key}` : ""),
    sort: (list) => [...list].sort()
  }
];

// `newestFirst`: the list shows the latest addition at the top.
const COLLECTIONS = [
  { field: "favoriteTracks", keyOf: idKey("mt"), newestFirst: true },
  { field: "favoriteAlbums", keyOf: idKey("ma"), newestFirst: true },
  { field: "playlists", keyOf: idKey("mp") },
  { field: "pins", keyOf: (pin) => (isObject(pin) && pin.type && pin.id ? `mn:${pin.type}:${pin.id}` : ""), newestFirst: true }
];
const MUSIC_ADDON_KEY = idKey("md", "baseUrl");
const SPORTS_KEY = (follow) =>
  (isObject(follow) && follow.kind && typeof follow.name === "string" && follow.name.trim()
    ? `sf:${follow.kind}:${follow.name.trim().toLowerCase()}` : "");
const PLUGINS = [
  { field: "pluginRepositories", keyOf: idKey("pr") },
  { field: "pluginScrapers", keyOf: idKey("ps") }
];

function stampOf(stamps, key) {
  const value = hasOwn(stamps, key) ? Number(stamps[key]) : 0;
  return Number.isSafeInteger(value) ? value : 0;
}

/** The newest stamp per item; on a tie the removal wins. Old and surplus stamps are dropped. */
function mergeStamps(a, b, now = Date.now()) {
  const merged = new Map();
  for (const source of [object(a), object(b)]) {
    for (const key of Object.keys(source)) {
      const stamp = stampOf(source, key);
      if (!stamp) continue;
      const current = merged.get(key) ?? 0;
      if (Math.abs(stamp) > Math.abs(current) || (Math.abs(stamp) === Math.abs(current) && stamp < current)) merged.set(key, stamp);
    }
  }
  let entries = [...merged].filter(([, stamp]) => now - Math.abs(stamp) <= (stamp > 0 ? KEEP_ADDED_MS : KEEP_REMOVED_MS));
  if (entries.length > MAX_STAMPS) {
    entries = entries.sort((x, y) => Math.abs(y[1]) - Math.abs(x[1])).slice(0, MAX_STAMPS);
  }
  return Object.fromEntries(entries.sort((x, y) => (x[0] < y[0] ? -1 : x[0] > y[0] ? 1 : 0)));
}

/**
 * One list from two copies. `own` is the upload, `other` the stored copy.
 * `legacyTime`: the upload knows no stamps. It then decides only over items without one, and over
 * items stamped before `legacyTime`, the moment it last edited the whole list (0 when unknown).
 */
function mergeList(own, ownStamps, other, otherStamps, keyOf, { legacyTime = null, newestFirst = false } = {}) {
  const ownItems = new Map();
  const otherItems = new Map();
  for (const item of own) { const key = keyOf(item); if (key && !ownItems.has(key)) ownItems.set(key, item); }
  for (const item of other) { const key = keyOf(item); if (key && !otherItems.has(key)) otherItems.set(key, item); }
  const kept = [];
  const consider = (key) => {
    const mine = stampOf(ownStamps, key);
    const theirs = stampOf(otherStamps, key);
    const inOwn = ownItems.has(key);
    if (legacyTime !== null) {
      if (!theirs || legacyTime > Math.abs(theirs)) return inOwn ? ownItems.get(key) : undefined;
      return theirs < 0 ? undefined : otherItems.get(key) ?? ownItems.get(key);
    }
    const newest = Math.abs(theirs) > Math.abs(mine) ? theirs : mine;
    if (newest < 0 || (Math.abs(mine) === Math.abs(theirs) && theirs < 0)) return undefined;
    return Math.abs(theirs) > Math.abs(mine)
      ? otherItems.get(key) ?? ownItems.get(key)
      : ownItems.get(key) ?? otherItems.get(key);
  };
  for (const key of new Set([...ownItems.keys(), ...otherItems.keys()])) {
    const item = consider(key);
    if (item !== undefined) kept.push({ key, item, at: Math.max(stampOf(ownStamps, key), stampOf(otherStamps, key), 0) });
  }
  // Stable: items without a stamp keep their order behind the stamped ones.
  if (newestFirst) kept.sort((a, b) => b.at - a.at);
  return kept.map((entry) => entry.item);
}

const lowerName = (value) => String(value ?? "").trim().toLowerCase();

/** Listening history needs no stamps: every entry carries its own time. */
function mergeTaste(newer, older) {
  const artists = new Map();
  for (const artist of [...array(newer.artists), ...array(older.artists)]) {
    const key = lowerName(artist?.name);
    if (!key) continue;
    const current = artists.get(key);
    if (!current) artists.set(key, artist);
    else {
      const latest = Number(artist.lastPlayed || 0) > Number(current.lastPlayed || 0) ? artist : current;
      artists.set(key, { ...latest, plays: Math.max(Number(artist.plays) || 0, Number(current.plays) || 0) });
    }
  }
  const searches = new Map();
  for (const search of [...array(newer.searches), ...array(older.searches)]) {
    const key = lowerName(search?.query);
    if (key && !(Number(searches.get(key)?.at || 0) >= Number(search.at || 0) && searches.has(key))) searches.set(key, search);
  }
  const recent = new Map();
  for (const track of [...array(newer.recent), ...array(older.recent)]) {
    if (isObject(track) && track.id && !recent.has(track.id)) recent.set(track.id, track);
  }
  const limit = (key, fallback) => Math.max(array(newer[key]).length, array(older[key]).length, fallback);
  return {
    ...older, ...newer,
    artists: [...artists.values()].sort((a, b) => Number(b.lastPlayed || 0) - Number(a.lastPlayed || 0)).slice(0, limit("artists", 40)),
    searches: [...searches.values()].sort((a, b) => Number(b.at || 0) - Number(a.at || 0)).slice(0, limit("searches", 15)),
    ...(recent.size ? { recent: [...recent.values()].slice(0, limit("recent", 30)) } : {})
  };
}

function array(value) { return Array.isArray(value) ? value : []; }

/**
 * Applies the per-item rules to `output` (the upload after the other merges). `incoming` is the
 * upload as sent and `stored` the account document; both are only read.
 */
function mergeItemChanges(storedPayload, incoming, output, now = Date.now()) {
  const stored = object(storedPayload);
  const knowsStamps = isObject(incoming[FIELD]);
  const storedChanges = object(stored[FIELD]);
  const incomingChanges = object(incoming[FIELD]);
  if (!knowsStamps && !Object.keys(storedChanges).length) return output;

  const result = { ...output };
  const activeIds = Array.isArray(output.profiles)
    ? output.profiles.map((profile) => profile?.id).filter((id) => typeof id === "string" && id)
    : [...new Set([...Object.keys(storedChanges), ...Object.keys(incomingChanges)])].filter((id) => id !== ACCOUNT);
  const changes = {};
  const fieldTime = (root, key) => Number(object(root.fieldUpdatedAt)[key]) || 0;

  for (const id of activeIds) {
    const own = object(incomingChanges[id]);
    const other = object(storedChanges[id]);
    changes[id] = mergeStamps(own, other, now);

    for (const { field, keyOf, sort } of WATCHED) {
      const ownMap = object(incoming[field]);
      const otherMap = object(stored[field]);
      if (!hasOwn(ownMap, id) && !hasOwn(otherMap, id)) continue;
      const merged = sort(mergeList(array(ownMap[id]), own, array(otherMap[id]), other, keyOf,
        { legacyTime: knowsStamps ? null : 0 }));
      result[field] = { ...object(result[field]), [id]: merged };
    }

    const ownSettings = object(object(incoming.profileSettingsById)[id]);
    const otherSettings = object(object(stored.profileSettingsById)[id]);
    const settings = { ...object(object(result.profileSettingsById)[id]) };
    let settingsChanged = false;
    const mergeJson = (field, merge) => {
      const mine = parsedJson(ownSettings[field]);
      const theirs = parsedJson(otherSettings[field]);
      if (mine == null || theirs == null) return;
      const time = fieldTime(incoming, `p:${id}:${field}`);
      const next = JSON.stringify(merge(mine, theirs, knowsStamps ? null : time));
      if (next === JSON.stringify(parsedJson(settings[field]))) return;
      settings[field] = next;
      settingsChanged = true;
    };
    mergeJson("musicCollectionsJson", (mine, theirs, legacyTime) => {
      const merged = { ...object(theirs), ...object(mine) };
      for (const { field, keyOf, newestFirst } of COLLECTIONS) {
        if (!Array.isArray(mine?.[field]) && !Array.isArray(theirs?.[field])) continue;
        // An app version without this list (pins) says nothing about it.
        merged[field] = Array.isArray(mine?.[field])
          ? mergeList(mine[field], own, array(theirs?.[field]), other, keyOf, { legacyTime, newestFirst })
          : theirs[field];
      }
      return merged;
    });
    mergeJson("musicAddonsJson", (mine, theirs, legacyTime) =>
      mergeList(array(mine), own, array(theirs), other, MUSIC_ADDON_KEY, { legacyTime }));
    mergeJson("sportsFollowsJson", (mine, theirs, legacyTime) =>
      mergeList(array(mine), own, array(theirs), other, SPORTS_KEY, { legacyTime }));
    if (knowsStamps) {
      mergeJson("musicTasteJson", (mine, theirs) => {
        const key = `p:${id}:musicTasteJson`;
        return fieldTime(stored, key) > fieldTime(incoming, key)
          ? mergeTaste(object(theirs), object(mine)) : mergeTaste(object(mine), object(theirs));
      });
    }
    if (settingsChanged) result.profileSettingsById = { ...object(result.profileSettingsById), [id]: settings };
  }

  const ownAccount = object(incomingChanges[ACCOUNT]);
  const otherAccount = object(storedChanges[ACCOUNT]);
  const accountStamps = mergeStamps(ownAccount, otherAccount, now);
  if (Object.keys(accountStamps).length) changes[ACCOUNT] = accountStamps;
  for (const { field, keyOf } of PLUGINS) {
    if (!Array.isArray(incoming[field])) {
      // The web and the Play build do not carry plugins; that is not a removal.
      if (Array.isArray(stored[field])) result[field] = stored[field];
      continue;
    }
    if (!Array.isArray(stored[field])) continue;
    result[field] = mergeList(incoming[field], ownAccount, stored[field], otherAccount, keyOf,
      { legacyTime: knowsStamps ? null : 0 });
  }
  // A scraper goes with its repository.
  if (Array.isArray(result.pluginScrapers) && Array.isArray(result.pluginRepositories)) {
    result.pluginScrapers = result.pluginScrapers.filter((scraper) => {
      const stamp = stampOf(accountStamps, `pr:${scraper?.repositoryId}`);
      return stamp >= 0;
    });
  }

  result[FIELD] = changes;
  return result;
}

/**
 * Puts the upload's own change times on the server's clock. A device whose clock is slow would
 * otherwise lose every edit, and one whose clock is fast would win every later one. Times the
 * device merely got back from the account are left alone.
 *
 * A device that edits on top of a stored time that is later than its own clock sends that time plus
 * one. It stays that: put back to now it would lose to the stored value, and every edit of that
 * field would be dropped until the stored time had passed.
 */
function correctClock(storedPayload, incoming, clientNow, now = Date.now()) {
  const reported = Number(clientNow);
  const known = Number.isFinite(reported) && reported > 0;
  const skew = known && Math.abs(now - reported) > 60_000 ? now - reported : 0;
  const stored = object(storedPayload);
  const fix = (value, storedValue) => {
    const time = Number(value);
    if (!Number.isFinite(time) || !time || time === Number(storedValue)) return value;
    const before = Math.abs(Number(storedValue)) || 0;
    if (before && Math.abs(time) > before && (before > now || Math.abs(time) === before + 1)) return Math.sign(time) * (before + 1);
    const corrected = Math.min(Math.abs(time) + skew, now);
    return corrected > 0 ? Math.sign(time) * corrected : value;
  };
  const fixMap = (map, storedMap) => {
    let next = null;
    for (const [key, value] of Object.entries(object(map))) {
      const fixed = fix(value, object(storedMap)[key]);
      if (fixed !== value) { next = next || { ...map }; next[key] = fixed; }
    }
    return next || map;
  };
  const output = { ...incoming };
  if (isObject(incoming.fieldUpdatedAt)) output.fieldUpdatedAt = fixMap(incoming.fieldUpdatedAt, stored.fieldUpdatedAt);
  if (isObject(incoming[FIELD])) {
    output[FIELD] = Object.fromEntries(Object.entries(incoming[FIELD]).map(([id, map]) =>
      [id, isObject(map) ? fixMap(map, object(stored[FIELD])[id]) : {}]));
  }
  return output;
}

module.exports = { ITEM_CHANGES_FIELD: FIELD, ACCOUNT_CHANGES: ACCOUNT, mergeStamps, mergeList, mergeTaste, mergeItemChanges, correctClock };
