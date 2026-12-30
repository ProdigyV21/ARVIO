// Reading XMLTV, the format of TV guides: times, texts and what is on now. Shared by the guides
// of playlists (iptv.ts) and the public guide for add-on channels (publicGuide.ts). No browser
// APIs, so a web worker can use it.
import type { IptvNowNext, IptvProgram } from "./types";

const EPISODE = /\bS(\d{1,4})\s*[.:]?\s*EP?(\d{1,4})\b/i;

/** "S2 E5", from `1.4.` (XMLTV counts from zero), `S02E05` or `2x05`. */
function episodeNumber(body: string): string | undefined {
  for (const [, attrs, raw] of body.matchAll(/<episode-num\b([^>]*)>([\s\S]*?)<\/episode-num>/gi)) {
    const value = xmlText(raw);
    if (attr(attrs, "system").toLowerCase() === "xmltv_ns") {
      const [season, episode] = value.split(".").map((part) => part.split("/")[0].trim()).map((part) => /^\d+$/.test(part) ? Number(part) + 1 : 0);
      if (episode) return season ? `S${season} E${episode}` : `E${episode}`;
      continue;
    }
    const full = EPISODE.exec(value) ?? /^(\d{1,3})x(\d{1,4})$/i.exec(value);
    if (full) return `S${Number(full[1])} E${Number(full[2])}`;
    const only = /^E(?:p(?:isode)?)?\.?\s*(\d{1,5})$/i.exec(value);
    if (only) return `E${Number(only[1])}`;
  }
  return undefined;
}

/** The episode in front of the description, so it shows wherever the description does; the app does the same. */
export function withEpisode(body: string, description: string, language: string): string {
  if (!/<(?:sub-title|episode-num)\b/i.test(body)) return description;
  const number = EPISODE.test(description.slice(0, 40)) ? undefined : episodeNumber(body);
  const title = textTag(body, "sub-title", language).slice(0, 80);
  const head = [number, title && !description.toLowerCase().startsWith(title.toLowerCase()) ? title : undefined].filter(Boolean).join(" · ");
  if (!head || !description) return head || description;
  return `${head}${/[.!?…]$/.test(head) ? "" : "."} ${description}`;
}

export function parseXmltvTime(value: string) {
  const match = value.match(/^(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})?\s*([+-]\d{4})?/);
  if (!match) return 0;
  const [, year, month, day, hour, minute, second = "0", offset] = match;
  const base = Date.UTC(Number(year), Number(month) - 1, Number(day), Number(hour), Number(minute), Number(second));
  if (!offset) return base;
  const sign = offset.startsWith("-") ? -1 : 1;
  const hours = Number(offset.slice(1, 3));
  const minutes = Number(offset.slice(3, 5));
  return base - sign * (hours * 60 + minutes) * 60_000;
}

/** The text of a tag, in [language] when the guide has it more than once. */
export function textTag(xml: string, tag: string, language = "") {
  let first: string | undefined;
  for (const [, attrs, content] of xml.matchAll(new RegExp(`<${tag}\\b([^>]*)>([\\s\\S]*?)<\\/${tag}>`, "gi"))) {
    const own = language ? attr(attrs, "lang").split(/[-_]/)[0].toLowerCase() : "";
    if (!language || own === language) return xmlText(content);
    first ??= content;
  }
  return xmlText(first ?? "");
}

/** Text between two tags: entities decoded, the insides of CDATA kept as they are. */
export function xmlText(content: string) {
  if (!content.includes("<![CDATA[")) return decodeXml(content).trim();
  return content.split(/(<!\[CDATA\[[\s\S]*?\]\]>)/).map((part) => part.startsWith("<![CDATA[") ? part.slice(9, -3) : decodeXml(part)).join("").trim();
}

const XML_ENTITIES: Record<string, string> = { amp: "&", lt: "<", gt: ">", quot: '"', apos: "'", nbsp: " " };

export function decodeXml(value: string) {
  if (!value.includes("&")) return value;
  return value.replace(/&(?:#(\d{1,7})|#x([\da-f]{1,6})|(\w{2,5}));/gi, (whole, decimal?: string, hex?: string, name?: string) => {
    if (name) return XML_ENTITIES[name.toLowerCase()] ?? whole;
    const code = decimal ? Number(decimal) : parseInt(hex ?? "", 16);
    return code > 0 && code <= 0x10ffff ? String.fromCodePoint(code) : whole;
  });
}

export function attr(line: string, name: string) {
  const match = line.match(new RegExp(`${name}\\s*=\\s*(?:"([^"]*)"|'([^']*)'|([^\\s,]+))`, "i"));
  return match?.[1] ?? match?.[2] ?? match?.[3] ?? "";
}

/** What a guide entry shows: what is on, what comes next, and two days either way. */
export function nowNextFrom(programs: IptvProgram[], now: number): IptvNowNext {
  const sorted = [...new Map(programs.map((p) => [p.startUtcMillis, p])).values()].sort((a, b) => a.startUtcMillis - b.startUtcMillis);
  const future = sorted.filter((program) => program.startUtcMillis > now);
  return {
    now: sorted.find((program) => now >= program.startUtcMillis && now < program.endUtcMillis),
    next: future[0],
    later: future[1],
    upcoming: future.filter((program) => program.startUtcMillis < now + 48 * 3600_000),
    recent: sorted.filter((program) => program.endUtcMillis <= now && program.endUtcMillis >= now - 48 * 3600_000)
  };
}
