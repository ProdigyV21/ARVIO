// "Hide qualities": sources whose quality or name has one of these words are not shown and never
// start by themselves (Android: applyQualityRegexFilters in StreamRepository.kt).
import type { AppSettings, StreamSource } from "@/lib/types";

const made = new Map<string, RegExp | null>();
function patternOf(text: string): RegExp | null {
  if (!made.has(text)) { let pattern: RegExp | null = null; try { pattern = new RegExp(text.replace(/^\(\?i\)/, ""), "i"); } catch { /* not a pattern: hides nothing */ } made.set(text, pattern); }
  return made.get(text)!;
}
function shownOnly(streams: StreamSource[], settings: AppSettings): StreamSource[] {
  const hidden = (settings.qualityFilters ?? []).flatMap((filter) => filter.enabled && filter.regexPattern.trim() ? patternOf(filter.regexPattern) ?? [] : []);
  if (!hidden.length) return streams;
  const kept = streams.filter((stream) => { const text = [stream.quality, stream.behaviorHints?.filename || stream.description, stream.source].filter(Boolean).join(" "); return !hidden.some((pattern) => pattern.test(text)); });
  return kept.length === streams.length ? streams : kept;
}
type SetStreams = (next: StreamSource[] | ((before: StreamSource[]) => StreamSource[])) => void;
const wrapped = new WeakMap<SetStreams, SetStreams>();
Object.assign(globalThis, {
  arvioShownOnly: shownOnly,
  arvioShown: (set: SetStreams, settings: { current: AppSettings }): SetStreams => {
    if (!wrapped.has(set)) wrapped.set(set, (next) => set((before) => shownOnly(typeof next === "function" ? next(before) : next, settings.current)));
    return wrapped.get(set)!;
  }
});
