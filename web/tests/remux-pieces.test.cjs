const test = require('node:test');
const assert = require('node:assert/strict');
const mb = require('mediabunny');
const mp4box = require('mp4box');
const { load } = require('./load.cjs');
const { cutIntervals, createCutUnmarker } = load('lib/remuxPieces.ts');

const FPS = 24;
/** Frames in stored order; `group` is the order in which each group of frames is stored. */
function frames(seconds, { interval = 10, group = [0] } = {}) {
  const list = [{ type: 'key', n: 0 }];
  for (let base = 1; base < seconds * FPS; base += group.length) {
    for (const offset of group) list.push({ type: (base + offset) % (interval * FPS) === 0 ? 'key' : 'delta', n: base + offset });
  }
  return list.map(({ type, n }) => ({ type, timestamp: n / FPS }));
}
async function run(list) {
  const out = [];
  for await (const entry of cutIntervals((async function* () { yield* list; })())) out.push(entry);
  assert.deepEqual(out.map((entry) => entry.packet), list, 'every frame, in the same order');
  return out;
}

test('every keyframe interval is cut, about every second', async () => {
  const cuts = (await run(frames(25))).filter((entry) => entry.cut).map((entry) => entry.packet.timestamp);
  // Not at the keyframes themselves (10 and 20), nor where too few frames follow to be sure.
  assert.deepEqual(cuts, Array.from({ length: 24 }, (_, i) => i + 1).filter((time) => time % 10));
  assert.equal((await run(frames(5, { interval: 1 }))).some((entry) => entry.cut), false);
  assert.equal((await run([])).length, 0);
});

test('a cut never separates frames that are shown in another order', async () => {
  // Stored as P B B b b, the way encoders with a B-frame pyramid do.
  const out = await run(frames(25, { group: [4, 2, 0, 1, 3] }));
  const at = out.flatMap((entry, index) => entry.cut ? [index] : []);
  assert.ok(at.length >= 7);
  for (const index of at) {
    const before = Math.max(...out.slice(0, index).map((entry) => entry.packet.timestamp));
    assert.ok(out.slice(index).every((entry) => entry.packet.timestamp > before));
  }
  // One late frame that belongs before the cut: no cut there.
  const list = frames(3);
  const [late] = list.splice(20, 1);
  list.splice(30, 0, late);
  const cut = (await run(list)).find((entry) => entry.cut);
  assert.ok(cut.packet.timestamp > 30 / FPS);
});

test('pieces cut halfway an interval are not labelled as keyframes', async () => {
  const keyData = Buffer.from('AAAACmWIhDomKAAJAuA=', 'base64');
  const deltaData = Buffer.from('AAAABUGaIBSl', 'base64');
  const decoderConfig = { codec: 'avc1.42c00a', codedWidth: 16, codedHeight: 16,
    description: Buffer.from('AULACv/hABVnQsAK2nsBEAAAAwAQAAADACDxImoBAARozg/I', 'base64') };
  const cuts = new Set();
  const unmark = createCutUnmarker(cuts);
  const file = mp4box.createFile(false);
  let position = 0;
  const output = new mb.Output({ format: new mb.Mp4OutputFormat({ fastStart: 'fragmented', minimumFragmentDuration: 1 }),
    target: new mb.StreamTarget(new WritableStream({ write({ data }) {
      const piece = data.slice();
      unmark(piece);
      file.appendBuffer(Object.assign(piece.buffer, { fileStart: position }));
      position += piece.length;
    } })) });
  const source = new mb.EncodedVideoPacketSource('avc');
  output.addVideoTrack(source);
  await output.start();
  let index = 0;
  for await (const { packet, cut } of cutIntervals((async function* () { yield* frames(13); })())) {
    if (cut) cuts.add(index);
    index++;
    await source.add(new mb.EncodedPacket(packet.type === 'key' ? keyData : deltaData, cut ? 'key' : packet.type, packet.timestamp, 1 / FPS), { decoderConfig });
  }
  source.close();
  await output.finalize();
  assert.ok(file.moofs.length >= 10, `short pieces, got ${file.moofs.length}`);
  const sync = [];
  let frame = 0;
  for (const moof of file.moofs) for (const { tfhd, truns } of moof.trafs) for (const run of truns) {
    for (let i = 0; i < run.sample_count; i++, frame++) {
      const flags = i === 0 && run.flags & 0x4 ? run.first_sample_flags : run.flags & 0x400 ? run.sample_flags[i] : tfhd.default_sample_flags;
      if (!(flags & 0x10000)) sync.push(frame);
    }
  }
  assert.equal(frame, 13 * FPS);
  assert.deepEqual(sync, [0, 240]);
});
