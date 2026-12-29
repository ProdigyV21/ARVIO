// Which source starts on its own: the Android app's order (AutoPlaySourcePlanner.kt), best
// quality first and then the largest file, within the limits from Settings.
import { isUncachedDebridStream } from "@/lib/debrid";
import { unreliableSourceCheck } from "@/lib/sourceReliability";
import type { AppSettings, StreamSource } from "@/lib/types";
import { audioWarning, playbackPlan } from "./streamCompatibility";

type Limits = Pick<AppSettings, "autoPlayMinQuality" | "autoPlayMaxQuality" | "autoPlayMaxSizeGb">;
let limits: Partial<Limits> = {};
export const setAutoplayLimits = (next: Partial<Limits>) => { limits = next; };

export function qualityScore(stream: StreamSource): number {
  const text = `${stream.quality ?? ""} ${stream.source} ${stream.addonName} ${stream.behaviorHints?.filename ?? ""} ${stream.description ?? ""}`;
  if (/4320p|\b8k\b/i.test(text)) return 5;
  if (/2160p|\b4k\b/i.test(text)) return 4;
  if (/1080p/i.test(text)) return 3;
  if (/720p/i.test(text)) return 2;
  return /480p/i.test(text) ? 1 : 0;
}
const UNITS: Record<string, number> = { TB: 1024 ** 4, GB: 1024 ** 3, GIB: 1024 ** 3, MB: 1024 ** 2, MIB: 1024 ** 2, KB: 1024, KIB: 1024 };
export function sizeBytes(stream: StreamSource): number {
  const match = (stream.size ?? "").trim().match(/^(\d+(?:[.,]\d+)?)\s*(TB|GB|MB|KB|B|GiB|MiB|KiB)?$/i);
  return match ? Number(match[1].replace(",", ".")) * (UNITS[match[2]?.toUpperCase() ?? ""] ?? 1) : 0;
}
const PENDING = /torrent being downloaded|being downloaded|still downloading|queued|not cached|uncached|cache pending|caching|processing torrent|download in progress|⏳/i;
export const isPending = (stream: StreamSource) => PENDING.test(`${stream.source} ${stream.addonName} ${stream.quality ?? ""} ${stream.description ?? ""}`);

function withinLimits(stream: StreamSource): boolean {
  const quality = qualityScore(stream);
  if (quality < { any: 0, hd: 2, fhd: 3, "4k": 4 }[limits.autoPlayMinQuality ?? "any"]) return false;
  const max = { Unlimited: Infinity, "720p": 2, "1080p": 3, "4K": 4 }[limits.autoPlayMaxQuality ?? "Unlimited"];
  if (max !== Infinity && (quality === 0 || quality > max)) return false;
  const cap = (limits.autoPlayMaxSizeGb ?? 0) * 1024 ** 3;
  if (cap > 0) {
    const size = Math.max(sizeBytes(stream), stream.behaviorHints?.videoSize ?? 0);
    if (size <= 0 || size > cap) return false;
  }
  return true;
}

/** "One by one": the first source in the person's order that has something goes before a better file further on. */
let place: ((stream: StreamSource) => number) | null = null;
export const setAutoplayPlace = (next: typeof place) => { place = next; };

export function browserAutoplayCandidates(streams: StreamSource[], excluded = new Set<string>()): StreamSource[] {
  const seen = new Set<string>();
  const unreliable = unreliableSourceCheck();
  // Sources whose only sound this TV cannot play, or that keep failing here, go last.
  const penalty = (stream: StreamSource) => (audioWarning(stream) ? 2 : 0) + (unreliable(stream) ? 1 : 0);
  return streams.filter((stream) => {
    const url = stream.originalUrl ?? stream.url;
    if (!stream.url || !url || seen.has(url) || excluded.has(url) || isUncachedDebridStream(stream) || isPending(stream) || playbackPlan(stream).route !== "here" || !withinLimits(stream)) return false;
    seen.add(url);
    return true;
  }).sort((a, b) => penalty(a) - penalty(b)
    || (place ? place(a) - place(b) : 0)
    || qualityScore(b) - qualityScore(a)
    || sizeBytes(b) - sizeBytes(a)
    || Number(b.behaviorHints?.cached === true) - Number(a.behaviorHints?.cached === true)
    || a.addonName.localeCompare(b.addonName)
    || a.source.localeCompare(b.source));
}
