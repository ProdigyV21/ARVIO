const test = require('node:test');
const assert = require('node:assert/strict');
const { load } = require('./load.cjs');

const guide = load('lib/publicGuide.ts');
const { PublicGuideReader, guideFileFor, homeGuideFile, publicGuideKey } = guide;
const plain = (value) => JSON.parse(JSON.stringify(value));

test('the country comes from the channel, then its category, then the user', () => {
  assert.equal(guideFileFor('NL| NPO 1 HD', '', undefined), 'NL1');
  assert.equal(guideFileFor('UK: BBC One', 'Entertainment', 'NL1'), 'UK1');
  assert.equal(guideFileFor('[DE] ZDF', '', 'NL1'), 'DE1');
  assert.equal(guideFileFor('NL - SBS6', '', undefined), 'NL1');
  assert.equal(guideFileFor('Star Sports', 'IN| Cricket', 'NL1'), 'IN1');
  assert.equal(guideFileFor('TRT 1', 'Turkish Channels', 'NL1'), 'TR1');
  assert.equal(guideFileFor('MBC 1', 'AR: Arabic', 'NL1'), 'AE1');
  assert.equal(guideFileFor('Some channel', 'Movies', 'NL1'), 'NL1');
  assert.equal(guideFileFor('Some channel', 'Movies', undefined), undefined);
  // A word inside another word is no country.
  assert.equal(guideFileFor('Some channel', 'Indiana Jones 24/7', 'NL1'), 'NL1');
});

test('the clock says where the user is, the language only when the clock does not', () => {
  assert.equal(homeGuideFile('Europe/Amsterdam', ['en-US']), 'NL1');
  assert.equal(homeGuideFile('UTC', ['en', 'fr-FR']), 'FR1');
  assert.equal(homeGuideFile('America/Argentina/Buenos_Aires', []), 'AR1');
  assert.equal(homeGuideFile('UTC', ['en']), undefined);
});

test('a channel and its guide entry get the same key', () => {
  for (const [channel, entry] of [
    ['NL| NPO 1 FHD', 'NPO 1'], ['NL| SBS6 HD', 'SBS 6'], ['UK| Sky Sports F1 UHD', 'SkySp F1 HD'], ['UK: Sky Sports Football', 'SkySp Fball HD'],
    ['UK| Sky Sports Main Event', 'SkySp MainEv HD'], ['NL| ESPN 2 [4K]', 'ESPN 2'], ['NL| RTL 4 50fps', 'RTL 4']
  ]) assert.equal(publicGuideKey(channel), publicGuideKey(entry), `${channel} / ${entry}`);
  assert.notEqual(publicGuideKey('ESPN 1'), publicGuideKey('ESPN 2'));
});

const at = (ms) => new Date(ms).toISOString().replace(/[-:T]/g, '').slice(0, 14) + ' +0000';
const NOW = Date.UTC(2026, 11, 30, 12);
const HOUR = 3_600_000;
const programme = (channel, from, hours, title) => `<programme start="${at(NOW + from * HOUR)}" stop="${at(NOW + (from + hours) * HOUR)}" channel="${channel}"><title lang="nl">${title}</title><desc>Over ${title}</desc></programme>`;

function read(xml, size) {
  const reader = new PublicGuideReader(NOW, 'nl');
  for (let i = 0; i < xml.length; i += size) reader.read(xml.slice(i, i + size));
  return reader;
}

test('reads a guide in pieces of any size and keeps two days', () => {
  const xml = `<?xml version="1.0"?><tv><channel id="NPO.1.nl"><display-name>NPO 1</display-name></channel><channel id="ESPN.nl"><display-name>ESPN</display-name></channel>
    ${programme('NPO.1.nl', -30, 1, 'Gisteren')}${programme('NPO.1.nl', -1, 2, 'Tom &amp; Jerry')}${programme('NPO.1.nl', 1, 1, 'Straks')}${programme('NPO.1.nl', 90, 1, 'Later')}
    ${programme('ESPN.nl', 0, 3, 'Voetbal')}</tv>`;
  for (const size of [7, 100, 1e6]) {
    const reader = read(xml, size);
    assert.deepEqual(plain(reader.programsFor('npo1')).map((program) => program.title), ['Tom & Jerry', 'Straks'], `pieces of ${size}`);
    // "ESPN 1" is "ESPN" in this guide.
    assert.equal(reader.programsFor(publicGuideKey('NL| ESPN 1 HD'))[0].title, 'Voetbal');
    assert.equal(reader.programsFor(publicGuideKey('NL| ESPN 2 HD')).length, 0);
    assert.equal(reader.hasPrograms, true);
  }
});

