const test = require('node:test');
const assert = require('node:assert/strict');
const mb = require('mediabunny');
const { load } = require('./load.cjs');

// Encoded 16x16 black H.264 samples; timestamps below model a 40-second GOP.
// The worker uses the real MP4 muxer; no browser, ffmpeg, file or provider is needed.
const keyData = Buffer.from('AAAACmWIhDomKAAJAuA=', 'base64');
const deltaData = Buffer.from('AAAABUGaIBSl', 'base64');
const decoderConfig = {
  codec: 'avc1.42c00a', codedWidth: 16, codedHeight: 16,
  description: Buffer.from('AULACv/hABVnQsAK2nsBEAAAAwAQAAADACDxImoBAARozg/I', 'base64')
};
const flush = () => new Promise(setImmediate);

function workerHarness(t, packets, fetch = async () => { throw new Error('Unexpected fetch'); }, audioPackets = [], overrides = {}) {
  const messages = [];
  const waits = [];
  const timers = new Map();
  const outputs = [];
  const budgets = [];
  const { RemuxBufferBudget } = load('lib/remuxBufferBudget.ts', { mp4box: require('mp4box') }, { Error });
  class Budget extends RemuxBufferBudget {
    constructor() { super(); budgets.push(this); }
  }
  let options;
  let lastPacketTime;
  const emit = (message) => {
    messages.push(message);
    for (const waiter of [...waits]) {
      if (waiter.predicate(message)) {
        waits.splice(waits.indexOf(waiter), 1);
        waiter.resolve(message);
      }
    }
  };
  const video = {
    codec: 'avc', rotation: 0, id: 7,
    getCodecParameterString: async () => decoderConfig.codec,
    getDecoderConfig: async () => decoderConfig, ...overrides.video
  };
  const audio = {
    codec: 'aac', languageCode: 'eng', numberOfChannels: 2,
    getName: async () => 'Main audio',
    getCodecParameterString: async () => 'mp4a.40.2', canDecode: async () => true,
    getDecoderConfig: async () => ({ codec: 'mp4a.40.2', sampleRate: 48000, numberOfChannels: 2,
      description: new Uint8Array([0x11, 0x90]) })
  };
  class InputMock {
    async getFormat() { return { name: 'Matroska' }; }
    async getPrimaryVideoTrack() { return video; }
    async getAudioTracks() { return audioPackets.length ? [audio] : []; }
    async getDurationFromMetadata() { return overrides.writtenDuration ?? null; }
    async computeDuration() { return 90; }
  }
  class UrlSourceMock {
    constructor(_url, value) { options = value; }
  }
  class PacketSinkMock {
    constructor(track) { this.isAudio = track === audio; }
    async getKeyPacket() { return packets[0]; }
    async getFirstPacket() { return this.isAudio ? audioPackets[0] : packets[0]; }
    async getPacket() { return this.getFirstPacket(); }
    async *packets() {
      for (const packet of this.isAudio ? audioPackets : packets) {
        if (this.isAudio) await flush();
        else lastPacketTime = packet.timestamp;
        yield packet;
      }
    }
  }
  class Output extends mb.Output {
    constructor(config) { super(config); outputs.push(this); }
  }
  const port = {
    postMessage(message) {
      emit(message);
      if (message.type === 'chunk' && !overrides.holdAck?.(message)) queueMicrotask(() => port.onmessage({ data: { type: 'ack', id: message.id } }));
    }
  };
  load('lib/remux.worker.ts', {
    mediabunny: { ...mb, Input: InputMock, UrlSource: UrlSourceMock, EncodedPacketSink: PacketSinkMock, Output },
    './remuxProtocol': load('lib/remuxProtocol.ts'),
    './remuxBufferBudget': { RemuxBufferBudget: Budget },
    './remuxPieces': load('lib/remuxPieces.ts'),
    './dialogueDownmix': load('lib/dialogueDownmix.ts'),
    './mkvSubtitles': load('lib/mkvSubtitles.ts'),
    './dolbyVision': overrides.dolbyVision ?? { probeDolbyVision: async () => { throw new Error('Non-HEVC must not trigger Dolby Vision reads'); }, canExtractHdr10BaseLayer: () => false }
  }, {
    self: port, WritableStream, fetch, Error, TypeError,
    setTimeout: (callback, ms) => {
      const timer = {};
      timers.set(timer, { callback, ms });
      if (ms === 80) emit({ type: 'throttled', timestamp: lastPacketTime });
      return timer;
    },
    clearTimeout: (timer) => timers.delete(timer)
  });
  t.after(async () => {
    for (const output of outputs) if (!['finalized', 'canceled'].includes(output.state)) await output.cancel();
    timers.clear();
  });
  return {
    messages, timers, budgets,
    options: () => options,
    send: (data) => port.onmessage({ data }),
    waitFor: (predicate) => {
      const message = messages.find(predicate);
      return message ? Promise.resolve(message) : new Promise((resolve) => waits.push({ predicate, resolve }));
    },
    fireTimers: (ms) => {
      for (const [id, timer] of [...timers]) {
        if (timer.ms === ms) { timers.delete(id); timer.callback(); }
      }
    }
  };
}

