// The short source list: right resolution, no other films, a few varied picks.
const assert = require('node:assert/strict');
const { test } = require('node:test');
const { load } = require('./load.cjs');

const { releaseResolution } = load('lib/releaseName.ts');
const { markOtherTitles } = load('lib/sourceMatch.ts');
const rank = load('lib/sourceRank.ts', {
  './debrid': { isUncachedDebridStream: (stream) => /download/.test(stream.source), parseDebridStream: () => null },
  './connectionBudget': { exceedsConnection: () => false },
  './streamCompatibility': { audioDecodableForDevice: () => true, videoDecodableForDevice: () => true, isBrowserPlayableStream: () => true, isDirectPlayableStream: () => true,
    playbackPlan: (stream) => ({ route: stream.external ? 'vlc' : 'here', method: 'direct' }) }
});
const plain = (value) => JSON.parse(JSON.stringify(value));
let count = 0;
const file = (filename, extra = {}) => ({ source: 'Torrentio', addonName: 'Torrentio', addonId: 'torrentio', url: `https://cdn.example/${++count}`, sizeBytes: 1e9 * count, behaviorHints: { filename }, ...extra });
const names = (streams) => plain(streams.map((stream) => stream.behaviorHints.filename));

test('the resolution in numbers wins over the word 4K', () => {
  const expected = {
    'The.Matrix.1999.1080p.DS4K.WEBRip.x265.mkv': '1080p', 'The.Matrix.1999.1080p.UHD.BluRay.mkv': '1080p', 'Film 4K 1080p remaster': '1080p',
    'The.Matrix.1999.2160p.UHD.mkv': '4K', 'Torrentio\n4k': '4K', 'Film.UHD.BluRay.mkv': '4K', 'Film 4K 720 MB': '4K', 'Film [4K] HDR': '4K',
    'Film.DS4K.mkv': '', 'Film.720p.mkv': '720p', 'Film 700 MB': '', 'Film 4320p': '8K', 'DVDRip 480p': '480p', '': ''
  };
  for (const [name, resolution] of Object.entries(expected)) assert.equal(releaseResolution(name), resolution, name);
});

const MATRIX = { title: 'The Matrix', year: '1999', mediaType: 'movie' };
const verdicts = (item, files) => Object.fromEntries(markOtherTitles(item, files)[0].map((stream) => [stream.behaviorHints?.filename ?? stream.source, stream.titleMatch ?? 'ok']));

test('files of other films are recognised, unnamed sources are left alone', () => {
  assert.deepEqual(plain(verdicts(MATRIX, [
    file('The.Matrix.1999.1080p.BluRay.mkv'), file('Matrix (1999) 2160p.mkv'), file('The Matrix 2000 DVDRip.avi'), file('The.Matrix.Remastered.mkv'), file('the_matrix_1080p.mp4'),
    file('The.Matrix.Reloaded.2003.1080p.mkv'), file('Rifftrax- The.Matrix.mkv'), file('Matri-phony.mp4'), file('The Matrix Trailer.mp4'), { source: 'MovieBox 1080p', url: 'https://x/1' }
  ])), {
    'The.Matrix.1999.1080p.BluRay.mkv': 'ok', 'Matrix (1999) 2160p.mkv': 'ok', 'The Matrix 2000 DVDRip.avi': 'ok', 'The.Matrix.Remastered.mkv': 'ok', 'the_matrix_1080p.mp4': 'ok',
    'The.Matrix.Reloaded.2003.1080p.mkv': 'other', 'Rifftrax- The.Matrix.mkv': 'other', 'Matri-phony.mp4': 'unsure', 'The Matrix Trailer.mp4': 'other', 'MovieBox 1080p': 'ok'
  });
});

test('years in a title, translated titles, episodes and unknown years do not count against a file', () => {
  assert.equal(verdicts({ title: 'Blade Runner 2049', year: '2017', mediaType: 'movie' }, [file('Blade.Runner.2049.2017.1080p.mkv')])['Blade.Runner.2049.2017.1080p.mkv'], 'ok');
  assert.equal(verdicts({ title: 'Blade Runner 2049', year: '2017', mediaType: 'movie' }, [file('Blade.Runner.2049.1080p.mkv')])['Blade.Runner.2049.1080p.mkv'], 'ok');
  assert.equal(verdicts({ title: '1917', year: '2019', mediaType: 'movie' }, [file('1917.2019.1080p.mkv')])['1917.2019.1080p.mkv'], 'ok');
  const dutch = verdicts({ title: 'De Leeuwenkoning', year: '1994', mediaType: 'movie' }, [file('The.Lion.King.1994.1080p.mkv'), file('Lion King 1994.mkv'), file('De.Leeuwenkoning.1994.mkv')]);
  assert.deepEqual(new Set(Object.values(dutch)), new Set(['ok']), 'most releases carry the original title');
  assert.equal(verdicts({ title: 'Lost', year: '2004', mediaType: 'tv' }, [file('Other.Show.2010.S01E01.mkv')])['Other.Show.2010.S01E01.mkv'], 'ok');
  assert.equal(verdicts({ title: 'Film', mediaType: 'movie' }, [file('Film.2003.mkv')])['Film.2003.mkv'], 'ok');
  assert.equal(verdicts({ title: '千と千尋の神隠し', year: '2001', mediaType: 'movie' }, [file('千と千尋の神隠し.2001.mkv')])['千と千尋の神隠し.2001.mkv'], 'ok');
});

