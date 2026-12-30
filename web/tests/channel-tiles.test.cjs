const test = require('node:test');
const assert = require('node:assert/strict');
const { load } = require('./load.cjs');

const { programAt, tileColumns, tileRows } = load('lib/channelTiles.ts');
const channels = (count, prefix) => Array.from({ length: count }, (_, index) => ({ id: `${prefix}${index}`, name: `${prefix}${index}` }));
const shape = (rows) => Array.from(rows, (row) => `${row.key}|${row.first ? 'title' : ''}|${row.channels.length}|${row.more}`);

test('two tiles beside each other on a phone, more on a wide screen', () => {
  assert.equal(tileColumns(288), 2);
  assert.equal(tileColumns(358), 2);
  assert.ok(tileColumns(1066) >= 5);
  assert.equal(tileColumns(9000), 10);
});

test('a category shows its first channels and a tile for the rest', () => {
  assert.deepEqual(shape(tileRows([
    { id: 'favorites', title: 'Favorites', openable: true, rows: 2, channels: channels(4, 'f') },
    { id: 'empty', title: 'Empty', openable: true, channels: [] },
    { id: 'nl', title: 'NL', openable: true, channels: channels(24, 'n') },
    { id: 'uk', title: 'UK', openable: true, channels: channels(5, 'u') }
  ], 5)), ['favorites:0|title|4|0', 'nl:0|title|4|20', 'uk:0|title|5|0']);
});

test('a phone gets two rows per category', () => {
  assert.deepEqual(shape(tileRows([{ id: 'nl', title: 'NL', openable: true, channels: channels(24, 'n') }], 2)), ['nl:0|title|2|0', 'nl:2||1|21']);
});

test('an opened category shows every channel', () => {
  const rows = tileRows([{ id: 'nl', title: '', channels: channels(12, 'n') }], 5);
  assert.deepEqual(shape(rows), ['nl:0|title|5|0', 'nl:5||5|0', 'nl:10||2|0']);
});

test('what is on follows the clock, not the moment the guide was loaded', () => {
  const program = (title, from, until) => ({ title, startUtcMillis: from, endUtcMillis: until });
  const guide = { now: program('A', 0, 10), next: program('B', 10, 20), upcoming: [program('B', 10, 20), program('C', 20, 30)] };
  assert.equal(programAt(guide, 5).title, 'A');
  assert.equal(programAt(guide, 10).title, 'B');
  assert.equal(programAt(guide, 25).title, 'C');
  assert.equal(programAt(guide, 40), undefined);
  assert.equal(programAt(undefined, 5), undefined);
});
