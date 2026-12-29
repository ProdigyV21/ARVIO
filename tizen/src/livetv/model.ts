// The TV guide as plain data (Android's GuideModel.kt): which cells a channel has, where the
// cursor goes and which part of the list and the timeline is on screen.
import type { IptvChannel, IptvNowNext, IptvProgram } from "@/lib/types";
import { REGIONS } from "./category";

export const MINUTE = 60_000;
export const HALF_HOUR = 30 * MINUTE;
const PAST = 120 * MINUTE;
const FUTURE = 600 * MINUTE;
const DAY = 86_400_000;

export const halfHour = (at: number) => {
  // Zones like India are a half hour off, and still have their half hours at :00 and :30.
  const shift = new Date(at).getTimezoneOffset() * MINUTE;
  return at - ((((at - shift) % HALF_HOUR) + HALF_HOUR) % HALF_HOUR);
};

/** One block in a channel's row; `program` is missing where the channel is on air without guide data. */
export interface Cell { program?: IptvProgram; start: number; end: number; live: boolean; focusable: boolean }

const archiveDays = (channel: IptvChannel) => channel.catchupType === "none" ? 0
  : channel.catchupDays ? Math.min(7, channel.catchupDays) : channel.catchupType || channel.catchupSource ? 7 : 0;

/** Only when the provider says it keeps programmes; a mere guess (any Xtream channel) is not enough. */
export function canReplay(channel: IptvChannel, program: IptvProgram, now: number): boolean {
  if (channel.catchupType === "none" || program.catchupAvailable === false || program.startUtcMillis >= now) return false;
  return program.catchupAvailable === true || (archiveDays(channel) > 0 && program.startUtcMillis >= now - archiveDays(channel) * DAY);
}

export function programmes(guide: IptvNowNext | undefined, from: number, to: number): IptvProgram[] {
  if (!guide) return [];
  const all = [...(guide.recent ?? []), guide.now, guide.next, guide.later, ...(guide.upcoming ?? [])]
    .filter((program): program is IptvProgram => Boolean(program && program.endUtcMillis > from && program.startUtcMillis < to));
  return all.sort((a, b) => a.startUtcMillis - b.startUtcMillis);
}

/** The cells of one channel, in order. There is always exactly one that covers `now`. */
export function cellsOf(channel: IptvChannel, guide: IptvNowNext | undefined, now: number): Cell[] {
  const windowStart = halfHour(now) - PAST, windowEnd = halfHour(now) + FUTURE;
  const cells: Cell[] = [];
  let covered = windowStart, hasNow = false;
  const open = (until: number) => {
    if (hasNow || now < covered || now >= until) return;
    cells.push({ start: covered, end: until, live: true, focusable: true });
    hasNow = true;
  };
  for (const program of programmes(guide, windowStart, windowEnd)) {
    const start = Math.max(program.startUtcMillis, covered), end = Math.min(program.endUtcMillis, windowEnd);
    if (end <= start) continue;
    open(start);
    const live = now >= start && now < end;
    if (live) hasNow = true;
    cells.push({ program, start, end, live, focusable: live || start > now || (end <= now && canReplay(channel, program, now)) });
    covered = end;
  }
  open(windowEnd);
  return cells;
}

/** The cell the cursor lands on for a moment in time; null means now. */
export function cellAt(cells: Cell[], anchor: number | null): number {
  if (anchor === null) return cells.findIndex((cell) => cell.live);
  let best = -1, low = Infinity;
  cells.forEach((cell, index) => {
    if (!cell.focusable) return;
    const distance = anchor < cell.start ? cell.start - anchor : anchor >= cell.end ? anchor - cell.end + 1 : 0;
    if (distance < low) { best = index; low = distance; }
  });
  return best;
}

export function nextFocusable(cells: Cell[], from: number, step: 1 | -1): number {
  for (let index = from + step; index >= 0 && index < cells.length; index += step) if (cells[index].focusable) return index;
  return -1;
}