async function probe(harness) {
  harness.send({ type: 'probe', url: 'https://fixture.invalid/film.mkv', audioCodecs: ['mp4a.40.2'] });
  return harness.waitFor(({ type }) => type === 'probe');
}

test('The worker verifies the selected HEVC track and refuses profile 5 before emitting media', async (t) => {
  const helpers = load('lib/dolbyVision.ts', { './dolbyVisionProbeClient': {} });
  let options;
  const h = workerHarness(t, [], undefined, [], { video: { codec: 'hevc' }, dolbyVision: { ...helpers,
    probeDolbyVision: async (_url, value) => { options = value; return { status: 'present', trackId: 7, codec: 'hevc', nalLengthSize: 4,
      config: { profile: 5, compatibilityId: 0, baseLayer: true, enhancementLayer: false, rpu: true } }; }
  } });
  const { probe: result } = await probe(h);
  assert.equal(options.trackId, 7);
  assert.equal(result.videoPlayable, false);
  assert.match(result.videoReason, /profile 5/);
  h.send({ type: 'start', generation: 0, time: 0, audioIndex: -1 });
  await h.waitFor(({ type }) => type === 'error');
  assert.equal(h.messages.some(({ type }) => type === 'chunk'), false);
});

test('Profile 8.1 extraction is enabled only by confirmed file metadata, while normal HEVC remains valid', async (t) => {
  const helpers = load('lib/dolbyVision.ts', { './dolbyVisionProbeClient': {} });
  for (const metadata of [
    { status: 'present', trackId: 7, codec: 'hevc', nalLengthSize: 4,
      config: { profile: 8, compatibilityId: 1, baseLayer: true, enhancementLayer: false, rpu: true } },
    { status: 'absent', trackId: 7 },
    { status: 'unknown', reason: 'range-not-supported' }
  ]) {
    const h = workerHarness(t, [], undefined, [], { video: { codec: 'hevc' },
      dolbyVision: { ...helpers, probeDolbyVision: async () => metadata } });
    const { probe: result } = await probe(h);
    assert.equal(result.videoPlayable, metadata.status !== 'unknown');
    assert.equal(result.hdr10BaseLayer, metadata.status === 'present');
  }
});

test('HEVC probe advertises the hvc1 sample entry written by the MP4 muxer', async (t) => {
  const helpers = load('lib/dolbyVision.ts', { './dolbyVisionProbeClient': {} });
  const h = workerHarness(t, [], undefined, [], {
    video: { codec: 'hevc', getCodecParameterString: async () => 'hev1.2.4.L153.B0' },
    dolbyVision: { ...helpers, probeDolbyVision: async () => ({ status: 'absent', trackId: 7 }) }
  });
  const { probe: result } = await probe(h);
  assert.equal(result.videoCodec, 'hvc1.2.4.L153.B0');
  assert.equal(result.videoPlayable, true);
});