test('other films rank last for every player and leave the list once the film has files of its own', () => {
  const [marked] = markOtherTitles(MATRIX, [file('Matri-phony.2160p.AAC.mp4', { sizeBytes: 9e10 }), file('The.Matrix.Reloaded.2003.2160p.AAC.mkv', { sizeBytes: 9e10 }),
    file('The.Matrix.1999.720p.AAC.mkv'), file('The.Matrix.1999.1080p.AAC.mkv'), file('The.Matrix.1999.480p.AAC.mkv')]);
  const order = names(rank.orderSourcesForPlayback(marked));
  assert.deepEqual(order.slice(-2), ['Matri-phony.2160p.AAC.mp4', 'The.Matrix.Reloaded.2003.2160p.AAC.mkv']);
  assert.ok(rank.sourcePickerScore(marked[1], 'external') < rank.sourcePickerScore(marked[2], 'external'));
  assert.equal(names(rank.withoutOtherTitles(marked)).includes('The.Matrix.Reloaded.2003.2160p.AAC.mkv'), false);
  assert.equal(names(rank.withoutOtherTitles(marked)).includes('Matri-phony.2160p.AAC.mp4'), true, 'an uncertain file stays reachable');
  assert.equal(rank.withoutOtherTitles(marked.slice(0, 3)).length, 3, 'with little else, everything is shown');
});

test('five picks: varied, ready to play, the finest picture included, in list order', () => {
  const list = [
    ...[1, 2, 3, 4].map((n) => file(`Film.1080p.AAC.${n}.mkv`)), file('Film.1080p.AAC.1.mkv', { sizeBytes: 1 }), file('Film.720p.AAC.mkv'),
    file('Film.2160p.AAC.mkv', { source: 'Torrentio [TB download]' }), file('Film.480p.AAC.mkv'), file('Other.2160p.mkv', { titleMatch: 'unsure' }),
    file('Film.2160p.REMUX.mkv'), file('Film.2160p.REMUX.big.mkv', { external: true, sizeBytes: 9e10 })
  ];
  assert.deepEqual(names(rank.pickSources(list, true)), ['Film.1080p.AAC.1.mkv', 'Film.1080p.AAC.2.mkv', 'Film.1080p.AAC.3.mkv', 'Film.720p.AAC.mkv', 'Film.2160p.REMUX.mkv']);
  // By quality, for VLC: files only another player opens count as well.
  assert.deepEqual(names(rank.pickSources(list, false)), ['Film.1080p.AAC.1.mkv', 'Film.1080p.AAC.2.mkv', 'Film.720p.AAC.mkv', 'Film.2160p.REMUX.mkv', 'Film.2160p.REMUX.big.mkv']);
  assert.deepEqual(names(rank.pickSources(list.map((stream) => ({ ...stream, external: true })), true)).length, 5, 'nothing plays here: what other players open');
  assert.equal(rank.pickSources(list.slice(0, 6), true).length, 0, 'a short list is shown whole');
  assert.equal(rank.pickSources(list.map((stream) => ({ ...stream, url: null })), true).length, 0);
});

test('one addon listing the same file many times shows it once', () => {
  const same = () => file('Film.1080p.AAC.mkv', { sizeBytes: 5e9 });
  const kept = rank.withoutRepeats([same(), same(), file('Film.1080p.AAC.mkv', { sizeBytes: 7e9 }), { ...same(), addonId: 'other' }, { ...same(), sizeBytes: null }, { ...same(), sizeBytes: null }]);
  assert.equal(kept.length, 5);
});

test('a long list is ordered with a few calculations per source, not one per comparison', () => {
  const streams = Array.from({ length: 400 }, (_, i) => file(`The.Matrix.1999.${['2160p', '1080p', '720p'][i % 3]}.${['AAC', 'DDP5.1', 'x265'][i % 5 % 3]}.${i}.mkv`, { external: i % 7 === 0 }));
  let plans = 0;
  const planOf = (stream) => { plans++; return { route: stream.external ? 'vlc' : 'here', method: stream.sizeBytes % 2e9 ? 'direct' : 'remux' }; };
  const { here, external } = rank.groupSourcesForPlayback(streams, planOf);
  assert.ok(plans <= 3 * streams.length, `${plans} plans`);
  assert.equal(here.length + external.length, streams.length);
  const keys = here.map((stream) => [rank.browserPlaybackTier(stream, planOf), -rank.sourcePickerScore(stream, 'browser')]);
  for (let i = 1; i < keys.length; i++) assert.ok(keys[i - 1][0] < keys[i][0] || (keys[i - 1][0] === keys[i][0] && keys[i - 1][1] <= keys[i][1]));
});
