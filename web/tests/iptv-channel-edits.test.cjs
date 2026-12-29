// The user's own channel names and folders (iptvByProfile.channelNames / channelFolders, Android's IptvChannelEdits).
const test = require('node:test');
const assert = require('node:assert/strict');
const { load, storage } = require('./load.cjs');

const plain = (value) => JSON.parse(JSON.stringify(value));
const eq = (actual, expected, message) => assert.deepEqual(plain(actual), plain(expected), message);
const edits = load('lib/iptvChannelEdits.ts');
const guide = load('lib/iptvGuide.ts');
const portals = load('lib/stalkerPortals.ts');
const cloud = load('lib/cloud.ts', { './config': { config: {}, hasNetlifyBackendUrl: () => true }, './homeserver': {}, './http': {}, './mediaImages': {},
  './iptv': load('lib/iptv.ts', { './http': {}, './storage': storage() }) });

const one = { id: 'list_1:11', cloudId: 'list_1:epg|one', syncAliases: ['list_1:epg|one', 'list_1:one.m3u8'], name: 'NL | One HD', group: 'NL', streamUrl: '' };
const two = { id: 'list_2:22', name: 'Two', group: 'UK', streamUrl: '' };
const three = { id: 'list_2:33', name: 'Three', group: 'UK', streamUrl: '' };

test('a renamed channel shows the own name everywhere and keeps the playlist name for matching', () => {
  const names = edits.withChannelName({ 'list_1:one.m3u8': 'Old alias' }, one, '  My   One ');
  eq(names, { 'list_1:epg|one': 'My One' }, 'saved under the id the TV uses, without a second entry');
  const list = [one, two];
  const named = edits.applyChannelNames(list, names);
  eq([named[0].name, named[0].listName, named[1]], ['My One', 'NL | One HD', two]);
  assert.equal(edits.channelListName(named[0]), 'NL | One HD');
  // Renaming the shown (already renamed) channel still knows the playlist's name.
  eq(edits.withChannelName(names, named[0], 'NL | One HD'), {});
  eq(edits.withChannelName(names, named[0], ' '), {});
  assert.equal(edits.applyChannelNames(list, {}), list, 'no names: the same list');
  assert.equal(edits.applyChannelNames(list, { 'gone:1': 'x' }), list);
  // The TV may have saved it under another id of the same channel.
  assert.equal(edits.applyChannelNames([one], { 'list_1:one.m3u8': 'Alias' })[0].name, 'Alias');
  assert.ok(guide.channelMatchesQuery(named[0], 'my one'));
  assert.ok(guide.channelMatchesQuery(named[0], 'one hd'), 'search still finds the playlist name');
});

test('folders hold channels of several lists, in order, and one press moves one visible row', () => {
  let folders = edits.withNewFolder([], 'f1', ' Kids ', one);
  folders = edits.withChannelInFolder(folders, 'f1', two, true);
  folders = edits.withChannelInFolder(folders, 'f1', two, true);
  eq(folders, [{ id: 'f1', name: 'Kids', channels: ['list_1:epg|one', 'list_2:22'] }]);
  assert.ok(edits.isInFolder(folders[0], one));
  folders = [{ ...folders[0], channels: ['list_1:one.m3u8', 'list_9:gone', 'list_2:22'] }];
  eq(edits.withChannelMoved(folders, 'f1', two, -1, [one, two])[0].channels, ['list_2:22', 'list_1:one.m3u8', 'list_9:gone']);
  eq(edits.withChannelMoved(folders, 'f1', two, 1, [one, two]), folders);
  eq(edits.withChannelInFolder(folders, 'f1', one, false)[0].channels, ['list_9:gone', 'list_2:22']);
  folders = edits.withNewFolder(folders, 'f2', 'News');
  eq(edits.withFolderMoved(folders, 'f2', -1).map((folder) => folder.id), ['f2', 'f1']);
  eq(edits.withFolderMoved(folders, 'f2', 1), folders);
  assert.equal(edits.withFolderName(folders, 'f2', 'Sport')[1].name, 'Sport');
  assert.equal(edits.withFolderName(folders, 'f2', '  '), folders);
  assert.equal(edits.withNewFolder(folders, 'f3', ''), folders);
});