test('A 40-second GOP emits a real MP4 media fragment before waiting for the playback clock', { timeout: 5000 }, async (t) => {
  const packets = Array.from({ length: 90 }, (_, timestamp) => {
    const key = timestamp % 40 === 0;
    return new mb.EncodedPacket(key ? keyData : deltaData, key ? 'key' : 'delta', timestamp, 1, timestamp);
  });
  const worker = workerHarness(t, packets);
  await probe(worker);
  worker.send({ type: 'start', generation: 0, time: 0, audioIndex: -1 });
  const stopped = await worker.waitFor(({ type }) => type === 'throttled' || type === 'error');
  assert.equal(stopped.type, 'throttled');
  // It waits at a cut 25 seconds ahead of the playhead, where the piece before it is complete.
  assert.equal(stopped.timestamp, 26 + 16, 'the frames read ahead to be sure of a cut');
  const chunks = worker.messages.filter(({ type }) => type === 'chunk');
  assert.ok(chunks.some(({ data }) => Buffer.from(data).includes(Buffer.from('moof'))), 'A fragment must precede clock-driven throttling');
  assert.equal(worker.messages.some(({ type }) => type === 'end'), false);

  worker.send({ type: 'clock', time: 70 });
  worker.fireTimers(80);
  const finished = await worker.waitFor(({ type }) => type === 'end' || type === 'error');
  assert.equal(finished.type, 'end');
  const output = Buffer.concat(worker.messages.filter(({ type }) => type === 'chunk').map(({ data }) => Buffer.from(data)));
  const input = new mb.Input({ formats: mb.ALL_FORMATS, source: new mb.BufferSource(output) });
  try {
    assert.equal((await input.getFormat()).name, 'MP4');
    assert.equal(await input.computeDuration(), 90);
    const video = await input.getPrimaryVideoTrack();
    assert.equal(video.codec, 'avc');
    const sink = new mb.EncodedPacketSink(video);
    assert.equal((await sink.getKeyPacket(65)).timestamp, 40);
  } finally { input.dispose(); }
});

test('A single GOP over 24 MiB still fails with an actionable error', { timeout: 5000 }, async (t) => {
  const tooLarge = new mb.EncodedPacket(new Uint8Array(24 * 1024 * 1024 + 1), 'key', 0, 1);
  const worker = workerHarness(t, [tooLarge]);
  await probe(worker);
  worker.send({ type: 'start', generation: 0, time: 0, audioIndex: -1 });
  const result = await worker.waitFor(({ type }) => type === 'error' || type === 'throttled' || type === 'end');
  assert.equal(result.type, 'error');
  assert.match(result.message, /keyframes.*bounded browser playback/i);
  assert.match(result.message, /server conversion or an external player/i);
});

for (const packetMiB of [8, 10, 12]) {
  test(`${packetMiB * 2} MiB GOPs are not mistaken for oversized fragments while audio catches up`, { timeout: 15000 }, async (t) => {
    const data = new Uint8Array(packetMiB * 1024 * 1024);
    data.set(keyData);
    const packets = Array.from({ length: 10 }, (_, i) => new mb.EncodedPacket(data, i % 2 ? 'delta' : 'key', i, 1, i));
    const audio = packets.map((_, i) => new mb.EncodedPacket(new Uint8Array([0x21, 0x10, 0x04, 0x60]), 'key', i, 1, i));
    const worker = workerHarness(t, packets, undefined, audio);
    await probe(worker);
    worker.send({ type: 'start', generation: 0, time: 0, audioIndex: 0 });
    worker.send({ type: 'clock', time: 100 });
    for (let i = 0; i < 1000 && !worker.messages.some(({ type }) => type === 'end' || type === 'error'); i++) {
      await flush();
      worker.fireTimers(80);
    }
    const error = worker.messages.find(({ type }) => type === 'error');
    assert.equal(error, undefined, error?.message);
    assert.ok(worker.messages.some(({ type }) => type === 'end'));
    assert.equal(worker.budgets[0].pendingBytes, 0, 'All video and audio bytes must be released, including queued GOPs');
    const output = Buffer.concat(worker.messages.filter(({ type }) => type === 'chunk').map(({ data }) => Buffer.from(data)));
    const input = new mb.Input({ formats: mb.ALL_FORMATS, source: new mb.BufferSource(output) });
    try {
      assert.equal(await input.computeDuration(), 10);
      assert.equal((await input.getAudioTracks()).length, 1);
      assert.equal((await new mb.EncodedPacketSink(await input.getPrimaryVideoTrack()).getKeyPacket(7)).timestamp, 6);
    } finally { input.dispose(); }
  });
}

