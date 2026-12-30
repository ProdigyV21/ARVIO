const test = require("node:test");
const assert = require("node:assert/strict");
const { mergeStamps, mergeItemChanges, correctClock } = require("../netlify/functions/_item-changes");
const { _test: { mergeWithStoredSnapshot, savesNothingNew } } = require("../netlify/functions/account-sync-push");

const T = Date.now() - 60_000;
const merge = (stored, incoming) => mergeWithStoredSnapshot({ payload: stored }, incoming);
const account = (fields) => ({ profiles: [{ id: "p1", name: "Ann", updatedAt: 1 }], updatedAt: T, ...fields });
const music = (collections, extra = {}) => ({ profileSettingsById: { p1: { musicCollectionsJson: JSON.stringify(collections), ...extra } } });
const collections = (payload) => JSON.parse(payload.profileSettingsById.p1.musicCollectionsJson);

test("a device that is behind no longer erases another device's watched marks", () => {
  const stored = account({
    localWatchedMoviesByProfile: { p1: [603] }, localWatchedEpisodesByProfile: { p1: ["show_tmdb:1:1:1"] },
    itemChangesByProfile: { p1: { "wm:603": T, "we:show_tmdb:1:1:1": T } }
  });
  const behind = { localWatchedMoviesByProfile: { p1: [11] }, localWatchedEpisodesByProfile: {} };
  const known = merge(stored, account({ ...behind, itemChangesByProfile: { p1: { "wm:11": T + 5 } } }));
  assert.deepEqual(known.localWatchedMoviesByProfile.p1, [11, 603]);
  assert.deepEqual(known.localWatchedEpisodesByProfile.p1, ["show_tmdb:1:1:1"]);
  // An older app version, which sends no stamps.
  const old = merge(stored, account(behind));
  assert.deepEqual(old.localWatchedMoviesByProfile.p1, [11, 603]);
  assert.deepEqual(old.localWatchedEpisodesByProfile.p1, ["show_tmdb:1:1:1"]);
});

test("the newest action on one item wins, also when it removes the last one", () => {
  const stored = account({ localWatchedMoviesByProfile: { p1: [603] }, itemChangesByProfile: { p1: { "wm:603": T } } });
  const removed = merge(stored, account({ localWatchedMoviesByProfile: {}, itemChangesByProfile: { p1: { "wm:603": -(T + 1) } } }));
  assert.deepEqual(removed.localWatchedMoviesByProfile.p1, []);
  // A copy from before the removal does not bring it back ...
  const stale = merge(removed, account({ localWatchedMoviesByProfile: { p1: [603] }, itemChangesByProfile: { p1: { "wm:603": T } } }));
  assert.deepEqual(stale.localWatchedMoviesByProfile.p1, []);
  // ... watching it again does.
  const again = merge(removed, account({ localWatchedMoviesByProfile: { p1: [603] }, itemChangesByProfile: { p1: { "wm:603": T + 2 } } }));
  assert.deepEqual(again.localWatchedMoviesByProfile.p1, [603]);
});

test("an account without stamps keeps the old replacement rule for old app versions", () => {
  const stored = account({ localWatchedMoviesByProfile: { p1: [1, 2] } });
  const result = merge(stored, account({ localWatchedMoviesByProfile: { p1: [2] } }));
  assert.deepEqual(result.localWatchedMoviesByProfile.p1, [2]);
  assert.equal(result.itemChangesByProfile, undefined);
});

test("likes and playlists from two devices are both kept, newest like first", () => {
  const song = (id) => ({ id, title: id });
  const stored = account({
    ...music({ favoriteTracks: [song("b"), song("old")], favoriteAlbums: [], playlists: [{ id: "l1", name: "Run", tracks: [song("b")] }] }),
    itemChangesByProfile: { p1: { "mt:b": T + 1, "mp:l1": T + 9 } }, fieldUpdatedAt: { "p:p1:musicCollectionsJson": T + 9 }
  });
  const incoming = account({
    ...music({ favoriteTracks: [song("a"), song("old")], favoriteAlbums: [], playlists: [{ id: "l1", name: "Run", tracks: [] }, { id: "l2", name: "Calm", tracks: [] }] }),
    itemChangesByProfile: { p1: { "mt:a": T + 5, "mp:l1": T + 2, "mp:l2": T + 3 } }, fieldUpdatedAt: { "p:p1:musicCollectionsJson": T + 5 }
  });
  const merged = collections(merge(stored, incoming));
  assert.deepEqual(merged.favoriteTracks.map((track) => track.id), ["a", "b", "old"]);
  assert.deepEqual(merged.playlists.map((list) => [list.id, list.tracks.length]), [["l1", 1], ["l2", 0]]);
});

