// The channel groups of the TV guide (Android's LiveCategory.kt): what a channel is about, read
// from its name and group, and the tree of the category menu.
import { channelPlaylistId } from "@/lib/stalkerPortals";
import { groupKey } from "@/lib/iptv";
import { groupNameOf } from "@/lib/iptvGroups";
import type { IptvChannel, IptvChannelFolder } from "@/lib/types";
import type { IconName } from "~/ui/icons";

type Genre = "general" | "sports" | "movies" | "series" | "news" | "kids" | "music" | "docs";
type Quality = "4K" | "FHD" | "HD" | "SD" | "";
export interface Traits { country: string; genre: Genre; quality: Quality; adult: boolean; language: string }

const COUNTRIES = new Set("NL UK GB US USA DE FR IT ES PT BE TR AR IN BR PL EX SE DK NO FI RU GR RO HU CZ AT CH IE JP KR CN TW HK MX CA AU NZ ZA AE SA EG MA UA BG HR RS SK SI LT LV EE IL EN JA KO ZH SV DA EL CS HI HE FA AF".split(" "));
export const REGIONS = new Set([...Array.from(COUNTRIES), ..."NLD DEU GER FRA ITA ESP POR ENG BEL LAT EU VIP".split(" ")]);
const ALIAS: Record<string, string> = { GB: "UK", USA: "US" };
const FLAGS: Record<string, string> = { EN: "GB", UK: "GB", JA: "JP", KO: "KR", ZH: "CN", SV: "SE", DA: "DK", EL: "GR", CS: "CZ", HI: "IN", HE: "IL", FA: "IR", AR: "SA", AF: "ZA" };
const NAMES: Record<string, string> = Object.fromEntries(("NL Netherlands|UK UK|GB UK|US USA|DE Germany|FR France|IT Italy|ES Spain|PT Portugal|BE Belgium|TR Turkey|IN India|BR Brazil|PL Poland|SE Sweden|DK Denmark|NO Norway|FI Finland|RU Russia|GR Greece|RO Romania|HU Hungary|CZ Czechia|AT Austria|CH Switzerland|IE Ireland|JP Japan|KR South Korea|CN China|TW Taiwan|HK Hong Kong|MX Mexico|CA Canada|AU Australia|NZ New Zealand|ZA South Africa|AE UAE|SA Saudi Arabia|EG Egypt|MA Morocco|UA Ukraine|BG Bulgaria|HR Croatia|RS Serbia|SK Slovakia|SI Slovenia|LT Lithuania|LV Latvia|EE Estonia|IL Israel|EN English|JA Japanese|KO Korean|ZH Chinese|AR Arabic|SV Swedish|DA Danish|EL Greek|CS Czech|HI Hindi|HE Hebrew|FA Persian|AF South Africa").split("|").map((pair) => [pair.slice(0, 2), pair.slice(3)]));
/** The two letters of the flag to draw for a country or language code. */
export const flagOf = (code: string) => FLAGS[code] ?? code;

const has = (text: string, ...words: string[]) => words.some((word) => text.includes(word));
function genreOf(value: string): Genre {
  const text = value.toLowerCase();
  return has(text, "sport", "espn", "uefa") ? "sports" : has(text, "movie", "cinema", "film") ? "movies" : has(text, "series", "show") ? "series"
    : has(text, "news", "cnn") ? "news" : has(text, "kids", "cartoon", "child", "family") ? "kids" : has(text, "music", "mtv", "hits") ? "music"
    : has(text, "doc", "history", "discovery", "nat geo") ? "docs" : "general";
}
export function qualityOf(value: string | undefined): Quality {
  const text = (value ?? "").toUpperCase();
  return has(text, "4K", "UHD", "2160") ? "4K" : has(text, "FHD", "1080") ? "FHD" : has(text, "HD", "720") ? "HD" : /\b(?:SD|480[PI]?|576[PI]?)\b/.test(text) ? "SD" : "";
}
function countryOf(value: string): string {
  for (const part of value.split(/[|\-:/,]+/)) {
    const token = part.trim().replace(/^[[(]+|[\])]+$/g, "").toUpperCase();
    if (token.length !== 2 && token.length !== 3) continue;
    const code = ALIAS[token] ?? token;
    if (code.length === 2 && COUNTRIES.has(code)) return code;
  }
  const head = value.trim().slice(0, 3).toUpperCase(), two = head.slice(0, 2);
  return COUNTRIES.has(two) ? ALIAS[two] ?? two : ALIAS[head] ?? "";
}
const ADULT = ["adult", "xxx", "18+", "erot", "nsfw"];