test('The independent queue limit cannot be bypassed by frequent keyframes or audio packets', () => {
  const { RemuxBufferBudget } = load('lib/remuxBufferBudget.ts', { mp4box: require('mp4box') });
  const budget = new RemuxBufferBudget();
  budget.addVideo(16 * 1024 * 1024, true);
  assert.equal(budget.full, false);
  for (let i = 0; i < 5; i++) budget.addVideo(16 * 1024 * 1024, true);
  assert.equal(budget.full, true, 'the picture waits for its sound long before the limit');
  assert.equal(budget.pendingBytes, 96 * 1024 * 1024);
  assert.throws(() => budget.addVideo(1, true), /interleaved.*memory limit/);
  assert.throws(() => budget.add(1), /interleaved.*memory limit/);
});

for (const audioTimes of [
  Array.from({ length: 40 }, (_, i) => i),
  [10, 11, 12, 30, 31], // Delayed start, gap and audio ending before video.
]) {
  test(`High-bitrate video stays bounded while slower audio catches up (${audioTimes.length} packets)`, { timeout: 15000 }, async (t) => {
    const data = new Uint8Array(1024 * 1024);
    data.set(keyData);
    const packets = Array.from({ length: 40 }, (_, i) => new mb.EncodedPacket(data, i % 2 ? 'delta' : 'key', i, 1, i));
    const audio = audioTimes.map((i) => new mb.EncodedPacket(new Uint8Array([0x21, 0x10, 0x04, 0x60]), 'key', i, 1, i));
    const worker = workerHarness(t, packets, undefined, audio);
    await probe(worker);
    worker.send({ type: 'start', generation: 0, time: 0, audioIndex: 0 });
    worker.send({ type: 'clock', time: 100 });
    for (let i = 0; i < 500 && !worker.messages.some(({ type }) => type === 'end' || type === 'error'); i++) {
      await flush();
      worker.fireTimers(80);
    }
    const error = worker.messages.find(({ type }) => type === 'error');
    assert.equal(error, undefined, error?.message);
    assert.ok(worker.messages.some(({ type }) => type === 'end'), 'Both tracks must finish without waiting on each other');
    assert.ok(worker.messages.filter(({ type, data }) => type === 'chunk' && Buffer.from(data).includes(Buffer.from('moof'))).length > 5);
  });
}

test('Range-ignorant responses are cancelled without retry or a leaked deadline', async (t) => {
  let cancelled = 0;
  const worker = workerHarness(t, [], async () => new Response(new ReadableStream({ cancel() { cancelled++; } }), { status: 200 }));
  await probe(worker);
  const options = worker.options();
  const caller = new AbortController();
  await assert.rejects(options.fetchFn('https://fixture.invalid/film.mkv', {
    headers: { Range: 'bytes=500-' }, signal: caller.signal
  }), /range requests/);
  assert.equal(cancelled, 1);
  assert.equal(options.getRetryDelay(1, new Error('Range unsupported')), null);
  assert.equal(worker.timers.size, 0);
});

test('A file the page may not read gives up after one quick retry', async (t) => {
  const worker = workerHarness(t, []);
  await probe(worker);
  const retry = worker.options().getRetryDelay;
  assert.equal(retry(1, new Error('Range unsupported')), null);
  assert.equal(retry(1, new DOMException('Playback cancelled', 'AbortError')), null);
  assert.equal(retry(1, new TypeError('Invalid media packet')), null);
  assert.equal(retry(1, new TypeError('Failed to fetch')), 0.35);
  assert.equal(retry(2, new TypeError('Failed to fetch')), null);
  assert.equal(retry(1, new TypeError('Load failed')), null);
});

