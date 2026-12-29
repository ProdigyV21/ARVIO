// What lies over the film: title and clock, buttons, seek bar, messages (Android's PlayerScreen.kt).
import type { StreamSource } from "@/lib/types";
import type { IconName } from "~/ui/icons";
import { Icon, Img, sized, timeText, useAccent, useClockFormat, useNow, useT } from "~/ui/kit";

export const clock = (seconds: number) => {
  if (!(seconds > 0) || !Number.isFinite(seconds)) return "00:00";
  const total = Math.floor(seconds), h = Math.floor(total / 3600), two = (value: number) => String(value).padStart(2, "0");
  return h ? `${h}:${two(Math.floor(total % 3600 / 60))}:${two(total % 60)}` : `${two(Math.floor(total / 60))}:${two(total % 60)}`;
};

const BADGES = "https://raw.githubusercontent.com/nobnobz/Omni-Template-Bot-Bid-Raiser/main/Other/white%20regex%20tags/white_";
const FORMATS: Array<Array<[RegExp, string, string, number]>> = [
  [[/2160p|\b4k\b|\buhd\b/i, "4K", "4k", 36], [/1080p/i, "1080p", "1080p", 50], [/720p/i, "720p", "720p", 44], [/480p/i, "480p", "", 46]],
  [[/\b(DV|DoVi|Dolby[\s._-]*Vision)\b/i, "DV", "DV", 68], [/\b(HDR10\+|HDR10\s*PLUS|HDR\s*10\s*\+)/i, "HDR10+", "HDR10Plus", 58], [/\bHDR10\b/i, "HDR10", "HDR10", 52], [/\bHDR\b/i, "HDR", "HDR", 42]],
  [[/\bIMAX\b/i, "IMAX", "imax", 48]],
  [[/\bATMOS\b/i, "Atmos", "Atmos", 58], [/\bTRUEHD\b/i, "TrueHD", "TrueHD", 56], [/\bDTS[-_.: ]?X\b/i, "DTS:X", "dtsx", 52], [/\bDTS[-_. ]?(?:HD[-_. ]?)?(?:MA|MASTER)\b/i, "DTS-HD MA", "dtsHDMA", 72], [/\bDTS[-_. ]?HD\b/i, "DTS-HD", "dtsHD", 58], [/\bDTS\b/i, "DTS", "dts", 42],
    [/\b(DDP|EAC-?3|E-AC-?3)|\bDD\+/i, "DD+", "DDPLUS", 44], [/\b(AC-?3|DD(?:[ ._-]?5[ ._-]?1)?|DOLBY[ ._-]?DIGITAL)\b/i, "DD", "DD", 38]]
];
const UNITS: Record<string, number> = { K: 1, M: 2, G: 3, T: 4 };
const readSize = (text: string | number | null | undefined) => {
  const match = String(text ?? "").match(/(\d+(?:[.,]\d+)?)\s*([TGMK])I?B/i);
  return match ? Number(match[1].replace(",", ".")) * 1024 ** UNITS[match[2].toUpperCase()] : 0;
};
const gigabytes = (stream: StreamSource) => {
  const named = [stream.size, stream.source, stream.description, stream.behaviorHints?.filename, stream.quality].map(readSize).find((bytes) => bytes > 0);
  const bytes = named || stream.sizeBytes || Number((stream.behaviorHints as { videoSize?: number } | null)?.videoSize) || 0;
  return bytes > 0 ? `${(bytes / 1024 ** 3).toFixed(2)} GB` : "";
};
export function Quality({ stream }: { stream: StreamSource }) {
  const text = [stream.quality, stream.source, stream.description, stream.behaviorHints?.filename].filter(Boolean).join(" ");
  const found = FORMATS.map((group) => group.find(([pattern]) => pattern.test(text))).filter(Boolean) as Array<[RegExp, string, string, number]>;
  if (!found.length) return null;
  return <span className="quality">{found.map(([, name, file, width]) => <Img key={name} src={file ? `${BADGES}${file}.png` : null} style={{ width: width * 2, height: 36, objectFit: "contain" }} fallback={<i>{name}</i>} />)}</span>;
}

export function TitleBlock({ logo, title, meta, overview, stream, paused }: { logo: string | null; title: string; meta: string; overview: string; stream: StreamSource | null; paused: boolean }) {
  const accent = useAccent();
  const size = stream ? gigabytes(stream) : "";
  const parts = [meta && <span key="meta">{meta}</span>, stream && Quality({ stream }) && <Quality key="quality" stream={stream} />, size && <b key="size">{size}</b>].filter(Boolean);
  return <div className={`chrome ${paused ? "is-paused" : ""}`}>
    <i style={{ height: paused ? overview ? 276 : 208 : 172, background: accent, opacity: paused ? .78 : .46 }} />
    <div>
      {logo && <img src={logo} alt="" />}
      <h2 className={logo ? "" : "is-large"}>{title}</h2>
      {parts.length > 0 && <p className={`chrome-meta ${stream && Quality({ stream }) ? "has-badges" : ""}`}>{parts.map((part, index) => <span key={index} className="chrome-part">{index > 0 && <em>|</em>}{part}</span>)}</p>}
      {paused && overview && <p className="chrome-plot">{overview}</p>}
    </div>
  </div>;
}