const known = new WeakMap<IptvChannel, Traits>();
const groupCountries = new Map<string, string>();
export function traitsOf(channel: IptvChannel): Traits {
  const cached = known.get(channel);
  if (cached) return cached;
  const group = channel.group ?? "", name = channel.listName ?? channel.name, both = `${group} | ${name}`;
  const given = (channel.country ?? "").trim().toUpperCase();
  let country = COUNTRIES.has(ALIAS[given] ?? given) ? ALIAS[given] ?? given : "";
  if (!country) {
    const cachedGroup = groupCountries.get(group);
    if (cachedGroup === undefined) groupCountries.set(group, country = countryOf(group)); else country = cachedGroup;
    if (!country) country = countryOf(name);
  }
  const language = (channel.language ?? "").trim().toUpperCase().slice(0, 2);
  const traits: Traits = {
    country, genre: genreOf(both), quality: qualityOf(channel.qualityLabel) || qualityOf(name) || qualityOf(group),
    adult: has(both.toLowerCase(), ...ADULT), language: language.length === 2 ? language : country || "EN"
  };
  known.set(channel, traits);
  return traits;
}

// ── The tree ──

export interface Category {
  id: string; label: string; count: number; icon?: IconName; flag?: string;
  children?: Category[];
  /** `playlist|group`, for a group of the user's own list. */
  group?: string; source?: string;
}
export interface Tree { top: Category[]; groups: Category[] }
export const folderOf = (id: string) => id.startsWith("folder:") ? id.slice(7) : null;
export const groupOf = (id: string) => id.startsWith("grp:") ? id.slice(4) : null;

const GLOBAL: Array<[string, string, IconName, (traits: Traits) => boolean]> = [
  ["g-4k", "4K | Ultra HD", "gridView", (traits) => traits.quality === "4K"], ["g-sports", "Sports · Global", "soccer", (traits) => traits.genre === "sports"],
  ["g-movies", "Movies · Global", "movie", (traits) => traits.genre === "movies"], ["g-news", "News · Global", "newspaperF", (traits) => traits.genre === "news"],
  ["g-kids", "Kids · Global", "childCare", (traits) => traits.genre === "kids"], ["g-docs", "Documentary", "libraryBooks", (traits) => traits.genre === "docs"],
  ["g-music", "Music", "libraryMusicF", (traits) => traits.genre === "music"]
];
const PARTS: Array<[string, (traits: Traits) => boolean]> = [
  ["general", (traits) => traits.genre === "general"], ["4k", (traits) => traits.quality === "4K"], ["fhd", (traits) => traits.quality === "FHD"], ["sports", (traits) => traits.genre === "sports"],
  ["movies", (traits) => traits.genre === "movies"], ["news", (traits) => traits.genre === "news"], ["kids", (traits) => traits.genre === "kids"], ["entertainment", (traits) => traits.genre === "series"], ["documentary", (traits) => traits.genre === "docs"]
];

/** Which channels belong to a group of the tree; null for the lists that are kept elsewhere. */
function matcher(id: string): ((channel: IptvChannel) => boolean) | null {
  const group = groupOf(id);
  if (group !== null) return (channel) => groupKey(channel) === group;
  if (id === "all") return (channel) => !traitsOf(channel).adult;
  if (id === "adult") return (channel) => traitsOf(channel).adult;
  const global = GLOBAL.find(([key]) => key === id);
  if (global) return (channel) => { const traits = traitsOf(channel); return !traits.adult && global[3](traits); };
  const [country, part] = id.split(/-(.*)/);
  if (!COUNTRIES.has(country)) return null;
  const fits = PARTS.find(([key]) => key === part)?.[1];
  return (channel) => { const traits = traitsOf(channel); return !traits.adult && traits.country === country && (!fits || fits(traits)); };
}
export function channelsIn(id: string, channels: IptvChannel[]): IptvChannel[] {
  const fits = matcher(id);
  return fits ? channels.filter(fits) : [];
}

