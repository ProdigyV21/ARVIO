// The film or series a story is about (Android's NewsTitleMatcher and NewsTitleFinder).
import { tmdb } from "@/lib/tmdb";
import type { MediaItem } from "@/lib/types";
import type { Article } from "./model";

export interface Title { id: number; series: boolean; name: string; source: "watchlist" | "watching" | "popular"; others: string[] }

const clean = (text: string) => text.replace(/[\u2018\u2019\u201a]/g, "'").replace(/[\u201c\u201d\u201e\u00ab\u00bb]/g, '"').replace(/[\s\u00a0\u202f]+/g, " ").trim();
const capital = (word: string) => /^[\p{Lu}\p{Nd}]/u.test(word), letter = (text: string | undefined) => text !== undefined && /[\p{L}\p{N}]/u.test(text);
const REVIEW = / (review|recensie|Review|Recensie|Kritik)(?=$|\s*[:|,–—-])/;
function contains(text: string, phrase: string): boolean {
  for (let at = text.indexOf(phrase); at >= 0; at = text.indexOf(phrase, at + phrase.length)) if (!letter(text[at - 1]) && !letter(text[at + phrase.length])) return true;
  return false;
}
function presented(text: string, name: string): boolean {
  if ([`'${name}'`, `"${name}"`, `'${name},'`, `"${name},"`, `" ${name} "`].some((quoted) => text.includes(quoted))) return true;
  if (!text.startsWith(name)) return false;
  const rest = text.slice(name.length);
  return REVIEW.exec(rest)?.index === 0 || /^ [tT]railer/.test(rest);
}
function score(name: string, head: string, text: string): number {
  if (name.length < 2) return 0;
  const words = name.split(" "), inHead = contains(head, name);
  if (presented(head, name) || presented(text, name)) return 1000 + name.length + (inHead ? 500 : 0);
  const telling = words.length >= 2 && words.filter(capital).length >= 2 && name.length >= 9;
  return telling && inHead ? 500 + name.length : telling && name.length >= 12 && contains(text, name) ? name.length : 0;
}
export function findTitle(article: Article, titles: Title[]): Title | null {
  const head = clean(article.title), text = clean(`${article.title} . ${article.summary}`);
  let best: Title | null = null, high = 0;
  for (const title of titles) for (const name of [title.name, ...title.others]) { const value = score(clean(name), head, text); if (value > high) { high = value; best = title; } }
  return best;
}
/** What a headline itself says it is about: "Hamnet review - ...", or one name between quotes. */
function namedTitle(headline: string): string | null {
  const head = clean(headline), review = REVIEW.exec(head);
  if (review) { const name = head.slice(0, review.index); if (name.length >= 2 && name.length <= 60 && capital(name)) return name.replace(/^['" ]+|['" ]+$/g, ""); }
  const quoted: string[] = [];
  const pattern = /(?<![\p{L}\p{N}])['"]([^'"]{2,60})['"](?![\p{L}\p{N}])/gu;
  for (let match = pattern.exec(head); match; match = pattern.exec(head)) quoted.push(match[1]);
  if (quoted.length !== 1) return null;
  const part = quoted[0], words = part.split(" ");
  return part.length <= 50 && words.length <= 7 && /^\p{Lu}/u.test(part) && letter(part[part.length - 1]) && (words.length === 1 || words.filter(capital).length * 2 > words.length) ? part : null;
}
const plain = (name: string) => clean(name).toLowerCase().normalize("NFD").replace(/[^\p{L}\p{N}]/gu, "");

interface Found { id: number; media_type?: string; title?: string; name?: string; original_title?: string; original_name?: string; release_date?: string; first_air_date?: string }
const listed = (path: string, params: Record<string, string | number>) => tmdb<{ results?: Found[] }>(path, params).then((found) => found.results ?? []);
function titleOf(item: Found, series: boolean): Title | null {
  const name = item.title || item.name, original = item.original_title || item.original_name;
  return name ? { id: item.id, series, name, source: "popular", others: original && original !== name ? [original] : [] } : null;
}
let popular: { at: number; language: string; titles: Title[] } | null = null;
async function popularTitles(language: string): Promise<Title[]> {
  if (popular && popular.language === language && Date.now() - popular.at < 3 * 3_600_000) return popular.titles;
  const pages = await Promise.all(["movie", "tv"].flatMap((type) => [1, 2].map((page) => listed(`trending/${type}/week`, { language, page }).then((items) => items.flatMap((item) => titleOf(item, type === "tv") ?? []), () => [] as Title[]))));
  const titles = pages.flat();
  if (titles.length) popular = { at: Date.now(), language, titles };
  return titles;
}
/** What the profile is watching or saved comes before what everyone watches this week. */
export async function knownTitles(watching: MediaItem[], watchlist: MediaItem[], language: string): Promise<Title[]> {
  const own = (items: MediaItem[], source: Title["source"]) => items.map((item): Title => ({ id: item.id, series: item.mediaType === "tv", name: item.title, source, others: [] }));
  const seen = new Set<string>();
  return [...own(watching, "watching"), ...own(watchlist, "watchlist"), ...await popularTitles(language)].filter((title) => { const key = `${title.series}:${title.id}`; if (!(title.id > 0) || !title.name || seen.has(key)) return false; seen.add(key); return true; });
}
const looked = new Map<string, Title | null>();
/** The title a headline names itself, when TMDB has one recent one of exactly that name. */
export async function lookUp(article: Article, language: string): Promise<Title | null> {
  const name = namedTitle(article.title);
  if (!name) return null;
  if (looked.has(name)) return looked.get(name)!;
  const year = new Date().getFullYear();
  const fits = (await listed("search/multi", { query: name, language })).filter((item) => {
    const from = Number((item.release_date || item.first_air_date || "").slice(0, 4));
    return /^(movie|tv)$/.test(item.media_type ?? "") && [item.title, item.name, item.original_title, item.original_name].some((known) => known && plain(known) === plain(name)) && from >= year - 3 && from <= year + 2;
  });
  const found = fits.length === 1 ? titleOf(fits[0], fits[0].media_type === "tv") : null;
  looked.set(name, found);
  return found;
}
