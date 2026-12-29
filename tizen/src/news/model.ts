// What the News page knows: outlets, topics, stories and what a profile chose (Android's
// NewsModels, NewsSourcePreferences and NewsStories).
import lists from "arvio:news";
import { browserCountry } from "@/lib/music/chartCatalog";

export type Topic = string;
export const TOPICS: Topic[] = lists.topics;
export const INTERNATIONAL = "INT";
export interface TopicSource { feeds?: string[]; paths?: string[]; narrow?: string; classify?: boolean }
export interface Provider { id: string; name: string; url: string; language: string; country: string; topics: Record<Topic, TopicSource>; plain?: boolean; custom?: boolean }
export interface Article {
  link: string; title: string; summary: string;
  image: string | null;
  /** The feed's own, smaller picture when `image` is an enlarged one. */
  small: string | null;
  at: number | null; provider: string; categories: string[]; content?: string | null; author: string | null;
}
export interface Story { article: Article; others: Article[] }
export interface Selection { selected: string[]; custom: Provider[]; topics: Topic[] }

export const presets: Provider[] = lists.presets;
const presetById = new Map(presets.map((provider) => [provider.id, provider]));
export const countries = Array.from(new Set(presets.map((provider) => provider.country)));

export const deviceCountry = (() => { try { return browserCountry(Intl.DateTimeFormat().resolvedOptions().timeZone, navigator.languages?.length ? navigator.languages : [navigator.language]) ?? ""; } catch { return ""; } })();
function defaults(): string[] {
  const local = lists.defaults[deviceCountry] ?? [];
  if (!local.length) return ["fox", "sky", "bbc"];
  return [...local, ...["bbc", "aljazeera"].filter((id) => !local.includes(id))].slice(0, 4);
}

/** How an outlet covers a topic: its own section, its main feed sorted by words, or not at all. */
export function sourceFor(provider: Provider, topic: Topic): TopicSource | null {
  if (provider.topics[topic]) return provider.topics[topic];
  if (topic === "film" && provider.topics.entertainment?.feeds) return { ...provider.topics.entertainment, narrow: "film" };
  return !provider.plain && !provider.custom ? { classify: true } : null;
}

/** Java's String.hashCode in hexadecimal, so that marks and ids are the same as on Android. */
export function mark(text: string): string {
  let hash = 0;
  for (let at = 0; at < text.length; at++) hash = (Math.imul(hash, 31) + text.charCodeAt(at)) | 0;
  return (hash >>> 0).toString(16);
}

// ── What a profile chose ──

const hostOf = (url: string) => { try { return new URL(url).hostname.replace(/^www\./, ""); } catch { return url; } };
const validFeed = (url: string) => { try { const parsed = new URL(url); return /^https?:$/.test(parsed.protocol) && parsed.hostname.includes("."); } catch { return false; } };
const customProvider = (id: string, name: string, url: string, language: string): Provider => ({ id, name: name.trim() || hostOf(url), url, language, country: INTERNATIONAL, topics: {}, custom: true });

export function decodeSelection(json: string | null | undefined): Selection {
  let root: Record<string, unknown> | null = null;
  try { const parsed = JSON.parse(json || "null"); if (parsed && typeof parsed === "object" && !Array.isArray(parsed)) root = parsed; } catch { /* not readable: the defaults */ }
  if (!root) return { selected: defaults(), custom: [], topics: [] };
  const array = (name: string) => Array.isArray(root![name]) ? root![name] as unknown[] : [];
  const custom: Provider[] = [];
  for (const entry of array("custom") as Array<Record<string, unknown>>) {
    const id = String(entry?.id ?? ""), url = String(entry?.url ?? "");
    if (id.startsWith("custom_") && validFeed(url) && !custom.some((known) => known.id === id)) custom.push(customProvider(id, String(entry.name ?? ""), url, String(entry.language ?? "en")));
  }
  const selected = Array.from(new Set(array("selected").filter((id): id is string => typeof id === "string" && (presetById.has(id) || custom.some((known) => known.id === id)))));
  return { selected, custom, topics: TOPICS.filter((topic) => array("topics").includes(topic)) };
}
export const encodeSelection = (selection: Selection) => JSON.stringify({ selected: selection.selected, topics: selection.topics, custom: selection.custom.map(({ id, name, url, language }) => ({ id, name, url, language })) });

