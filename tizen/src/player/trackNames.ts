// What a film file says about its own tracks: language, name and "forced". AVPlay passes on little of
// that, and some TVs nothing at all, so the start of an MKV is read as well.
export interface TrackName { kind: "audio" | "text"; picture: boolean; language: string; name: string; forced: boolean }
const LIMIT = 2 * 1024 * 1024;
const TRACKS = 0x1654ae6b, CLUSTER = 0x1f43b675, SEGMENT = 0x18538067, HEAD = 0x1a45dfa3;

/** One element: its id, where its content starts and its size (-1: unknown). */
function element(bytes: Uint8Array, at: number): { id: number; from: number; size: number } | null {
  let width = 1;
  while (width <= 4 && !(bytes[at] & (0x100 >> width))) width++;
  if (width > 4 || at + width >= bytes.length) return null;
  let id = 0;
  for (let index = 0; index < width; index++) id = id * 256 + bytes[at + index];
  const from = at + width;
  let length = 1;
  while (length <= 8 && !(bytes[from] & (0x100 >> length))) length++;
  if (length > 8 || from + length > bytes.length) return null;
  let size = bytes[from] & (0xff >> length), open = size === (0xff >> length);
  for (let index = 1; index < length; index++) { size = size * 256 + bytes[from + index]; open = open && bytes[from + index] === 0xff; }
  return { id, from: from + length, size: open ? -1 : size };
}
function inside(bytes: Uint8Array, from: number, to: number) {
  const found: Array<{ id: number; from: number; to: number }> = [];
  for (let at = from; at < to;) {
    const next = element(bytes, at);
    if (!next || next.size < 0 || next.from + next.size > to) break;
    found.push({ id: next.id, from: next.from, to: next.from + next.size });
    at = next.from + next.size;
  }
  return found;
}
/** The tracks of an MKV or WebM; null: not such a file, or none before the film; undefined: more of it is needed. */
export function namesIn(bytes: Uint8Array): TrackName[] | null | undefined {
  if (bytes.length < 64) return undefined;
  const head = element(bytes, 0);
  if (!head || head.id !== HEAD || head.size < 0) return null;
  const segment = element(bytes, head.from + head.size);
  if (!segment) return undefined;
  if (segment.id !== SEGMENT) return null;
  for (let at = segment.from; at < bytes.length;) {
    const next = element(bytes, at);
    if (!next) return undefined;
    if (next.id === CLUSTER || next.size < 0) return null;
    const to = next.from + next.size;
    if (next.id === TRACKS) {
      if (to > bytes.length) return undefined;
      const text = new TextDecoder(), names: TrackName[] = [];
      for (const entry of inside(bytes, next.from, to)) {
        if (entry.id !== 0xae) continue;
        // Without a language the file means English.
        let kind = 0, codec = "", language = "eng", newer = "", name = "", forced = false;
        for (const field of inside(bytes, entry.from, entry.to)) {
          const data = bytes.subarray(field.from, field.to), words = () => text.decode(data).replace(/\0+$/, "").trim();
          if (field.id === 0x83) kind = data[0];
          else if (field.id === 0x86) codec = words();
          else if (field.id === 0x22b59c) language = words();
          else if (field.id === 0x22b59d) newer = words();
          else if (field.id === 0x536e) name = words();
          else if (field.id === 0x55aa) forced = data[data.length - 1] === 1;
        }
        const spoken = newer || language;
        if (kind === 2 || kind === 0x11) names.push({ kind: kind === 2 ? "audio" : "text", picture: !/^(S_TEXT|S_ASS|S_SSA|D_WEBVTT)/.test(codec), language: /^(und|mis|zxx)?$/i.test(spoken) ? "" : spoken, name, forced });
      }
      return names;
    }
    at = to;
  }
  return undefined;
}

export async function readTrackNames(url: string): Promise<TrackName[] | null> {
  if (!/^https?:/i.test(url) || /\.(m3u8|mpd|mp4|m4v|mov|avi|ts)(\?|$)/i.test(url)) return null;
  // Panels of IPTV providers count connections: a second one can end the film.
  if (/\/(movie|series)\/[^/]+\/[^/]+\/\d+/.test(url)) return null;
  const stop = new AbortController(), late = window.setTimeout(() => stop.abort(), 15_000);
  try {
    const answer = await fetch(url, { headers: { range: `bytes=0-${LIMIT - 1}` }, signal: stop.signal });
    if (!answer.ok || !answer.body) return null;
    const reader = answer.body.getReader();
    let bytes = new Uint8Array(0);
    for (;;) {
      const { done, value } = await reader.read();
      if (value) { const more = new Uint8Array(bytes.length + value.length); more.set(bytes); more.set(value, bytes.length); bytes = more; }
      const names = namesIn(bytes);
      if (names !== undefined) return names;
      if (done || bytes.length >= LIMIT) return null;
    }
  } catch { return null; } finally { window.clearTimeout(late); stop.abort(); }
}

/** The names for a list of tracks the player gives, in the same order. A player may leave out picture subtitles. */
export function namesFor(names: TrackName[] | null, kind: TrackName["kind"], count: number): TrackName[] | null {
  const own = names?.filter((name) => name.kind === kind) ?? [];
  if (own.length === count) return own;
  const text = own.filter((name) => !name.picture);
  return kind === "text" && text.length === count ? text : null;
}