test('A dropped connection while playing is waited out, capped per minute across the input', async (t) => {
  const worker = workerHarness(t, [], async () => new Response(new Uint8Array([1, 2, 3]), { status: 206 }));
  await probe(worker);
  const options = worker.options();
  await (await options.fetchFn('https://fixture.invalid/film.mkv', { headers: { Range: 'bytes=0-2' } })).arrayBuffer();
  const lost = () => new TypeError('Failed to fetch');
  assert.deepEqual([1, 2, 3, 4, 5, 6].map((attempt) => options.getRetryDelay(attempt, lost())), [0.35, 1, 2, 4, 8, null]);
  assert.deepEqual([1, 1, 1, 1].map((attempt) => options.getRetryDelay(attempt, new TypeError('Network error'))), [0.35, 0.35, 0.35, null]);
  const now = Date.now;
  t.after(() => { Date.now = now; });
  Date.now = () => now() + 61_000;
  assert.equal(options.getRetryDelay(1, lost()), 0.35, 'a hiccup later in the film gets its own retries');
});

test('Fetch headers and stalled range bodies both have 15-second deadlines', async (t) => {
  for (const phase of ['headers', 'body']) {
    let requestSignal;
    const worker = workerHarness(t, [], async (_url, init) => {
      requestSignal = init.signal;
      if (phase === 'headers') return new Promise((_, reject) => {
        init.signal.addEventListener('abort', () => reject(init.signal.reason), { once: true });
      });
      return new Response(new ReadableStream({
        start(controller) {
          init.signal.addEventListener('abort', () => controller.error(init.signal.reason), { once: true });
        }
      }), { status: 206, headers: { 'Content-Range': 'bytes 0-999/1000' } });
    });
    await probe(worker);
    const pending = worker.options().fetchFn('https://fixture.invalid/film.mkv', { headers: { Range: 'bytes=0-' } });
    const operation = phase === 'headers' ? pending : (await pending).body.getReader().read();
    const rejected = assert.rejects(operation, /abort/i);
    await flush();
    assert.ok([...worker.timers.values()].some(({ ms }) => ms === 15000));
    worker.fireTimers(15000);
    await rejected;
    assert.equal(requestSignal.aborted, true);
    assert.equal(worker.timers.size, 0);
  }
});

test('IPTV files read one range at a time and reuse the panel redirect within one playback (#849)', async (t) => {
  const panel = 'https://panel.invalid/movie/u/p/7.mkv';
  const server = 'https://edge.invalid/stream/token/7.mkv';
  const requests = [];
  let edgeDown = false;
  const ranged = (url, redirected) => {
    const response = new Response(new ReadableStream({ start(controller) { controller.close(); } }), { status: 206, headers: { 'Content-Range': 'bytes 0-0/1000' } });
    return redirected ? Object.defineProperties(response, { redirected: { value: true }, url: { value: url } }) : response;
  };
  const fetch = async (url) => {
    requests.push(String(url));
    if (String(url) === panel) return ranged(server, true);
    if (edgeDown) return new Response('', { status: 403 });
    return ranged(server, false);
  };
  const read = (options) => options.fetchFn(panel, { headers: { Range: 'bytes=0-' } }).then((response) => response.body?.cancel());
  const h = workerHarness(t, [], fetch);
  h.send({ type: 'probe', url: panel, audioCodecs: ['mp4a.40.2'], iptv: true });
  await h.waitFor(({ type }) => type === 'probe');
  assert.equal(h.options().parallelism, 1);
  for (let i = 0; i < 3; i++) await read(h.options());
  assert.deepEqual(requests, [panel, server, server], 'the panel is asked once');
  edgeDown = true;
  await read(h.options());
  assert.deepEqual(requests.slice(3), [server, panel], 'a refused target is forgotten and the panel asked again');

  // Other sources keep mediabunny's defaults and always request their own URL.
  requests.length = 0;
  edgeDown = false;
  const other = workerHarness(t, [], fetch);
  other.send({ type: 'probe', url: panel, audioCodecs: ['mp4a.40.2'] });
  await other.waitFor(({ type }) => type === 'probe');
  assert.equal(other.options().parallelism, undefined);
  for (let i = 0; i < 2; i++) await read(other.options());
  assert.deepEqual(requests, [panel, panel]);
});

