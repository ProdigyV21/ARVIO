const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const esbuild = require('esbuild');

const root = path.join(__dirname, '..');
const load = (contents) => {
  const { outputFiles } = esbuild.buildSync({ stdin: { contents, resolveDir: root, loader: 'ts' }, bundle: true, write: false, format: 'cjs', platform: 'node', tsconfig: path.join(root, 'tsconfig.json') });
  const module = { exports: {} };
  new Function('module', 'exports', 'require', outputFiles[0].text)(module, module.exports, require);
  return module.exports;
};
const { guardingProfile, needsParent, isGuarded, createPinAttempts, chooseFrame, withKidsStarterRows, PICTURE_GROUPS, pictureBase, glowOf, minimumAge } = load(`
  export * from "./lib/parentGate"; export * from "./lib/pinAttempts"; export * from "./lib/profileChoose";
  export * from "./lib/kidsStarterRows"; export * from "./lib/avatars"; export { minimumAge } from "./lib/kids";
`);

const kid = { id: 'kid', name: 'Kid', isKidsProfile: true, kidsAgeLevel: 'OLDER_KIDS', parentPin: 'p' };
const little = { ...kid, id: 'little', kidsAgeLevel: 'LITTLE_KIDS' };
const teen = { ...kid, id: 'teen', kidsAgeLevel: 'TEENS' };
const adult = { id: 'adult', name: 'Adult', isKidsProfile: false };

test('a kids profile only gets out with the parent PIN', () => {
  const all = [kid, little, teen, adult];
  assert.equal(guardingProfile(all, 'kid').id, 'kid');
  assert.equal(guardingProfile(all, 'adult'), null);
  assert.equal(guardingProfile(all, null), null);
  assert.equal(isGuarded({ ...kid, parentPin: null }), false, 'without a parent PIN there is nothing to ask');
  assert.equal(needsParent(kid, adult), true);
  assert.equal(needsParent(kid, teen), true);
  assert.equal(needsParent(kid, little), false, 'a stricter profile is no way out');
  assert.equal(needsParent(kid, kid), false);
  assert.equal(needsParent(kid, { ...adult, isLocked: true, pin: 'x' }), false, 'its own PIN already keeps a child out');
  assert.equal(needsParent(null, adult), false);
});

test('the PIN pad waits after five wrong PINs, longer each time, also after a reload', async () => {
  let time = 1_000_000, saved = null;
  const make = () => createPinAttempts(() => time, () => saved, (state) => { saved = JSON.parse(JSON.stringify(state)); }, async (pin, stored) => `h${pin}` === stored);
  let pad = make();
  for (let i = 0; i < 4; i++) assert.equal(await pad.check('0000', 'h1234'), false);
  assert.equal(pad.secondsLeft(), 0);
  await pad.check('0000', 'h1234');
  assert.equal(pad.secondsLeft(), 30);
  pad = make();
  assert.equal(await pad.check('1234', 'h1234'), false, 'not even the right one while it waits');
  time += 30_000;
  for (let i = 0; i < 5; i++) await pad.check('0000', 'h1234');
  assert.equal(pad.secondsLeft(), 60);
  time += 60_000;
  assert.equal(await pad.check('1234', 'h1234'), true);
  assert.deepEqual(saved.wrong, {});
  assert.equal(await pad.checkLonger('12345', 'h12345'), true, 'older PINs have five digits');
});

test('the choose animation starts on the tile, ends on the menu and passes the middle', () => {
  const stage = { from: { x: 200, y: 400, size: 160, corner: 35 }, middle: { x: 640, y: 350, size: 300 }, kids: false, target: { x: 60, y: 40, size: 44 } };
  const start = chooseFrame(stage, 0, 0);
  assert.deepEqual([start.x, start.y, start.size, start.corner, start.dark, start.ring], [200, 400, 160, 35, 0, 0]);
  const middle = chooseFrame(stage, 640, 0);
  assert.deepEqual([middle.x, middle.y, middle.size, middle.corner, middle.dark, middle.ring], [640, 350, 300, 150, 1, 1]);
  const end = chooseFrame(stage, 640, 540);
  assert.deepEqual([end.x, end.y, end.size, end.corner, end.dark, end.light], [60, 40, 44, 22, 0, 0]);
  assert.equal(chooseFrame({ ...stage, target: null }, 640, 540).picture, 0, 'without a place in the menu it fades');
});

test('the pictures are the ones of the Android app, each with a file', () => {
  const kotlin = fs.readFileSync(path.join(root, '../app/src/main/kotlin/com/arflix/tv/ui/components/ProfilePictures.kt'), 'utf8');
  const android = [...kotlin.matchAll(/(\d+) to ProfilePicture\(R\.drawable\.avatar_(\d+), 0xFF([0-9A-F]{6}), 0xFF([0-9A-F]{6})\)/g)];
  assert.equal(android.length, 48);
  for (const [, id, file, base, glow] of android) {
    assert.equal(id, file);
    assert.equal(pictureBase(Number(id)), `#${base.toLowerCase()}`);
    assert.equal(glowOf({ avatarId: Number(id), avatarColor: 0 }), `#${glow.toLowerCase()}`);
    assert.ok(fs.existsSync(path.join(root, `public/avatars/avatar_${id}.webp`)), id);
  }
  assert.deepEqual(PICTURE_GROUPS.flatMap((group) => [...group.ids]).sort((a, b) => a - b), android.map(([, id]) => Number(id)).sort((a, b) => a - b));
});

test('ratings that mean "all ages" in one country and adults in another', () => {
  assert.equal(minimumAge('T', 'IT'), 0);
  assert.equal(minimumAge('Btl', 'SE'), 0);
  assert.equal(minimumAge('A', 'DK'), 0);
  assert.equal(minimumAge('A', 'IN'), 18);
});

test('a kids profile gets its starter rows once, next to what is there', () => {
  const own = [{ id: 'mine', name: 'Mine', sourceType: 'mdblist', enabled: true }];
  const rows = withKidsStarterRows(own, (name) => `t:${name}`);
  assert.deepEqual(rows.map((row) => row.id), ['mine', 'kids_movies', 'kids_shows', 'kids_animated', 'kids_family_shows']);
  assert.equal(rows[1].name, 't:Movies for Kids');
  assert.equal(rows[2].sourceRef, 'tmdb:genre:10762:tv');
  assert.equal(withKidsStarterRows(rows, (name) => name), rows);
});

test('settings of a kids profile and its first rows are wired in the shell', () => {
  const shell = fs.readFileSync(path.join(root, 'components/shell/AppShell.tsx'), 'utf8');
  for (const screen of ['AddonsScreen', 'SettingsScreen']) assert.match(shell, new RegExp(`<ParentGate [^>]*><${screen} /></ParentGate>`));
  assert.match(shell, /kidsProfile && <KidsStarterRows \/>/);
});
