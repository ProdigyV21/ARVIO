// The colours of a cover (Android's Palette and CoverTint.kt), and covers in the size they show.
import { useEffect, useState } from "react";

export interface Tint { background: string; accent: string }
type Rgb = [number, number, number];

/** Deezer serves a cover in the size that is asked; other sources have one size. */
export const coverOf = (url: string | null | undefined, size: 56 | 250 | 500 | 1000) => url ? url.includes(".dzcdn.net/images/") ? url.replace(/\/\d+x\d+-/, `/${size}x${size}-`) : url : null;

function draw(source: string): Promise<Uint8ClampedArray | null> {
  return new Promise((resolve) => {
    const image = new Image();
    image.crossOrigin = "anonymous";
    image.onerror = () => resolve(null);
    image.onload = () => {
      try {
        const canvas = document.createElement("canvas"), size = 56;
        canvas.width = canvas.height = size;
        const context = canvas.getContext("2d")!;
        context.drawImage(image, 0, 0, size, size);
        resolve(context.getImageData(0, 0, size, size).data);
      } catch { resolve(null); }
    };
    image.src = source;
  });
}
async function pixels(url: string): Promise<Uint8ClampedArray | null> {
  const direct = await draw(url);
  if (direct) return direct;
  // A server at home that does not let a page read its pictures does answer the app.
  try {
    const local = URL.createObjectURL(await (await fetch(url)).blob());
    try { return await draw(local); } finally { URL.revokeObjectURL(local); }
  } catch { return null; }
}

function hsl([r, g, b]: Rgb): Rgb {
  const max = Math.max(r, g, b) / 255, min = Math.min(r, g, b) / 255, delta = max - min, light = (max + min) / 2;
  if (delta === 0) return [0, 0, light];
  const [x, y, z] = [r / 255, g / 255, b / 255];
  const hue = max === x ? ((y - z) / delta + 6) % 6 : max === y ? (z - x) / delta + 2 : (x - y) / delta + 4;
  return [hue * 60, delta / (1 - Math.abs(2 * light - 1)), light];
}
interface Swatch { rgb: Rgb; count: number; hsl: Rgb }
/** At most 16 colours that stand for the picture: the box of colours is cut in two where it is widest. */
function swatches(data: Uint8ClampedArray): Swatch[] {
  const counts = new Map<number, number>();
  for (let at = 0; at < data.length; at += 4) {
    const key = (data[at] >> 3) << 10 | (data[at + 1] >> 3) << 5 | data[at + 2] >> 3;
    counts.set(key, (counts.get(key) ?? 0) + 1);
  }
  const wide = (key: number): Rgb => [(key >> 10 & 31) * 255 / 31, (key >> 5 & 31) * 255 / 31, (key & 31) * 255 / 31];
  // Nearly black, nearly white and skin tones say little about a cover.
  const useful = Array.from(counts, ([key, count]) => ({ rgb: wide(key), count })).filter(({ rgb }) => { const [h, s, l] = hsl(rgb); return l > 0.05 && l < 0.95 && !(h >= 10 && h <= 37 && s <= 0.82); });
  if (!useful.length) return [];
  type Box = typeof useful;
  const range = (box: Box) => [0, 1, 2].map((channel) => { const values = box.map(({ rgb }) => rgb[channel]); return Math.max(...values) - Math.min(...values); });
  const boxes: Box[] = [useful];
  while (boxes.length < 16) {
    let widest = -1, most = 0;
    boxes.forEach((box, index) => { const size = range(box).reduce((all, side) => all * (side + 1), 1); if (box.length > 1 && size > most) { most = size; widest = index; } });
    if (widest < 0) break;
    const box = boxes[widest], sides = range(box), channel = sides.indexOf(Math.max(...sides));
    box.sort((a, b) => a.rgb[channel] - b.rgb[channel]);
    const half = box.reduce((sum, { count }) => sum + count, 0) / 2;
    let sum = 0, cut = 0;
    while (cut < box.length - 1 && sum + box[cut].count <= half) sum += box[cut++].count;
    boxes.splice(widest, 1, box.slice(0, Math.max(1, cut)), box.slice(Math.max(1, cut)));
  }
  return boxes.map((box) => {
    const count = box.reduce((sum, entry) => sum + entry.count, 0);
    const rgb = [0, 1, 2].map((channel) => Math.round(box.reduce((sum, entry) => sum + entry.rgb[channel] * entry.count, 0) / count)) as Rgb;
    return { rgb, count, hsl: hsl(rgb) };
  });
}
type Aim = { s: Rgb; l: Rgb };
const DARK: Rgb = [0, 0.26, 0.45], NORMAL: Rgb = [0.3, 0.5, 0.7], LIGHT: Rgb = [0.55, 0.74, 1], VIVID: Rgb = [0.35, 1, 1], SOFT: Rgb = [0, 0.3, 0.4];
const AIMS: Record<"lightVibrant" | "vibrant" | "darkVibrant" | "lightMuted" | "muted" | "darkMuted", Aim> = { lightVibrant: { s: VIVID, l: LIGHT }, vibrant: { s: VIVID, l: NORMAL }, darkVibrant: { s: VIVID, l: DARK }, lightMuted: { s: SOFT, l: LIGHT }, muted: { s: SOFT, l: NORMAL }, darkMuted: { s: SOFT, l: DARK } };

