// A free public TV guide for add-on channels, which bring no guide of their own. The same source
// and country rules as the Android app (AddonGuideRegions.kt): the country comes from the
// channel's name or category ("NL| NPO 1 HD", "UK: BBC One", "Netherlands"), else from where the
// user is. Pure rules and the file reader; publicGuide.worker.ts does the work away from the page.
import { guideNameKey } from "./addonLiveChannels";
import { channelListName } from "./iptvChannelEdits";
import type { IptvChannel, IptvProgram } from "./types";
import { attr, decodeXml, parseXmltvTime, textTag, xmlText } from "./xmltvText";

const HOUR = 3_600_000;

/** Guide file per code used in channel names. "AR" is Arabic there. */
const codeFiles: Record<string, string> = {
  NL: "NL1", BE: "BE2", VL: "BE2", UK: "UK1", GB: "UK1", US: "US2", USA: "US2", CA: "CA2", DE: "DE1", GER: "DE1", FR: "FR1", ES: "ES1",
  IT: "IT1", PT: "PT1", PL: "PL1", TR: "TR1", IE: "IE1", AU: "AU1", NZ: "NZ1", IN: "IN1", ZA: "ZA1", AR: "AE1", AE: "AE1", ARB: "AE1",
  AT: "AT1", CH: "CH1", DK: "DK1", SE: "SE1", NO: "NO1", FI: "FI1", GR: "GR1", RO: "RO1", HU: "HU1", CZ: "CZ1", SK: "SK1", HR: "HR1",
  RS: "RS1", BA: "BA1", AL: "AL1", BG: "BG1", BR: "BR1", MX: "MX1", CL: "CL1", CO: "CO1", PE: "PE1", LU: "LU1", LT: "LT1", LV: "LV1",
  MT: "MT1", CY: "CY1", UA: "UA1", IL: "IL1", JP: "JP1", KR: "KR1", HK: "HK1", SG: "SG1", MY: "MY1", PH: "PH2", ID: "ID1", VN: "VN1",
  KE: "KE1", NG: "NG1", EXYU: "RS1", YU: "RS1"
};
/** Guide file per country (ISO 3166). "AR" is Argentina here. */
const countryFiles: Record<string, string> = { ...codeFiles, AR: "AR1", SA: "AE1", QA: "AE1", KW: "AE1", EG: "AE1" };

const wordFiles: Array<[RegExp, string]> = ([
  ["netherlands|nederland|holland|dutch", "NL1"], ["belgi[eëu]m?|vlaanderen|flemish|vlaams", "BE2"],
  ["united kingdom|england|british|scotland", "UK1"], ["united states|usa|america", "US2"], ["canada|canadian", "CA2"],
  ["germany|deutschland|german|deutsch", "DE1"], ["france|french|français", "FR1"], ["spain|españa|espana|spanish", "ES1"],
  ["italy|italia|italian", "IT1"], ["portugal|portuguese", "PT1"], ["poland|polska|polish", "PL1"],
  ["turkey|türkiye|turkiye|turkish|türk", "TR1"], ["ireland|irish", "IE1"], ["australia|australian", "AU1"], ["new zealand", "NZ1"],
  ["india|hindi", "IN1"], ["south africa", "ZA1"], ["arabic|arab", "AE1"], ["austria|österreich", "AT1"], ["switzerland|schweiz|suisse", "CH1"],
  ["denmark|danish|danmark", "DK1"], ["sweden|swedish|sverige", "SE1"], ["norway|norwegian|norge", "NO1"], ["finland|finnish|suomi", "FI1"],
  ["greece|greek", "GR1"], ["romania|romanian", "RO1"], ["hungary|hungarian", "HU1"], ["czech", "CZ1"], ["slovakia|slovak", "SK1"],
  ["croatia|hrvatska", "HR1"], ["serbia|srbija|ex-?yu", "RS1"], ["bosnia", "BA1"], ["albania|shqip", "AL1"], ["bulgaria", "BG1"],
  ["brazil|brasil", "BR1"], ["mexico|méxico", "MX1"], ["argentina", "AR1"], ["ukraine", "UA1"], ["israel", "IL1"], ["japan", "JP1"], ["korea", "KR1"]
] as const).map(([words, file]) => [new RegExp(`(?:^|[^\\p{L}])(?:${words})(?:[^\\p{L}]|$)`, "iu"), file]);

