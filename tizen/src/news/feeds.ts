// Reads the outlets (Android's NewsRepository and NewsFeedStore). An installed Samsung app may read
// any site, so feeds and pages come straight from the outlet.
import { inPath, interleave, isAbout, matchesTopic, sourceFor, type Article, type Provider, type Topic } from "./model";
import { extract, fromFeed, type FullArticle } from "./extract";
import { absolute, htmlDocument, largePicture, parseFeed } from "./parse";

const FEED_TTL = 5 * 60_000, KEEP = 3 * 24 * 60 * 60_000, MAX_FEEDS = 150;
interface Saved { articles: Article[]; at: number }
const feeds = new Map<string, Saved>();
const running = new Map<string, Promise<Article[]>>();
const keyOf = (provider: Provider) => `${provider.id}|${provider.url}`;

// ── Headlines of last time ──

let opened: Promise<IDBDatabase | null> | null = null;
const database = () => opened ??= new Promise((resolve) => {
  try {
    const request = indexedDB.open("arvio-news", 1);
    request.onupgradeneeded = () => request.result.createObjectStore("feeds");
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => resolve(null);
  } catch { resolve(null); }
});
const answer = <V,>(request: IDBRequest<V>) => new Promise<V>((resolve, reject) => { request.onsuccess = () => resolve(request.result); request.onerror = () => reject(request.error); });
async function readSaved(key: string): Promise<Saved | null> {
  const db = await database();
  if (!db) return null;
  try { const saved = await answer<Saved | undefined>(db.transaction("feeds").objectStore("feeds").get(key)); return saved && Date.now() - saved.at < KEEP ? saved : null; } catch { return null; }
}
/** Forgets the headlines and stories kept on this TV. */
export async function clearSaved(): Promise<void> {
  const db = await database();
  if (db) await answer(db.transaction("feeds", "readwrite").objectStore("feeds").clear());
}
let pruned = false;
async function write(key: string, saved: Saved) {
  const db = await database();
  if (!db) return;
  try {
    const store = db.transaction("feeds", "readwrite").objectStore("feeds");
    store.put({ at: saved.at, articles: saved.articles.map((article) => ({ ...article, content: null })) }, key);
    if (pruned) return;
    pruned = true;
    const old: Array<[IDBValidKey, number]> = [];
    const cursor = store.openCursor();
    cursor.onsuccess = () => {
      const at = cursor.result;
      if (at) { old.push([at.key, (at.value as Saved).at]); at.continue(); return; }
      old.sort((a, b) => b[1] - a[1]).forEach(([name, time], index) => { if (index >= MAX_FEEDS || Date.now() - time > KEEP) store.delete(name); });
    };
  } catch { /* full: the page works without */ }
}

// ── Reading ──

async function readBytes(url: string, accept: string, max: number, ms = 20_000): Promise<{ text: string; url: string }> {
  const stop = new AbortController(), timer = window.setTimeout(() => stop.abort(), ms);
  try {
    const response = await fetch(url, { signal: stop.signal, credentials: "omit", headers: { Accept: accept } });
    if (!response.ok) throw new Error(`HTTP ${response.status}`);
    const parts: Uint8Array[] = [];
    let size = 0;
    const reader = response.body?.getReader();
    if (reader) while (size < max) {
      const { done, value } = await reader.read();
      if (done || !value) break;
      parts.push(value); size += value.length;
    }
    if (reader && size >= max) void reader.cancel().catch(() => undefined);
    const bytes = new Uint8Array(size);
    let at = 0;
    for (const part of parts) { bytes.set(part, at); at += part.length; }
    // The outlet's word first, then what the document says about itself.
    const start = new TextDecoder("latin1").decode(bytes.subarray(0, 2048));
    const charset = response.headers.get("content-type")?.match(/charset=["']?([\w-]+)/i)?.[1] ?? start.match(/<\?xml[^>]*encoding=["']([\w-]+)/i)?.[1] ?? start.match(/<meta[^>]*charset=["']?([\w-]+)/i)?.[1] ?? "utf-8";
    let decoder: TextDecoder;
    try { decoder = new TextDecoder(charset); } catch { decoder = new TextDecoder(); }
    return { text: decoder.decode(bytes), url: response.url || url };
  } finally { window.clearTimeout(timer); }
}
async function readFeed(provider: Provider) {
  const { text } = await readBytes(provider.url, "application/rss+xml, application/atom+xml, application/xml, text/xml;q=0.9, */*;q=0.8", 8 << 20);
  // A bot check or consent page in place of the feed.
  if (/^\s*(<!doctype html|<html)/i.test(text)) throw new Error("A web page instead of a feed");
  const feed = parseFeed(text, provider);
  if (!feed.articles.length) throw new Error("No articles");
  const saved = { articles: feed.articles, at: Date.now() };
  feeds.set(keyOf(provider), saved);
  void write(keyOf(provider), saved);
  return feed;
}
/** Checks a new address before it is kept; gives the feed's own name. */
export const probeFeed = async (provider: Provider) => (await readFeed(provider)).title;