/** `channels` are the ones shown: without the hidden and the locked groups. */
export function treeOf(channels: IptvChannel[], options: { favorites: number; recent: number; folders: Array<{ folder: IptvChannelFolder; count: number }>; locked: Category[]; groupOrder: string[]; groupNames?: Record<string, string>; copies?: number }): Tree {
  let all = 0, adult = 0;
  const global = GLOBAL.map(() => 0);
  const countries = new Map<string, { total: number; parts: number[] }>();
  const groups = new Map<string, Category>();
  for (const channel of channels) {
    const key = groupKey(channel);
    const group = groups.get(key);
    if (group) group.count++;
    else groups.set(key, { id: `grp:${key}`, label: options.groupNames?.[key] || tidy(groupNameOf(key)), count: 1, icon: "gridView", group: key, source: channelPlaylistId(channel.id) });
    const traits = traitsOf(channel);
    if (traits.adult) { adult++; continue; }
    all++;
    GLOBAL.forEach(([, , , fits], index) => { if (fits(traits)) global[index]++; });
    if (!traits.country) continue;
    let country = countries.get(traits.country);
    if (!country) countries.set(traits.country, country = { total: 0, parts: PARTS.map(() => 0) });
    country.total++;
    PARTS.forEach(([, fits], index) => { if (fits(traits)) country!.parts[index]++; });
  }
  const children: Category[] = [
    ...GLOBAL.map(([id, label, icon], index) => ({ id, label, icon, count: global[index] })),
    ...Array.from(countries).sort((a, b) => b[1].total - a[1].total).map(([code, { total, parts }]) => ({
      id: code, label: NAMES[code] ?? code, count: total, flag: flagOf(code),
      children: PARTS.map(([part], index) => ({ id: `${code}-${part}`, label: `${code} | ${part.charAt(0).toUpperCase()}${part.slice(1)}`, count: parts[index] })).filter((entry) => entry.count > 0)
    })),
    { id: "adult", label: "Adult", icon: "lock" as IconName, count: adult }
  ].filter((entry) => entry.count > 0);
  const order = new Map<string, number>();
  for (const key of options.groupOrder) for (const name of [key.trim(), groupNameOf(key.trim())]) if (!order.has(name)) order.set(name, order.size);
  const rank = (entry: Category) => order.get(entry.group!) ?? order.get(groupNameOf(entry.group!)) ?? Infinity;
  const own = [...Array.from(groups.values()), ...options.locked].map((entry, index) => ({ entry, index, rank: rank(entry) }))
    .sort((a, b) => a.rank === b.rank ? a.index - b.index : a.rank - b.rank).map(({ entry }) => entry);
  return {
    top: [
      ...(options.favorites ? [{ id: "fav", label: "Favorites", count: options.favorites, icon: "star" as IconName }] : []),
      { id: "recent", label: "Recently Watched", count: options.recent, icon: "history" },
      ...options.folders.map(({ folder, count }) => ({ id: `folder:${folder.id}`, label: folder.name, count, icon: "folder" as IconName })),
      { id: "all", label: "All Channels", count: Math.max(0, all - (options.copies ?? 0)), icon: "apps", children },
      { id: "sports", label: "Sports", count: 0, icon: "soccer" }
    ],
    groups: own
  };
}

/** "Entertainment;Music" (a channel in two groups) reads as "Entertainment · Music". */
export function tidy(name: string): string {
  if (/^undefined$/i.test(name)) return "Ungrouped";
  return name.includes(";") ? name.split(";").map((part) => part.trim()).filter(Boolean).join(" · ") : name;
}

export function findCategory(tree: Tree, id: string): Category | undefined {
  const find = (entries: Category[] | undefined): Category | undefined => {
    for (const entry of entries ?? []) { const hit = entry.id === id ? entry : find(entry.children); if (hit) return hit; }
    return undefined;
  };
  return find(tree.top) ?? find(tree.groups);
}
export const contains = (entry: Category, id: string): boolean => entry.id === id || Boolean(entry.children?.some((child) => contains(child, id)));