test("an old app version that edited the likes later still decides, as before", () => {
  const stored = account({ ...music({ favoriteTracks: [{ id: "a" }, { id: "b" }] }),
    itemChangesByProfile: { p1: { "mt:a": T } }, fieldUpdatedAt: { "p:p1:musicCollectionsJson": T } });
  const unliked = merge(stored, account({ ...music({ favoriteTracks: [{ id: "b" }] }), fieldUpdatedAt: { "p:p1:musicCollectionsJson": T + 5 } }));
  assert.deepEqual(collections(unliked).favoriteTracks.map((track) => track.id), ["b"]);
  const behind = merge(stored, account({ ...music({ favoriteTracks: [{ id: "b" }] }), fieldUpdatedAt: { "p:p1:musicCollectionsJson": T - 5 } }));
  assert.deepEqual(collections(behind).favoriteTracks.map((track) => track.id), ["a", "b"]);
});

test("listening history from two devices adds up", () => {
  const taste = (artists, recent) => ({ profileSettingsById: { p1: { musicTasteJson: JSON.stringify({ artists, searches: [], recent }) } }, itemChangesByProfile: {} });
  const merged = merge(
    account({ ...taste([{ name: "Adele", plays: 4, lastPlayed: 10 }, { name: "Muse", plays: 1, lastPlayed: 30 }], [{ id: "m" }]), fieldUpdatedAt: { "p:p1:musicTasteJson": 30 } }),
    account({ ...taste([{ name: "adele", plays: 5, lastPlayed: 20 }], [{ id: "a" }]), fieldUpdatedAt: { "p:p1:musicTasteJson": 20 } })
  );
  const result = JSON.parse(merged.profileSettingsById.p1.musicTasteJson);
  assert.deepEqual(result.artists.map((artist) => [artist.name, artist.plays]), [["Muse", 1], ["adele", 5]]);
  assert.deepEqual(result.recent.map((track) => track.id), ["m", "a"]);
});

test("plugins: added on one device, removed on another, and untouched by a device without plugins", () => {
  const repo = (id) => ({ id, name: id, url: `https://x/${id}`, enabled: true });
  const scraper = (id, repositoryId) => ({ id, repositoryId, enabled: true });
  const stored = account({ pluginRepositories: [repo("r1"), repo("r2")], pluginScrapers: [scraper("s1", "r1"), scraper("s2", "r2")],
    itemChangesByProfile: { "*": { "pr:r1": T, "pr:r2": T } } });
  const added = merge(stored, account({ pluginRepositories: [repo("r3")], pluginScrapers: [scraper("s3", "r3")], itemChangesByProfile: { "*": { "pr:r3": T + 1 } } }));
  assert.deepEqual(added.pluginRepositories.map((item) => item.id).sort(), ["r1", "r2", "r3"]);
  const removed = merge(stored, account({ pluginRepositories: [], pluginScrapers: [], itemChangesByProfile: { "*": { "pr:r1": -(T + 1), "pr:r2": -(T + 1) } } }));
  assert.deepEqual(removed.pluginRepositories, []);
  assert.deepEqual(removed.pluginScrapers, []);
  const without = merge(stored, account({ itemChangesByProfile: {} }));
  assert.equal(without.pluginRepositories.length, 2);
});

test("followed teams merge per team", () => {
  const follows = (list) => ({ profileSettingsById: { p1: { sportsFollowsJson: JSON.stringify(list) } } });
  const merged = merge(
    account({ ...follows([{ kind: "team", name: "Ajax" }]), itemChangesByProfile: { p1: { "sf:team:ajax": T } } }),
    account({ ...follows([{ kind: "team", name: "PSV" }]), itemChangesByProfile: { p1: { "sf:team:psv": T + 1 } }, fieldUpdatedAt: { "p:p1:sportsFollowsJson": T + 1 } })
  );
  assert.deepEqual(JSON.parse(merged.profileSettingsById.p1.sportsFollowsJson).map((follow) => follow.name).sort(), ["Ajax", "PSV"]);
});

