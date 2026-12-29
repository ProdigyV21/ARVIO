// What the source list shows of a stream (Android's StreamSelector.kt and StreamLanguages.kt):
// resolution, release, codec, sound, languages, and the order of the list.
import type { StreamSource } from "@/lib/types";
import { sizeBytes } from "~/shims/autoplayOrder";

const R = {
  AV1: /\bAV1\b/i, HEVC: /\b(HEVC|X265|H265)\b/i, H264: /\b(H264|X264|AVC)\b/i, REMUX: /\bREMUX\b/i, BLURAY: /\b(BLURAY|BDRIP|BDREMUX)\b/i,
  WEBDL: /\b(WEB[- .]?DL|WEBDL)\b/i, WEBRIP: /\bWEB[- .]?RIP\b/i, HDTV: /\bHDTV\b/i, CAM: /\b(CAM|TS|TELESYNC|HDCAM)\b/i, ATMOS: /\bATMOS\b/i, TRUEHD: /\bTRUEHD\b/i,
  DTS: /\b(DTS[- .]?HD|DTS|DDP|EAC3|AC3|AAC)\b/i, DTS_X: /\bDTS[-_.: ]?X\b/i, DTS_HD_MA: /\bDTS[-_. ]?(?:HD[-_. ]?)?(?:MA|MASTER)\b/i, DTS_HD: /\bDTS[-_. ]?HD\b/i,
  DD_PLUS: /\b(DDP|DD\+|EAC-?3|E-?AC-?3)\b/i, DD: /\b(AC-?3|DD(?:[ ._-]?5[ ._-]?1)?|DOLBY[ ._-]?DIGITAL)\b/i, CH71: /\b7[ .]?1\b/i, CH51: /\b5[ .]?1\b/i,
  MULTI: /\b(MULTI|DUAL[ .-]?AUDIO|MULTI[ .-]?AUDIO)\b/i, DV: /\b(DV|DoVi|Dolby[\s._-]*Vision)\b/i, HDR10P: /\b(HDR10\+|HDR10\s*PLUS|HDR\s*10\s*\+)/i, HDR10: /\bHDR10\b/i, HDR: /\bHDR(10\+?|10)?\b/i,
  BITRATE: /(\d+(?:\.\d+)?)\s*(?:Mbps|ᴹᵇᵖˢ)/i, IMAX: /\bIMAX\b/i,
  EDITION: /\b(Extended(?:\s+Cut)?|Director'?s\s+Cut|Theatrical(?:\s+Cut)?|Unrated|Uncut|Remastered|Special\s+Edition|Ultimate\s+Edition|Criterion)\b/i
};

// ── Languages ──

const WORDS: Record<string, string> = {};
([["en", "eng english"], ["de", "ger deu german deutsch"], ["fr", "fre fra french francais français vff vfq truefrench"], ["es", "spa esp spanish espanol español castellano latino"], ["it", "ita italian italiano"],
  ["pt", "por portuguese portugues português"], ["nl", "nld dut dutch nederlands"], ["ru", "rus russian"], ["pl", "pol polish polski"], ["tr", "turkish"], ["ja", "jpn japanese"], ["ko", "kor korean"], ["zh", "chinese mandarin cantonese"],
  ["hi", "hin hindi"], ["ta", "tam tamil"], ["te", "tel telugu"], ["ar", "arabic"], ["sv", "swe swedish"], ["no", "norwegian"], ["da", "danish"], ["fi", "finnish"], ["cs", "cze czech"], ["hu", "hun hungarian"], ["uk", "ukr ukrainian"],
  ["el", "greek"], ["he", "heb hebrew"], ["th", "thai"], ["vi", "vietnamese"]] as Array<[string, string]>).forEach(([code, words]) => words.split(" ").forEach((word) => { WORDS[word] = code; }));
// Flag country → language; the first one listed for a language is the flag its badge shows.
const FLAGS: Array<[string, string]> = "GB en,US en,DE de,AT de,FR fr,ES es,MX es,IT it,PT pt,BR pt,NL nl,RU ru,PL pl,TR tr,JP ja,KR ko,CN zh,IN hi,SA ar,SE sv,NO no,DK da,FI fi,CZ cs,HU hu,UA uk,GR el,IL he,TH th,VN vi".split(",").map((pair) => pair.split(" ") as [string, string]);
const flag = (country: string) => String.fromCodePoint(...Array.from(country).map((letter) => 0x1f1e6 + letter.charCodeAt(0) - 65));
const SUBTITLE = new Set(["sub", "subs", "subbed", "subtitle", "subtitles", "subtitled", "untertitel"]);
const SECTION = /\b(?:audio|subs?|subtitles?|untertitel)(?:[ \t]+languages?)?[ \t]*[:=]|(?:^|[\r\n])[ \t]*(?:audio|subs?|subtitles?|untertitel)\b[ \t]*[:=]?|🎧|🔊|💬/giu;

function withoutSubtitles(text: string): string {
  let result = "", start = 0, subtitles = false;
  text.replace(SECTION, (marker, at: number) => {
    if (!subtitles) result += text.slice(start, at);
    result += " ";
    const label = marker.trim().toLowerCase();
    subtitles = label.startsWith("sub") || label.startsWith("untertitel") || label === "💬";
    start = at + marker.length;
    return marker;
  });
  return subtitles ? result : result + text.slice(start);
}

export function languagesIn(text: string, title = ""): string[] {
  const audio = withoutSubtitles(text);
  const own = new Set((title.match(/\p{L}+/gu) ?? []).map((word) => word.toLowerCase()));
  const found: Array<[number, string]> = [];
  const words: Array<[number, string]> = [];
  audio.replace(/\p{L}+/gu, (word, at: number) => { words.push([at, word.toLowerCase()]); return word; });
  words.forEach(([at, word], index) => {
    if (!Object.prototype.hasOwnProperty.call(WORDS, word) || own.has(word) || SUBTITLE.has(words[index - 1]?.[1]) || SUBTITLE.has(words[index + 1]?.[1])) return;
    found.push([at, WORDS[word]]);
  });
  audio.replace(/[\u{1F1E6}-\u{1F1FF}]{2}/gu, (pair, at: number) => {
    const country = Array.from(pair).map((letter) => String.fromCharCode(letter.codePointAt(0)! - 0x1f1e6 + 65)).join("");
    const known = country !== "IN" && FLAGS.find(([name]) => name === country);
    if (known) found.push([at, known[1]]);
    return pair;
  });
  return Array.from(new Set(found.sort((a, b) => a[0] - b[0]).map(([, code]) => code)));
}

function languageBadge(languages: string[], multi: boolean, preferred: string): string | null {
  if (!languages.length) return multi ? "🌐 MULTI" : null;
  const first = languages.includes(preferred) ? preferred : languages[0];
  const country = FLAGS.find(([, code]) => code === first)?.[0];
  return `${country ? `${flag(country)} ` : ""}${first.toUpperCase()}${languages.length > 1 ? ` +${languages.length - 1}` : multi ? " 🌐" : ""}`;
}

// ── Who found it ──

const plain = (text: string) => text.toLowerCase().replace(/[^\p{L}\p{N}]/gu, "");
function attribution(stream: StreamSource, addon: string): string[] {
  const hints = (stream.behaviorHints ?? {}) as Record<string, unknown>;
  const labels: string[] = [];
  for (const raw of [hints.provider, hints.sourceLabel, hints.indexer]) {
    const label = typeof raw === "string" ? raw.replace(/https?:\/\/\S+/g, " ").replace(/\d+(?:\.\d+)?\s*(?:TB|GB|MB|KB)/gi, " ").replace(/[|•·]/g, " ").replace(/\s+/g, " ").trim().slice(0, 48) : "";
    const key = plain(label);
    if (label.length < 2 || !key || plain(addon).includes(key) || labels.some((other) => plain(other).includes(key) || key.includes(plain(other)))) continue;
    labels.push(label);
  }
  return labels;
}

// ── One source ──

export interface SourceFacts { stream: StreamSource; name: string; addon: string; tab: string; subtitle: string; badges: string[]; language: string | null; size: string; cached: boolean; resolution: string; description: string; score: [number, number, number] }
const addonOf = (stream: StreamSource) => stream.addonName.split(" - ")[0]?.trim() || stream.addonName;
export const tabOf = (stream: StreamSource) => stream.addonId === "home_server" ? `home_server:${addonOf(stream)}` : stream.addonId || addonOf(stream);
export const keepsOwnOrder = (stream: StreamSource) => /aiostream/i.test(`${stream.addonName} ${stream.addonId ?? ""}`) || /youtube|usenet/i.test(stream.addonId ?? "");
/** A message of an add-on ("no results", "renew your account") rather than something to play. */
export const isNotice = (stream: StreamSource) => !stream.url && !stream.infoHash;

const known = new WeakMap<StreamSource, SourceFacts>();
export function factsOf(stream: StreamSource, language: string, title: string): SourceFacts {
  const before = known.get(stream);
  if (before) return before;
  const hints = (stream.behaviorHints ?? {}) as Record<string, any>;
  const name = String(hints.filename || stream.source || "");
  const description = stream.description ?? "";
  const blob = [stream.quality, stream.source, stream.addonName, hints.filename, description, hints.sourceLabel, hints.indexer, hints.language].filter(Boolean).join(" ");
  const has = (pattern: RegExp) => pattern.test(blob);
  const resolution = /2160p|\b4k\b|\buhd\b/i.test(blob) ? "4K" : /1080p/i.test(blob) ? "1080p" : /720p/i.test(blob) ? "720p" : has(R.CAM) ? "CAM" : (stream.quality ?? "").split(" ")[0].slice(0, 8);
  const release = has(R.REMUX) ? "REMUX" : has(R.BLURAY) ? "BluRay" : has(R.WEBDL) ? "WEB-DL" : has(R.WEBRIP) ? "WEBRip" : has(R.HDTV) ? "HDTV" : has(R.CAM) ? "CAM" : "";
  const codec = has(R.AV1) ? "AV1" : has(R.HEVC) ? "HEVC" : has(R.H264) ? "AVC" : "";
  const dv = has(R.DV);
  const audio = has(R.ATMOS) ? "Atmos" : has(R.TRUEHD) ? "TrueHD" : has(R.CH71) ? "7.1" : has(R.CH51) ? "5.1" : has(R.DTS_X) ? "DTS:X" : has(R.DTS_HD_MA) ? "DTS-HD MA" : has(R.DTS_HD) ? "DTS-HD" : /\bDTS\b/i.test(blob) ? "DTS" : has(R.DD_PLUS) ? "DD+" : has(R.DD) ? "DD" : "";
  const badges = [resolution, release, codec, dv ? "DV" : "", has(R.HDR10P) ? "HDR10+" : has(R.HDR10) ? "HDR10" : !dv && has(R.HDR) ? "HDR" : "", has(R.IMAX) ? "IMAX" : "", audio].filter(Boolean);
  const hinted = String(hints.language ?? "");
  const languages = Array.from(new Set([...languagesIn(hinted), ...[description, hints.filename, stream.source].filter(Boolean).flatMap((text) => languagesIn(String(text), title))]));
  const addon = addonOf(stream);
  const upstream = description.split("\n").find((line) => line.trim().startsWith("🔌"))?.replace(/[\p{Extended_Pictographic}\u{1F1E6}-\u{1F1FF}\uFE0F]/gu, "").trim();
  const edition = `${name} ${description}`.match(R.EDITION)?.[0];
  const bitrate = description.match(R.BITRATE)?.[1];
  const parts = [upstream ? `${addon} — ${upstream}` : addon, ...attribution(stream, addon), edition ? edition[0].toUpperCase() + edition.slice(1) : "", bitrate ? `${bitrate} Mbps` : ""].filter(Boolean);
  const facts: SourceFacts = {
    stream, name: name.replace(/\s+/g, " ").trim(), addon, tab: tabOf(stream), badges: Array.from(new Set(badges)), resolution, size: stream.size ?? "",
    subtitle: parts.filter((part, index) => parts.findIndex((other) => plain(other) === plain(part)) === index).join(" · "),
    language: languageBadge(languages, R.MULTI.test(blob) || /dual|multi/i.test(hinted), language.slice(0, 2)),
    cached: hints.cached === true,
    description: description.split("\n").map((line) => line.trim()).filter((line) => line && line !== "None" && line !== name && !/^\[.+]$/.test(line)).join("\n").replace(/[`*_]{1,4}/g, ""),
    score: [resolution === "4K" ? 4 : resolution === "1080p" ? 3 : resolution === "720p" ? 2 : resolution === "CAM" ? 0 : 1, ({ REMUX: 5, BluRay: 4, "WEB-DL": 3, WEBRip: 2, HDTV: 1 } as Record<string, number>)[release] ?? 0, Math.max(sizeBytes(stream), Number(hints.videoSize) || 0)]
  };
  known.set(stream, facts);
  return facts;
}

/** Add-on by add-on in their own order; within one: resolution, release, size. Messages go last. */
export function orderSources(list: SourceFacts[], addonOrder: string[]): SourceFacts[] {
  const place = new Map<string, number>();
  addonOrder.forEach((id, index) => { if (!place.has(id)) place.set(id, index); });
  const at = (facts: SourceFacts) => place.get(facts.stream.addonId ?? "") ?? 500;
  return list.map((facts, index) => ({ facts, index })).sort((a, b) =>
    Number(isNotice(a.facts.stream)) - Number(isNotice(b.facts.stream))
    || at(a.facts) - at(b.facts)
    || a.facts.tab.localeCompare(b.facts.tab)
    || (keepsOwnOrder(a.facts.stream) ? a.index - b.index : b.facts.score[0] - a.facts.score[0] || b.facts.score[1] - a.facts.score[1] || b.facts.score[2] - a.facts.score[2])
    || a.index - b.index).map(({ facts }) => facts);
}

// ── The source that played last ──

const RECENT = "arvio.tv.recentSource.v1";
type Recent = { addonId: string; url?: string; infoHash?: string; fileIdx?: number | null; filename?: string; source: string };
const recentKey = (type: string, id: number, season?: number | null, episode?: number | null) => `${type}:${id}:${season ?? ""}:${episode ?? ""}`;
const readRecent = (): Record<string, Recent> => { try { return JSON.parse(localStorage.getItem(RECENT) ?? "{}"); } catch { return {}; } };
export function rememberSource(type: string, id: number, season: number | null | undefined, episode: number | null | undefined, stream: StreamSource) {
  const { [recentKey(type, id, season, episode)]: _old, ...rest } = readRecent();
  const entries = Object.entries(rest).slice(-60);
  entries.push([recentKey(type, id, season, episode), { addonId: stream.addonId ?? "", url: stream.originalUrl ?? stream.url ?? undefined, infoHash: stream.infoHash ?? undefined, fileIdx: stream.fileIdx, filename: stream.behaviorHints?.filename ?? undefined, source: stream.source }]);
  try { localStorage.setItem(RECENT, JSON.stringify(Object.fromEntries(entries))); } catch { /* full */ }
}
export function recentSource(type: string, id: number, season: number | null | undefined, episode: number | null | undefined, streams: StreamSource[]): StreamSource | null {
  const recent = readRecent()[recentKey(type, id, season, episode)];
  if (!recent) return null;
  const score = (stream: StreamSource) => (stream.addonId ?? "") !== recent.addonId ? 0 : recent.url && (stream.originalUrl ?? stream.url) === recent.url ? 4
    : recent.infoHash && stream.infoHash === recent.infoHash && (stream.fileIdx ?? null) === (recent.fileIdx ?? null) ? 3 : recent.filename && stream.behaviorHints?.filename === recent.filename ? 2 : recent.source && stream.source === recent.source ? 1 : 0;
  return streams.reduce<{ stream: StreamSource | null; score: number }>((best, stream) => score(stream) > best.score ? { stream, score: score(stream) } : best, { stream: null, score: 0 }).stream;
}
