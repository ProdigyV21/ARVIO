// "Find Best Match": while the film plays, the moments at which a built-in subtitle speaks are
// collected, and the file from an add-on whose lines come at the same moments is the one that fits
// (Android: findBestSubtitleMatch in PlayerViewModel.kt).
import { useEffect, useMemo, useRef } from "react";
import { subtitleLanguageLabel } from "@/lib/playerSubtitles";
import { sameLanguage } from "@/lib/languages";
import { fetchAll } from "./cueFiles";
import type { Engine } from "./engine";
import type { Cue } from "./subtitles";
import { bestFit, scoreOf, shiftedFit, type Fit, type Span } from "./syncScore";
import type { Choice } from "./tracks";

/** What to tell, as a text with its values. */
export type Words = [string, ...Array<string | number>];
interface Search {
  engine: Engine; on: boolean; files: Choice[]; tracks: Choice[]; shown: Choice | null; language: string;
  /** What stays on when nothing fits. */
  kept: Choice | "ai" | null;
  onDone: (fit: { choice: Choice; offset: number } | null, words: Words) => void;
}
const LONGEST = 20;
const WAIT_FOR_WORDS = 60, WAIT_IN_ALL = 90;
const MOST = 20;

/** Gives the built-in track to listen to; it is not shown. */
export function useBestMatch({ engine, on, files, tracks, shown, language, kept, onDone }: Search): number | null {
  const latest = useRef({ files, kept, onDone });
  latest.current = { files, kept, onDone };
  const reference = useMemo(() => {
    if (!on) return null;
    if (shown?.built !== undefined && shown.built !== null) return shown.built;
    const built = tracks.filter((track) => track.built !== null && !track.forced);
    return (built.find((track) => sameLanguage(track.language, "en")) ?? built[0])?.built ?? null;
  }, [on, shown, tracks]);
  const ready = files.length > 0;
  useEffect(() => {
    if (!on || !ready) return undefined;
    let running = true, timer = 0;
    const candidates = latest.current.files.slice(0, MOST), loaded = new Map<string, Cue[]>(), windows: Span[] = [];
    const nameOf = (choice: Choice) => choice.group;
    const finish = (choice: Choice | null, offset: number, words: Words) => { if (!running) return; running = false; window.clearInterval(timer); engine.onSpan = null; latest.current.onDone(choice && { choice, offset }, words); };
    const nothing = (best: number) => {
      const { kept: stays } = latest.current, percent = Math.round(best * 100), name = subtitleLanguageLabel(language);
      finish(null, 0, stays === "ai" ? best ? ["No well-synced subtitle found (best %1$d%%) — keeping AI translation", percent] : ["No well-synced subtitle found — keeping AI translation"]
        : stays ? best ? ["Keeping %1$s — sync unconfirmed (best %2$d%%)", nameOf(stays), percent] : ["Keeping %1$s — sync could not be verified", nameOf(stays)]
          : best ? ["No well-synced %1$s subtitle found (best %2$d%%)", name, percent] : ["No well-synced %1$s subtitle found", name]);
    };
    const exact = candidates.find((choice) => choice.score >= 100);
    if (exact || reference === null) {
      timer = window.setTimeout(() => exact ? finish(exact, 0, ["Matched: %1$s (exact release name)", nameOf(exact)]) : nothing(0), 0);
      return () => { running = false; window.clearTimeout(timer); };
    }
    let all = false;
    void fetchAll(candidates.map((choice) => choice.url), () => running, (url, cues) => loaded.set(url, cues)).then(() => { all = true; });
    engine.onSpan = (start, end) => {
      if (end <= start || end - start > LONGEST || windows.some((window) => Math.abs(window.start - start) < .05)) return;
      windows.push({ start, end });
      windows.sort((a, b) => a.start - b.start);
    };
    let waited = 0, spoke = 0, judged = 0;
    timer = window.setInterval(() => {
      if (engine.paused) return;
      waited++;
      const count = windows.length;
      if (!count) { if (waited >= WAIT_FOR_WORDS) nothing(0); return; }
      spoke++;
      const over = spoke >= WAIT_IN_ALL, span = windows[count - 1].end - windows[0].start;
      if ((count === judged && !over) || (!over && span < 15)) return;
      judged = count;
      const lines = candidates.map((choice) => loaded.get(choice.url) ?? null);
      const matched = ({ at, score, offset }: Fit) => finish(candidates[at], offset, offset
        ? ["Matched: %1$s · %2$d%% (%3$s) (auto-offset %4$s)", nameOf(candidates[at]), Math.round(score * 100), "Built-in", `${offset > 0 ? "+" : "-"}${Math.abs(offset).toFixed(1)}s`]
        : ["Matched: %1$s · %2$d%% (%3$s)", nameOf(candidates[at]), Math.round(score * 100), "Built-in"]);
      const early = count >= 5 ? bestFit(lines, windows, .85).fit : null;
      if (early) return matched(early);
      if (span < 30 && !over) return;
      const good = count >= 4 ? bestFit(lines, windows, .8).fit : null;
      if (good) return matched(good);
      const enough = over || (all && count >= 8);
      if (enough && count >= 4) { const { fit } = bestFit(lines, windows); if (fit) return matched(fit); }
      const moved = count >= 6 && (all || over) ? shiftedFit(lines, windows) : null;
      if (moved) return matched(moved);
      if (over || (all && count >= 16)) nothing(Math.max(0, ...lines.map((cues) => cues ? scoreOf(cues, windows) : 0)));
    }, 1000);
    return () => { running = false; window.clearInterval(timer); engine.onSpan = null; };
  }, [engine, on, ready, reference, language]);
  return reference;
}