test('A jump while the previous run is still writing starts the new run', { timeout: 5000 }, async (t) => {
  const packets = Array.from({ length: 600 }, (_, i) => new mb.EncodedPacket(i % 240 === 0 ? keyData : deltaData, i % 240 === 0 ? 'key' : 'delta', i / 24, 1 / 24, i));
  for (const written of [1, 2, 3, 4]) {
    // The player is still busy with piece number `written` when the viewer jumps.
    let chunks = 0;
    const worker = workerHarness(t, packets, undefined, [], { holdAck: ({ generation }) => generation === 0 && ++chunks >= written });
    await probe(worker);
    worker.send({ type: 'start', generation: 0, time: 0, audioIndex: -1 });
    while (chunks < written) await flush();
    for (let i = 0; i < 20; i++) await flush();
    worker.send({ type: 'start', generation: 1, time: 0, audioIndex: -1 });
    worker.send({ type: 'clock', time: 30 });
    const last = await worker.waitFor((message) => message.type === 'error' || (message.type === 'end' && message.generation === 1));
    assert.equal(last.type, 'end', `${written}: ${last.message}`);
  }
});

test('A jump in a heavy film waits for its sound from the keyframe on, not from the jump', { timeout: 20000 }, async (t) => {
  // 4 MiB a second; the nearest keyframe the file lists is 20 seconds before the jump.
  const data = Buffer.concat([deltaData, Buffer.alloc(1024 * 1024)]);
  data.writeUInt32BE(data.length - 4);
  const packets = Array.from({ length: 160 }, (_, i) => new mb.EncodedPacket(i % 4 === 0 ? Buffer.concat([keyData, data]) : data, i % 4 === 0 ? 'key' : 'delta', i / 4, 1 / 4, i));
  const audio = Array.from({ length: 1875 }, (_, i) => new mb.EncodedPacket(new Uint8Array(200), 'key', i * 1024 / 48000, 1024 / 48000, i));
  const worker = workerHarness(t, packets, undefined, audio);
  await probe(worker);
  worker.send({ type: 'start', generation: 0, time: 20, audioIndex: 0 });
  worker.send({ type: 'clock', time: 60 });
  const pump = setInterval(() => worker.fireTimers(80), 5);
  const last = await worker.waitFor(({ type }) => type === 'end' || type === 'error');
  clearInterval(pump);
  assert.equal(last.type, 'end', last.message);
});

test('Frames that build on the skipped part are left out after a jump', { timeout: 5000 }, async (t) => {
  // Stored order: keyframe at 2 s, then two frames shown before it, then the rest.
  const times = [2, 1.5, 1.75, 2.25, 2.5, 2.75, 3];
  const packets = times.map((time, i) => new mb.EncodedPacket(i ? deltaData : keyData, i ? 'delta' : 'key', time, 1 / 4, i));
  const worker = workerHarness(t, packets);
  await probe(worker);
  worker.send({ type: 'start', generation: 0, time: 2, audioIndex: -1 });
  const last = await worker.waitFor(({ type }) => type === 'end' || type === 'error');
  assert.equal(last.type, 'end', last.message);
  const input = new mb.Input({ formats: mb.ALL_FORMATS, source: new mb.BufferSource(Buffer.concat(worker.messages.filter(({ type }) => type === 'chunk').map(({ data }) => Buffer.from(data)))) });
  try {
    const shown = [];
    for await (const packet of new mb.EncodedPacketSink(await input.getPrimaryVideoTrack()).packets()) shown.push(packet.timestamp);
    assert.deepEqual(shown, [2, 2.25, 2.5, 2.75, 3]);
  } finally { input.dispose(); }
});