function main(provider: Provider, force: boolean): Promise<Article[]> {
  const key = keyOf(provider), known = feeds.get(key);
  // Topics without a feed of their own all read the main feed at about the same moment.
  const waiting = running.get(key);
  if (waiting) return waiting;
  if (known && !force && Date.now() - known.at < FEED_TTL) return Promise.resolve(known.articles);
  const call = readFeed(provider).then((feed) => feed.articles);
  running.set(key, call);
  const end = () => { running.delete(key); };
  call.then(end, end);
  return call;
}
async function last(provider: Provider): Promise<Article[]> {
  const key = keyOf(provider), known = feeds.get(key);
  if (known) return known.articles;
  const saved = await readSaved(key);
  if (saved && !feeds.has(key)) feeds.set(key, saved);
  return saved?.articles ?? [];
}

/** The outlet's stories on `topics`, or its main feed without any. Fails only when everything failed. */
async function collect(provider: Provider, topics: Topic[], read: (provider: Provider) => Promise<Article[]>): Promise<Article[]> {
  if (!topics.length || provider.custom) return read(provider);
  const sources = topics.flatMap((topic) => { const source = sourceFor(provider, topic); return source ? [{ topic, source }] : []; });
  if (!sources.length) return [];
  // A feed that serves one topic whole is not cut down for another.
  const sections = new Map<string, Topic | undefined>();
  for (const { source } of sources) for (const url of source.feeds ?? []) sections.set(url, sections.has(url) && !sections.get(url) ? undefined : source.narrow && (sections.get(url) ?? source.narrow));
  const paths = Array.from(new Set(sources.flatMap(({ source }) => source.paths ?? [])));
  const sorted = sources.filter(({ source }) => source.classify).map(({ topic }) => topic);
  const calls = Array.from(sections).map(([url, narrow]) => read({ ...provider, url }).then((articles) => narrow ? articles.filter((article) => isAbout(article, narrow)) : articles));
  if (paths.length || sorted.length) calls.push(read(provider).then((articles) => articles.filter((article) => inPath(article, paths) || sorted.some((topic) => matchesTopic(article, topic)))));
  let failure: unknown = null, worked = false;
  const results = await Promise.all(calls.map((call) => call.then((articles) => { worked = true; return articles; }, (error) => { failure = error; return [] as Article[]; })));
  if (!worked) throw failure;
  return interleave(results);
}
export const headlines = (provider: Provider, topics: Topic[], force = false) => collect(provider, topics, (from) => main(from, force));
/** What there was last time, for the moment until the new headlines are in. */
export const savedHeadlines = (provider: Provider, topics: Topic[]) => collect(provider, topics, last);

// ── The story's own page ──

const PAGE = "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8";
const pictures = new Map<string, string | null>();
let slots = 3;
const queue: Array<() => void> = [];
/** The picture a page gives for sharing, for feeds that carry none. */
export async function pagePicture(article: Article): Promise<string | null> {
  if (pictures.has(article.link)) return pictures.get(article.link)!;
  if (slots > 0) slots--; else await new Promise<void>((resolve) => queue.push(resolve));
  try {
    const page = await readBytes(article.link, PAGE, 120 * 1024), text = page.text;
    let found: string | null = null;
    for (const tag of text.match(/<meta\s[^>]*>/gi) ?? []) {
      if (!/(?:property|name)\s*=\s*["']?(?:og:image|twitter:image)["'\s>]/i.test(tag)) continue;
      const content = htmlDocument(tag).querySelector("meta")?.getAttribute("content");
      const url = absolute(content, page.url);
      if (url.startsWith("http")) { found = largePicture(url); break; }
    }
    pictures.set(article.link, found);
    return found;
  } catch { return null; } finally { const next = queue.shift(); if (next) next(); else slots++; }
}

const articles = new Map<string, FullArticle>();
/** The whole story; null when neither the feed nor the page gives more than a teaser. */
export async function fullArticle(article: Article): Promise<FullArticle | null> {
  const known = articles.get(article.link);
  if (known) return known;
  let found = article.content ? fromFeed(article.content, article.link, article.title) : null;
  if (!found) { const page = await readBytes(article.link, PAGE, 4 << 20); found = extract(page.text, page.url, article.title); }
  if (!found) return null;
  articles.set(article.link, found);
  if (articles.size > 30) articles.delete(articles.keys().next().value as string);
  return found;
}
