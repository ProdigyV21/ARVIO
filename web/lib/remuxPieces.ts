// The muxer only cuts at keyframes, often 10 seconds apart. Until the sound of all
// that is converted nothing can play, so the first interval is cut in short pieces.
// Browsers accept a piece that goes on halfway an interval, as long as its first
// frame is not labelled a keyframe (unmarkCuts).

type Frame = { type: "key" | "delta"; timestamp: number };
/** No codec reorders frames further than this. */
const REORDER_FRAMES = 16;
const DELTA_FLAGS = 0x01010000;

/** Marks where the first keyframe interval can be cut: about every `seconds`, never between frames that are shown in another order. */
export async function* cutFirstInterval<T extends Frame>(packets: AsyncIterable<T>, seconds = 1): AsyncGenerator<{ packet: T; cut: boolean }> {
  const ahead: T[] = [];
  let latest = -Infinity;
  let lastCut: number | undefined;
  let first = true;
  let started = false;
  let complete = false;
  const next = () => {
    const packet = ahead.shift()!;
    if (lastCut === undefined) lastCut = packet.timestamp;
    else if (packet.type === "key") first = false;
    const cut = first && packet.type === "delta" && packet.timestamp >= lastCut + seconds
      && packet.timestamp > latest && ahead.every((later) => later.timestamp > latest);
    if (cut) lastCut = packet.timestamp;
    latest = Math.max(latest, packet.timestamp);
    return { packet, cut };
  };
  for await (const packet of packets) {
    ahead.push(packet);
    // Read ahead no further than the keyframe that ends the first interval.
    if (started && packet.type === "key") complete = true;
    started = true;
    while (ahead.length > (complete ? 0 : REORDER_FRAMES)) yield next();
  }
  // The end of the film: too few frames left to be sure, so no more cuts.
  first = false;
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
      for (const box of boxes(traf.start, traf.end)) {
        if (box.type === "tfhd") video = view.getUint32(box.start + 4) === videoTrackId;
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
        frames += count;
      }
    }
  };
}