/** Where a clock runs says more than the browser's language: many people browse in English. */
const zoneCountries: Record<string, string> = {
  "Europe/Amsterdam": "NL", "Europe/Brussels": "BE", "Europe/London": "GB", "Europe/Berlin": "DE", "Europe/Paris": "FR", "Europe/Madrid": "ES",
  "Europe/Rome": "IT", "Europe/Lisbon": "PT", "Europe/Warsaw": "PL", "Europe/Istanbul": "TR", "Europe/Dublin": "IE", "Europe/Vienna": "AT",
  "Europe/Zurich": "CH", "Europe/Copenhagen": "DK", "Europe/Stockholm": "SE", "Europe/Oslo": "NO", "Europe/Helsinki": "FI", "Europe/Athens": "GR",
  "Europe/Bucharest": "RO", "Europe/Budapest": "HU", "Europe/Prague": "CZ", "Europe/Bratislava": "SK", "Europe/Zagreb": "HR", "Europe/Belgrade": "RS",
  "Europe/Sarajevo": "BA", "Europe/Tirane": "AL", "Europe/Sofia": "BG", "Europe/Kiev": "UA", "Europe/Kyiv": "UA", "Europe/Luxembourg": "LU",
  "America/New_York": "US", "America/Chicago": "US", "America/Denver": "US", "America/Los_Angeles": "US", "America/Phoenix": "US", "America/Detroit": "US",
  "America/Toronto": "CA", "America/Vancouver": "CA", "America/Edmonton": "CA", "America/Winnipeg": "CA", "America/Halifax": "CA",
  "America/Sao_Paulo": "BR", "America/Mexico_City": "MX", "America/Argentina/Buenos_Aires": "AR", "America/Buenos_Aires": "AR",
  "Asia/Kolkata": "IN", "Asia/Calcutta": "IN", "Asia/Dubai": "AE", "Asia/Riyadh": "SA", "Asia/Jerusalem": "IL", "Asia/Tokyo": "JP", "Asia/Seoul": "KR",
  "Africa/Johannesburg": "ZA", "Australia/Sydney": "AU", "Australia/Melbourne": "AU", "Australia/Brisbane": "AU", "Australia/Perth": "AU", "Pacific/Auckland": "NZ"
};

export function homeGuideFile(timeZone: string | undefined, languages: readonly string[]): string | undefined {
  const country = (timeZone && zoneCountries[timeZone]) || languages.map((language) => /-([A-Za-z]{2})$/.exec(language)?.[1]?.toUpperCase()).find(Boolean);
  return country ? countryFiles[country] : undefined;
}

// "NL| NPO 1", "UK: BBC One", "[DE] ZDF", "NL - SBS6"
const codePrefix = /^\s*[[(]?([A-Za-z]{2,4})(?:[\])]\s|[\])]?\s*[|:┃│｜]|\s+-\s)\s*/;
const fromCode = (value: string) => codeFiles[codePrefix.exec(value)?.[1]?.toUpperCase() ?? ""];

/** The guide file for a channel, or `home` when nothing in it names a country. */
export function guideFileFor(name: string, group: string, home: string | undefined): string | undefined {
  return fromCode(name) ?? fromCode(group) ?? wordFiles.find(([words]) => words.test(group))?.[1] ?? home;
}

/** A file is 2 to 9 MB. Scrolling past forty countries should not download forty of them. */
const MAX_GUIDE_FILES = 6;

/** The channels per guide file that may be loaded; the country the user is in always may. */
export function planGuideFiles(channels: IptvChannel[], home: string | undefined, known: ReadonlySet<string>, saveData = false): Map<string, IptvChannel[]> {
  const plan = new Map<string, IptvChannel[]>();
  const others = new Set([...known].filter((file) => file !== home));
  for (const channel of channels) {
    const file = guideFileFor(channelListName(channel), channel.group, home);
    if (!file) continue;
    if (file !== home && !others.has(file)) {
      if (saveData || others.size >= MAX_GUIDE_FILES - 1) continue;
      others.add(file);
    }
    const list = plan.get(file);
    if (list) list.push(channel); else plan.set(file, [channel]);
  }
  return plan;
}

/**
 * A channel's name for comparing: without country, quality and punctuation. The guide writes
 * quality against the name ("SkySp.ActionHD") and shortens some names.
 */
export function publicGuideKey(name: string): string {
  const prefix = codePrefix.exec(name);
  const own = prefix && codeFiles[prefix[1].toUpperCase()] ? name.slice(prefix[0].length) : name;
  return guideNameKey(own.replace(/\b(?:backup|\d{2}\s?fps)\b/gi, "")).replace(/(?:uhd|fhd|hd)$/, "")
    .replace(/^skysp(?!ort)/, "skysports").replace(/^(skysports)fball$/, "$1football").replace(/^(skysports)pl$/, "$1premierleague").replace(/^(skysports)mainev$/, "$1mainevent");
}

