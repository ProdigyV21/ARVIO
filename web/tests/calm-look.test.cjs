// The calmer look: the top bar that leaves on scroll down, short card dates and
// the seven-entry Settings menu.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { load } = require('./load.cjs');

const { navRevealAt, nextNavReveal } = load('lib/navReveal.ts');
const { formatCardDate } = load('lib/mediaFormat.ts');
const { SETTINGS_INDEX } = load('components/settings/settingsIndex.ts');
const read = (file) => fs.readFileSync(path.join(__dirname, '..', file), 'utf8');

const scroll = (...ys) => ys.reduce(nextNavReveal, navRevealAt(0)).hidden;

test('the top bar leaves on the way down and returns on the way up', () => {
  assert.equal(scroll(40, 79), false, 'still at the top');
  assert.equal(scroll(60, 100, 200), true);
  assert.equal(scroll(60, 100, 200, 190), true, 'a small wobble does not bring it back');
  assert.equal(scroll(60, 100, 200, 190, 170), false);
  assert.equal(scroll(60, 100, 600, 500, 505), false, 'nor does a small wobble hide it');
  assert.equal(scroll(60, 100, 600, 0), false);
});

test('cards show the year, or the day for a title that is still to come', () => {
  const now = new Date('2026-12-30T12:00:00');
  assert.equal(formatCardDate('2024-02-27', 'en-GB', now), '2024');
  assert.equal(formatCardDate('2026-12-31', 'en-GB', now), '31 Dec');
  assert.equal(formatCardDate('2027-03-01', 'en-GB', now), '1 Mar 2027');
  assert.equal(formatCardDate('2025-02-03T10:00:00.000Z', 'en-GB', now), '2025');
  assert.equal(formatCardDate('', 'en-GB', now), '');
});

test('Settings has the seven entries of the TV app and every page sits in one of them', () => {
  const list = read('components/settings/sectionList.ts');
  const groups = [...list.matchAll(/\{ id: "(\w+)", label: "[^"]+", icon:/g)].map((m) => m[1]);
  assert.deepEqual(groups, ['accounts', 'sources', 'home', 'playback', 'language', 'interface', 'system']);
  const pages = [...list.matchAll(/\{ id: "(\w+)", group: "(\w+)"/g)];
  for (const [, id, group] of pages) assert.ok(groups.includes(group), `${id} in ${group}`);
  for (const group of groups) assert.ok(pages.some((page) => page[2] === group), `${group} has a page`);
  const screen = read('components/settings/SettingsScreen.tsx');
  for (const [, id] of pages) assert.ok(screen.includes(`case "${id}":`), `${id} is rendered`);
  for (const entry of SETTINGS_INDEX) assert.ok(pages.some((page) => page[1] === entry.section), `search result ${entry.label}`);
});