export const findProvider = (selection: Selection, id: string): Provider | undefined => presetById.get(id) ?? selection.custom.find((provider) => provider.id === id);
export const providersOf = (selection: Selection): Provider[] => selection.selected.flatMap((id) => findProvider(selection, id) ?? []);

export const toggleProvider = (selection: Selection, id: string): Selection => ({ ...selection, selected: selection.selected.includes(id) ? selection.selected.filter((known) => known !== id) : [...selection.selected, id] });
export function toggleTopic(selection: Selection, topic: Topic | null): Selection {
  if (!topic) return { ...selection, topics: [] };
  const next = selection.topics.includes(topic) ? selection.topics.filter((known) => known !== topic) : [...selection.topics, topic];
  return { ...selection, topics: TOPICS.filter((known) => next.includes(known)) };
}
export const removeCustom = (selection: Selection, id: string): Selection => ({ ...selection, selected: selection.selected.filter((known) => known !== id), custom: selection.custom.filter((provider) => provider.id !== id) });
/** The feed at `raw` as an outlet of the viewer's own, or null when that is no address. */
export function feedAt(raw: string, name = ""): Provider | null {
  const text = raw.trim(), url = /^https?:\/\//.test(text) ? text : `https://${text}`;
  return validFeed(url) ? customProvider(`custom_${mark(url)}`, name, url, /\.co\.il|\.il\//.test(url) ? "he" : "en") : null;
}
export function addCustom(selection: Selection, provider: Provider): Selection {
  const known = selection.custom.find((entry) => entry.url === provider.url);
  const id = known?.id ?? provider.id;
  return { ...selection, custom: known ? selection.custom : [...selection.custom, provider], selected: selection.selected.includes(id) ? selection.selected : [...selection.selected, id] };
}

// ── Topics ──

const keywords = Object.entries(lists.keywords).map(([topic, words]) => [topic, new Set(words)] as const);
const filmWords = new Set(lists.filmWords), climateWords = new Set(lists.climateWords);
const LABEL_SPLIT = /[^\p{L}\p{N}-]+/u, TEXT_SPLIT = /[^\p{L}\p{N}+-]+/u;
const textWords = (article: Article) => `${article.title} ${article.summary}`.toLowerCase().split(TEXT_SPLIT);
const pathOf = (link: string) => { try { return new URL(link).pathname; } catch { return ""; } };

const topicsKnown = new WeakMap<Article, Set<string>>();
function topicsOf(article: Article): Set<string> {
  const known = topicsKnown.get(article);
  if (known) return known;
  const words = new Set<string>();
  for (const label of article.categories) { words.add(label.trim()); label.split(LABEL_SPLIT).forEach((word) => word && words.add(word)); }
  const parts = pathOf(article.link).split("/").filter(Boolean).slice(0, -1).map((part) => part.toLowerCase());
  parts.forEach((part) => { if (part.length >= 2 && part.length <= 30 && /\p{L}/u.test(part)) words.add(part); });
  const found = new Set<string>();
  if (words.size) for (const [topic, set] of keywords) for (const word of Array.from(words)) if (set.has(word)) { found.add(topic); break; }
  topicsKnown.set(article, found);
  return found;
}
export const matchesTopic = (article: Article, topic: Topic) => topicsOf(article).has(topic) || (topic === "film" && textWords(article).some((word) => filmWords.has(word)));
export const isAbout = (article: Article, topic: Topic) => matchesTopic(article, topic) || (topic === "climate" && textWords(article).some((word) => climateWords.has(word)));
export const inPath = (article: Article, paths: string[]) => { const path = pathOf(article.link); return paths.some((part) => path.includes(`/${part}/`)); };

// ── One list of stories out of several feeds ──

/** In turn from every list, so that none drowns the rest. */
export function interleave(feeds: Article[][]): Article[] {
  const out: Article[] = [], links = new Set<string>(), titles = new Set<string>();
  const longest = Math.max(0, ...feeds.map((feed) => feed.length));
  for (let at = 0; at < longest; at++) for (const feed of feeds) {
    const article = feed[at];
    if (!article || links.has(article.link)) continue;
    links.add(article.link);
    const title = article.title.trim().toLowerCase();
    if (titles.has(title)) continue;
    titles.add(title);
    out.push(article);
  }
  return out;
}

const HOUR = 3_600_000;
const wordsOf = (text: string) => new Set(text.toLowerCase().normalize("NFD").replace(/\p{Mn}+/gu, "").split(/[^\p{L}\p{N}]+/u).filter((word) => word.length >= 4 || (word.length >= 2 && /^\p{Nd}+$/u.test(word))).map((word) => word.slice(0, 5)));
interface Words { article: Article; language: string; title: Set<string>; all: Set<string> }

function group(articles: Article[], languageOf: (article: Article) => string): Article[][] {
  const words: Words[] = articles.map((article) => { const title = wordsOf(article.title); return { article, language: languageOf(article).split("-")[0], title, all: new Set([...Array.from(title), ...Array.from(wordsOf(article.summary.slice(0, 220)))]) }; });
  const counts = new Map<string, { total: number; count: Map<string, number> }>();
  for (const word of words) {
    let entry = counts.get(word.language);
    if (!entry) counts.set(word.language, entry = { total: 0, count: new Map() });
    entry.total++;
    word.all.forEach((text) => entry!.count.set(text, (entry!.count.get(text) ?? 0) + 1));
  }
  const groups: Words[][] = [];
  for (const word of words) {
    const { total, count } = counts.get(word.language)!;
    const weight = (text: string) => Math.log((total + 1) / (count.get(text) ?? 1));
    const same = (other: Words) => {
      if (other.language !== word.language || !other.title.size || !word.title.size) return false;
      if (other.article.at && word.article.at && Math.abs(other.article.at - word.article.at) > 30 * HOUR) return false;
      const shared = new Set<string>();
      let sum = 0, all = 0;
      other.title.forEach((text) => { all += weight(text); if (word.all.has(text)) { sum += weight(text); shared.add(text); } });
      word.title.forEach((text) => { all += weight(text); if (other.all.has(text)) { sum += weight(text); shared.add(text); } });
      return shared.size >= 3 && all > 0 && sum / all >= (other.article.provider === word.article.provider ? 0.55 : 0.42);
    };
    const found = groups.find((members) => members.every(same));
    if (found) found.push(word); else groups.push([word]);
  }
  return groups.map((members) => members.map((word) => word.article));
}

/** The most important first; one story per event, with what other outlets wrote about it. */
export function buildStories(feeds: Article[][], languageOf: (article: Article) => string, now = Date.now()): Story[] {
  const rank = new Map<string, number>();
  feeds.forEach((feed) => feed.forEach((article, at) => rank.set(article.link, Math.min(rank.get(article.link) ?? Infinity, at))));
  const age = (article: Article) => article.at ? Math.max(0, now - article.at) / HOUR : 14;
  const all = interleave(feeds), recent = all.filter((article) => age(article) <= 14 * 24);
  const left = group(recent.length >= 6 ? recent : all, languageOf).map((event) => {
    const shown = event.slice().sort((a, b) => Number(Boolean(b.image)) - Number(Boolean(a.image)) || (b.at ?? 0) - (a.at ?? 0))[0];
    const score = Math.max(...event.map((article) => Math.exp(-age(article) / 12))) + 0.35 * Math.min(3, new Set(event.map((article) => article.provider)).size - 1) + 0.35 * (1 - Math.min(20, ...event.map((article) => rank.get(article.link) ?? 20)) / 20);
    return { story: { article: shown, others: event.filter((article) => article.link !== shown.link) }, score };
  }).sort((a, b) => b.score - a.score).map((entry) => entry.story);
  // No more than two of one outlet in a row, as long as another one has something.
  const out: Story[] = [];
  while (left.length && out.length < 40) {
    const last = out[out.length - 1]?.article.provider;
    const full = last !== undefined && out[out.length - 2]?.article.provider === last;
    out.push(left.splice(full ? Math.max(0, left.findIndex((story) => story.article.provider !== last)) : 0, 1)[0]);
  }
  return out;
}