/** Other ways the guide may write the same channel, tried in order when its own name is not there. */
export function guideKeyAlternatives(key: string): string[] {
  const bbc = /^bbc(one|two|1|2)$/.exec(key)?.[1];
  if (bbc) {
    const word = bbc === "1" ? "one" : bbc === "2" ? "two" : bbc;
    return [`bbc${word}`, `bbc${word}lon`, `bbc${word}london`, `bbc${word === "one" ? 1 : 2}`].filter((other) => other !== key);
  }
  const cinema = /^sky(cinema)?(premiere|action|drama|family|thriller|greats|animation|hits|select)$/.exec(key);
  if (cinema) return [`sky${cinema[1] ? "" : "cinema"}${cinema[2]}`];
  if (key.startsWith("natgeo")) return [key.replace("natgeo", "nationalgeographic")];
  if (key === "investigationdiscovery" || key === "discoveryid") return ["id"];
  // "Discovery Channel" is "Discovery", "History Channel" is "HISTORY".
  if (key.length > 10 && key.endsWith("channel")) return [key.slice(0, -7)];
  // "ESPN 1" is "ESPN" in some guides, "Ziggo Sport" is "Ziggo Sport 1" in others.
  if (/\D1$/.test(key) && !key.endsWith("+1")) return [key.slice(0, -1)];
  return /\d$/.test(key) || key.includes("+") ? [] : [`${key}1`];
}

const START = /\bstart="([^"]*)"/, STOP = /\bstop="([^"]*)"/, CHANNEL = /\bchannel="([^"]*)"/;
const ELEMENT = /<(channel|programme)\b([^>]*)>([\s\S]*?)<\/\1>/g;

/**
 * Reads a guide file piece by piece. A country's file is 20 to 100 MB of text for a week or
 * more; only two days of it stay in memory.
 */
export class PublicGuideReader {
  private rest = "";
  private readonly programs = new Map<string, IptvProgram[]>();
  private readonly channels = new Map<string, Set<string>>();
  private readonly from: number;
  private readonly until: number;

  constructor(now: number, private readonly language = "") {
    this.from = now - 6 * HOUR;
    this.until = now + 48 * HOUR;
  }

  read(piece: string) {
    this.rest += piece;
    const end = Math.max(this.rest.lastIndexOf("</programme>"), this.rest.lastIndexOf("</channel>"));
    if (end < 0) return;
    const cut = this.rest.indexOf(">", end) + 1;
    if (!cut) return;
    const ready = this.rest.slice(0, cut);
    this.rest = this.rest.slice(cut);
    for (const [, tag, attrs, body] of ready.matchAll(ELEMENT)) tag === "channel" ? this.channel(attrs, body) : this.programme(attrs, body);
  }

  private channel(attrs: string, body: string) {
    const id = attr(attrs, "id");
    if (!id) return;
    const names = [...body.matchAll(/<display-name\b[^>]*>([\s\S]*?)<\/display-name>/g)].slice(0, 8).map((name) => xmlText(name[1]));
    // "NPO.1.nl": the id is the name too.
    names.push(decodeXml(id).replace(/\.[a-z]{2}\d?$/, "").replace(/\./g, " "));
    // "Veronica / Disney Jr.": two channels that share a place.
    for (const name of names.flatMap((name) => name.includes(" / ") ? [name, ...name.split(" / ")] : [name])) {
      const key = publicGuideKey(name);
      if (key) this.channels.set(key, (this.channels.get(key) ?? new Set()).add(id));
    }
  }

  private programme(attrs: string, body: string) {
    const start = parseXmltvTime(START.exec(attrs)?.[1] ?? attr(attrs, "start"));
    if (!start || start > this.until) return;
    const stop = parseXmltvTime(STOP.exec(attrs)?.[1] ?? attr(attrs, "stop"));
    if (stop <= start || stop < this.from) return;
    const id = CHANNEL.exec(attrs)?.[1] ?? attr(attrs, "channel");
    if (!id) return;
    const title = textTag(body, "title", this.language);
    if (!title) return;
    const program = { title: title.slice(0, 200), description: textTag(body, "desc", this.language).slice(0, 300), startUtcMillis: start, endUtcMillis: stop };
    const list = this.programs.get(id);
    if (list) list.push(program); else this.programs.set(id, [program]);
  }

  /** The programmes of a channel by its `publicGuideKey`. One guide channel, or two schedules would be mixed. */
  programsFor(key: string): IptvProgram[] {
    for (const name of [key, ...guideKeyAlternatives(key)]) {
      let best: IptvProgram[] = [];
      for (const id of this.channels.get(name) ?? []) {
        const programs = this.programs.get(id) ?? [];
        if (programs.length > best.length) best = programs;
      }
      if (best.length) return best;
    }
    return [];
  }

  /** False when the file was not a guide after all. */
  get hasPrograms() { return this.programs.size > 0; }
}
