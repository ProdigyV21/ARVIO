// Which subtitles and sound tracks there are, in Android's order, and which one starts.
import { languageCode, sameLanguage } from "@/lib/languages";
import { subtitleLanguageLabel } from "@/lib/playerSubtitles";
import type { AppSettings } from "@/lib/types";
import type { MediaTrack } from "./engine";
import type { Subtitle } from "./subtitles";

export interface Choice { key: string; built: number | null; url: string; language: string; group: string; label: string; detail: string; provider: string; forced: boolean; score: number }
export interface Group { name: string; choices: Choice[] }

// ── How well a subtitle's release name fits the playing file (SubtitleScoring.kt) ──
const EPISODE = /^(s\d{1,2}e\d{1,2}|\d{1,2}x\d{1,2})$/i;
const words = (text: string) => new Set(text.split(" "));
const RESOLUTIONS = words("480p 576p 720p 1080p 1080i 2160p 4k 4320p 8k uhd");
const SOURCES = words("bluray blu bdrip bdremux webrip webdl web hdrip hdtv pdtv dsr dvd dvdrip dvdscr remux amzn nf hulu dsnp atvp hmax pcok cr pmtp");
const FORMATS = words("x264 x265 h264 h265 hevc avc xvid divx vp9 av1 mpeg2 mpeg4 aac ac3 eac3 dts atmos truehd flac mp3 opus vorbis dd5 dd2 ddplus");
const NOISE = words("ntsc pal proper repack readnfo extended theatrical imax hdr hdr10 hdr10plus sdr dv dolbyvision hlg dubbed subbed dl rip complete internal limited 8bit 10bit 12bit hd hdma hdma5 ma ddp ddp5 ddp2 dd x dc directors cut unrated retail esub engsub hsub sub subs 51 71 20 english french german spanish italian portuguese arabic russian chinese japanese korean turkish hebrew hindi dutch polish czech hungarian romanian swedish norwegian danish finnish greek thai vietnamese indonesian malay");
const weightOf = (word: string) => /^\d+$/.test(word) ? 0 : EPISODE.test(word) ? 8 : RESOLUTIONS.has(word) ? 3 : SOURCES.has(word) ? 8 : FORMATS.has(word) ? 2 : NOISE.has(word) ? 1 : 10;
const split = (name: string): [string[], string | null] => {
  const text = name.replace(/\+/g, " ").replace(/^\[[^\]]+]/, "").trim().replace(/(s\d{1,2})\s+(e\d{1,2})/gi, "$1$2");
  const dash = text.lastIndexOf("-");
  const group = dash >= 0 ? text.slice(dash + 1).toLowerCase().trim().replace(/\.(mkv|mp4|avi|mov|wmv|flv|m4v|ts|m2ts)$/, "") || null : null;
  return [(dash >= 0 ? text.slice(0, dash) : text).toLowerCase().split(/[.\-_\s]+/).filter((word) => word.length > 1), group];
};
export function matchScore(playing: string, subtitle: string): number {
  if (!playing.trim() || !subtitle.trim()) return 0;
  const [stream, streamGroup] = split(playing);
  const [own, ownGroup] = split(subtitle);
  const has = new Set(own);
  let total = 0, matched = 0, after = false, inTitle = false;
  for (const word of stream) {
    const base = weightOf(word);
    if (EPISODE.test(word)) { after = true; inTitle = true; } else if (base !== 10) inTitle = false;
    const weight = after && inTitle && base === 10 ? 2 : base;
    total += weight;
    if (weight && has.has(word)) matched += weight;
  }
  if (streamGroup) { total += 5; if (streamGroup === ownGroup) matched += 5; }
  return total ? Math.min(100, Math.floor(matched * 100 / total)) : 0;
}

const isOff = (language: string | undefined) => !language || /^(off|none|disabled)$/i.test(language.trim());

