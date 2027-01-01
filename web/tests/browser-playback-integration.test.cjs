const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const ts = require('typescript');
const { load } = require('./load.cjs');
const { playerSource, sourceOf, storeSource } = require('./sources.cjs');

const flush = () => new Promise(setImmediate);

test('IPTV VOD tries the subscriber URL before the header relay and never invents a live HLS twin', () => {
  const source = playerSource();
  const start = source.indexOf('const attempts: (string | null)[] = [stream.url];');
  const end = source.indexOf('let attemptIndex = 0;', start);
  assert.ok(start >= 0 && end > start);
  const code = ts.transpileModule(`(() => { ${source.slice(start, end)} return uniqueAttempts; })()`,
    { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText;
  let forwarded;
  const attempts = vm.runInNewContext(code, {
    stream: { url: 'https://provider.example/series/fixture/test-only/123.mp4', addonId: 'iptv_xtream_vod' },
    liveTv: false, headers: { 'User-Agent': 'Configured player' }, config: { allowNetlifyMediaProxy: false },
    xtreamHlsVariant: () => { throw new Error('VOD is not a live channel'); },
    liveTvProxyHeaders: () => ({ 'User-Agent': 'Default player' }),
    needsBrowserHeaderRelay: () => true,
    resolverMediaUrl: (_url, headers) => { forwarded = headers; return 'https://relay.example/media'; },
    isLikelyHlsUrl: () => false, Set
  });
  assert.deepEqual(Array.from(attempts), ['https://provider.example/series/fixture/test-only/123.mp4', 'https://relay.example/media']);
  assert.equal(forwarded['User-Agent'], 'Configured player');
});

test('live sources needing browser-controlled headers use the relay first', () => {
  const needsRelay = extracted('components/player/PlayerOverlay.tsx', node =>
    ts.isFunctionDeclaration(node) && node.name?.text === 'needsBrowserHeaderRelay' ? node : undefined, {});
  assert.equal(needsRelay({ Referer: 'https://addon.example/' }), true);
  assert.equal(needsRelay({ 'user-agent': 'custom' }), true);
  assert.equal(needsRelay({ Authorization: 'token' }), false);
  assert.equal(needsRelay(), false);
  const source = playerSource();
  assert.match(source, /if \(!iptvVod && needsBrowserHeaderRelay\(headers\)\) attempts\.unshift\(workerUrl\)/);
});

test('live manifest fallbacks preserve add-on authentication and referer headers', () => {
  for (const name of ['directManifestUrl', 'workerManifestUrl']) {
    let forwarded;
    const build = extracted('components/player/PlayerOverlay.tsx', node =>
      ts.isFunctionDeclaration(node) && node.name?.text === name ? node : undefined, {
        URL, config: { mediaRelayUrl: 'https://relay.example' }, currentStreamTicket: () => '', liveTvProxyHeaders: () => ({ Accept: '*/*', 'User-Agent': 'default' }),
        proxiedUrl: (url, headers) => { forwarded = headers; return `https://app.example/api/proxy?url=${encodeURIComponent(url)}`; }
      });
    const result = new URL(build('https://media.example/live.m3u8', { Authorization: 'test-token', Referer: 'https://addon.example/', 'User-Agent': 'addon-player' }));
    assert.equal(forwarded.Authorization, 'test-token');
    assert.equal(forwarded.Referer, 'https://addon.example/');
    assert.equal(forwarded['User-Agent'], 'addon-player');
    assert.equal(result.searchParams.get('rewrite'), name === 'directManifestUrl' ? 'direct' : 'worker');
  }
});
const capabilities = { mse: true, nativeHls: false, h264: true, aac: true, hevc: false,
  hevc10: false, dolbyVision: false, av1: false, vp9: false, ac3: false, eac3: false, opus: false, flac: false };
const server = { id: 'server', type: 'jellyfin', name: 'Library', enabled: true,
  url: 'https://original.example', token: 'original-token', userId: 'original-user' };
const settings = { homeServers: [server], defaultPlayer: 'browser' };
const file = () => ({ source: 'Fixture', addonName: 'Library', url: 'https://original.example/Videos/item/stream.mp4',
  transport: 'file', media: { container: 'mp4', videoCodec: 'h264', audioCodec: 'aac' } });
const homeStream = () => ({ ...file(), homeServer: { serverId: server.id, itemId: 'item', mediaSourceId: 'version' } });
const preparedStream = (id = 'session') => ({ ...homeStream(),
  playbackSession: { serverId: server.id, itemId: 'item', mediaSourceId: 'version', sessionId: id, transcoding: false, startOffset: 0 } });
function deferred() {
  let resolve, reject;
  const promise = new Promise((yes, no) => { resolve = yes; reject = no; });
  return { promise, resolve, reject };
}

function preparation(overrides = {}) {
  const calls = [];
  const debrid = {
    cachedDebridDirectUrl: () => null,
    parseDebridStream: () => null,
    resolveDebridDirectUrl: async () => ({ url: 'https://cdn.example/file.mkv' }),
    resolveTranscodeStream: async () => ({ url: 'https://cdn.example/master.m3u8' }),
    ...overrides.debrid
  };
  const compatibility = load('lib/streamCompatibility.ts', { './capabilities': { getMediaCapabilities: () => capabilities }, './debrid': debrid });
  return {
    calls,
    ...load('lib/prepareBrowserStream.ts', {
      './debrid': debrid,
      './streamCompatibility': compatibility,
      './playerRecovery': load('lib/playerRecovery.ts'),
      './directPlayback': { readableFromPage: overrides.readable ?? (async () => false) },
      './resolver': load('lib/resolver.ts', { './config': { config: { resolverUrl: overrides.resolverUrl ?? '', mediaRelayUrl: overrides.resolverUrl ?? '' } } }),
      './homeServerPlayback': { prepareHomeServerPlayback: async (...args) => {
        calls.push(args);
        return overrides.home ? overrides.home(...args) : preparedStream();
      } }
    }, { DOMException, Error })
  };
}

test('on an iPad TorBox converts an MKV first, and the browser when TorBox does not', async () => {
  const navigator = { userAgent: 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 Version/18.0 Safari/605.1.15', maxTouchPoints: 5 };
  const film = { ...file(), url: 'https://addon.example/torbox/key', media: { container: 'mkv', videoCodec: 'h264', audioCodec: 'dts' }, behaviorHints: { proxyHeaders: { request: { Referer: 'https://a.example/' } } } };
  const setup = (result, nav = navigator) => {
    const asked = [];
    const debrid = { cachedDebridDirectUrl: () => null, parseDebridStream: () => ({ provider: 'torbox', apiKey: 'account-key' }),
      resolveDebridDirectUrl: async () => ({ url: 'https://cdn.example/file.mkv' }),
      resolveTranscodeStream: async (...args) => { asked.push(args[1]); return result; } };
    const compatibility = load('lib/streamCompatibility.ts', { './capabilities': { getMediaCapabilities: () => capabilities }, './debrid': debrid }, { navigator: nav });
    const api = load('lib/prepareBrowserStream.ts', { './debrid': debrid, './streamCompatibility': compatibility, './playerRecovery': load('lib/playerRecovery.ts'),
      './directPlayback': { readableFromPage: async () => false }, './homeServerPlayback': {},
      './resolver': load('lib/resolver.ts', { './config': { config: { resolverUrl: '', mediaRelayUrl: '' } } }) }, { DOMException, Error, navigator: nav });
    return { asked, prepare: (stream = film, options) => api.prepareBrowserStream(stream, { audioLanguage: 'English', secondaryAudioLanguage: 'Dutch' }, options) };
  };
  const audio = { tracks: [{ index: 0, label: 'English' }], index: 0 };
  const works = setup({ url: 'https://cdn.example/playlist.m3u8', audio });
  const played = await works.prepare();
  assert.deepEqual([played.transcoded, played.transport, played.remux, played.url], [true, 'hls', false, 'https://cdn.example/playlist.m3u8']);
  assert.equal(played.convertedFrom, film);
  assert.equal(played.providerAudio, audio);
  assert.equal(played.behaviorHints.proxyHeaders, undefined);
  assert.equal(works.asked[0].language, 'English,Dutch');
  // After it failed to play, the browser has its turn and TorBox is left alone.
  const second = await works.prepare({ ...played.convertedFrom, providerFailed: true }, { forceRemux: true });
  assert.deepEqual([second.remux, second.url, works.asked.length], [true, 'https://cdn.example/file.mkv', 1]);
  // An account without this feature is asked once.
  const refused = setup({ error: 'Web transcoding requires the TorBox Pro plan.' });
  assert.equal((await refused.prepare()).remux, true);
  assert.equal((await refused.prepare()).remux, true);
  assert.equal(refused.asked.length, 1);
  // A computer converts by itself: sooner, and with HDR.
  const computer = setup({ url: 'https://cdn.example/playlist.m3u8' }, { userAgent: navigator.userAgent, maxTouchPoints: 0 });
  assert.equal((await computer.prepare()).remux, true);
  assert.equal(computer.asked.length, 0);
  // Not a full disc copy: that needs more than it gets, so TorBox makes it smaller.
  const disc = { ...film, sizeBytes: 80e9 };
  assert.equal((await computer.prepare(disc)).transcoded, true);
  assert.equal((await computer.prepare({ ...disc, convertAudio: true }, { forceRemux: true })).transcoded, true);
  assert.equal((await computer.prepare({ ...disc, providerFailed: true }, { forceRemux: true })).remux, true);
  assert.equal((await computer.prepare({ ...disc, url: 'https://addon.example/film.mp4', media: { container: 'mp4', videoCodec: 'h264', audioCodec: 'aac' }, behaviorHints: {} })).remux, false);
});

test('the browser converts after the provider only when it has not tried yet', () => {
  const { browserConversionAfter } = load('lib/providerConversion.ts', { './debrid': {}, './sourceRank': {}, './streamCompatibility': { canTryRemux: () => true } });
  const original = { ...file(), url: 'https://addon.example/film.mkv' };
  assert.deepEqual({ ...browserConversionAfter({ ...original, transcoded: true, convertedFrom: original }) }, { ...original, providerFailed: true });
  assert.equal(browserConversionAfter({ ...original, transcoded: true, convertedFrom: { ...original, remux: true } }), null);
  assert.equal(browserConversionAfter({ ...original, transcoded: true, convertedFrom: { ...original, conversionBlocked: true } }), null);
  assert.equal(browserConversionAfter(original), null);
});

test('direct playback can be forced for a file that would be repackaged, and stays off the relay', async () => {
  const api = preparation({ resolverUrl: 'https://relay.example' });
  const stream = { ...file(), url: 'https://host.example/film.mkv', media: { container: 'mkv', videoCodec: 'h264', audioCodec: 'eac3' } };
  assert.equal((await api.prepareBrowserStream(stream, {})).remux, true);
  const direct = await api.prepareBrowserStream(stream, {}, { forceDirect: true });
  assert.equal(direct.remux, false);
  assert.equal(direct.url, stream.url);
});

test('declared browser-controlled addon headers use only the configured resolver for MP4, HLS and remux', async () => {
  for (const container of ['mp4', 'hls', 'mkv']) {
    const h = preparation({ resolverUrl: 'https://resolver.example' });
    const headers = { Referer: 'https://addon.example/', 'User-Agent': 'Fixture player', Authorization: 'Bearer fixture-only' };
    const input = { ...file(), url: `https://media.example/source.${container === 'hls' ? 'm3u8' : container}`,
      transport: container === 'hls' ? 'hls' : 'file', media: { container, videoCodec: 'h264', audioCodec: 'aac' },
      behaviorHints: { proxyHeaders: { request: headers, response: { 'Cache-Control': 'no-store' } } } };
    const result = await h.prepareBrowserStream(input, settings);
    const relay = new URL(result.url);
    assert.equal(relay.origin, 'https://resolver.example');
    assert.equal(relay.pathname, '/media');
    assert.equal(relay.searchParams.get('url'), input.url);
    assert.deepEqual(JSON.parse(atob(relay.searchParams.get('h'))), headers, 'permitted Authorization is retained upstream too');
    assert.equal(result.originalUrl, input.url);
    assert.equal(result.behaviorHints.proxyHeaders.request, undefined, 'browser requests must not resend forbidden headers');
    assert.equal(result.behaviorHints.proxyHeaders.response['Cache-Control'], 'no-store');
    assert.equal(result.remux, container === 'mkv', 'headers alone do not require browser repackaging after relay');
    assert.equal((await h.prepareBrowserStream(result, settings)).url, result.url, 'prepared streams are not wrapped recursively');
  }
});

test('a source with declared headers comes straight from its host when that answers the page, with the relay in reserve', async () => {
  for (const container of ['mp4', 'hls', 'mkv']) {
    const asked = [];
    const h = preparation({ resolverUrl: 'https://resolver.example', readable: async (url, options) => { asked.push([url, options.hls]); return true; } });
    const input = { ...file(), url: `https://media.example/source.${container === 'hls' ? 'm3u8' : container}`,
      transport: container === 'hls' ? 'hls' : 'file', media: { container, videoCodec: 'h264', audioCodec: container === 'mkv' ? 'eac3' : 'aac' },
      behaviorHints: { proxyHeaders: { request: { Referer: 'https://addon.example/' } } } };
    const result = await h.prepareBrowserStream(input, settings);
    assert.equal(result.url, input.url);
    assert.equal(new URL(result.relayUrl).searchParams.get('url'), input.url);
    assert.equal(result.behaviorHints.proxyHeaders.request, undefined, 'the browser must not try to send forbidden headers');
    assert.equal(result.remux, container === 'mkv', 'Dolby sound is still converted in the browser');
    assert.deepEqual(asked, [[input.url, container === 'hls']]);
    const again = await h.prepareBrowserStream(result, settings, { forceRemux: container === 'mkv' });
    assert.equal(again.url, input.url);
    assert.equal(again.relayUrl, result.relayUrl, 'the reserve survives a second preparation');
  }
});

test('relay is not a blanket CORS fallback and never silently discards unsupported provider headers', async () => {
  for (const headers of [undefined, { Authorization: 'Bearer fixture-only' }, { Referer: 'https://addon.example/', 'X-Provider-Token': 'fixture-only' }]) {
    const h = preparation({ resolverUrl: 'https://resolver.example' });
    const input = { ...file(), behaviorHints: headers ? { proxyHeaders: { request: headers } } : undefined };
    const result = await h.prepareBrowserStream(input, settings);
    assert.equal(result.url, input.url);
    const { Referer, ...sendable } = headers ?? {};
    assert.deepEqual({ ...result.behaviorHints?.proxyHeaders?.request }, sendable, 'only what no page can send is left out');
    assert.equal(result.helperWanted, Referer ? true : undefined);
  }
  const input = { ...file(), behaviorHints: { proxyHeaders: { request: { Referer: 'https://addon.example/' } } } };
  const result = await preparation().prepareBrowserStream(input, settings);
  assert.equal(result.url, input.url, 'self-hosted installations without a resolver stay direct');
  assert.equal(result.behaviorHints.proxyHeaders.request, undefined, 'and ask without the header no page can send');
});

test('DASH manifests remain direct because the configured relay does not rewrite MPD segment references', async () => {
  const headers = { Referer: 'https://addon.example/', Authorization: 'Bearer fixture-only' };
  const h = preparation({ resolverUrl: 'https://resolver.example' });
  for (const source of [
    { url: 'https://media.example/playback', transport: 'dash' },
    { url: 'https://media.example/manifest.mpd?token=fixture', transport: undefined, media: undefined },
    { url: 'https://media.example/playback', transport: undefined, media: { container: 'dash', videoCodec: 'h264', audioCodec: 'aac' } }
  ]) {
    const input = { ...file(), ...source, behaviorHints: { proxyHeaders: { request: headers } } };
    const result = await h.prepareBrowserStream(input, settings);
    assert.equal(result.url, input.url);
    assert.deepEqual({ ...result.behaviorHints.proxyHeaders.request }, { Authorization: headers.Authorization });
  }
});

test('an already wrapped resolver URL is not recursively wrapped even if source enrichment restores headers', () => {
  const { declaredHeaderRelayUrl } = load('lib/resolver.ts', { './config': { config: { resolverUrl: 'https://resolver.example', mediaRelayUrl: 'https://resolver.example' } } });
  const headers = { Referer: 'https://addon.example/' };
  const first = declaredHeaderRelayUrl('https://media.example/file.mp4', headers);
  assert.ok(first);
  assert.equal(declaredHeaderRelayUrl(first, headers), null);
  assert.equal(declaredHeaderRelayUrl('file:///private/movie.mp4', headers), null);
});

// Execute the actual callback/effect rather than a manually copied version. This
// intentionally excludes unrelated React rendering and other provider state.
function extracted(relative, selector, globals) {
  const filename = path.resolve(__dirname, '..', relative);
  const source = ts.createSourceFile(filename, sourceOf(relative), ts.ScriptTarget.Latest, true, ts.ScriptKind.TSX);
  const matches = [];
  const visit = (node) => { const match = selector(node, source); if (match) matches.push(match); ts.forEachChild(node, visit); };
  visit(source);
  assert.equal(matches.length, 1, `Expected one integration callback in ${relative}`);
  const code = ts.transpileModule(`module.exports = (${matches[0].getText(source).replace(/^export /, '')});`, {
    compilerOptions: { target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.CommonJS }
  }).outputText;
  const module = { exports: {} };
  // Player status/hop bookkeeping that these harnesses do not exercise.
  const playerDefaults = { setBootStatus: () => {}, autoSourceHopsRef: { current: 0 }, sourceListRef: { current: [] },
    needsAudioConversion: () => false, browserAutoplayCandidates: () => [], diagnoseSourceFailure: async () => null, setEnded: () => {},
    onAdvanceRef: { current: async () => false }, upNextShownRef: { current: false },
    // IPTV connection rules (lib/iptvConnections.ts); these sources are not IPTV accounts.
    iptvAccountOf: () => null, isIptvSource: () => false, liveReconnectsRef: { current: null } };
  vm.runInNewContext(code, { module, Error, Event, DOMException, AbortController, console, ...playerDefaults, ...globals }, { filename });
  return module.exports;
}

test('rejected play never silently mutes, and stale or aborted requests leave playback alone', async () => {
  for (const name of ['NotAllowedError', 'AbortError', 'NotSupportedError', 'stale']) {
    const pending = deferred();
    const video = { paused: true, currentSrc: 'first', muted: false, play: () => pending.promise };
    const state = {};
    const toggle = extracted('components/player/PlayerOverlay.tsx', node =>
      ts.isVariableDeclaration(node) && node.name.getText() === 'togglePlay' ? node.initializer.arguments[0] : undefined, {
        videoRef: { current: video }, flashControls: () => {},
        setError: value => { state.error = value; }, setBuffering: value => { state.buffering = value; },
        setShowControls: value => { state.controls = value; }, setPlayBlocked: value => { state.blocked = value; }
      });
    toggle();
    if (name === 'stale') video.currentSrc = 'next';
    pending.reject(new DOMException('Fixture', name === 'stale' ? 'NotAllowedError' : name));
    await flush();
    assert.equal(video.muted, false);
    assert.equal(state.blocked, name === 'NotAllowedError' ? true : undefined);
    assert.equal(state.error, name === 'NotSupportedError');
    assert.equal(state.controls, name === 'stale' || name === 'AbortError' ? undefined : true);
  }
});

test('audio menu resolves selected debrid links, retains single tracks and reports probe failures honestly', async () => {
  for (const outcome of ['single', 'multiple', 'failed', 'cancelled', 'mp4']) {
    const state = { tracks: [], resolutions: 0, destroyed: 0 };
    const pending = deferred();
    const abortRef = { current: null };
    const extension = outcome === 'mp4' ? 'mp4' : 'mkv';
    const tracks = Array.from({ length: ['multiple', 'mp4'].includes(outcome) ? 4 : 1 }, (_, index) => ({ index, codec: 'ec-3', browserPlayable: index !== 2 }));
    const probe = extracted('components/player/PlayerOverlay.tsx', node =>
      ts.isVariableDeclaration(node) && node.name.getText() === 'probeAudioTracks' ? node.initializer.arguments[0] : undefined, {
        liveTv: false, currentStreamRef: { current: { url: `https://addon.example/file.${extension}` } },
        canTryRemux: source => /\.(mkv|mp4)$/.test(source.url),
        settings: { audioLanguage: 'English' }, audioProbeAbort: abortRef,
        setAudioProbeState: value => { state.phase = value; }, setRemuxTracks: value => { state.tracks = value; },
        cachedDebridDirectUrl: () => null, parseDebridStream: () => ({ provider: 'torbox' }),
        resolveDebridDirectUrl: async () => { state.resolutions++; return { url: `https://cdn.example/file.${extension}` }; },
        require: () => ({ probeAndPrepareRemux: async url => { assert.equal(url, `https://cdn.example/file.${extension}`); return pending.promise; } })
      });
    probe();
    await flush();
    if (outcome === 'cancelled') abortRef.current.abort();
    pending.resolve(outcome === 'failed' ? null : { probe: { audioTracks: tracks }, destroy: () => state.destroyed++ });
    await flush();
    assert.equal(state.resolutions, 1);
    assert.equal(state.phase, outcome === 'failed' ? 'failed' : outcome === 'cancelled' ? 'probing' : 'done');
    assert.equal(state.tracks.length, outcome === 'failed' || outcome === 'cancelled' ? 0 : tracks.length);
    assert.equal(state.destroyed, outcome === 'failed' ? 0 : 1);
  }
});

test('audio panel probes only on opening and never replaces adaptive or already discovered tracks', () => {
  for (const [activePanel, phase, remuxCount, nativeCount, expected] of [
    [null, 'idle', 0, 0, 1], ['audio', 'idle', 0, 0, 0],
    [null, 'probing', 0, 0, 0], [null, 'failed', 0, 0, 0],
    [null, 'idle', 4, 0, 0], [null, 'idle', 0, 2, 0]
  ]) {
    let calls = 0;
    const open = extracted('components/player/PlayerOverlay.tsx', node =>
      ts.isVariableDeclaration(node) && node.name.getText() === 'openPanel' ? node.initializer.arguments[0] : undefined, {
        activePanel, audioProbeState: phase, stream: {}, remuxTracks: Array(remuxCount), transportTracks: { audioTracks: Array(nativeCount) },
        setActivePanel: next => assert.equal(typeof next === 'function', false, 'Network calls must not run inside replayable React state updaters'),
        setShowControls: () => {}, probeAudioTracks: () => calls++
      });
    open('audio');
    assert.equal(calls, expected);
  }
});

test('manual audio choice survives native-to-remux preparation and player remount', async () => {
  const selections = [];
  const source = { url: 'https://media.example/film.mp4', source: 'Home library' };
  const pick = extracted('components/player/PlayerOverlay.tsx', node =>
    ts.isVariableDeclaration(node) && node.name.getText() === 'switchRemuxAudio' ? node.initializer.arguments[0] : undefined, {
      stream: source, videoRef: { current: { currentTime: 130 } }, resumeAtRef: { current: 0 },
      remuxAudioIndexRef: { current: -1 }, setRemuxAudioIndex: () => {},
      onSelectStream: (...args) => selections.push(args)
    });
  pick(2);
  assert.equal(selections[0][0].remuxAudioIndex, 2);
  assert.equal(selections[0][1].forceRemux, true);
  const h = preparation();
  const prepared = await h.prepareBrowserStream(selections[0][0], settings, selections[0][1]);
  assert.equal(prepared.remuxAudioIndex, 2);
  const initialRef = extracted('components/player/PlayerOverlay.tsx', node =>
    ts.isVariableDeclaration(node) && node.name.getText() === 'remuxAudioIndexRef'
      ? node.initializer : undefined,
    { stream: prepared, useRef: value => value });
  assert.equal(initialRef, 2);
});

test('each live playback fallback receives a fresh frame deadline', () => {
  let now = 0;
  let failures = 0;
  const timers = new Map();
  const video = { readyState: 1 };
  const arm = extracted('components/player/PlayerOverlay.tsx', node =>
    ts.isVariableDeclaration(node) && node.name.getText() === 'armStallTimer'
      ? node.initializer : undefined, {
    stallTimer: undefined, playableWatchdog: undefined, cancelled: false, hasPlayed: false, currentRung: { url: '' },
    liveTv: true, video, stream: {}, parseDebridStream: () => null,
    handlePlaybackError: () => failures++,
    window: {
      setTimeout: (fn, delay) => { timers.set(fn, now + delay); return fn; },
      clearTimeout: fn => timers.delete(fn)
    }
  });
  const advance = time => {
    now = time;
    for (const [fn, deadline] of [...timers]) if (deadline <= now) { timers.delete(fn); fn(); }
  };
  arm();
  advance(10000);
  arm();
  advance(15000);
  assert.equal(failures, 0, 'the original frame watchdog must not interrupt the relay');
  advance(25000);
  assert.equal(failures, 1, 'a relay that never delivers a frame still times out');
  arm();
  video.readyState = 4;
  advance(40000);
  assert.equal(failures, 1, 'playable media is not failed by the startup deadline');
});

const liveTvPlayback = load('lib/liveTvPlayback.ts');
function conversionRecoveryHarness(overrides = {}) {
  const state = { errors: [], details: [], selections: [], hops: 0, destroyed: 0, resolutions: 0, reloads: [] };
  const video = Object.assign(new EventTarget(), { readyState: 4, currentTime: 420, duration: 3600, paused: false, ended: false, seeking: false,
    pause() { this.paused = true; }, play() { this.paused = false; return Promise.resolve(); },
    removeAttribute() { this.currentTime = 0; this.readyState = 0; }, load() {} });
  const timers = new Map();
  const stream = { ...file(), remux: true, originalUrl: 'https://provider.example/selected-file', ...overrides.stream };
  const resumeAtRef = { current: stream.resumePositionSeconds ?? 0 };
  let options;
  let transport;
  const prepared = { probe: { videoPlayable: true, audioTracks: [], chosenAudioIndex: -1 },
    start: async () => {}, destroy: () => { state.destroyed++; video.removeAttribute('src'); }, ...overrides.prepared };
  const noop = () => {};
  const globals = {
    stream, settings, videoRef: { current: video }, resumeAtRef, transportRef: { current: null },
    liveTv: overrides.liveTv ?? false, playbackRate: 1, config: { allowNetlifyMediaProxy: false },
    setError: (value) => state.errors.push(value), setErrorDetail: (value) => state.details.push(value),
    setBuffering: noop, setShowControls: noop, setActiveSubtitle: noop, setRemuxTracks: noop,
    setPlayBlocked: value => { state.playBlocked = value; }, DOMException,
    setRemuxAudioIndex: noop, setTransportTracks: noop, defaultSubtitleIndex: () => -1,
    lastSavedRef: { current: 0 }, remuxAudioIndexRef: { current: -1 }, REMUX_STUCK_TICKS: 3,
    onToast: noop, canProviderTranscode: () => overrides.canConvert ?? true,
    canTryRemux: () => overrides.canRemux ?? false, canTryNative: () => overrides.canNative ?? false, audioPlaysNatively: () => !overrides.dolbyOnly, hasDolbyVision: () => false, recordBrowserPlaybackFailure: noop,
    streamTransport: source => /\.m3u8/.test(source.url) ? 'hls' : 'file',
    browserConversionAfter: (source) => overrides.browserNext?.(source) ?? null, PROVIDER_PICTURE_MS: 18_000,
    checkBlockedChannel: async () => null, offerKnownWindow: async () => {}, forgetWindowChannel: noop,
    remuxRestarts: new Map(), restartRemux: () => { state.restarts = (state.restarts ?? 0) + 1; },
    tryNextSource: () => { state.hops++; return !!overrides.autoSelect; },
    parseDebridStream: () => ({ provider: 'torbox' }), invalidateDebridDirectUrl: noop,
    resolveDebridDirectUrl: async () => { state.resolutions++; return { url: 'https://cdn.example/original.mkv' }; },
    ...load('lib/playerRecovery.ts'),
    failureDiagnosticRef: { current: {} },
    xtreamHlsVariant: () => null, helperInstalled: () => false, helperSupported: () => false, separateWindowUrl: () => null, separateWindowReady: async () => false, onlyHelperCanFetch: () => false, xtreamTwinUrl: () => null, resolverMediaUrl: () => null, liveTvProxyHeaders: () => ({}), isLikelyHlsUrl: () => false,
    // Live TV plans its own attempts (lib/liveTvPlayback.ts); this file's live
    // cases use an https file, which the plan plays directly like before.
    ...liveTvPlayback, ...load('lib/liveRouteMemory.ts'), setLiveFailure: noop, notify: noop, refreshLiveSource: undefined, liveSourceOverrideRef: { current: null }, liveXtreamOrigin: null, directManifestUrl: () => null,
    getMediaCapabilities: () => capabilities, preferNativeHls: () => false, mediaSourceConstructor: () => undefined, currentStreamTicket: () => '',
    workerManifestUrl: () => null, proxiedUrl: (url) => url, navigator: { userAgent: 'Chrome' }, document: { createElement: () => ({ canPlayType: () => '' }) },
    selectStream: (next, opts) => state.selections.push({ next, options: opts }),
    attachPlayback: (_video, _url, opts) => {
      transport = opts;
      return Object.assign(() => { video.removeAttribute('src'); }, { reload(position) {
        state.reloads.push(position); video.removeAttribute('src'); video.paused = true;
      } });
    },
    window: { location: { protocol: 'https:' }, setInterval: (fn) => { timers.set(fn, 'interval'); return fn; }, clearInterval: (fn) => timers.delete(fn),
      setTimeout: (fn) => { timers.set(fn, 'timeout'); return fn; }, clearTimeout: (fn) => timers.delete(fn) },
    require(name) {
      assert.equal(name, '@/lib/remux');
      return { probeAndPrepareRemux: async (...args) => {
        state.probeArguments = args;
        options = args[3];
        return overrides.probe ? overrides.probe(options, prepared) : prepared;
      } };
    }
  };
  globals.onSelectStream = extracted('components/player/PlayerOverlay.tsx', node =>
    ts.isVariableDeclaration(node) && node.name.getText() === 'onSelectStream' && ts.isCallExpression(node.initializer)
      ? node.initializer.arguments[0] : undefined, globals);
  const setup = extracted('components/player/PlayerOverlay.tsx', (node, source) =>
    ts.isCallExpression(node) && node.expression.getText(source) === 'useEffect' && ts.isArrowFunction(node.arguments[0])
      && node.arguments[0].getText(source).includes('const remuxFailed') ? node.arguments[0] : undefined, globals);
  return { state, video, prepared, resumeAtRef, setup,
    error: message => options.onError(message), transportError: error => transport.onError(error),
    diagnostic: () => globals.failureDiagnosticRef.current,
    tick: () => { for (const [fn, kind] of [...timers]) if (kind === 'interval') fn(); },
    timeouts: () => [...timers.values()].filter(kind => kind === 'timeout').length,
    fireTimeouts: () => { for (const [fn, kind] of [...timers]) if (kind === 'timeout') { timers.delete(fn); fn(); } },
    emit: event => video.dispatchEvent(new Event(event)) };
}

test('IPTV MKV repackaging tries the subscriber URL before the prepared relay', async () => {
  const h = conversionRecoveryHarness({ stream: { addonId: 'iptv_xtream_vod',
    url: 'https://relay.example/media', originalUrl: 'https://provider.example/episode.mkv' } });
  const cleanup = h.setup(); await flush();
  assert.equal(h.state.probeArguments[0], 'https://provider.example/episode.mkv');
  assert.equal(h.state.probeArguments[1], undefined);
  assert.equal(h.state.probeArguments[3].fallbackUrl, 'https://relay.example/media');
  assert.equal(h.state.hops, 0);
  cleanup();
});

test('autoplay permission does not mark a direct source dead; a Play tap restarts startup monitoring', async () => {
  const h = conversionRecoveryHarness({ stream: { remux: false }, canConvert: false });
  h.video.paused = true;
  h.video.readyState = 0;
  h.video.play = async () => { throw new DOMException('Tap required', 'NotAllowedError'); };
  const cleanup = h.setup();
  h.emit('loadedmetadata'); await flush();
  assert.equal(h.state.playBlocked, true);
  // Only the scheduled initial play request remains; its rejection must not
  // advance sources, and both network watchdogs have been cancelled.
  h.fireTimeouts(); await flush();
  assert.equal(h.timeouts(), 0);
  assert.equal(h.state.hops, 0);
  assert.equal(h.state.errors.includes(true), false);
  h.video.paused = false;
  h.emit('play');
  assert.equal(h.state.playBlocked, false);
  assert.equal(h.timeouts(), 2);
  cleanup();
});

test('remux autoplay rejection exposes Play without changing sources', async () => {
  const h = conversionRecoveryHarness({ canConvert: false });
  h.video.play = async () => { throw new DOMException('Tap required', 'NotAllowedError'); };
  const cleanup = h.setup(); await flush();
  assert.equal(h.state.playBlocked, true);
  assert.equal(h.state.hops, 0);
  assert.equal(h.state.errors.includes(true), false);
  cleanup();
});

test('remux start rejection requests conversion of the same file before hopping sources', async () => {
  const h = conversionRecoveryHarness({ autoSelect: true, prepared: { start: async () => { throw new Error('Decoder rejected sample'); } } });
  const cleanup = h.setup(); await flush();
  assert.equal(h.state.selections.length, 1);
  assert.equal(h.state.selections[0].next.originalUrl, 'https://provider.example/selected-file');
  assert.equal(h.state.selections[0].next.resumePositionSeconds, 420);
  assert.equal(h.state.selections[0].options.forceTranscode, true);
  assert.equal(h.state.hops, 0);
  assert.ok(h.state.destroyed > 0);
  cleanup();
});

test('runtime callback and rejected start cannot request duplicate conversions', async () => {
  const pending = deferred();
  const h = conversionRecoveryHarness({ prepared: { start: () => pending.promise } });
  const cleanup = h.setup(); await flush();
  h.error('Decode error'); h.error('Duplicate decode error'); pending.reject(new Error('start failed'));
  await flush();
  assert.equal(h.state.selections.length, 1);
  assert.equal(h.state.hops, 0);
  assert.equal(h.state.errors.includes(true), false, 'Do not publish a terminal failure while conversion is being selected');
  cleanup();
});

test('a probe failure preserves the pending resume position instead of replacing it with zero', async () => {
  const h = conversionRecoveryHarness({ stream: { resumePositionSeconds: 930 },
    probe: async (options) => { options.onError('Metadata unavailable'); return null; } });
  h.video.readyState = 0; h.video.currentTime = 0;
  const cleanup = h.setup(); await flush();
  assert.equal(h.state.selections.length, 1);
  assert.equal(h.state.selections[0].next.resumePositionSeconds, 930);
  cleanup();
});

test('a file the page may not read is handed to <video> once, before conversion or another source', async () => {
  for (const message of ['Failed to fetch', 'This source does not support browser range requests', 'The host refused this link (HTTP 403); it may have expired']) {
    const unreadable = { canNative: true, autoSelect: true, probe: (options) => { options.onError(message); return null; } };
    const h = conversionRecoveryHarness(unreadable);
    const cleanup = h.setup(); await flush();
    assert.equal(h.state.selections.length, 1);
    assert.deepEqual({ ...h.state.selections[0].options }, { forceBrowser: true, forceDirect: true });
    assert.equal(h.state.selections[0].next.conversionBlocked, true);
    assert.equal(h.state.hops, 0);
    cleanup();
    // <video> had already refused it: no way back, go on as before.
    const refused = conversionRecoveryHarness({ ...unreadable, canConvert: false, stream: { directFailed: true } });
    const stop = refused.setup(); await flush();
    assert.equal(refused.state.selections.length, 0);
    assert.equal(refused.state.hops, 1);
    stop();
  }
});

test('an unreadable file with only Dolby or DTS sound goes to provider conversion, not to a silent <video>', async () => {
  const h = conversionRecoveryHarness({ canNative: true, dolbyOnly: true, probe: (options) => { options.onError('Failed to fetch'); return null; } });
  const cleanup = h.setup(); await flush();
  assert.equal(h.state.selections.length, 1);
  assert.equal(h.state.selections[0].options.forceTranscode, true);
  cleanup();
});

test('the browser wording "Failed to fetch" never reaches the error screen', async () => {
  const h = conversionRecoveryHarness({ canConvert: false, probe: (options) => { options.onError('Failed to fetch'); return null; } });
  const cleanup = h.setup(); await flush();
  assert.equal(h.state.errors.at(-1), true);
  assert.equal(h.state.details.at(-1), '');
  cleanup();
});

test('a converted film that was playing restarts once on a fresh link after a lost connection', async () => {
  const h = conversionRecoveryHarness();
  const cleanup = h.setup(); await flush();
  for (let n = 0; n < 3; n++) { h.video.currentTime += 1; h.tick(); }
  h.error('The host refused this link (HTTP 403); it may have expired'); await flush();
  assert.equal(h.state.resolutions, 1);
  assert.equal(h.state.selections.length, 1);
  assert.equal(h.state.selections[0].next.url, 'https://cdn.example/original.mkv');
  assert.equal(h.state.selections[0].next.resumePositionSeconds, 423);
  assert.equal(h.state.selections[0].options.forceRemux, true);
  cleanup();
  const { takeRemuxRestart } = load('lib/playerRecovery.ts');
  const restarts = new Map();
  assert.deepEqual([0, 30_000, 61_000].map((now) => takeRemuxRestart(restarts, 'film', now)), [true, false, true]);
});

test('unsupported probe codecs and exhausted remux watchdogs both use provider conversion', async () => {
  for (const phase of ['probe', 'watchdog']) {
    const h = conversionRecoveryHarness(phase === 'probe'
      ? { prepared: { probe: { videoPlayable: false, videoReason: 'Unsupported profile', audioTracks: [], chosenAudioIndex: -1 } } } : {});
    const cleanup = h.setup(); await flush();
    if (phase === 'watchdog') for (let n = 0; n < 5; n++) h.tick();
    assert.equal(h.state.selections.length, 1, phase);
    assert.equal(h.state.selections[0].options.forceTranscode, true);
    cleanup();
  }
});

test('closing or switching sources cancels late remux failure recovery', async () => {
  const pending = deferred();
  const h = conversionRecoveryHarness({ prepared: { start: () => pending.promise } });
  const cleanup = h.setup(); await flush(); cleanup();
  h.error('Late decoder event'); pending.reject(new Error('aborted')); await flush();
  assert.equal(h.state.selections.length, 0);
  assert.equal(h.state.hops, 0);
  assert.equal(h.state.errors.includes(true), false);
});

test('no provider conversion or a previously converted file ends without a conversion loop', async () => {
  for (const input of [{ canConvert: false }, { stream: { transcoded: true } }]) {
    const h = conversionRecoveryHarness(input);
    const cleanup = h.setup(); await flush();
    h.error('No compatible decoder'); h.error('Duplicate failure');
    assert.equal(h.state.selections.length, 0);
    assert.equal(h.state.hops, 1);
    assert.equal(h.state.details.at(-1), 'No compatible decoder');
    assert.equal(h.state.errors.at(-1), true);
    cleanup();
  }
});

test('a fatal decoder error during direct playback converts without losing its playhead', async () => {
  const h = conversionRecoveryHarness({ stream: { remux: false, playbackSession: { startOffset: 100 } } });
  const cleanup = h.setup(); h.emit('playing');
  h.transportError({ kind: 'media', fatal: true, message: 'Decode failed' });
  h.transportError({ kind: 'media', fatal: true, message: 'Duplicate' });
  assert.equal(h.state.selections.length, 1);
  assert.equal(h.state.selections[0].next.resumePositionSeconds, 520);
  assert.equal(h.state.selections[0].options.forceTranscode, true);
  assert.equal(h.state.resolutions, 0);
  cleanup();
});

test('a mid-playback network failure is not treated as a codec failure requiring conversion', () => {
  const h = conversionRecoveryHarness({ stream: { remux: false } });
  const cleanup = h.setup(); h.emit('playing');
  h.transportError({ kind: 'network', fatal: true, message: 'Connection interrupted' });
  assert.equal(h.state.selections.length, 0);
  assert.equal(h.state.errors.includes(true), false);
  assert.deepEqual(h.state.reloads, [420]);
  assert.equal(h.video.paused, false, 'a failed engine may pause the element; recovery explicitly resumes it');
  cleanup();
});

test('network recovery uses the captured clock after engine teardown and never retries forever', () => {
  const h = conversionRecoveryHarness({ stream: { remux: false, transcoded: true } });
  const cleanup = h.setup(); h.emit('playing');
  h.video.currentTime = 0; h.video.readyState = 0; h.video.paused = true;
  h.transportError({ kind: 'network', fatal: true, retryable: true, positionSeconds: 420, message: 'Connection interrupted' });
  assert.deepEqual(h.state.reloads, [420]);
  assert.equal(h.resumeAtRef.current, 420);
  assert.equal(h.video.paused, false);
  h.video.currentTime = 423; h.video.readyState = 4; h.emit('playing');
  h.transportError({ kind: 'network', fatal: true, retryable: true, positionSeconds: 423, message: 'Connection interrupted again' });
  assert.equal(h.state.reloads.length, 1);
  assert.equal(h.state.errors.at(-1), true);
  assert.equal(h.diagnostic().phase, 'playback');
  h.transportError({ kind: 'network', fatal: true, message: 'Duplicate' });
  assert.equal(h.state.reloads.length, 1);
  cleanup();
});

test('a refreshed URL restores the current position after the original ready listeners have fired', async () => {
  for (const startOffset of [0, 100]) {
    const h = conversionRecoveryHarness({ canConvert: false, stream: { remux: false, playbackSession: { startOffset } } });
    const cleanup = h.setup();
    h.emit('loadedmetadata'); h.emit('canplay'); h.emit('playing');
    h.transportError({ kind: 'network', fatal: true, retryable: true, positionSeconds: 420, message: 'Interrupted' });
    h.video.currentTime = 425; h.video.readyState = 4; h.emit('playing');
    h.transportError({ kind: 'network', fatal: true, retryable: true, positionSeconds: 425, message: 'Link expired' });
    await flush();
    assert.equal(h.state.resolutions, 1);
    assert.equal(h.video.currentTime, 0, 'the refreshed URL starts with an empty timeline');
    h.video.readyState = 1; h.emit('loadedmetadata');
    assert.equal(h.video.currentTime, 425, 'resume is restored relative to the current server session');
    assert.equal(h.resumeAtRef.current, 0);
    h.emit('canplay');
    h.video.paused = true;
    h.emit('canplay');
    assert.equal(h.video.paused, true, 'later canplay events must not override a user pause');
    cleanup();
  }
});

test('live network interruptions also recover instead of waiting for a VOD-only watchdog', () => {
  const h = conversionRecoveryHarness({ liveTv: true, stream: { remux: false, originalUrl: undefined } });
  const cleanup = h.setup(); h.emit('playing');
  h.video.paused = true;
  h.transportError({ kind: 'network', fatal: true, retryable: true, message: 'Connection interrupted' });
  // The dropped connection is released and the same channel reconnected after a short wait (#849).
  assert.deepEqual(h.state.reloads, []);
  h.fireTimeouts();
  assert.equal(h.video.paused, false);
  assert.equal(h.state.errors.includes(true), false);
  cleanup();
});

test('raw video errors do not bypass adaptive engine recovery or walk the fallback twice', () => {
  const h = conversionRecoveryHarness({ stream: { remux: false, transport: 'hls' } });
  const cleanup = h.setup();
  h.emit('error');
  assert.equal(h.state.errors.includes(true), false);
  assert.equal(h.state.selections.length, 0);
  assert.equal(h.state.resolutions, 0);
  cleanup();
});

test('silent live stalls use live-edge recovery, hand reconnects to the engine\'s budget, and never select an unrelated lighter VOD source', () => {
  const calls = { live: 0, reloads: [], errors: [], selections: 0, rounds: 0, events: [] };
  let recovery;
  const effect = extracted('components/player/PlayerOverlay.tsx', (node, source) =>
    ts.isCallExpression(node) && node.expression.getText(source) === 'useEffect'
      && ts.isArrowFunction(node.arguments[0]) && node.arguments[0].getText(source).includes('monitorPlaybackStall(')
      ? node.arguments[0] : undefined, {
    booted: true, liveTv: true, stream: {}, videoRef: { current: { dispatchEvent: (event) => calls.events.push(event.type) } },
    transportRef: { current: { goLive: () => calls.live++, reload: position => calls.reloads.push(position) } },
    currentStreamRef: { current: { autoSelect: true } }, sourceListRef: { current: [file()] },
    monitorPlaybackStall: (_video, options) => { recovery = options; return () => {}; },
    streamSizeBytes: () => { throw new Error('Live recovery must not rank VOD replacements'); },
    failureDiagnosticRef: { current: {} }, setErrorDetail: () => {},
    setError: value => calls.errors.push(value), setBuffering: () => {}, setShowControls: () => {},
    onToast: () => {}, onSelectStream: () => calls.selections++,
    setRemuxRestartKey: () => { throw new Error('A live stall must not restart the whole plan'); },
    setLiveStallRound: () => calls.rounds++
  });
  const cleanup = effect();
  assert.ok(recovery, 'live playback installs the silent-stall monitor');
  assert.equal(recovery.live, true, 'live reloads may reset the timestamp window');
  recovery.nudge(123);
  assert.equal(calls.live, 1);
  // A reload and the final step both open a provider connection: the engine
  // reconnects on the route that played, within the channel's budget.
  recovery.reload(123);
  recovery.onFailure();
  assert.deepEqual(calls.reloads, []);
  assert.deepEqual(calls.events, ['arvio-live-stalled', 'arvio-live-stalled']);
  assert.equal(calls.rounds, 1, 'the watchdog re-arms for the reconnected stream');
  assert.deepEqual(calls.errors, []);
  assert.equal(calls.selections, 0);
  cleanup();
});

test('Retry retains absolute home-server progress and renegotiates a stopped server session', () => {
  for (const [clock, pending, expected] of [[12, 0, 112], [0, 950, 950]]) {
    const resumeAtRef = { current: pending };
    const stream = { ...homeStream(), playbackSession: { startOffset: 100 } };
    const selections = [];
    const retry = extracted('components/player/PlayerOverlay.tsx', node =>
      ts.isVariableDeclaration(node) && node.name.getText() === 'retryPlayback' && ts.isCallExpression(node.initializer)
        ? node.initializer.arguments[0] : undefined, {
      stream, videoRef: { current: { currentTime: clock } }, resumeAtRef,
      setError: () => {}, setErrorDetail: () => {}, setBuffering: () => {},
      selectStream: (...args) => selections.push(args),
      setRemuxRestartKey: () => { throw new Error('Do not reopen the stopped server URL'); }
    });
    retry();
    assert.equal(resumeAtRef.current, expected);
    assert.equal(selections[0][0].url, stream.url);
    assert.equal(selections[0][0].resumePositionSeconds, expected);
    assert.equal(selections[0][1].forceBrowser, true);
  }
});

test('failed converted HLS never refreshes back to the incompatible original CDN file', () => {
  const h = conversionRecoveryHarness({ stream: { remux: false, transcoded: true, transport: 'hls' } });
  const cleanup = h.setup();
  h.transportError({ kind: 'media', fatal: true, message: 'Converted HLS failed' });
  assert.equal(h.state.resolutions, 0);
  assert.equal(h.state.selections.length, 0);
  assert.equal(h.state.errors.at(-1), true);
  cleanup();
});

function storeHarness(prepare, report = async () => {}, overrides = {}) {
  const state = { active: null, accepted: [], toasts: [], timers: new Map() };
  const { isDisabledTelegramSource, TELEGRAM_DISABLED_MESSAGE } = load('lib/config.ts');
  const globals = {
    isDisabledTelegramSource, TELEGRAM_DISABLED_MESSAGE,
    playbackPreparation: { current: null }, playbackGeneration: { current: 0 }, ownedPlayback: { current: null },
    activeProfileIdRef: { current: 'profile-a' }, settingsRef: { current: settings },
    // Kids gate (store.tsx): a regular profile, so channel and catchup playback proceed.
    activeProfileRef: { current: { id: 'profile-a' } }, kidsLevelOf: (profile) => (profile?.isKidsProfile ? 'OLDER_KIDS' : null), premiumAllows: () => true,
    authClient: { session: { userId: 'account-a' } }, selected: { title: 'Fixture' }, activeProfile: { id: 'profile-a' }, selectedEpisode: null,
    prepareBrowserStream: prepare, reportHomeServerPlayback: report,
    busyRef: { current: "" }, streamsRef: { current: [] }, needsAudioConversion: () => false, browserAutoplayCandidates: (streams, excluded = new Set()) => streams.filter(s => s.url && !excluded.has(s.originalUrl ?? s.url)), recordBrowserPlaybackFailure: () => {},
    setActiveChannel: () => {}, setActiveStream: (value) => { state.active = value; state.accepted.push(value); },
    setToast: (value) => state.toasts.push(value), isRawNetworkError: load('lib/playerRecovery.ts').isRawNetworkError,
    openLiveExternally: () => false, recordChannelPlayback: () => {}, buildXtreamCatchupUrl: () => 'https://iptv.example/archive.m3u8',
    window: { setTimeout: (fn) => { const id = state.timers.size + 1; state.timers.set(id, fn); return id; }, clearTimeout: (id) => state.timers.delete(id) },
    ...overrides
  };
  const select = (name) => (node) => ts.isVariableDeclaration(node) && node.name.getText() === name
    && ts.isCallExpression(node.initializer) ? node.initializer.arguments[0] : undefined;
  globals.stopOwnedPlayback = extracted('lib/store.tsx', select('stopOwnedPlayback'), globals);
  const profileEffect = extracted('lib/store.tsx', (node, source) => ts.isCallExpression(node)
    && node.expression.getText(source) === 'useEffect' && ts.isArrowFunction(node.arguments[0])
    && node.arguments[0].getText(source).includes('stopOwnedPlayback()') ? node.arguments[0] : undefined, globals);
  return { state, globals,
    play: extracted('lib/store.tsx', select('playStream'), globals),
    close: extracted('lib/store.tsx', select('closePlayer'), globals),
    playChannel: extracted('lib/store.tsx', select('playChannel'), globals),
    playCatchup: extracted('lib/store.tsx', select('playCatchup'), globals),
    profileCleanup: profileEffect()
  };
}

test('disabled build rejects saved Telegram selections before preparation or external handoff', async () => {
  const feature = load('lib/config.ts', {}, { process: { env: { NEXT_PUBLIC_TELEGRAM_ENABLED: 'false' } } });
  const forbidden = () => assert.fail('Disabled Telegram reached a playback path');
  const h = storeHarness(forbidden, forbidden, {
    isDisabledTelegramSource: feature.isDisabledTelegramSource,
    TELEGRAM_DISABLED_MESSAGE: feature.TELEGRAM_DISABLED_MESSAGE,
    settingsRef: { current: { ...settings, defaultPlayer: 'vlc' } },
    openExternalPlayer: forbidden
  });
  for (const stream of [{ addonId: 'telegram_native', url: 'https://media.example/video.mp4' },
    { url: '/tg-stream/saved-id' },
    { url: 'https://new-install.example/prepared.mp4', originalUrl: 'https://old-install.example/tg-stream/id' }]) {
    h.play(stream);
    await flush();
    assert.equal(h.state.active, null);
    assert.equal(h.state.toasts.at(-1), feature.TELEGRAM_DISABLED_MESSAGE);
  }
});

test('default build still prepares an existing Telegram selection', async () => {
  const inputs = [];
  const h = storeHarness(async stream => { inputs.push(stream); return stream; });
  h.play({ addonId: 'telegram_native', url: '/tg-stream/hosted-id' });
  await flush();
  assert.equal(inputs.length, 1);
  assert.equal(h.state.active.url, '/tg-stream/hosted-id');
});

function sessionEffect(stream, report, update = () => {}) {
  const video = new EventTarget();
  Object.assign(video, { readyState: 1, currentTime: 0, duration: 300, paused: true });
  const timers = new Set();
  const selections = [];
  const resumeAtRef = { current: 0 };
  const effect = extracted('components/player/PlayerOverlay.tsx', (node, source) =>
    ts.isCallExpression(node) && node.expression.getText(source) === 'useEffect'
      && ts.isArrowFunction(node.arguments[0]) && node.arguments[0].getText(source).includes('reportHomeServerPlayback(')
      ? node.arguments[0] : undefined, {
    stream, settings, videoRef: { current: video }, reportHomeServerPlayback: report,
    updateHomeServerPlaybackPosition: update, resumeAtRef,
    onSelectStream: (...args) => selections.push(args),
    window: { setInterval: (fn) => { timers.add(fn); return fn; }, clearInterval: (fn) => timers.delete(fn) }
  });
  const terminalFailureEffect = extracted('components/player/PlayerOverlay.tsx', (node, source) =>
    ts.isCallExpression(node) && node.expression.getText(source) === 'useEffect' && ts.isArrowFunction(node.arguments[0])
      && node.arguments[0].getText(source).includes('dispatchEvent(new Event("arvio-playback-failed"))') ? node.arguments[0] : undefined,
    { error: true, videoRef: { current: video } });
  return { video, selections, resumeAtRef, setup: effect, fail: terminalFailureEffect,
    tick: () => { for (const fn of timers) fn(); }, emit: (name) => video.dispatchEvent(new Event(name)) };
}

function progressEffect(overrides = {}) {
  const video = new EventTarget();
  Object.assign(video, { currentTime: 10, duration: 1000, paused: true, readyState: 4 });
  const window = new EventTarget();
  const document = Object.assign(new EventTarget(), { visibilityState: 'visible' });
  const calls = [];
  const scrobbles = [], watched = [], toasts = [];
  const authClient = { session: { userId: 'account-a' } };
  let now = 1_000_000;
  const setup = extracted('components/player/PlayerOverlay.tsx', (node, source) =>
    ts.isCallExpression(node) && node.expression.getText(source) === 'useEffect'
      && ts.isArrowFunction(node.arguments[0]) && node.arguments[0].getText(source).includes('lastQueuedPosition')
      ? node.arguments[0] : undefined, {
    videoRef: { current: video }, item: { id: 1, title: 'Episode', mediaType: 'tv' },
    stream: { addonId: 'fixture', addonName: 'Fixture' }, addons: [], activeProfileId: 'profile-a',
    selectedEpisode: { season: 1, episode: 3 }, authClient,
    Date: { now: () => now }, window, document, lastSavedRef: { current: 0 },
    isLiveStreamOrSportsItem: () => false, config: {}, settings: { autoPlayNext: false },
    liveTv: false, onToast: message => toasts.push(message),
    syncClient: profile => ({ scrobble: async (action, item) => scrobbles.push({ profile, action, item }) }),
    saveWatchedState: async (...args) => watched.push(args),
    saveProgress: async (...args) => { calls.push(args); }, ...overrides
  });
  const cleanup = setup();
  return { video, window, document, calls, authClient, scrobbles, watched, toasts, cleanup,
    advance: (seconds) => { now += seconds * 1000; video.currentTime += seconds; },
    emit: (name) => video.dispatchEvent(new Event(name)) };
}

test('Progress cloud checkpoints are every 30 seconds while playing, not on every time update', () => {
  const h = progressEffect();
  h.emit('timeupdate');
  assert.equal(h.calls.length, 1);
  for (let n = 0; n < 5; n++) { h.advance(5); h.emit('timeupdate'); }
  assert.equal(h.calls.length, 1);
  h.advance(5); h.emit('timeupdate');
  assert.equal(h.calls.length, 2);
  h.cleanup();
  assert.equal(h.calls.length, 2, 'unchanged teardown position is not saved twice');
});

test('A seek after playback started saves the new position immediately; the resume seek does not', () => {
  const h = progressEffect();
  h.video.currentTime = 400; h.emit('seeked');
  assert.equal(h.calls.length, 0, 'seek before playback (resume) is not a checkpoint');
  h.video.paused = false; h.emit('playing');
  h.emit('timeupdate');
  assert.equal(h.calls.length, 1);
  h.video.currentTime = 700; h.emit('seeked');
  assert.equal(h.calls.length, 2);
  assert.equal(h.calls[1][1].position_seconds, 700);
  h.cleanup();
});

test('Pause, background, pagehide, end and close bypass periodic checkpoint throttling', () => {
  for (const event of ['pause', 'background', 'pagehide', 'ended', 'close']) {
    const h = progressEffect();
    h.emit('timeupdate');
    h.advance(3);
    if (event === 'background') { h.document.visibilityState = 'hidden'; h.document.dispatchEvent(new Event('visibilitychange')); }
    else if (event === 'pagehide') h.window.dispatchEvent(new Event('pagehide'));
    else if (event === 'close') h.cleanup();
    else h.emit(event);
    assert.equal(h.calls.length, 2, event);
    assert.equal(h.calls[1][1].position_seconds, 13, event);
    assert.equal(h.calls[1][1].episode, 3);
    if (event !== 'close') h.cleanup();
  }
});

test('Progress cleanup cannot save the former profile into a new account', () => {
  const h = progressEffect();
  h.emit('timeupdate'); h.advance(5);
  h.authClient.session.userId = 'account-b';
  h.cleanup();
  assert.equal(h.calls.length, 1);
});

test('browser episode playback sends start, pause, resume and exactly one completed stop', () => {
  const h = progressEffect();
  h.video.paused = false; h.emit('playing'); h.emit('playing');
  h.video.currentTime = 330; h.video.paused = true; h.emit('pause');
  h.video.paused = false; h.emit('playing');
  h.video.currentTime = 1000; h.video.ended = true; h.video.paused = true;
  h.emit('pause'); h.emit('ended'); h.emit('arvio-tracking-stop'); h.cleanup();
  assert.deepEqual(h.scrobbles.map(c => [c.action, c.item.progress]), [['start', 1], ['pause', 33], ['start', 33], ['stop', 100]]);
  assert.ok(h.scrobbles.every(c => c.profile === 'profile-a' && c.item.tmdbId === 1 && c.item.season === 1 && c.item.episode === 3));
  assert.equal(h.watched.length, 1);
  assert.equal(h.watched[0][3], 'profile-a');
});

test('hiding and returning to a playing tab resumes tracking without extra heartbeat calls', () => {
  const h = progressEffect();
  h.video.paused = false; h.emit('playing');
  for (let n = 0; n < 20; n++) { h.advance(1); h.emit('timeupdate'); h.emit('seeked'); }
  h.document.visibilityState = 'hidden'; h.document.dispatchEvent(new Event('visibilitychange'));
  h.document.visibilityState = 'visible'; h.document.dispatchEvent(new Event('visibilitychange'));
  assert.deepEqual(h.scrobbles.map(c => c.action), ['start', 'pause', 'start']);
  h.cleanup();
});

test('closing before completion remains resumable; closing during credits marks watched', () => {
  for (const position of [450, 850, 950]) {
    const h = progressEffect();
    h.video.paused = false; h.emit('playing'); h.video.currentTime = position;
    h.emit('arvio-tracking-stop'); h.cleanup();
    assert.equal(h.scrobbles.at(-1).action, position >= 900 ? 'stop' : 'pause');
    assert.equal(h.scrobbles.at(-1).item.progress, position / 10);
    assert.equal(h.scrobbles.length, 2);
    assert.equal(h.watched.length, position >= 900 ? 1 : 0);
  }
});

test('re-render cleanup is a pause, not a watched stop during credits', () => {
  const h = progressEffect();
  h.video.paused = false; h.emit('playing'); h.video.currentTime = 950; h.cleanup();
  assert.equal(h.scrobbles.at(-1).action, 'pause');
  assert.equal(h.watched.length, 0);
});

test('tracking and cloud checkpoints include provider conversion start offsets', () => {
  const h = progressEffect({ stream: { addonName: 'Jellyfin', playbackSession: { startOffset: 500 } } });
  h.video.paused = false; h.video.currentTime = 250; h.emit('playing'); h.emit('pause');
  assert.equal(h.scrobbles[0].item.progress, 50);
  assert.equal(h.calls[0][1].position_seconds, 750);
  assert.equal(h.calls[0][1].duration_seconds, 1500);
  h.video.duration = NaN; h.video.currentTime = 0; h.cleanup();
  assert.equal(h.calls.length, 1, 'destroyed media state cannot overwrite the captured resume position');
});

test('unknown home-server IDs are never submitted to trackers as TMDB IDs', () => {
  const h = progressEffect({ item: { id: 991231, isHomeServer: true, title: 'Private file', mediaType: 'movie' } });
  h.video.paused = false; h.emit('playing'); h.emit('arvio-tracking-stop'); h.cleanup();
  assert.equal(h.scrobbles.length, 0);
  assert.equal(h.calls.length, 1, 'ARVIO cloud progress still saves');
});

test('mapped home-server titles scrobble their TMDB ID instead of local server ID', () => {
  const h = progressEffect({ item: { id: 991231, tmdbId: 42, isHomeServer: true, title: 'Mapped file', mediaType: 'movie' } });
  h.video.paused = false; h.emit('playing'); h.emit('arvio-tracking-stop'); h.cleanup();
  assert.equal(h.scrobbles[0].item.tmdbId, 42);
});

test('live TV and playback that never starts do not create watched history', () => {
  for (const liveTv of [true, false]) {
    const h = progressEffect({ liveTv });
    if (liveTv) { h.video.paused = false; h.emit('playing'); }
    h.video.currentTime = 1000; h.emit('ended'); h.emit('arvio-tracking-stop'); h.cleanup();
    assert.equal(h.scrobbles.length, 0);
    assert.equal(h.watched.length, 0);
  }
});

test('an old player cannot mark watched after switching accounts', () => {
  const h = progressEffect();
  h.video.paused = false; h.emit('playing'); h.authClient.session.userId = 'account-b';
  h.video.currentTime = 1000; h.emit('ended'); h.cleanup();
  assert.equal(h.scrobbles.length, 1);
  assert.equal(h.watched.length, 0);
  assert.equal(h.calls.length, 0);
});

test('tracker failures are reported once, without blocking cloud progress or retry polling', async () => {
  const h = progressEffect({ syncClient: () => ({ scrobble: async () => { throw new Error('HTTP 401'); } }) });
  h.video.paused = false; h.emit('playing'); h.emit('pause'); await flush();
  assert.equal(h.toasts.length, 1);
  assert.match(h.toasts[0], /tracking service/);
  assert.equal(h.calls.length, 1);
  h.cleanup();
});

function actualHomeApi(respond = async () => '') {
  const calls = [];
  const http = {
    proxiedUrl: (url, headers) => JSON.stringify({ url, headers }),
    jsonRequest: async () => ({ PlaySessionId: 'remembered-session', MediaSources: [{
      Id: 'version', Container: 'mp4', SupportsDirectPlay: true,
      MediaStreams: [{ Type: 'Video', Codec: 'h264' }, { Type: 'Audio', Codec: 'aac' }]
    }] }),
    textRequest: async (target, init = {}) => {
      const call = { ...JSON.parse(target), method: init.method, body: init.body ? JSON.parse(init.body) : undefined };
      calls.push(call);
      return respond(call);
    }
  };
  const homeserver = load('lib/homeserver.ts', { './http': http });
  return { calls, ...load('lib/homeServerPlayback.ts', { './http': http, './homeserver': homeserver,
    './capabilities': { getMediaCapabilities: () => capabilities } }, { Error }) };
}

test('preparation routes direct files without allocating a home-server session', async () => {
  const h = preparation();
  const result = await h.prepareBrowserStream(file(), settings);
  assert.equal(result.url, file().url);
  assert.equal(result.remux, false);
  assert.equal(h.calls.length, 0);
});

test('home-server preparation passes exact context, config, transcode intent and signal', async () => {
  const h = preparation();
  const controller = new AbortController();
  const selected = homeStream();
  const result = await h.prepareBrowserStream(selected, settings, { forceTranscode: true, signal: controller.signal });
  assert.equal(result.playbackSession.sessionId, 'session');
  assert.equal(h.calls[0][0], selected);
  assert.equal(h.calls[0][1], settings);
  assert.equal(h.calls[0][2].signal, controller.signal);
  assert.equal(h.calls[0][2].forceTranscode, true);
});

test('preparation preserves the actual home-server rejection instead of trying debrid conversion', async () => {
  const failure = new Error('The selected media version is no longer available. Refresh the sources.');
  const h = preparation({ home: async () => { throw failure; } });
  await assert.rejects(h.prepareBrowserStream(homeStream(), settings), (error) => error === failure);
});

test('missing URLs and pre-aborted requests are rejected before provider calls', async () => {
  const h = preparation();
  await assert.rejects(h.prepareBrowserStream({ ...file(), url: null }, settings), /no playback URL/);
  await assert.rejects(h.prepareBrowserStream(homeStream(), settings, { signal: AbortSignal.abort() }), { name: 'AbortError' });
  assert.equal(h.calls.length, 0);
});

test('remux resolves an uncached debrid URL and preserves the original provider URL', async () => {
  const h = preparation({ debrid: { parseDebridStream: () => ({ provider: 'torbox' }) } });
  const input = { ...file(), url: 'https://provider.example/file.mkv', media: { container: 'mkv', videoCodec: 'h264', audioCodec: 'dts' } };
  const result = await h.prepareBrowserStream(input, settings);
  assert.equal(result.url, 'https://cdn.example/file.mkv');
  assert.equal(result.originalUrl, input.url);
  assert.equal(result.remux, true);
});

test('provider HLS conversion preserves the selected file identity but drops original request headers/codecs', async () => {
  const requests = [];
  const info = { provider: 'torbox', infoHash: 'selected-hash', fileIndex: 3 };
  const h = preparation({ debrid: { parseDebridStream: () => info,
    resolveTranscodeStream: async (input) => { requests.push(input); return { url: 'https://cdn.example/master.m3u8' }; }
  } });
  const input = { ...file(), originalUrl: 'https://addon.example/selected-file', resumePositionSeconds: 420,
    media: { container: 'mkv', videoCodec: 'hevc', audioCodec: 'truehd', hdr: 'dv' },
    behaviorHints: { filename: 'original-DV.mkv', proxyHeaders: { request: { Authorization: 'original-header', Referer: 'https://addon.example' } } }
  };
  const result = await h.prepareBrowserStream(input, settings, { forceTranscode: true });
  assert.equal(requests.length, 1);
  assert.equal(requests[0], info);
  assert.equal(result.originalUrl, input.originalUrl);
  assert.equal(result.url, 'https://cdn.example/master.m3u8');
  assert.equal(result.transcoded, true);
  assert.equal(result.remux, false);
  assert.equal(result.transport, 'hls');
  assert.equal(result.resumePositionSeconds, 420);
  assert.equal(result.media, undefined);
  assert.equal(result.behaviorHints.proxyHeaders, undefined);
  assert.equal(input.behaviorHints.proxyHeaders.request.Authorization, 'original-header', 'Original source remains unchanged');
});

test('reopening converted HLS does not request conversion again or follow the old direct URL', async () => {
  let requests = 0;
  const h = preparation({ debrid: { parseDebridStream: () => ({ provider: 'torbox' }),
    resolveTranscodeStream: async () => { requests++; return { url: 'https://cdn.example/master.m3u8' }; }
  } });
  const input = { ...file(), url: 'https://cdn.example/master.m3u8', originalUrl: 'https://addon.example/file', transcoded: true, transport: 'hls',
    source: '4K DV TrueHD original source', remux: true };
  const result = await h.prepareBrowserStream(input, settings);
  assert.equal(result.url, input.url);
  assert.equal(result.remux, false);
  assert.equal(requests, 0);
  for (const option of ['forceRemux', 'forceTranscode']) {
    await assert.rejects(h.prepareBrowserStream(input, settings, { [option]: true }), /already attempted/);
  }
  assert.equal(requests, 0);
});

test('converted HLS is classified independently from the original file failure', () => {
  const compatibility = load('lib/streamCompatibility.ts', {
    './capabilities': { getMediaCapabilities: () => capabilities },
    './debrid': { parseDebridStream: () => ({ provider: 'torbox' }) }
  });
  const original = { ...file(), source: '4K DV TrueHD', media: { container: 'mkv', videoCodec: 'hevc', audioCodec: 'truehd' } };
  const converted = { ...original, url: 'https://cdn.example/master.m3u8', originalUrl: original.url, media: undefined, transport: 'hls', transcoded: true };
  compatibility.recordBrowserPlaybackFailure(original, 'Original video cannot decode');
  assert.equal(compatibility.streamPlayability(converted).mode, 'direct');
  assert.equal(compatibility.streamPlayability(original).mode, 'transcode');
  compatibility.recordBrowserPlaybackFailure(converted, 'Conversion unavailable', true);
  assert.equal(compatibility.streamPlayability(original).mode, 'external');
  assert.equal(compatibility.streamPlayability(converted).mode, 'external');
});

test('provider conversion rejection is shown without repeated automatic API requests', async () => {
  let requests = 0;
  const h = preparation({ debrid: { parseDebridStream: () => ({ provider: 'torbox' }),
    resolveTranscodeStream: async () => { requests++; return { error: 'Web transcoding requires the TorBox Pro plan.' }; }
  } });
  await assert.rejects(h.prepareBrowserStream(file(), settings, { forceTranscode: true }), /TorBox Pro/);
  assert.equal(requests, 1);
  await assert.rejects(h.prepareBrowserStream(file(), settings), /conversion is unavailable/);
  assert.equal(requests, 1);
});

for (const route of ['remux', 'transcode']) test(`cancellation discards a late debrid ${route} response`, async () => {
  const pending = deferred();
  const controller = new AbortController();
  const h = preparation({ debrid: {
    parseDebridStream: () => ({ provider: 'torbox' }),
    resolveDebridDirectUrl: () => pending.promise, resolveTranscodeStream: () => pending.promise
  } });
  const result = h.prepareBrowserStream(file(), settings, { [route === 'remux' ? 'forceRemux' : 'forceTranscode']: true, signal: controller.signal });
  controller.abort();
  pending.resolve({ url: 'https://cdn.example/result' });
  await assert.rejects(result, { name: 'AbortError' });
});

test('provider conversion errors reach the caller verbatim', async () => {
  const h = preparation({ debrid: { parseDebridStream: () => ({ provider: 'torbox' }),
    resolveTranscodeStream: async () => ({ error: 'Transcoding permission denied' }) } });
  await assert.rejects(h.prepareBrowserStream(file(), settings, { forceTranscode: true }), /Transcoding permission denied/);
});

test('forced audio remux cannot bypass an unsupported video or Dolby Vision gate', async () => {
  const h = preparation();
  for (const media of [{ videoCodec: 'hevc' }, { videoCodec: 'h264', hdr: 'Dolby Vision' }]) {
    await assert.rejects(h.prepareBrowserStream({ ...file(), media }, settings, { forceRemux: true }), /HEVC|Dolby Vision/);
  }
});

test('Dolby Vision conversion keeps the manually selected file and propagates failures', async () => {
  const input = { ...file(), description: 'Mayday.2160p.DV.HDR10+.MP4', media: { videoCodec: 'hevc' } };
  let requested;
  const provider = { provider: 'torbox', fileName: 'selected.mp4' };
  const h = preparation({ debrid: {
    parseDebridStream: () => provider,
    resolveTranscodeStream: async (info) => { requested = info; return { error: 'Provider conversion unavailable' }; }
  } });
  await assert.rejects(h.prepareBrowserStream(input, settings), /Provider conversion unavailable/);
  assert.equal(requested, provider);
});

test('an audio file is never sent to the missing-video recovery', () => {
  let monitored = false;
  const effect = extracted('components/player/PlayerOverlay.tsx', (node, source) =>
    ts.isCallExpression(node) && node.expression.getText(source) === 'useEffect'
      && ts.isArrowFunction(node.arguments[0]) && node.arguments[0].getText(source).includes('monitorVideoFrames(')
      ? node.arguments[0] : undefined, {
    booted: true, liveTv: false, videoRef: { current: {} }, stream: { ...file(), url: 'https://cdn.test/episode.mp3' },
    isAudioOnlySource: (url) => url.endsWith('.mp3'),
    monitorVideoFrames: () => { monitored = true; return () => {}; }
  });
  assert.equal(effect(), undefined);
  assert.equal(monitored, false);
});

for (const converted of [false, true]) test(`missing video ${converted ? 'after conversion stops with an error' : 'requests conversion of the same file'}`, () => {
  const stream = { ...file(), transcoded: converted };
  const video = { pause: () => { paused = true; } };
  let missing, paused = false, failure = false;
  const selections = [];
  const toasts = [];
  const failures = [];
  const effect = extracted('components/player/PlayerOverlay.tsx', (node, source) =>
    ts.isCallExpression(node) && node.expression.getText(source) === 'useEffect'
      && ts.isArrowFunction(node.arguments[0]) && node.arguments[0].getText(source).includes('monitorVideoFrames(')
      ? node.arguments[0] : undefined, {
    booted: true, liveTv: false, videoRef: { current: video }, stream, isAudioOnlySource: () => false,
    monitorVideoFrames: (_, callback) => { missing = callback; return () => {}; },
    browserConversionAfter: () => null, canProviderTranscode: () => true,
    recordBrowserPlaybackFailure: (...args) => failures.push(args),
    onSelectStream: (...args) => selections.push(args), tryNextSource: () => false,
    failureDiagnosticRef: { current: {} }, setErrorDetail: () => {},
    setError: (value) => { failure = value; }, setBuffering: () => {}, setShowControls: () => {},
    onToast: (message) => toasts.push(message)
  });
  effect();
  missing();
  assert.equal(paused, true);
  assert.equal(failure, converted);
  assert.equal(failures[0][0], stream);
  assert.equal(failures[0][2], converted);
  assert.equal(selections.length, converted ? 0 : 1);
  if (!converted) { assert.equal(selections[0][0], stream); assert.equal(selections[0][1].forceTranscode, true); }
  assert.doesNotMatch(toasts.join(' '), /switching source/i);
});

test('store forwards preparation errors to the visible toast and does not mount a failed source', async () => {
  const h = storeHarness(async () => { throw new Error('Plex refused playback. Check server availability and transcoding permissions.'); });
  h.play(homeStream());
  await flush();
  assert.equal(h.state.active, null);
  assert.equal(h.state.toasts.at(-1), 'Plex refused playback. Check server availability and transcoding permissions.');
  assert.equal(h.state.timers.size, 0);
});

test('store stops a late cancelled prepared session using its captured credentials after profile replacement', async () => {
  const api = actualHomeApi();
  const prepared = await api.prepareHomeServerPlayback(homeStream(), settings);
  const pending = deferred();
  const p = preparation({ home: () => pending.promise });
  const h = storeHarness(p.prepareBrowserStream, api.reportHomeServerPlayback);
  h.play(homeStream());
  h.globals.playbackPreparation.current.abort();
  h.globals.activeProfileIdRef.current = 'profile-b';
  h.globals.settingsRef.current = { homeServers: [{ ...server, url: 'https://wrong.example', token: 'wrong-token', userId: 'wrong-user' }] };
  pending.resolve(prepared);
  await flush();
  assert.equal(h.state.active, null);
  assert.equal(api.calls.length, 1);
  assert.equal(new URL(api.calls[0].url).hostname, 'original.example');
  assert.equal(api.calls[0].headers['X-Emby-Token'], 'original-token');
  assert.equal(api.calls[0].body.PlaySessionId, 'remembered-session');
});

test('store timeout cancels negotiation and stops a later prepared result without mounting it', async () => {
  const pending = deferred();
  const stopped = [];
  let signal;
  const h = storeHarness((_stream, _settings, options) => { signal = options.signal; return pending.promise; }, async (...args) => { stopped.push(args); });
  h.play(homeStream());
  [...h.state.timers.values()][0]();
  assert.equal(signal.aborted, true);
  pending.resolve(preparedStream());
  await flush();
  assert.equal(h.state.active, null);
  assert.equal(stopped[0][2], 'stop');
  assert.match(h.state.toasts.at(-1), /did not respond/);
});

test('store invalidates a superseded preparation without stopping the newer session', async () => {
  const a = deferred(), b = deferred();
  const reports = [];
  let count = 0;
  const h = storeHarness(() => ++count === 1 ? a.promise : b.promise, async (stream, _settings, event) => reports.push([stream.playbackSession.sessionId, event]));
  h.play(homeStream()); h.play(homeStream());
  a.resolve(preparedStream('old')); b.resolve(preparedStream('new'));
  await flush();
  assert.equal(h.state.active.playbackSession.sessionId, 'new');
  assert.deepEqual(reports, [['old', 'stop']]);
});

test('session effect captures absolute playhead without sending final stop during effect cleanup', async () => {
  const reports = [];
  const selected = preparedStream(); selected.playbackSession.startOffset = 100;
  const h = sessionEffect(selected, async (_stream, _settings, event, options) => reports.push({ event, ...options }));
  const cleanup = h.setup();
  h.video.currentTime = 25; h.video.paused = false; h.emit('playing');
  h.video.currentTime = 26; h.emit('timeupdate');
  h.tick(); cleanup(); await flush();
  assert.deepEqual(reports.map((report) => [report.event, report.positionSeconds]), [['start', 125], ['progress', 126]]);
});

test('terminal startup errors release the home-server session without waiting for overlay unmount', async () => {
  const reports = [];
  const h = sessionEffect(preparedStream(), async (_stream, _settings, event) => reports.push(event));
  const cleanup = h.setup();
  h.video.error = { code: 3 }; h.fail(); await flush();
  try { assert.ok(reports.includes('stop'), `Reports after fatal startup error: ${JSON.stringify(reports)}`); }
  finally { cleanup(); }
});

test('a naturally ended title reports home-server stop while the overlay remains open', async () => {
  const reports = [];
  const h = sessionEffect(preparedStream(), async (_stream, _settings, event) => reports.push(event));
  const cleanup = h.setup();
  h.video.paused = false; h.emit('playing');
  h.video.currentTime = 300; h.video.paused = true; h.video.ended = true; h.emit('timeupdate'); h.emit('ended');
  await flush();
  try { assert.ok(reports.includes('stop'), `Reports after ended: ${JSON.stringify(reports)}`); }
  finally { cleanup(); }
});

test('nonzero HLS offsets use a full-title duration in Plex reports', async () => {
  const reports = [];
  const selected = preparedStream(); selected.playbackSession.startOffset = 120;
  const h = sessionEffect(selected, async (_stream, _settings, event, options) => reports.push({ event, ...options }));
  const cleanup = h.setup();
  h.video.duration = 180; h.video.currentTime = 10; h.video.paused = false; h.emit('playing');
  await flush();
  try { assert.equal(reports[0].positionSeconds, 130); assert.equal(reports[0].durationSeconds, 300); }
  finally { cleanup(); }
});

test('an accepted session cancelled before VideoPlayer commits still gets stopped', async () => {
  const stopped = [];
  const h = storeHarness(async () => preparedStream(), async (...args) => stopped.push(args));
  h.play(homeStream()); await flush();
  assert.equal(h.state.active.playbackSession.sessionId, 'session');
  // Model close/profile teardown before React commits the scheduled player render.
  h.close(); await flush();
  assert.equal(h.state.active, null);
  assert.equal(stopped.length, 1, 'An accepted-but-unmounted session has no cleanup owner');
});

test('React effect replay keeps the owned session alive and deduplicates start reporting', async () => {
  const api = actualHomeApi();
  const selected = await api.prepareHomeServerPlayback(homeStream(), settings);
  const h = sessionEffect(selected, api.reportHomeServerPlayback, api.updateHomeServerPlaybackPosition);
  const firstCleanup = h.setup(); firstCleanup();
  const cleanup = h.setup();
  h.video.paused = false; h.emit('playing'); h.emit('playing'); await flush();
  try { assert.equal(api.calls.filter((call) => new URL(call.url).pathname === '/Sessions/Playing').length, 1,
    `Provider requests: ${JSON.stringify(api.calls.map((call) => new URL(call.url).pathname))}`); }
  finally { cleanup(); await api.reportHomeServerPlayback(selected, settings, 'stop'); }
});

test('forcing remux of an already-transcoded home stream renegotiates on the same server', async () => {
  const h = preparation();
  const input = { ...preparedStream(), url: 'https://original.example/Videos/item/master.m3u8', originalUrl: file().url,
    transport: 'hls', transcoded: true, media: { container: 'ts', videoCodec: 'h264', audioCodec: 'aac' } };
  const result = await h.prepareBrowserStream(input, settings, { forceRemux: true });
  assert.notEqual(result.remux && result.transport === 'hls', true, `File-remux input: ${result.url}`);
  assert.equal(h.calls.length, 1);
  assert.equal(h.calls[0][0], input);
  assert.equal(h.calls[0][2].forceTranscode, true);
});

for (const action of ['new selection', 'channel', 'catchup', 'profile cleanup']) {
  test(`store releases accepted session on ${action} before any player effect mounts`, async () => {
    const reports = [];
    const h = storeHarness(async () => preparedStream(), async (...args) => reports.push(args));
    h.play(homeStream()); await flush();
    const originalSettings = h.globals.ownedPlayback.current.settings;
    h.globals.settingsRef.current = { homeServers: [], defaultPlayer: 'browser' };
    if (action === 'new selection') h.play(file());
    if (action === 'channel') h.playChannel({ name: 'Channel', streamUrl: 'https://iptv.example/live.m3u8' });
    if (action === 'catchup') h.playCatchup({ name: 'Channel' }, { title: 'Archive' });
    if (action === 'profile cleanup') h.profileCleanup();
    await flush();
    assert.equal(reports.length, 1);
    assert.equal(reports[0][2], 'stop');
    assert.equal(reports[0][1], originalSettings);
  });
}

test('timeupdate snapshots survive effect cleanup and let store-only close report the current playhead', async () => {
  const api = actualHomeApi();
  const selected = await api.prepareHomeServerPlayback(homeStream(), settings);
  const store = storeHarness(async () => selected, api.reportHomeServerPlayback);
  store.play(homeStream()); await flush();
  const effect = sessionEffect(selected, api.reportHomeServerPlayback, api.updateHomeServerPlaybackPosition);
  const cleanup = effect.setup();
  effect.video.currentTime = 61.25; effect.video.paused = false; effect.emit('timeupdate');
  assert.equal(api.calls.length, 0, 'snapshot updates are local');
  cleanup(); assert.equal(api.calls.length, 0, 'effect cleanup does not release store ownership');
  store.close(); await flush();
  assert.equal(api.calls[0].body.PositionTicks, 612500000);
});

test('playing after ended asks the store for a new session instead of restarting the stopped session', async () => {
  const reports = [];
  const h = sessionEffect(preparedStream(), async (_stream, _settings, event) => reports.push(event));
  const cleanup = h.setup();
  h.video.paused = false; h.emit('playing');
  h.video.currentTime = 300; h.video.paused = true; h.emit('ended');
  h.video.currentTime = 12; h.video.paused = false; h.emit('playing');
  await flush();
  assert.deepEqual(reports, ['start', 'stop']);
  assert.equal(h.selections.length, 1);
  assert.equal(h.selections[0][1].forceBrowser, true);
  assert.equal(h.resumeAtRef.current, 12);
  cleanup();
});

test('new selection clears the stopped source while its replacement is still preparing', async () => {
  const pending = deferred();
  const reports = [];
  let count = 0;
  const h = storeHarness(() => ++count === 1 ? Promise.resolve(preparedStream('old')) : pending.promise,
    async (stream, _settings, event) => reports.push([stream.playbackSession.sessionId, event]));
  h.play(homeStream()); await flush();
  assert.equal(h.state.active.playbackSession.sessionId, 'old');
  h.play(homeStream());
  assert.equal(h.state.active, null);
  assert.equal(h.globals.ownedPlayback.current, null);
  pending.resolve(preparedStream('new')); await flush();
  assert.deepEqual(reports, [['old', 'stop']]);
  assert.equal(h.state.active.playbackSession.sessionId, 'new');
});

for (const [label, selected, episode, explicit, expected] of [
  ['unwatched movie', { mediaType: 'movie', resumePositionSeconds: 120 }, null, undefined, 120],
  ['watched movie', { mediaType: 'movie', resumePositionSeconds: 120, isWatched: true }, null, undefined, undefined],
  ['same episode', { mediaType: 'tv', seasonNumber: 2, episodeNumber: 3, resumePositionSeconds: 90 }, { season: 2, episode: 3 }, undefined, 90],
  ['different episode', { mediaType: 'tv', seasonNumber: 2, episodeNumber: 3, resumePositionSeconds: 90 }, { season: 2, episode: 4 }, undefined, undefined],
  ['explicit restart', { mediaType: 'movie', resumePositionSeconds: 120 }, null, 0, 0],
  ['source-switch resume', { mediaType: 'movie', resumePositionSeconds: 120 }, null, 140, 140]
]) test(`store applies resume to ${label} without crossing episode boundaries`, async () => {
  const inputs = [];
  const h = storeHarness(async (input) => { inputs.push(input); return input; }, undefined,
    { selected, selectedEpisode: episode });
  h.play({ ...homeStream(), ...(explicit === undefined ? {} : { resumePositionSeconds: explicit }) });
  await flush();
  assert.equal(inputs[0].resumePositionSeconds, expected);
});

test('in-player selection wrapper carries the absolute current position across component remount', () => {
  const selected = preparedStream(); selected.playbackSession.startOffset = 120;
  const selections = [];
  const select = extracted('components/player/PlayerOverlay.tsx', (node) => ts.isVariableDeclaration(node)
    && node.name.getText() === 'onSelectStream' && ts.isCallExpression(node.initializer) ? node.initializer.arguments[0] : undefined,
    { videoRef: { current: { currentTime: 15, readyState: 4 } }, resumeAtRef: { current: 0 },
      stream: selected, selectStream: (...args) => selections.push(args) });
  select(homeStream(), { forceTranscode: true });
  assert.equal(selections[0][0].resumePositionSeconds, 135);
  assert.equal(selections[0][1].forceTranscode, true);
});

test('observer retries a failed start POST on later playing and deduplicates only acknowledged starts', async () => {
  let attempts = 0;
  const api = actualHomeApi(async (call) => {
    if (new URL(call.url).pathname === '/Sessions/Playing' && ++attempts === 1) {
      throw new Error('Start POST temporarily unavailable');
    }
    return '';
  });
  const selected = await api.prepareHomeServerPlayback(homeStream(), settings);
  const observer = sessionEffect(selected, api.reportHomeServerPlayback, api.updateHomeServerPlaybackPosition);
  const cleanup = observer.setup();
  try {
    observer.video.paused = false;
    observer.video.currentTime = 10;
    observer.emit('playing'); await flush();
    assert.equal(attempts, 1);
    observer.video.currentTime = 15;
    observer.emit('playing'); await flush();
    assert.equal(attempts, 2, 'A failed request must not mark the observer started permanently');
    observer.video.currentTime = 20;
    observer.emit('playing'); await flush();
    assert.equal(attempts, 2, 'A successful retry must suppress later duplicate starts');
    assert.deepEqual(api.calls.map((call) => [call.method, call.body.PositionTicks]), [
      ['POST', 100000000], ['POST', 150000000]
    ]);
  } finally {
    cleanup();
    await api.reportHomeServerPlayback(selected, settings, 'stop');
  }
  assert.equal(api.calls.at(-1).body.PositionTicks, 200000000);
});

test('browser resume remains separate from zero-offset home-server negotiation', async () => {
  const h = preparation();
  const selected = { ...homeStream(), resumePositionSeconds: 125 };
  await h.prepareBrowserStream(selected, settings, { forceTranscode: true });
  assert.equal(h.calls[0][0].resumePositionSeconds, 125);
  assert.equal(h.calls[0][2].startTime ?? 0, 0);
});

// advanceEpisode applies the same bounded preferred-source wait as the details
// Play button (lib/autoplaySelection.ts), with an empty device preference.
function autoplayPreferenceGlobals(preference = {}) {
  const selection = load('lib/autoplaySelection.ts');
  return {
    loadAutoplayPreference: () => preference,
    orderByPreference: selection.orderByPreference,
    isPreferredAutoplaySource: selection.isPreferredAutoplaySource,
    parseDebridStream: (url) => (String(url).includes('/torbox/') ? { provider: 'torbox' } : null)
  };
}

// advanceEpisode shares the next-episode lookup and search with the Up next
// prefetch (resolveNextEpisode / startNextSearch): extract them with the same globals.
function withNextEpisodeHelpers(globals) {
  const scope = { ...globals, nextSearchRef: { current: null } };
  const pick = (name) => extracted('lib/store.tsx', (node) => ts.isVariableDeclaration(node)
    && node.name.getText() === name && ts.isCallExpression(node.initializer)
    ? node.initializer.arguments[0] : undefined, scope);
  scope.resolveNextEpisode = pick('resolveNextEpisode');
  scope.startNextSearch = pick('startNextSearch');
  return scope;
}

function advanceHarness(sources, preference) {
  const selected = { id: 42, mediaType: 'tv', seasonNumber: 1, episodeNumber: 3, isWatched: false };
  const selections = [];
  const progressive = deferred();
  const h = storeHarness(async (input) => input, undefined, { selected, selectedEpisode: { season: 1, episode: 3 } });
  const advance = extracted('lib/store.tsx', (node) => ts.isVariableDeclaration(node)
    && node.name.getText() === 'advanceEpisode' && ts.isCallExpression(node.initializer)
    ? node.initializer.arguments[0] : undefined, withNextEpisodeHelpers({
    ...h.globals,
    sourceGeneration: { current: 0 }, addonsRef: { current: [] },
    nextLocalEpisode: (item) => item,
    getSeasonEpisodes: async () => [{ episodeNumber: 4, name: 'Next episode' }],
    playbackPlan: () => ({ route: 'here', method: 'direct' }), browserPlaybackTier: () => 0,
    setSelectedEpisode: () => {}, setSelected: () => {}, setStreams: () => {}, mergeStreams: () => {},
    // The fast free host answers first; the debrid/preferred addon later.
    getStreamsProgressive: async (_addons, _item, _season, _episode, publish) => { publish(sources.fast); await progressive.promise; publish(sources.late); return []; },
    appendHomeServerSources: async () => [], appendVodSources: async () => [], appendTelegramSources: async () => [],
    ...autoplayPreferenceGlobals(preference),
    // Like sourcePickerScore: debrid outranks a free host at equal quality.
    needsAudioConversion: () => false, browserAutoplayCandidates: (streams) => [...new Map(streams.map((s) => [s.url, s])).values()]
      .sort((a, b) => Number(b.url.includes('/torbox/')) - Number(a.url.includes('/torbox/'))),
    playStream: (stream) => selections.push(stream)
  }));
  return { advance, selections, progressive, timers: h.state.timers };
}

test('next episode waits briefly for a debrid source instead of the fastest addon', async () => {
  const fast = { url: 'https://free.example/e4.mp4', addonId: 'free' };
  const debrid = { url: 'https://tio.example/torbox/key12345/hash/4', addonId: 'torrentio' };
  const h = advanceHarness({ fast: [fast], late: [debrid] });
  const running = h.advance();
  await flush();
  assert.equal(h.selections.length, 0, 'the first free-host row must not win by default');
  h.progressive.resolve();
  assert.equal(await running, true);
  assert.equal(h.selections.length, 1);
  assert.equal(h.selections[0].url, debrid.url);
});

test('next episode settles on the best available source when the preferred one never arrives', async () => {
  const fast = { url: 'https://free.example/e4.mp4', addonId: 'free' };
  const h = advanceHarness({ fast: [fast], late: [] });
  const running = h.advance();
  await flush();
  // The bounded preferred-source window elapses.
  [...h.timers.values()].forEach((fire) => fire());
  assert.equal(h.selections.length, 1);
  assert.equal(h.selections[0].url, fast.url);
  h.progressive.resolve();
  assert.equal(await running, true);
  assert.equal(h.selections.length, 1, 'never starts two sources');
});

test('after the window, the next arriving source starts at once', async () => {
  const late = { url: 'https://free.example/late.mp4', addonId: 'free' };
  const h = advanceHarness({ fast: [], late: [late] });
  const running = h.advance();
  await flush();
  [...h.timers.values()].forEach((fire) => fire());
  assert.equal(h.selections.length, 0, 'nothing to play yet');
  h.progressive.resolve();
  assert.equal(await running, true);
  assert.equal(h.selections[0].url, late.url);
});

test('next episode starts immediately with the addon that last played on this device', async () => {
  const fast = { url: 'https://mine.example/e4.mp4', addonId: 'mine' };
  const h = advanceHarness({ fast: [fast], late: [] }, { addonId: 'mine' });
  const running = h.advance();
  await flush();
  assert.equal(h.selections.length, 1);
  h.progressive.resolve();
  await running;
});

test('advanceEpisode starts at zero despite playStream retaining the previous episode resume closure', async () => {
  const selected = { id: 42, mediaType: 'tv', seasonNumber: 1, episodeNumber: 3,
    resumePositionSeconds: 1500, isWatched: false };
  const selectedEpisode = { season: 1, episode: 3 };
  const inputs = [];
  const selections = [];
  const updates = {};
  const candidate = homeStream();
  const h = storeHarness(async (input) => { inputs.push(input); return input; }, undefined,
    { selected, selectedEpisode });
  const advance = extracted('lib/store.tsx', (node) => ts.isVariableDeclaration(node)
    && node.name.getText() === 'advanceEpisode' && ts.isCallExpression(node.initializer)
    ? node.initializer.arguments[0] : undefined, withNextEpisodeHelpers({
    ...h.globals,
    sourceGeneration: { current: 0 }, addonsRef: { current: [] },
    nextLocalEpisode: (item) => item,
    getSeasonEpisodes: async () => [{ episodeNumber: 4, name: 'Next episode' }],
    playbackPlan: () => ({ route: 'here' }),
    // React setters schedule a render; the current playStream closure stays stale.
    setSelectedEpisode: (value) => { updates.episode = value; },
    setSelected: (update) => { updates.selected = update(selected); },
    setStreams: () => {}, mergeStreams: () => {},
    getStreamsProgressive: async () => [],
    appendHomeServerSources: async () => [candidate],
    appendVodSources: async () => [], appendTelegramSources: async () => [],
    ...autoplayPreferenceGlobals(),
    playStream: (...args) => { selections.push(args); h.play(...args); }
  }));
  assert.equal(await advance(), true);
  await flush();
  assert.equal(updates.episode.episode, 4);
  assert.equal(updates.selected.episodeNumber, 4);
  assert.equal(h.globals.selected.episodeNumber, 3);
  assert.equal(h.globals.selected.resumePositionSeconds, 1500);
  assert.equal(selections.length, 1);
  assert.equal(selections[0][0].resumePositionSeconds, 0);
  assert.equal(selections[0][0].autoSelect, true);
  assert.equal(selections[0][1].forceBrowser, true);
  assert.equal(inputs.length, 1);
  assert.equal(inputs[0].resumePositionSeconds, 0);
  assert.equal(h.state.active.resumePositionSeconds, 0);
  assert.equal(candidate.resumePositionSeconds, undefined);
});


test('autoplay ignores external player preferences and falls through preparation failures', async () => {
  const attempts=[];
  const bad={url:'https://media.example/broken.mp4',autoSelect:true};
  const good={url:'https://media.example/working.mp4'};
  const h=storeHarness(async stream=>{attempts.push(stream.url);if(stream.url===bad.url)throw new Error('Unavailable');return stream;},undefined,{
    settingsRef:{current:{...settings,defaultPlayer:'vlc'}},streamsRef:{current:[bad,good]},
    openExternalPlayer:()=>assert.fail('Autoplay must never launch an external player')
  });
  h.play(bad);await flush();
  assert.deepEqual(attempts,[bad.url,good.url]);
  assert.equal(h.state.active.url,good.url);
  assert.equal(h.state.active.autoSelect,true);
});

test('autoplay timeout aborts a source and tries the next browser candidate', async () => {
  let firstSignal;
  const first={url:'https://media.example/slow.mp4',autoSelect:true};
  const second={url:'https://media.example/good.mp4'};
  const h=storeHarness((s,_settings,o)=>{if(s.url===first.url){firstSignal=o.signal;return new Promise(()=>{});}return Promise.resolve(s);},undefined,{streamsRef:{current:[first,second]}});
  h.play(first);[...h.state.timers.values()][0]();await flush();
  assert.equal(firstSignal.aborted,true);assert.equal(h.state.active.url,second.url);
});

test('autoplay exhaustion is bounded and gives a manual Sources recovery action', async () => {
  let calls=0;const stream={url:'https://media.example/down.mp4',autoSelect:true};
  const h=storeHarness(async()=>{calls++;throw new Error('Down');},undefined,{streamsRef:{current:[stream]}});
  h.play(stream);await flush();assert.equal(calls,1);assert.equal(h.state.active,null);
  assert.match(h.state.toasts.at(-1),/Open Sources/);
});


test('autoplay waits for a late progressive source before declaring exhaustion', async()=>{
 const bad={url:'https://media.example/bad.mp4',autoSelect:true},good={url:'https://media.example/late.mp4'};
 const rows={current:[bad]},busy={current:'Finding sources'};
 const h=storeHarness(async s=>{if(s.url===bad.url)throw Error('Down');return s;},undefined,{streamsRef:rows,busyRef:busy});
 h.play(bad);await flush();assert.equal(h.state.active,null);
 rows.current.push(good);busy.current='';for(const fn of [...h.state.timers.values()])fn();await flush();
 assert.equal(h.state.active.url,good.url);
});


test('addon visibility is queued locally even when its cloud save fails',async()=>{
  const settings=[];
  const toggle=extracted('lib/store.tsx',node=>ts.isVariableDeclaration(node)&&node.name.getText()==='setAddonsState'&&ts.isCallExpression(node.initializer)?node.initializer.arguments[0]:undefined,{
    persistAddons:async(_next,options)=>{options.onLocalSave();throw Error('Cloud sync pending');},
    updateSettings:patch=>settings.push(patch)
  });
  await assert.rejects(toggle([{id:'enabled-again',enabled:true},{id:'still-disabled',enabled:false}]),/Cloud sync pending/);
  assert.equal(settings.length,1);assert.equal(Array.from(settings[0].disabledAddonIds).join(','),'still-disabled');
});

test('the next episode search started at Up next is reused when advancing', async () => {
  let searches = 0;
  const debrid = { url: 'https://tio.example/torbox/key12345/hash/4', addonId: 'torrentio' };
  const h = storeHarness(async (input) => input, undefined, { selected: { id: 42, mediaType: 'tv', seasonNumber: 1, episodeNumber: 3 }, selectedEpisode: { season: 1, episode: 3 } });
  const selections = [];
  const scope = withNextEpisodeHelpers({
    ...h.globals, sourceGeneration: { current: 0 }, addonsRef: { current: [] },
    nextLocalEpisode: (item) => item,
    getSeasonEpisodes: async () => [{ episodeNumber: 4, name: 'Next episode' }],
    playbackPlan: () => ({ route: 'here', method: 'direct' }),
    setSelectedEpisode: () => {}, setSelected: () => {}, setStreams: () => {}, mergeStreams: () => {},
    getStreamsProgressive: async (_a, _i, _s, _e, publish) => { searches += 1; publish([debrid]); return []; },
    appendHomeServerSources: async () => [], appendVodSources: async () => [], appendTelegramSources: async () => [],
    ...autoplayPreferenceGlobals(),
    needsAudioConversion: () => false, browserAutoplayCandidates: (streams) => streams,
    playStream: (stream) => selections.push(stream)
  });
  const prefetch = extracted('lib/store.tsx', (node) => ts.isVariableDeclaration(node)
    && node.name.getText() === 'prefetchNextEpisode' && ts.isCallExpression(node.initializer) ? node.initializer.arguments[0] : undefined, scope);
  const advance = extracted('lib/store.tsx', (node) => ts.isVariableDeclaration(node)
    && node.name.getText() === 'advanceEpisode' && ts.isCallExpression(node.initializer) ? node.initializer.arguments[0] : undefined, scope);
  await prefetch();
  await flush();
  assert.equal(searches, 1);
  assert.equal(await advance(), true);
  assert.equal(searches, 1, 'no second search');
  assert.equal(selections[0].url, debrid.url);
});
