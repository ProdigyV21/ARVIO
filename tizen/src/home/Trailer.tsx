// Trailers that start by themselves on Home, after a moment of rest on a title (HomeTrailerPreview.kt).
// The picture stays until the film really plays, so a trailer that will not play shows nothing.
import { useEffect, useRef, useState } from "react";
import { useAppPick } from "@/lib/store";
import { tmdb } from "@/lib/tmdb";
import type { MediaItem } from "@/lib/types";
import { usePrefs } from "~/data/prefs";

const PAGE = process.env.ARVIO_YOUTUBE_PAGE as string;
interface Video { site?: string; key?: string; type?: string; official?: boolean; size?: number }
const known = new Map<string, string | null>();

async function trailerOf(item: MediaItem, language: string): Promise<string | null> {
  const key = `${language}:${item.mediaType}:${item.id}`;
  const saved = known.get(key);
  if (saved !== undefined) return saved;
  const read = async (tongue: string) => ((await tmdb<{ results?: Video[] }>(`${item.mediaType}/${item.id}/videos`, { language: tongue })).results ?? []).filter((video) => video.site === "YouTube" && video.key);
  let videos = await read(language);
  if (!videos.length && language !== "en-US") videos = await read("en-US");
  const worth = (video: Video) => (video.type === "Trailer" ? video.official ? 3 : 2 : video.type === "Teaser" ? 1 : 0) * 10_000 + Math.min(video.size ?? 0, 1080);
  const best = videos.sort((a, b) => worth(b) - worth(a))[0]?.key ?? null;
  known.set(key, best);
  if (known.size > 200) known.delete(known.keys().next().value!);
  return best;
}

/** A film to play, from this moment on (the clock of performance.now). */
export interface Preview { id: string; from: number; sound: boolean }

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
      void trailerOf(item!, settings.language || "en-US").then((id) => { if (live && id) setFound({ key, preview: { id, from, sound: settings.trailerSound } }); }).catch(() => undefined);
    }, asked ? 0 : 350);
    return () => { live = false; window.clearTimeout(timer); setFound(null); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, wait, settings.language, settings.trailerSound]);
  return found && found.key === key ? found.preview : null;
}

export function Trailer({ preview, zoom = 1, onPlaying }: { preview: Preview; zoom?: number; onPlaying?: (playing: boolean) => void }) {
  const [state, setState] = useState<"waiting" | "loading" | "playing" | "over">("waiting");
  const frame = useRef<HTMLIFrameElement>(null);
  const tell = useRef(onPlaying);
  tell.current = onPlaying;
  useEffect(() => {
    const start = window.setTimeout(() => setState("loading"), Math.max(0, preview.from - performance.now()));
    const late = window.setTimeout(() => setState((old) => old === "playing" ? old : "over"), Math.max(0, preview.from - performance.now()) + 20_000);
    const hear = ({ data, source }: MessageEvent) => {
      if (!data || source !== frame.current?.contentWindow || typeof data !== "object" || !("arvioState" in data)) return;
      if (data.arvioState === "playing") setState("playing");
      else if (data.arvioState === "ended" || data.arvioState === "error") setState("over");
    };
    window.addEventListener("message", hear);
    return () => { window.clearTimeout(start); window.clearTimeout(late); window.removeEventListener("message", hear); };
  }, [preview]);
  const playing = state === "playing";
  useEffect(() => { tell.current?.(playing); return () => { if (playing) tell.current?.(false); }; }, [playing]);
  if (state === "waiting" || state === "over") return null;
  return <iframe ref={frame} className={`trailer ${playing ? "is-on" : ""}`} style={zoom === 1 ? undefined : { transform: `scale(${zoom})` }} tabIndex={-1} title="Trailer" allow="autoplay; encrypted-media"
    src={`${PAGE}?v=${preview.id}&preview=1${preview.sound ? "" : "&mute=1"}`} />;
}