test("live TV subtitle settings, Premium translation and guide choices keep the newest edit", () => {
  const stored = account({ subtitleAiPremium: true, liveAiSubsEnabled: true, iptvByProfile: { p1: { startLastChannel: true, guideOffsets: { a: 60 } } },
    fieldUpdatedAt: { "g:subtitleAiPremium": 9, "g:liveAiSubsEnabled": 9, "i:p1:startLastChannel": 9, "i:p1:guideOffsets": 9 } });
  const merged = merge(stored, account({ subtitleAiPremium: false, liveAiSubsEnabled: false, iptvByProfile: { p1: { startLastChannel: false } }, fieldUpdatedAt: {} }));
  assert.equal(merged.subtitleAiPremium, true);
  assert.equal(merged.liveAiSubsEnabled, true);
  assert.deepEqual(merged.iptvByProfile.p1, { startLastChannel: true, guideOffsets: { a: 60 } });
});

test("stamps: the newest per item, a removal on a tie, and old ones are let go", () => {
  const now = T;
  const day = 86_400_000;
  assert.deepEqual(mergeStamps({ a: now - 5, b: now - 3, old: now - 200 * day }, { a: -(now - 5), b: -(now - 9), gone: -(now - 200 * day) }, now),
    { a: -(now - 5), b: now - 3, gone: -(now - 200 * day) });
});

test("a wrong device clock neither loses nor wins edits", () => {
  const now = 10_000_000;
  const stored = { fieldUpdatedAt: { "g:accentColor": 500 }, itemChangesByProfile: {} };
  const slow = correctClock(stored, { fieldUpdatedAt: { "g:accentColor": 500, "g:dnsProvider": 1_000_000 }, itemChangesByProfile: { p1: { "wm:1": -1_000_000 } } }, 1_000_000, now);
  assert.deepEqual(slow.fieldUpdatedAt, { "g:accentColor": 500, "g:dnsProvider": now });
  assert.deepEqual(slow.itemChangesByProfile, { p1: { "wm:1": -now } });
  const fast = correctClock(stored, { fieldUpdatedAt: { "g:dnsProvider": now * 5 } }, undefined, now);
  assert.equal(fast.fieldUpdatedAt["g:dnsProvider"], now);
});

test("an edit on top of a stored time ahead of the clock is newer than it", () => {
  const now = 10_000_000;
  const stored = { fieldUpdatedAt: { ahead: now + 20_000, past: 9_000_000 } };
  const stamps = (fieldUpdatedAt, clientNow) => correctClock(stored, { fieldUpdatedAt }, clientNow, now).fieldUpdatedAt;
  // Also after several edits before one upload, and from a device whose own clock is wrong.
  assert.deepEqual(stamps({ ahead: now + 20_001 }, now), { ahead: now + 20_001 });
  assert.deepEqual(stamps({ ahead: now + 20_007 }, now), { ahead: now + 20_001 });
  assert.deepEqual(stamps({ past: 9_000_001 }, now * 2), { past: 9_000_001 });
  // Without knowing the stored time it stays an ordinary edit.
  assert.deepEqual(stamps({ ahead: now - 5 }, now), { ahead: now - 5 });
});

test("a save without news is recognised, whatever its save time", () => {
  const snapshot = { updatedAt: new Date().toISOString(), payload: { updatedAt: 1, accentColor: "Red", profiles: [{ id: "p1" }] } };
  assert.equal(savesNothingNew(snapshot, { profiles: [{ id: "p1", pin: undefined }], accentColor: "Red", updatedAt: 9, userId: "u" }), true);
  assert.equal(savesNothingNew(snapshot, { profiles: [{ id: "p1" }], accentColor: "Blue", updatedAt: 9 }), false);
  assert.equal(savesNothingNew({ ...snapshot, updatedAt: "2020-01-01T00:00:00Z" }, snapshot.payload), false);
});

test("merging is stable: saving the merged document again changes nothing", () => {
  const stored = account({ ...music({ favoriteTracks: [{ id: "a" }] }), localWatchedMoviesByProfile: { p1: [1] }, itemChangesByProfile: { p1: { "mt:a": T, "wm:1": T } } });
  const once = merge(stored, account({ ...music({ favoriteTracks: [{ id: "b" }] }), localWatchedMoviesByProfile: { p1: [2] }, itemChangesByProfile: { p1: { "mt:b": T + 1, "wm:2": T + 1 } } }));
  assert.deepEqual(merge(once, JSON.parse(JSON.stringify(once))), once);
  assert.deepEqual(mergeItemChanges(once, once, once), once);
});
