// Small pieces of the Music page (Android's TvMusicScreen.kt): covers, cards, songs, round buttons.
import { memo, useEffect, useRef, useState, type CSSProperties, type ReactNode } from "react";
import type { MusicAlbum, MusicShelf, MusicTrack } from "@/lib/music/types";
import { F, type FProps } from "~/ui/focus";
import type { IconName } from "~/ui/icons";
import { Icon, Img, Spinner, useNow, useT, type T } from "~/ui/kit";
import { Pill } from "~/ui/Choices";
import { coverOf } from "./cover";
import { isMissing, useMissing } from "./match";
import { current, problemOf, useMusic, type MusicState } from "./engine";

export const TILE_COLOURS = ["#7a2e4d", "#24557a", "#5b3a8c", "#1f6b5c", "#8a4a1f", "#37458f", "#7b3636", "#2f6b35", "#6b2f7d", "#5e5a22"];
/** The colour a title gets while its cover loads: the same one as on Android. */
export function colourOf(title: string): string {
  let hash = 0;
  for (let at = 0; at < title.length; at++) hash = (hash * 31 + title.charCodeAt(at)) | 0;
  return TILE_COLOURS[((hash % 10) + 10) % 10];
}
export const time = (seconds: number) => { const all = Math.max(0, Math.floor(seconds)), rest = String(all % 60).padStart(2, "0"), minutes = Math.floor(all / 60) % 60, hours = Math.floor(all / 3600); return hours ? `${hours}:${String(minutes).padStart(2, "0")}:${rest}` : `${minutes}:${rest}`; };
export const songs = (t: T, count: number) => t(count === 1 ? "%d song" : "%d songs", count);
export const joined = (parts: Array<string | null | undefined | false>, by = " · ") => parts.filter(Boolean).join(by);
const SHELVES = { NEWEST: "Recently added", RECENT: "Recently played", FREQUENT: "Most played", RANDOM: "Discover", ALPHABETICAL: "" };
export const shelfTitle = (t: T, shelf: MusicShelf) => shelf.kind && SHELVES[shelf.kind] ? t(SHELVES[shelf.kind]) : shelf.title ?? "";

/** Something real under the remote that draws itself differently while it is. */
export function Real({ children, ...rest }: Omit<FProps, "children"> & { children: (focused: boolean) => ReactNode }) {
  const [focused, setFocused] = useState(false);
  return <F {...rest} onFocus={(event) => { setFocused(true); rest.onFocus?.(event); }} onBlur={() => setFocused(false)}>{children(focused)}</F>;
}

// ── Pictures ──

export const Cover = memo(function Cover({ url, icon, size, radius = 12, round = false, large = false, className = "" }: { url: string | null | undefined; icon: IconName; size: number; radius?: number; round?: boolean; large?: boolean; className?: string }) {
  const src = coverOf(url, size <= 80 ? 250 : 500), sharp = large ? coverOf(url, 1000) : null;
  return <div className={`m-cover ${className}`} style={{ width: size * 2, height: size * 2, borderRadius: round ? "50%" : radius * 2 }}>
    <Icon name={icon} size={size * 0.4} />
    <Img src={src} className="cover" />{sharp && sharp !== src && <Img src={sharp} className="cover" />}
  </div>;
});
/** A cover blurred beyond recognition: drawn a few pixels wide and stretched. */
export function Blurred({ url }: { url: string | null }) {
  const canvas = useRef<HTMLCanvasElement>(null);
  useEffect(() => {
    if (!url) return undefined;
    const image = new Image();
    let active = true;
    image.onload = () => {
      const own = canvas.current, context = own?.getContext("2d");
      if (!active || !own || !context) return;
      // Small first, so that every pixel stands for a whole part of the cover.
      const small = document.createElement("canvas"), { naturalWidth: width, naturalHeight: height } = image, cut = Math.min(height, width * 9 / 16);
      small.width = 8; small.height = 5;
      const first = small.getContext("2d")!;
      first.imageSmoothingQuality = context.imageSmoothingQuality = "high";
      first.drawImage(image, 0, (height - cut) / 2, width, cut, 0, 0, 8, 5);
      context.drawImage(small, 0, 0, 8, 5, 0, 0, own.width, own.height);
    };
    image.src = coverOf(url, 56)!;
    return () => { active = false; };
  }, [url]);
  return url ? <canvas key={url} ref={canvas} className="m-blurred" width={96} height={54} /> : null;
}

export interface CardProps { title: string; subtitle?: string | null; url: string | null; icon: IconName; width: number; round?: boolean; gradient?: "accent" | "grey"; focused: boolean }
export const CoverCard = memo(function CoverCard({ title, subtitle, url, icon, width, round, gradient, focused }: CardProps) {
  return <div className={`m-card ${focused ? "is-focused" : ""} ${round ? "is-round" : ""}`} style={{ width: width * 2 }}>
    <div className="m-face" style={{ height: width * 2 }}>{gradient ? <div className={`m-gradient is-${gradient}`}><Icon name={icon} size={56} /></div> : <Cover url={url} icon={icon} size={width} round={round} />}</div>
    <b>{title}</b>{subtitle?.trim() ? <small>{subtitle}</small> : null}
  </div>;
});
export const albumCard = (album: MusicAlbum, width: number, focused: boolean, round = false) => <CoverCard title={album.name} subtitle={album.artist} url={album.coverUrl} icon={round ? "person" : "album"} width={width} round={round} focused={focused} />;

