// Which subtitle file fits the film: its lines are laid over the moments at which the film's own
// built-in subtitle speaks (Android's SubtitleSyncMatcher.kt and the rules around it). The language
// does not matter, only the times. All times are in seconds.
import type { Cue } from "./subtitles";

export interface Span { start: number; end: number }
export interface Fit { at: number; score: number; offset: number }

/** A longer window is several lines run together, so several lines may fill it. */
const SINGLE = 7;
/** Lines may start or stop this much apart and still count as together. */
const SLACK = .4;
export const ACCEPT = .7;
const OFFSET = { least: .7, most: 10, alone: .8, gain: .1, together: .4, voter: .62, agreed: .68 };
/** Scores this close are a tie: then the name that fits best goes first. */
const TIE = .02;

/** How much of the windows the lines (in order of start) cover once they are moved by `offset`, 0 to 1. */
export function scoreOf(cues: Cue[], windows: Span[], offset = 0, slack = 0): number {
  if (!cues.length || !windows.length) return 0;
  let sum = 0;
  for (const { start, end } of windows) {
    const length = Math.max(.001, end - start);
    let best = 0, covered = 0, cursor = start;
    for (const cue of cues) {
      const from = cue.start + offset - slack, to = cue.end + offset + slack;
      if (from >= end) break;
      if (to <= start) continue;
      best = Math.max(best, Math.min(end, to) - Math.max(start, from));
      if (to > cursor) { covered += Math.max(0, Math.min(end, to) - Math.max(cursor, from)); cursor = Math.max(cursor, Math.min(end, to)); }
    }
    sum += Math.min(1, (length <= SINGLE ? best : covered) / length);
  }
  return sum / windows.length;
}

/** What these lines score when they are laid down anywhere: where people talk without a pause, a wrong file seems to fit too. */
function chance(cues: Cue[], windows: Span[]): number {
  let sum = 0, count = 0;
  for (let shift = 13; shift <= 40; shift += 3) { sum += scoreOf(cues, windows, shift, SLACK) + scoreOf(cues, windows, -shift, SLACK); count += 2; }
  return sum / count;
}
/** How far above chance a file has to be. */
const ABOVE = .15;

/** The one delay that makes the lines fit best, or null when that is next to none. */
export function offsetOf(cues: Cue[], windows: Span[]): Omit<Fit, "at"> | null {
  if (cues.length < 3 || windows.length < 4) return null;
  // Only the lines that can reach a window count; that keeps the search quick on a TV.
  const from = Math.min(...windows.map((window) => window.start)) - OFFSET.most - 1, to = Math.max(...windows.map((window) => window.end)) + OFFSET.most + 1;
  const near = cues.filter((cue) => cue.end > from && cue.start < to);
  let offset = 0, score = scoreOf(near, windows);
  const consider = (value: number) => {
    const next = scoreOf(near, windows, value);
    if (next > score + 1e-9 || (next > score - 1e-9 && Math.abs(value) < Math.abs(offset))) { score = Math.max(score, next); offset = value; }
  };
  for (let value = -OFFSET.most; value <= OFFSET.most; value += .25) consider(value);
  const around = offset;
  for (let value = around - .25; value <= around + .25; value += .025) consider(value);
  return Math.abs(offset) < OFFSET.least ? null : { score, offset };
}

/** The file that fits, with its delay if it needs one. The files come in the order of their names' fit. */
export function bestFit(files: Array<Cue[] | null>, windows: Span[], accept = ACCEPT): { fit: Fit | null; best: number } {
  const plain = files.map((cues, at) => ({ at, score: cues ? scoreOf(cues, windows, 0, SLACK) : 0, offset: 0 }));
  const top = Math.max(0, ...plain.map((entry) => entry.score));
  const first = plain.find((entry) => entry.score >= accept && entry.score >= top - TIE && entry.score - chance(files[entry.at]!, windows) >= ABOVE);
  return { fit: first ?? null, best: top };
}
/** Files that are right but all late or early by the same time. One on its own has to fit very well; two that agree help each other. */
export function shiftedFit(files: Array<Cue[] | null>, windows: Span[]): Fit | null {
  const moved = files.flatMap((cues, at) => {
    const found = cues && offsetOf(cues, windows);
    return found && found.score - scoreOf(cues, windows) >= OFFSET.gain && scoreOf(cues, windows, found.offset, SLACK) - chance(cues, windows) >= ABOVE ? [{ at, ...found }] : [];
  });
  const voters = moved.filter((entry) => entry.score >= OFFSET.voter);
  const allowed = moved.filter((entry) => entry.score >= OFFSET.alone || (entry.score >= OFFSET.agreed && voters.filter((other) => Math.abs(other.offset - entry.offset) <= OFFSET.together).length >= 2));
  return allowed.sort((a, b) => b.score - a.score)[0] ?? null;
}
