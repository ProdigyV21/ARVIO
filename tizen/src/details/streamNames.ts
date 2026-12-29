// What an add-on calls a source, read the way the Android app reads it (StreamApi.kt): the file's
// own name, its size and its resolution. The web app keeps the add-on's label as the name.
import type { StreamSource } from "@/lib/types";

export interface NamedStream extends StreamSource { torrentName?: string; rawLabel?: string; addonTitle?: string; rawDescription?: string }
interface Raw { name?: unknown; title?: unknown; description?: unknown }
const said = (value: unknown) => typeof value === "string" ? value : "";

const UHD = /(^|[^\p{L}\p{N}])(4K(?!\d)|UHD(?!\d))/giu;
const MASTER = /(^|[^\p{L}\p{N}])(?:4K[\s._-]*(?:digital(?:ly)?[\s._-]*)?(?:re-?master|restor|scan|transfer)\p{L}*|(?:re-?)?mastered[\s._-]*(?:in|from)[\s._-]*4K)/giu;
/** "4K", "1080p", "720p", "480p" or null. "4K Remaster 1080p" is a 1080p file. */
export function videoResolution(text: string): string | null {
  if (/(^|\D)2160(?!\d)/.test(text)) return "4K";
  const stated = ["1080p", "720p", "480p"].find((lines) => text.toLowerCase().includes(lines));
  if (!stated) return (text.match(UHD) ?? []).length ? "4K" : null;
  return (text.replace(MASTER, " ").match(UHD) ?? []).some((word) => /4k/i.test(word)) ? "4K" : stated;
}

function torrentName(filename: string, title: string, name: string, description: string): string {
  if (filename.trim()) return filename;
  const first = description.split("\n")[0].trim();
  if (first && (/\.(mkv|mp4|avi)/i.test(first) || /\[.*]/.test(first))) return first;
  const full = title || name, lines = full.split("\n");
  for (let index = lines.length - 1; index >= 0; index--) {
    const line = lines[index].trim();
    if (line.includes(".") && !/👤|💾|⚙️|🔗/u.test(line)) return line;
  }
  return lines[2]?.trim() || (lines[1] && !lines[1].includes("👤") ? lines[1].trim() : "") || full.trim();
}

function sizeText(bytes: number, texts: string[]): string {
  if (bytes > 0) return bytes >= 1e12 ? `${(bytes / 1e12).toFixed(2)} TB` : bytes >= 1e9 ? `${(bytes / 1e9).toFixed(2)} GB` : bytes >= 1e6 ? `${(bytes / 1e6).toFixed(1)} MB` : bytes >= 1000 ? `${(bytes / 1000).toFixed(0)} KB` : `${bytes} B`;
  for (const text of texts) {
    const marked = text.match(/💾\s*([\d.]+\s*[GMKT]B)/iu);
    if (marked) return marked[1];
    const found = text.match(/(\d+\.?\d*)\s*(GB|MB|TB|KB)/i);
    if (found) return `${found[1]} ${found[2].toUpperCase()}`;
  }
  return "";
}

/** Called where the web app has read an add-on's answer (scripts/patches.mjs). */
export function withNames(stream: StreamSource, raw: Raw): NamedStream {
  const name = said(raw.name), title = said(raw.title), description = said(raw.description);
  const file = torrentName(stream.behaviorHints?.filename ?? "", title, name, description);
  return {
    ...stream, torrentName: file, rawLabel: name.trim(), addonTitle: title.trim(), rawDescription: description.trim(),
    quality: videoResolution(file) ?? videoResolution(`${name} ${title} ${description}`) ?? ((title || name).split("\n")[1]?.trim() || "Unknown"),
    size: sizeText(stream.sizeBytes ?? stream.behaviorHints?.videoSize ?? 0, [title, name, description]) || stream.size
  };
}

export const fileNameOf = (stream: NamedStream) => stream.behaviorHints?.filename || stream.torrentName || stream.source || "";