export const GenreTile = memo(function GenreTile({ title, url, index, width, focused }: { title: string; url: string | null | undefined; index: number; width: number; focused: boolean }) {
  const colour = TILE_COLOURS[index % 10], dark = [1, 3, 5].map((at) => Math.round(parseInt(colour.slice(at, at + 2), 16) * 0.6)).join();
  return <div className={`m-tile ${focused ? "is-focused" : ""}`} style={{ width: width * 2, background: `linear-gradient(120deg, ${colour}, rgb(${dark}))` }}>{url && <Cover url={url} icon="album" size={74} radius={6} />}<b>{title}</b></div>;
});

export function Bars({ playing, className = "" }: { playing: boolean; className?: string }) { return <span className={`m-bars ${playing ? "is-playing" : ""} ${className}`}><i /><i /><i /></span>; }

// ── Songs ──

const songHeight = (cover: boolean, lines: 1 | 2) => cover ? 144 : lines === 2 ? 121 : 100;
export interface SongProps { track: MusicTrack; focused: "row" | "menu" | null; playing: boolean; moving: boolean; missing: boolean; number?: number; cover?: boolean; artist?: boolean; button?: IconName }
/** How high a song's line is, in screen pixels. */
export const heightOfSong = ({ track, missing, cover = false, artist = true }: Pick<SongProps, "track" | "missing" | "cover" | "artist">) => songHeight(cover, missing || (artist && track.artist.trim()) ? 2 : 1);
export function songLine(t: T, { track, focused, playing, moving, missing, number, cover = false, artist = true }: SongProps) {
  const second = missing ? joined([track.artist.trim(), t("Not in your sources")]) : artist && track.artist.trim() ? cover && track.album.trim() ? `${track.artist} · ${track.album}` : track.artist : "";
  return <div className={`m-song ${focused === "row" ? "is-focused" : ""} ${playing ? "is-playing" : missing ? "is-missing" : ""}`}>
    {cover ? <span className="m-song-cover"><Cover url={track.coverUrl} icon="musicNote" size={48} radius={6} />{playing && <span><Bars playing={moving} /></span>}</span> : number !== undefined ? <span className="m-song-number">{playing ? <Bars playing={moving} /> : number}</span> : null}
    <span className="grow"><b>{track.title}</b>{second && <small>{second}</small>}</span>
    {track.durationSec > 0 && <time>{time(track.durationSec)}</time>}
  </div>;
}
export function useSongs() {
  const music = useMusic(), missing = useMissing(), now = current(music);
  return (track: MusicTrack) => { const playing = now?.id === track.id; return { playing, moving: music.playing, missing: !playing && isMissing(missing, track) }; };
}

// ── Buttons ──

export function Round({ icon, onOk, active = false, off = false, size = 48, ...rest }: { icon: IconName; onOk: () => void; active?: boolean; off?: boolean; size?: number; [data: `data-${string}`]: unknown; elementRef?: FProps["elementRef"] }) {
  return <F {...rest} className={`m-round ${active ? "is-active" : ""} ${off ? "is-off" : ""}`} style={{ width: size * 2, height: size * 2 }} off={off} onOk={onOk}><Icon name={icon} size={size / 2} /></F>;
}
export function Chip({ label, icon, chosen, onOk, ...rest }: { label: string; icon?: IconName; chosen: boolean; onOk: () => void } & Omit<FProps, "children">) {
  return <F {...rest} className={`m-chip ${chosen ? "is-chosen" : ""}`} onOk={onOk}>{icon && <Icon name={icon} size={18} />}<span>{label}</span></F>;
}
export function NowPlaying({ onOpen }: { onOpen: () => void }) {
  const music = useMusic(), track = current(music), note = useNote(music, true);
  if (!track) return null;
  return <F className="m-now" data-part="now" onOk={onOpen}>
    <Cover url={track.coverUrl} icon="musicNote" size={40} round />
    <span><b>{track.title}</b><small className={note && problemOf(music) ? "is-problem" : ""}>{note ?? track.artist}</small></span>
    <Bars playing={music.playing} />
  </F>;
}

// ── Words ──

export function useNote(music: MusicState, short: boolean): string | null {
  const t = useT(), missing = useMissing();
  if (music.skipping) return t(short ? "Finding the next song…" : "Skipping songs your sources don't have…");
  const problem = problemOf(music);
  switch (problem?.kind) {
    case "addonTimeout": return t("The add-on took too long to prepare this song. It may be ready if you try again in a minute.");
    case "addonError": return problem.code ? t("The add-on couldn't prepare this song (error %1$d). Try again in a minute.", problem.code) : t("The add-on couldn't prepare this song. Try again in a minute.");
    case "stream": return t("The music server couldn't send this song. Try again, or pick another song.");
    case "offline": return t("Can't reach the music source. Check the internet connection.");
    case "notInSources": return short ? t("Not in your sources") : music.queue.filter((track) => isMissing(missing, track)).length > 1 ? t("Your sources don't have the songs in this list. Try another list, or add a source.") : t('None of your sources has "%1$s".', problem.title ?? "");
    case "format": return t("This song's audio format can't be played on this device.");
    case "other": return t("Couldn't play this song.");
  }
  return music.wait === "none" ? null : music.wait === "slow" && !short ? t("Still preparing. Some add-ons fetch a song the first time it plays, which can take a minute or two.") : t("Preparing the song…");
}
export function useSleepLabel(music: MusicState): string | null {
  const t = useT(), now = useNow(5000);
  return music.sleepAtEnd ? t("After this song") : music.sleepAt ? t("%1$d min left", Math.max(1, Math.ceil((music.sleepAt - now) / 60_000))) : null;
}
export const Loading = ({ style }: { style?: CSSProperties }) => <div className="m-loading" style={style}><Spinner size={28} /></div>;
export function Message({ text, action, icon = "repeat", onAction }: { text: string; action?: string; icon?: IconName; onAction?: () => void }) {
  return <div className="m-message"><p>{text}</p>{action && <Pill label={action} icon={icon} filled onOk={onAction!} />}</div>;
}