test('a folder numbers its channels 1, 2, 3 unless it keeps the numbers of the lists', () => {
  const list = [{ ...two, number: '110' }, { ...one, number: '45' }];
  eq(edits.numberedInFolder({ id: 'f', name: 'F', channels: [] }, list).map((channel) => [channel.id, channel.number]), [['list_2:22', '1'], ['list_1:11', '2']]);
  assert.equal(edits.numberedInFolder({ id: 'f', name: 'F', channels: [], listNumbers: true }, list), list);
  // The choice is made in the app; the web keeps it.
  const saved = [{ id: 'f', name: 'F', channels: ['x'], listNumbers: true }];
  eq(edits.normalizeChannelFolders(saved), saved);
  eq(edits.normalizeChannelFolders([{ ...saved[0], listNumbers: false }]), [{ id: 'f', name: 'F', channels: ['x'] }]);
});

test('what the cloud holds is cleaned like on Android', () => {
  eq(edits.normalizeChannelNames({ ' a:1 ': '  A   b ', 'b:1': ' ', '': 'x', 'c:1': 5, 'd:1': 'x'.repeat(100) }), { 'a:1': 'A b', 'd:1': 'x'.repeat(80) });
  eq(edits.normalizeChannelNames(null), {});
  eq(edits.normalizeChannelFolders([null, { id: 'f', name: ' A ', channels: ['x', ' x ', '', 3] }, { id: 'f', name: 'Twin' }, { id: 'g', name: ' ' }, { id: 'h', name: 'H' }]),
    [{ id: 'f', name: 'A', channels: ['x'] }, { id: 'h', name: 'H', channels: [] }]);
  assert.equal(edits.normalizeChannelFolders(Array.from({ length: 120 }, (_, i) => ({ id: `${i}`, name: 'x' }))).length, 100);
  const migrated = portals.migrateIptvCloudState({ channelNames: { 'stalker:5': 'Old', 'stalker:stalker1:6': 'New', 'stalker:6': 'Stale' }, channelFolders: [{ id: 'f', name: 'F', channels: ['stalker:5', 'list_1:1'] }] }, []);
  eq(migrated.channelNames, { 'stalker:stalker1:5': 'Old', 'stalker:stalker1:6': 'New' });
  eq(migrated.channelFolders[0].channels, ['stalker:stalker1:5', 'list_1:1']);
});

const settings = (patch) => ({ iptvPlaylists: [], favoriteChannelIds: [], favoriteGroupIds: [], hiddenGroupIds: [], groupOrder: [], iptvStalkerUrl: '', iptvStalkerMac: '', ...patch });
test('edits on the web merge with what the TV changed meanwhile', () => {
  const folder = (id, name, ...channels) => ({ id, name, channels });
  const before = settings({ iptvChannelNames: { a: 'A', b: 'B' }, iptvChannelFolders: [folder('f1', 'One', 'a', 'b'), folder('f2', 'Two', 'c')] });
  // The TV named c, added d to folder one, renamed folder two and made a third.
  const tv = { channelNames: { a: 'A', b: 'B', c: 'C' }, channelFolders: [folder('f1', 'One', 'a', 'b', 'd'), folder('f2', 'Deux', 'c'), folder('f3', 'Three')] };
  const web = settings({ iptvChannelNames: { a: 'Aa' }, iptvChannelFolders: [folder('f1', 'First', 'b'), folder('f2', 'Two', 'c', 'e')] });
  const merged = cloud.mergeIptvSettings(tv, web, before);
  eq(merged.channelNames, { a: 'Aa', c: 'C' });
  eq(merged.channelFolders, [folder('f1', 'First', 'b', 'd'), folder('f2', 'Deux', 'c', 'e'), folder('f3', 'Three')]);
  // A folder deleted here is gone, one deleted on the TV does not come back.
  eq(cloud.mergeIptvSettings({ channelFolders: [folder('f2', 'Two', 'c')] }, settings({ iptvChannelFolders: [folder('f1', 'One', 'a', 'b')] }), before).channelFolders, []);
  // Settings that never read the lists leave them alone.
  eq(cloud.mergeIptvSettings(tv, settings({ hiddenGroupIds: ['x|y'] }), settings({})).channelFolders, tv.channelFolders);
  // Nothing changed here: the TV's version stays as it is.
  eq(cloud.mergeIptvSettings(tv, before, before).channelFolders, tv.channelFolders);
});
