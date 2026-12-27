const test = require('node:test');
const assert = require('node:assert/strict');
const { load } = require('./load.cjs');
const { mergeItemChanges } = require('../../netlify-auth-site/netlify/functions/_item-changes.js');

const web = load('lib/itemChanges.ts');
const plain = (value) => JSON.parse(JSON.stringify(value));
const track = (id, title = id) => ({ id, title });

test('additions, edits and removals each get a stamp, unchanged items none', () => {
  const before = { favoriteTracks: [track('a'), track('b')], favoriteAlbums: [], playlists: [{ id: 'p', name: 'Old', tracks: [] }] };
  const after = { favoriteTracks: [track('c'), track('a')], favoriteAlbums: [], playlists: [{ id: 'p', name: 'New', tracks: [] }] };
  assert.deepEqual(plain(web.itemChangesBetween(before, after, web.MUSIC_COLLECTION_LISTS, 50)), { 'mt:c': 50, 'mt:b': -50, 'mp:p': 50 });
});

test('a browser that is behind only brings its own change into the account', () => {
  const stored = { favoriteTracks: [track('phone'), track('a')], playlists: [{ id: 'p', name: 'Renamed on the TV', tracks: [] }], pins: [{ type: 'ARTIST', id: '1' }] };
  const seenHere = { favoriteTracks: [track('a'), track('gone')], favoriteAlbums: [], playlists: [{ id: 'p', name: 'Old', tracks: [] }] };
  const local = { ...seenHere, favoriteTracks: [track('web'), ...seenHere.favoriteTracks] };
  const changes = web.itemChangesBetween(seenHere, local, web.MUSIC_COLLECTION_LISTS, 50);
  const merged = plain(web.withItemChanges(stored, local, changes, web.MUSIC_COLLECTION_LISTS));
  assert.deepEqual(merged.favoriteTracks.map((t) => t.id), ['web', 'phone', 'a']);
  assert.equal(merged.playlists[0].name, 'Renamed on the TV');
  assert.deepEqual(merged.pins, [{ type: 'ARTIST', id: '1' }]);
});

test('a removal here survives the server merge with a copy that still has the item', () => {
  const now = Date.now();
  const stored = { profiles: [{ id: 'p1' }], localWatchedMoviesByProfile: { p1: [1, 2] }, itemChangesByProfile: { p1: { 'wm:1': now - 5000 } } };
  const upload = structuredClone(stored);
  upload.localWatchedMoviesByProfile.p1 = [2];
  web.recordItemChanges(upload, 'p1', { [web.watchedMovieChangeKey(1)]: -now });
  assert.deepEqual(mergeItemChanges(stored, upload, upload, now).localWatchedMoviesByProfile.p1, [2]);
});

test('the keys are the ones the server uses', () => {
  const now = Date.now();
  const follows = [{ kind: 'team', name: ' Ajax ' }];
  const addon = [{ baseUrl: 'https://a.example' }];
  const settings = (f, a) => ({ p1: { sportsFollowsJson: JSON.stringify(f), musicAddonsJson: JSON.stringify(a) } });
  const stored = { profiles: [{ id: 'p1' }], profileSettingsById: settings(follows, addon), itemChangesByProfile: { p1: {} } };
  const upload = { profiles: [{ id: 'p1' }], profileSettingsById: settings([], []) };
  web.recordItemChanges(upload, 'p1', {
    ...web.itemChangesBetween(follows, [], web.SPORTS_FOLLOW_LISTS, now),
    ...web.itemChangesBetween(addon, [], web.MUSIC_ADDON_LISTS, now)
  });
  const merged = mergeItemChanges(stored, upload, upload, now).profileSettingsById.p1;
  assert.equal(merged.sportsFollowsJson, '[]');
  assert.equal(merged.musicAddonsJson, '[]');
});

test('stamping creates the field, so the server knows this upload has stamps', () => {
  const root = {};
  web.recordItemChanges(root, 'p1', {});
  assert.deepEqual(plain(root), { itemChangesByProfile: { p1: {} } });
});