export function groupsOf(files: Subtitle[], built: MediaTrack[], settings: AppSettings, playing: string): Group[] {
  const all: Choice[] = built.map((track) => ({ key: `built:${track.id}`, built: track.id, url: "", language: track.language || track.label, group: subtitleLanguageLabel(track.language || track.label), label: track.label, detail: "", provider: "", forced: Boolean(track.forced) || /forced/i.test(track.label), score: 100 }));
  files.forEach((file) => {
    if (!file.url) return;
    const extra = file as Subtitle & { id?: string; provider?: string; isForced?: boolean };
    const name = (/^home_server_/.test(extra.id ?? "") ? "" : extra.id || file.label || "").replace(/^\[[^\]]+]/, "").trim();
    all.push({ key: file.url, built: null, url: file.url, language: file.lang || file.label || "", group: subtitleLanguageLabel(file.lang || file.label), label: file.label ?? "", detail: name, provider: extra.provider ?? "", forced: Boolean(extra.isForced) || /(?:^|[^a-z])forced(?:[^a-z]|$)/i.test(`${file.label} ${extra.id ?? ""}`), score: matchScore(playing, name) });
  });
  const wanted = [settings.defaultSubtitle, settings.secondarySubtitle, settings.language, navigator.language].filter((language) => !isOff(language));
  const own = [settings.defaultSubtitle, settings.secondarySubtitle].filter((language) => !isOff(language));
  const shown = settings.filterSubtitlesByLanguage && own.length ? all.filter((choice) => choice.built !== null || own.some((language) => sameLanguage(choice.language, language))) : all;
  const rank = (choice: Choice) => { const at = wanted.findIndex((language) => sameLanguage(choice.language, language)); return at < 0 ? wanted.length : at; };
  const groups = new Map<string, Choice[]>();
  shown.forEach((choice) => groups.set(choice.group, [...(groups.get(choice.group) ?? []), choice]));
  return Array.from(groups.entries()).map(([name, choices]) => ({ name, choices: choices.map((choice, index) => ({ choice, index })).sort((a, b) => Number(b.choice.built !== null) - Number(a.choice.built !== null) || b.choice.score - a.choice.score || a.index - b.index).map(({ choice }) => choice) }))
    .sort((a, b) => rank(a.choices[0]) - rank(b.choices[0]) || a.name.localeCompare(b.name));
}

/** The subtitle that starts by itself: built-in first, then the best fitting file, first and second language in turn. */
export function firstSubtitle(groups: Group[], settings: AppSettings, audioLanguage: string): Choice | null {
  if (isOff(settings.defaultSubtitle)) return null;
  const all = groups.flatMap((group) => group.choices);
  const languages = [settings.defaultSubtitle, settings.secondarySubtitle].filter((language) => !isOff(language));
  // Forced lines only (signs, foreign speech) when the sound is already in the person's language.
  if (settings.useForcedSubtitles && audioLanguage && sameLanguage(audioLanguage, settings.defaultSubtitle)) return all.find((choice) => choice.forced && sameLanguage(choice.language, settings.defaultSubtitle)) ?? null;
  for (const language of languages) {
    const code = languageCode(language);
    const own = all.filter((choice) => !choice.forced && sameLanguage(choice.language, language));
    const exact = own.filter((choice) => languageCode(choice.language) === code);
    const found = (exact.length ? exact : own)[0];
    if (found) return found;
  }
  return null;
}

/** The sound track that starts: the chosen language, the second one, or what the file starts with. */
export function firstAudio(tracks: MediaTrack[], settings: AppSettings, original: string | null | undefined): number | null {
  if (tracks.length < 2) return null;
  const wanted = [settings.audioLanguage, settings.secondaryAudioLanguage].map((language) => /original/i.test(language ?? "") ? original ?? "" : language ?? "").filter((language) => language && !/^auto/i.test(language) && !isOff(language));
  for (const language of wanted) {
    const own = tracks.filter((track) => sameLanguage(track.language, language) && !/comment/i.test(track.label));
    if (own.length) return (own.find((track) => !/dts|dca|truehd|mlp/i.test(track.codec)) ?? own[0]).id;
  }
  return null;
}

export function codecName(codec: string, label = ""): string {
  const text = `${codec} ${label}`.toLowerCase();
  if (/dts:x|dtsx|dts x/.test(text)) return "DTS:X";
  if (/dts-hd|dts hd|dtshd|dca-(ma|hd)/.test(text)) return "DTS-HD";
  if (/truehd|mlp/.test(text)) return /atmos/.test(text) ? "TrueHD Atmos" : "TrueHD";
  if (/e-?ac-?3|ec-3|dd\+/.test(text)) return "E-AC3";
  if (/ac-?3|dd |dd$/.test(text)) return "AC3";
  return /dts|dca/.test(text) ? "DTS" : /aac|mp4a/.test(text) ? "AAC" : /mp3|mpga/.test(text) ? "MP3" : /opus/.test(text) ? "Opus" : /flac/.test(text) ? "FLAC" : "";
}
export const channelName = (channels: number) => ({ 1: "Mono", 2: "Stereo", 6: "5.1", 8: "7.1" } as Record<number, string>)[channels] ?? (channels > 0 ? `${channels}ch` : "");