/** Start of the visible timeline once the cursor is on `cell`: moves in half hours, only when needed. */
export function viewStartFor(current: number, cell: Cell, followsNow: boolean, now: number, span: number): number {
  if (followsNow) return halfHour(now);
  const windowStart = halfHour(now) - PAST, windowEnd = halfHour(now) + FUTURE;
  const latest = halfHour(windowEnd - span + HALF_HOUR - 1);
  const readable = 45 * MINUTE;
  if (cell.start < current && cell.end - current >= Math.min(readable, cell.end - cell.start)) return current;
  if (cell.start < current) return Math.max(windowStart, halfHour(cell.start));
  if (Math.min(cell.end, cell.start + readable) > current + span - 10 * MINUTE) return Math.max(windowStart, Math.min(latest, halfHour(cell.start) - HALF_HOUR));
  return current;
}

/** First visible row for a cursor on `row`: the list only moves when fewer than one row is left to see. */
export function topRowFor(current: number, row: number, count: number, fullRows: number): number {
  const ahead = fullRows >= 4 ? 1 : 0;
  const top = row < current + ahead ? row - ahead : row > current + fullRows - 1 - ahead ? row - fullRows + 1 + ahead : current;
  return Math.max(0, Math.min(Math.max(0, count - fullRows), top));
}

// ── Names: a channel without what every channel around it has too ──

export interface GuideName { text: string; tag: string }
const PREFIX = /^\s*[[(|┃]?\s*([A-Z]{2,3})\s*(?:[|:\])┃│]|\s[-–]\s|-\s)\s*/;
const SUFFIX = /\s*[[(|]?\s*\b(?:SD|HD|FHD|UHD|4K|8K|HDR|HEVC|H\.?26[45]|RAW|(?:720|1080|2160)[pi]?|(?:25|50|60)\s?FPS)\b\s*[\])|]?\s*$/i;
const names = new Map<string, GuideName>();

export function plainName(raw: string): GuideName {
  const known = names.get(raw);
  if (known) return known;
  const prefix = PREFIX.exec(raw);
  let text = prefix && REGIONS.has(prefix[1]) ? raw.slice(prefix[0].length) : raw;
  const tags: string[] = [];
  for (let match = SUFFIX.exec(text); match && match.index > 0; match = SUFFIX.exec(text)) {
    tags.unshift(match[0].replace(/^[^\p{L}\p{N}]+|[^\p{L}\p{N}]+$/gu, ""));
    text = text.slice(0, match.index);
  }
  text = text.trim();
  const name = text ? { text, tag: tags.join(" ").toUpperCase() } : { text: raw.trim(), tag: "" };
  if (names.size > 4000) names.clear();
  names.set(raw, name);
  return name;
}
/** A name the user typed is shown exactly like that. */
export const isOwnName = (channel: IptvChannel) => channel.listName !== undefined && channel.listName !== channel.name;
export const guideName = (channel: IptvChannel): GuideName => isOwnName(channel) ? { text: channel.name, tag: "" } : plainName(channel.name);

/** "NPO 1" instead of "NL| NPO 1 HD", except where that leaves two neighbours with one name. */
export function nameInList(channels: IptvChannel[], index: number): GuideName {
  const name = guideName(channels[index]);
  if (!name.tag || /4K|UHD/.test(name.tag)) return name;
  const own = name.text.toLowerCase();
  for (let other = Math.max(0, index - 4); other <= Math.min(channels.length - 1, index + 4); other++) {
    if (other !== index && guideName(channels[other]).text.toLowerCase() === own) return name;
  }
  return { text: name.text, tag: "" };
}

export function initialsOf(name: string): string {
  const parts = (name.replace(/\([^)]*\)|\[[^\]]*\]/g, " ").trim() || name).split(/[^\p{L}\p{N}]+/u).filter(Boolean);
  return !parts.length ? "??" : (parts.length === 1 ? parts[0].slice(0, 2) : parts[0].charAt(0) + parts[1].charAt(0)).toUpperCase();
}

export function clockText(at: number): string {
  const date = new Date(at);
  return `${String(date.getHours()).padStart(2, "0")}:${String(date.getMinutes()).padStart(2, "0")}`;
}
export const rangeText = (start: number, end: number) => `${clockText(start)} – ${clockText(end)}`;