export function ClockBlock({ left }: { left: number }) {
  const t = useT();
  const format = useClockFormat();
  const now = useNow(1000);
  return <div className="chrome-clock"><b>{timeText(now, format)}</b>{left > 0 && Number.isFinite(left) && <small>{t("Ends at")} {timeText(now + left * 1000, format)}</small>}</div>;
}

export interface PlayerButton { id: string; icon: IconName; size: number; glyph: number; before: number }
export function Buttons({ buttons, on }: { buttons: PlayerButton[]; on: number }) {
  const accent = useAccent();
  return <div className="player-buttons">{buttons.map((button, index) => <span key={button.id} className={index === on ? "is-on" : ""} style={{ width: button.size * 2, height: button.size * 2, marginLeft: button.before * 2, background: index === on ? accent : undefined }}><Icon name={button.icon} size={button.glyph} /></span>)}</div>;
}

export function SeekBar({ at, length, on }: { at: number; length: number; on: boolean }) {
  const accent = useAccent();
  const share = length > 0 ? Math.max(0, Math.min(1, at / length)) : 0;
  return <div className={`seekbar ${on ? "is-on" : ""}`}>
    <time>{clock(at)}</time>
    <div><u /><s style={{ transform: `scaleX(${share})`, background: accent }} /><i style={{ left: `calc((100% - 28px) * ${share})` }} /></div>
    <time className="is-end">{clock(length)}</time>
  </div>;
}

export type Frame = { kind: "tile"; url: string; column: number; row: number; columns: number; rows: number } | { kind: "frame"; url: string } | null;
/** Five pictures around the spot; only home servers that keep them can fill these on a Samsung TV. */
export function Filmstrip({ at, frames }: { at: number; frames: (seconds: number) => Frame }) {
  return <div className="filmstrip">{[-2, -1, 0, 1, 2].map((slot) => {
    const frame = frames(at + slot * 10);
    return <span key={slot} className={slot ? "" : "is-middle"}>{frame?.kind === "frame" ? <img src={frame.url} alt="" /> : frame ? <i style={{ backgroundImage: `url(${frame.url})`, backgroundSize: `${frame.columns * 100}% ${frame.rows * 100}%`, backgroundPosition: `${frame.columns > 1 ? frame.column / (frame.columns - 1) * 100 : 0}% ${frame.rows > 1 ? frame.row / (frame.rows - 1) * 100 : 0}%` }} /> : null}</span>;
  })}</div>;
}

export function QuickSeek({ at, length, strip }: { at: number; length: number; strip: ((seconds: number) => Frame) | null }) {
  const share = length > 0 ? Math.max(0, Math.min(1, at / length)) : 0;
  return <div className="quickseek">
    {strip && <Filmstrip at={at} frames={strip} />}
    <div><u /><s style={{ transform: `scaleX(${share})` }} /><i style={{ left: `calc((100% - 24px) * ${share})` }} /></div>
    <p><span>{clock(at)}</span><span>{clock(length)}</span></p>
  </div>;
}

export function UpNext({ show, episode, season, number, image, seconds, on }: { show: string; episode: string; season: number; number: number; image: string | null | undefined; seconds: number; on: number }) {
  const t = useT();
  const accent = useAccent();
  return <div className="upnext">
    <div className="upnext-head" style={{ color: accent }}><Icon name="skipNext" size={24} /><b>{t("Next").toUpperCase()}</b><span>{t("in %1$d s", seconds)}</span></div>
    <div className="upnext-body"><div><Img src={sized(image, 320, "still")} className="cover" fallback={<Icon name="play" size={32} />} /><u><s style={{ width: `${seconds * 10}%`, background: accent }} /></u></div>
      <p><small>{show}</small><b>{episode}</b><em>{t("S%1$d E%2$d", season, number)}</em></p></div>
    <div className="upnext-buttons"><span className={on === 0 ? "is-on" : ""} style={{ background: on === 0 ? accent : undefined }}><Icon name="play" size={24} /><b>{t("Play").toUpperCase()}</b></span><span className={`is-close ${on === 1 ? "is-on" : ""}`}><Icon name="close" size={24} /></span></div>
  </div>;
}

export interface FailAction { id: string; label: string; icon?: IconName }
export function Failure({ setup, title, text, actions, on }: { setup: boolean; title: string; text: string; actions: FailAction[]; on: number }) {
  const accent = useAccent();
  const tint = setup ? "#3b82f6" : "#ef4444";
  return <div className="failure"><div style={{ width: actions.length > 2 ? 1240 : 960, borderColor: `${tint}4d` }}>
    <span style={{ background: `${tint}26`, color: tint }}><Icon name={setup ? "settings" : "errorO"} size={40} /></span>
    <h2>{title}</h2><p>{text}</p>
    <div className="failure-buttons">{actions.map((action, index) => <b key={action.id} className={`${index === on ? "is-on" : ""} ${index === 0 ? "is-first" : ""}`} style={index === 0 && index !== on ? { color: accent, borderColor: `${accent}80` } : undefined}>{action.icon && <Icon name={action.icon} size={18} />}<span>{action.label.toUpperCase()}</span></b>)}</div>
  </div></div>;
}
