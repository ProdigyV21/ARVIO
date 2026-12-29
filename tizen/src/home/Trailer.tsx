// Trailers that start by themselves on Home, after a moment of rest on a title (HomeTrailerPreview.kt).
// The picture stays until the film really plays, so a trailer that will not play shows nothing.
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { useAppPick } from "@/lib/store";
import { tmdb } from "@/lib/tmdb";
import type { MediaItem } from "@/lib/types";
import { usePrefs } from "~/data/prefs";

const PAGE = process.env.ARVIO_YOUTUBE_PAGE as string;
interface Video { site?: string; key?: string; type?: string; official?: boolean; size?: number }
const FRAMES = ".card, .rail-window, .billboard";
const known = new Map<string, string[]>();

/** The videos of a title, the best trailer first. */
async function trailersOf(item: MediaItem, language: string): Promise<string[]> {
  const key = `${language}:${item.mediaType}:${item.id}`;
  const saved = known.get(key);
  if (saved !== undefined) return saved;
  const read = async (tongue: string) => ((await tmdb<{ results?: Video[] }>(`${item.mediaType}/${item.id}/videos`, { language: tongue })).results ?? []).filter((video) => video.site === "YouTube" && video.key);
  let videos = await read(language);
  if (!videos.length && language !== "en-US") videos = await read("en-US");
  const worth = (video: Video) => (video.type === "Trailer" ? video.official ? 3 : 2 : video.type === "Teaser" ? 1 : 0) * 10_000 + Math.min(video.size ?? 0, 1080);
  const ids = videos.sort((a, b) => worth(b) - worth(a)).slice(0, 4).map((video) => video.key!);
  known.set(key, ids);
  if (known.size > 200) known.delete(known.keys().next().value!);
  return ids;
}
/** Some owners let nobody else show their film: what to play for a trailer that was refused. */
export async function otherTrailer(item: MediaItem, tried: string[], language: string): Promise<string | null> {
  const ids = await trailersOf(item, language).catch((): string[] => []);
  return ids.includes(tried[0]) || item.trailerUrl?.includes(tried[0]) ? ids.find((id) => !tried.includes(id)) ?? null : null;
}

/** A film to play, from this moment on (the clock of performance.now). */
export interface Preview { id: string; others?: string[]; from: number; sound: boolean }

/** The trailer for the title someone rests on; `asked`: with a key, whatever Settings say. `rest` in milliseconds counts from the moment it got the focus. */
export function useTrailer(item: MediaItem | null, on: boolean, rest?: number, asked = false): Preview | null {
  const { settings } = useAppPick("settings");
  const { liteMode } = usePrefs();
  const [found, setFound] = useState<{ key: string; preview: Preview } | null>(null);
  const key = on && (asked || (settings.trailerAutoPlay && !liteMode)) && item && item.id > 0 ? `${item.mediaType}:${item.id}` : "";
  const wait = rest ?? Math.max(500, (settings.trailerDelaySeconds ?? 2) * 1000);
  useEffect(() => {
    if (!key) return undefined;
    let live = true;
    const from = performance.now() + wait;
    // Someone who only passes by asks for nothing.
    const timer = window.setTimeout(() => {
      void trailersOf(item!, settings.language || "en-US").then(([id, ...others]) => { if (live && id) setFound({ key, preview: { id, others, from, sound: settings.trailerSound } }); }).catch(() => undefined);
    }, asked ? 0 : 350);
    return () => { live = false; window.clearTimeout(timer); setFound(null); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, wait, settings.language, settings.trailerSound]);
  return found && found.key === key ? found.preview : null;
}

/**
 * YouTube sends a film in the size of its frame, and not every TV gets a large one going (Samsung's
 * 2021 emulator stops above 800 pixels). One that does not start in time is tried again in a small
 * frame, blown up; what worked holds until the app closes.
 */
export const LARGE_MS = 8000;
export const frames = { small: false };

export function Trailer({ preview, zoom = 1, large = false, onPlaying }: { preview: Preview; zoom?: number; /** Wider than a card. */ large?: boolean; onPlaying?: (playing: boolean) => void }) {
  const [state, setState] = useState<"waiting" | "loading" | "playing" | "over">("waiting");
  const [turn, setTurn] = useState(0);
  const [small, setSmall] = useState(frames.small);
  const ids = [preview.id, ...(preview.others ?? [])];
  const left = useRef(0);
  left.current = ids.length - 1 - turn;
  const frame = useRef<HTMLIFrameElement>(null);
  const tell = useRef(onPlaying);
  tell.current = onPlaying;
  useEffect(() => {
    const start = window.setTimeout(() => setState("loading"), Math.max(0, preview.from - performance.now()));
    const hear = ({ data, source }: MessageEvent) => {
      if (!data || source !== frame.current?.contentWindow || typeof data !== "object" || !("arvioState" in data)) return;
      if (data.arvioState === "playing") setState("playing");
      else if (data.arvioState === "error" && left.current > 0) setTurn((old) => old + 1);
      else if (data.arvioState === "ended" || data.arvioState === "error") setState("over");
    };
    window.addEventListener("message", hear);
    return () => { window.clearTimeout(start); window.removeEventListener("message", hear); };
  }, [preview]);
  useEffect(() => {
    if (!large || small || state !== "loading") return undefined;
    const timer = window.setTimeout(() => setSmall(true), LARGE_MS);
    return () => window.clearTimeout(timer);
  }, [large, small, state, turn]);
  const playing = state === "playing";
  // Each frame gets its own time to begin.
  useEffect(() => {
    if (state !== "loading") return undefined;
    const late = window.setTimeout(() => setState("over"), 20_000);
    return () => window.clearTimeout(late);
  }, [state, large && small]);
  useEffect(() => { if (playing && large && small) frames.small = true; }, [playing, large, small]);
  // A Samsung TV draws video on a layer of its own, and shows nothing of it inside rounded corners or
  // anything see-through. So the film lies under the picture, which fades away, in a square frame.
  useLayoutEffect(() => {
    if (!playing || !frame.current) return undefined;
    const around: Element[] = [];
    for (let box = frame.current.parentElement; box && box.closest(FRAMES); box = box.parentElement) around.push(box);
    if (!around.length && frame.current.parentElement) around.push(frame.current.parentElement);
    around.forEach((box) => box.setAttribute("data-film", ""));
    return () => around.forEach((box) => box.removeAttribute("data-film"));
  }, [playing]);
  useEffect(() => { tell.current?.(playing); return () => { if (playing) tell.current?.(false); }; }, [playing]);
  if (state === "waiting" || state === "over") return null;
  return <iframe key={`${ids[turn]}${large && small}`} ref={frame} className={`trailer ${large && small ? "is-small" : ""}`} style={zoom === 1 ? undefined : { transform: `scale(${zoom})` }} tabIndex={-1} title="Trailer" allow="autoplay; encrypted-media"
    src={`${PAGE}?v=${ids[turn]}&preview=1${preview.sound ? "" : "&mute=1"}`} />;
}
