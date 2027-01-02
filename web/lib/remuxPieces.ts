// The muxer only cuts at keyframes, often 10 seconds apart: 100 MB and more in a heavy
// film. Nothing of that plays until all of it has its sound, and it has to wait in
// memory, so every interval is cut in short pieces. Browsers accept a piece that goes on
// halfway an interval, as long as its first frame is not labelled a keyframe (unmarkCuts).

type Frame = { type: "key" | "delta"; timestamp: number };
/** No codec reorders frames further than this. */
const REORDER_FRAMES = 16;
const DELTA_FLAGS = 0x01010000;

/** Marks where keyframe intervals can be cut: about every `seconds`, never between frames that are shown in another order. */
export async function* cutIntervals<T extends Frame>(packets: AsyncIterable<T>, seconds = 1): AsyncGenerator<{ packet: T; cut: boolean }> {
  const ahead: T[] = [];
  let latest = -Infinity;
  let last = -Infinity;
  let ending = false;
  const next = () => {
    const packet = ahead.shift()!;
    const cut = !ending && packet.type === "delta" && packet.timestamp >= last + seconds
      && packet.timestamp > latest && ahead.every((later) => later.timestamp > latest);
    if (cut || packet.type === "key") last = packet.timestamp;
    latest = Math.max(latest, packet.timestamp);
    return { packet, cut };
  };
  for await (const packet of packets) {
    ahead.push(packet);
    // Frames after a keyframe never belong before the ones already stored ahead of it
    // by more than the reorder distance, so this much is enough to be sure of a cut.
    while (ahead.length > REORDER_FRAMES) yield next();
  }
  // The end of the film: too few frames left to be sure, so no more cuts.
  ending = true;
  while (ahead.length) yield next();
}

/** Labels the frames at `cuts` (counted over all frames of the video track) as ordinary frames again, in place. */
export function createCutUnmarker(cuts: ReadonlySet<number>, videoTrackId = 1) {
  let frames = 0;
  return (data: Uint8Array) => {
    const view = new DataView(data.buffer, data.byteOffset, data.byteLength);
    const boxes = function* (from: number, to: number) {
      for (let at = from; at + 8 <= to;) {
        const size = view.getUint32(at) === 1 && at + 16 <= to ? Number(view.getBigUint64(at + 8)) : view.getUint32(at);
        if (size < 8) return;
        yield { type: String.fromCharCode(...data.subarray(at + 4, at + 8)), start: at + 8, end: Math.min(at + size, to) };
        at += size;
      }
    };
    for (const moof of boxes(0, data.length)) if (moof.type === "moof") for (const traf of boxes(moof.start, moof.end)) if (traf.type === "traf") {
      let video = false;
      let defaults = -1;
      for (const box of boxes(traf.start, traf.end)) {
        if (box.type === "tfhd") {
          video = view.getUint32(box.start + 4) === videoTrackId;
          const given = view.getUint32(box.start) & 0xffffff;
          // base data offset, description index, duration and size come before the flags.
          defaults = given & 0x20 ? box.start + 8 + (given & 0x1 ? 8 : 0) + (given & 0x2 ? 4 : 0) + (given & 0x8 ? 4 : 0) + (given & 0x10 ? 4 : 0) : -1;
        }
        if (box.type !== "trun" || !video) continue;
        const flags = view.getUint32(box.start) & 0xffffff;
        const count = view.getUint32(box.start + 4);
        let at = box.start + 8 + (flags & 0x1 ? 4 : 0);
        if (flags & 0x4) { if (cuts.has(frames)) view.setUint32(at, DELTA_FLAGS); at += 4; }
        if (flags & 0x400) {
          const before = (flags & 0x100 ? 4 : 0) + (flags & 0x200 ? 4 : 0);
          const step = before + 4 + (flags & 0x800 ? 4 : 0);
          for (let i = 0; i < count; i++) if (cuts.has(frames + i)) view.setUint32(at + i * step + before, DELTA_FLAGS);
        }
        // A piece of one frame: its label stands in the header of the piece.
        if (!(flags & 0x404) && count === 1 && defaults >= 0 && cuts.has(frames)) view.setUint32(defaults, DELTA_FLAGS);
        frames += count;
      }
    }
  };
}