test('two guide channels with one name are not mixed: the fuller one wins', () => {
  const xml = `<tv><channel id="a.uk"><display-name>BBC One Lon</display-name></channel><channel id="b.uk"><display-name>BBC One Lon HD</display-name></channel>
    ${programme('a.uk', 0, 1, 'A')}${programme('b.uk', 0, 1, 'B')}${programme('b.uk', 1, 1, 'B2')}</tv>`;
  assert.deepEqual(plain(read(xml, 50).programsFor(publicGuideKey('UK| BBC One FHD'))).map((program) => program.title), ['B', 'B2']);
});

test('an error page is not a guide', () => {
  assert.equal(read('<html><body>Not found</body></html>', 10).hasPrograms, false);
});

const channel = (name, group = '') => ({ id: name, name, group });

test('only a handful of countries is downloaded, the own country always', () => {
  const channels = ['UK| A', 'DE| B', 'FR| C', 'ES| D', 'IT| E', 'PL| F', 'TR| G', 'NL| H', 'UK| I'].map((name) => channel(name));
  const plan = guide.planGuideFiles(channels, 'NL1', new Set());
  assert.deepEqual([...plan.keys()], ['UK1', 'DE1', 'FR1', 'ES1', 'IT1', 'NL1']);
  assert.equal(plan.get('UK1').length, 2);
  // Files asked for earlier stay allowed, new ones no longer fit.
  assert.deepEqual([...guide.planGuideFiles([channel('TR| G'), channel('UK| A')], 'NL1', new Set(['NL1', 'UK1', 'DE1', 'FR1', 'ES1', 'IT1'])).keys()], ['UK1']);
  // Data saver: the own country only.
  assert.deepEqual([...guide.planGuideFiles(channels, 'NL1', new Set(), true).keys()], ['NL1']);
});

test('channels are found under the names the real files use', () => {
  const ids = ['Veronica./.Disney.Jr..nl', 'ESPN.nl', 'Ziggo.Sport.1.nl', 'SBS6.nl', 'Discovery.nl', 'HISTORY.nl', 'ID.nl', 'National.Geographic.WILD.nl', 'NPO.Politiek.en.Nieuws.nl',
    'BBC.One.Lon.HD.uk', 'SkySpMainEvHD.uk', 'SkySp.PL.HD.uk', 'SkySp.ActionHD.uk', 'SkySp.News.HD.uk', 'TNT.Sports.1.HD.uk', 'SkyPremiereHD.uk', 'Sky.Comedy.HD.uk', 'ITV1+1.uk', 'ITV1.HD.uk'];
  const reader = read(`<tv>${ids.map((id) => `<channel id="${id}"><display-name>${id.slice(0, -3).replace(/\./g, ' ')}</display-name></channel>${programme(id, 0, 1, id)}`).join('')}</tv>`, 200);
  const found = (name) => reader.programsFor(publicGuideKey(name))[0]?.title;
  for (const [name, id] of [
    ['NL| Veronica FHD', ids[0]], ['NL| Disney Jr. HD', ids[0]], ['NL| ESPN 1 HD', ids[1]], ['NL| Ziggo Sport 4K', ids[2]], ['NL| SBS 6 HD', ids[3]], ['NL| Discovery Channel', ids[4]],
    ['NL| History Channel HD', ids[5]], ['NL| Investigation Discovery', ids[6]], ['NL| Nat Geo Wild', ids[7]], ['UK| BBC One HD', ids[9]], ['UK| Sky Sports Main Event FHD', ids[10]],
    ['UK| Sky Sports Premier League', ids[11]], ['UK| Sky Sports Action', ids[12]], ['UK| Sky Sports News', ids[13]], ['UK| TNT Sports 1 4K', ids[14]], ['UK| Sky Cinema Premiere', ids[15]],
    ['UK| ITV1+1', ids[17]], ['UK| ITV 1 HD', ids[18]], ['UK| ITV2', undefined], ['UK| Sky Cinema Comedy', undefined], ['NL| ESPN 3', undefined]
  ]) assert.equal(found(name), id, name);
});