const luminance = (rgb: Rgb) => { const [r, g, b] = rgb.map((part) => { const value = part / 255; return value <= 0.03928 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4; }); return 0.2126 * r + 0.7152 * g + 0.0722 * b; };
function shift(from: Rgb, toward: number, done: (rgb: Rgb) => boolean): Rgb {
  let colour = from;
  for (let part = 0.05; !done(colour) && part < 1.05; part += 0.05) colour = from.map((value) => Math.floor(value * (1 - Math.min(1, part)) + toward * Math.min(1, part))) as Rgb;
  return colour;
}
const css = (rgb: Rgb) => `#${rgb.map((part) => Math.max(0, Math.min(255, part)).toString(16).padStart(2, "0")).join("")}`;

function tintOf(data: Uint8ClampedArray): Tint | null {
  const all = swatches(data);
  if (!all.length) return null;
  const most = Math.max(...all.map(({ count }) => count)), used = new Set<Swatch>(), found: Partial<Record<keyof typeof AIMS, Rgb>> = {};
  for (const name of Object.keys(AIMS) as Array<keyof typeof AIMS>) {
    const { s, l } = AIMS[name];
    let best: Swatch | null = null, top = 0;
    for (const swatch of all) {
      const [, saturation, light] = swatch.hsl;
      if (used.has(swatch) || saturation < s[0] || saturation > s[2] || light < l[0] || light > l[2]) continue;
      const score = 0.24 * (1 - Math.abs(saturation - s[1])) + 0.52 * (1 - Math.abs(light - l[1])) + 0.24 * swatch.count / most;
      if (score > top) { top = score; best = swatch; }
    }
    if (best) { used.add(best); found[name] = best.rgb; }
  }
  const dominant = all.reduce((a, b) => b.count > a.count ? b : a).rgb;
  const base = found.darkMuted ?? dominant, pop = found.vibrant ?? found.lightVibrant ?? found.muted ?? dominant;
  return { background: css(shift(base, 0, (rgb) => luminance(rgb) <= 0.06)), accent: css(shift(pop, 255, (rgb) => luminance(rgb) >= 0.35)) };
}

const known = new Map<string, Tint | null>();
/** null until the cover was read, and for a cover without colours. */
export function useTint(url: string | null | undefined, on = true): Tint | null {
  const small = on ? coverOf(url, 56) : null;
  const [, renew] = useState(0);
  useEffect(() => {
    if (!small || known.has(small)) return undefined;
    let active = true;
    void pixels(small).then((data) => {
      if (data) { known.set(small, tintOf(data)); if (known.size > 200) known.delete(known.keys().next().value!); }
      if (active) renew((count) => count + 1);
    });
    return () => { active = false; };
  }, [small]);
  return small ? known.get(small) ?? null : null;
}
/** Black or white, whichever reads on this colour. */
export const textOn = (colour: string) => { const part = (at: number) => parseInt(colour.slice(at, at + 2), 16) / 255; return part(1) * 0.299 + part(3) * 0.587 + part(5) * 0.114 > 0.6 ? "#000" : "#fff"; };
export const isPale = (colour: string) => Math.min(...[1, 3, 5].map((at) => parseInt(colour.slice(at, at + 2), 16))) > 204;
export const veil = (colour: string, alpha: number) => `rgba(${[1, 3, 5].map((at) => parseInt(colour.slice(at, at + 2), 16)).join(", ")}, ${alpha})`;
