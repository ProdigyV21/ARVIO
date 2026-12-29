// Subtitle files that were fetched, so that switching to one shows it at once ("Preload Subtitles").
import { fetchSubtitleText } from "@/lib/playerSubtitles";
import { parseCues, type Cue } from "./subtitles";

const KEEP = 40;
const files = new Map<string, Promise<Cue[]>>();
const ready = new Map<string, Cue[]>();
export const readyCues = (url: string): Cue[] | null => ready.get(url) ?? null;

/** The lines of a file, asked for at most three times. */
export function cuesOf(url: string): Promise<Cue[]> {
  const known = files.get(url);
  if (known) return known;
  const load = async (left: number): Promise<Cue[]> => {
    try { return parseCues(await fetchSubtitleText(url, new AbortController().signal)); }
    catch (error) {
      if (!left) throw error;
      await new Promise((resolve) => window.setTimeout(resolve, 1500));
      return load(left - 1);
    }
  };
  const cues = load(2);
  files.set(url, cues);
  cues.then((lines) => { if (files.get(url) === cues) ready.set(url, lines); }, () => { if (files.get(url) === cues) files.delete(url); });
  while (files.size > KEEP) { const oldest = files.keys().next().value as string; files.delete(oldest); ready.delete(oldest); }
  return cues;
}

/** Fetches a list of files, a few at a time; `each` hears every one that came in. */
export async function fetchAll(urls: string[], on: () => boolean, each?: (url: string, cues: Cue[]) => void) {
  const waiting = [...urls];
  const work = async () => {
    for (let url = waiting.shift(); url && on(); url = waiting.shift()) {
      const cues = await cuesOf(url).catch(() => null);
      if (cues && on()) each?.(url, cues);
    }
  };
  await Promise.all(Array.from({ length: 4 }, work));
}
