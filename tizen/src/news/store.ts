// The state of the News page (Android's NewsViewModel): rows that load as the viewer gets to them,
// the open story, and what stories are about.
import { useSyncExternalStore } from "react";
import type { MediaItem } from "@/lib/types";
import { readPrefs, writePrefs } from "~/data/prefs";
import type { FullArticle } from "./extract";
import { fullArticle, headlines, pagePicture, savedHeadlines } from "./feeds";
import { buildStories, decodeSelection, mark, matchesTopic, presets, providersOf, sourceFor, TOPICS, type Article, type Provider, type Selection, type Story, type Topic } from "./model";
import { findTitle, knownTitles, lookUp, type Title } from "./titles";

export const TOP = "top";
/** A row: the top stories (`topic` null) or a topic. */
export interface Section { id: string; topic: Topic | null; stories: Story[]; loading: boolean; loadedAt: number }
export interface Reader { article: Article; section: string | null; queue: Story[]; index: number; loading: boolean; full: FullArticle | null }
export interface NewsState {
  selection: Selection; providers: Provider[];
  /** Only this outlet, for the moment; null is all of them. */
  source: string | null;
  sections: Section[]; failed: string[];
  titles: Record<string, Title>; pictures: Record<string, string>; read: Set<string>;
  reader: Reader | null;
}
export const visibleSections = (state: NewsState) => state.sections.filter((section) => section.stories.length || !section.loadedAt);
export const providerOf = (state: NewsState, id: string) => state.providers.find((provider) => provider.id === id) ?? presets.find((provider) => provider.id === id);
export const pictureOf = (state: NewsState, article: Article) => article.image ?? state.pictures[article.link] ?? null;
export const isRead = (state: NewsState, article: Article) => state.read.has(mark(article.link));
const AHEAD = 3, FIRST_RESULTS = 1500, STALE = 10 * 60_000;
const readMarks = (raw: string) => raw.split(",").filter(Boolean);

class News {
  state: NewsState;
  private raw: string | null;
  private readonly listeners = new Set<() => void>();
  private readonly loads = new Map<string, object>();
  private readonly asked = new Set<string>();
  private readerRun = 0;
  private known: Title[] = [];
  private links = false;
  private language = "en-US";
  constructor(private readonly profile: string) {
    const prefs = readPrefs(profile), selection = decodeSelection(this.raw = prefs.newsSourcesJson);
    this.state = { selection, providers: providersOf(selection), source: null, sections: this.empty(selection), failed: [], titles: {}, pictures: {}, read: new Set(readMarks(prefs.newsRead)), reader: null };
  }
  subscribe = (listener: () => void) => { this.listeners.add(listener); return () => { this.listeners.delete(listener); }; };
  private set(patch: Partial<NewsState>) { this.state = { ...this.state, ...patch }; this.listeners.forEach((listener) => listener()); }
  private empty(selection: Selection): Section[] {
    if (!selection.selected.length) return [];
    return [null, ...(selection.topics.length ? selection.topics : TOPICS)].map((topic) => ({ id: topic ?? TOP, topic, stories: [], loading: false, loadedAt: 0 }));
  }

  /** The choices may have changed here or on another device. */
  select(raw: string | null) {
    if (raw === this.raw) return;
    this.raw = raw;
    const selection = decodeSelection(raw);
    if (JSON.stringify(selection) === JSON.stringify(this.state.selection)) return;
    this.loads.clear();
    this.set({ selection, providers: providersOf(selection), source: this.state.source && selection.selected.includes(this.state.source) ? this.state.source : null, sections: this.empty(selection), failed: [] });
    this.loadFrom(0);
  }

  /** The page came on screen (again): what is old by now is read anew. */
  shown(watching: MediaItem[], watchlist: MediaItem[], language: string, kids: boolean) {
    this.language = language;
    // A child's profile gets no way around its own catalog.
    this.links = !kids;
    if (kids) this.known = [];
    else void knownTitles(watching, watchlist, language).then((titles) => { this.known = titles; this.state.sections.forEach((section) => this.link(section)); }).catch(() => undefined);
    const old = Date.now() - STALE;
    for (const section of this.state.sections) if (section.loadedAt && section.loadedAt < old) void this.load(section.topic, false);
    this.loadFrom(0);
  }

  loadFrom(at: number | string) {
    const from = typeof at === "number" ? at : Math.max(0, this.state.sections.findIndex((section) => section.id === at));
    for (const section of this.state.sections.slice(from, from + AHEAD + 1)) if (!section.loadedAt && !section.loading) void this.load(section.topic, false);
  }
  refresh() { for (const section of this.state.sections) if (section.loadedAt || section.loading) void this.load(section.topic, true); }
  showSource(source: string | null) {
    if (source === this.state.source) return;
    this.loads.clear();
    this.set({ source, sections: this.empty(this.state.selection), failed: [] });
    this.loadFrom(0);
  }

  private section(id: string | null) { return this.state.sections.find((section) => section.id === id); }
  private async load(topic: Topic | null, force: boolean) {
    const id = topic ?? TOP, run = {}, current = () => this.loads.get(id) === run;
    this.loads.set(id, run);
    this.change(id, { loading: true });
    const { providers, source, selection } = this.state, topics = topic ? [topic] : selection.topics;
    // A feed the viewer added has no topics: it belongs to the top stories only.
    const targets = providers.filter((provider) => (!source || provider.id === source) && (provider.custom ? !topic : !topics.length || topics.some((name) => sourceFor(provider, name))));
    const saved = await Promise.all(targets.map((provider) => savedHeadlines(provider, topics).catch(() => [] as Article[])));
    if (!current()) return;
    const waits = () => !this.section(id)?.stories.length;
    if (waits() && saved.some((articles) => articles.length)) this.publish(id, saved, false);
    // One slow outlet does not keep the others waiting.
    const arrived: Article[][] = targets.map(() => []), failed: string[] = [];
    const early = window.setTimeout(() => { if (current() && waits() && arrived.some((articles) => articles.length)) this.publish(id, arrived.slice(), false); }, FIRST_RESULTS);
    await Promise.all(targets.map((provider, index) => headlines(provider, topics, force).then((articles) => { arrived[index] = articles; }, () => {
      // What an outlet that is down had last time is better than nothing of it.
      arrived[index] = saved[index];
      failed.push(provider.name);
    })));
    window.clearTimeout(early);
    if (!current()) return;
    this.publish(id, arrived, true);
    if (!topic) this.set({ failed: targets.map((provider) => provider.name).filter((name) => failed.includes(name)) });
  }
  private publish(id: string, feeds: Article[][], done: boolean) {
    const languages = new Map(this.state.providers.map((provider) => [provider.id, provider.language]));
    this.change(id, { stories: buildStories(feeds, (article) => languages.get(article.provider) ?? ""), loading: !done, ...(done ? { loadedAt: Date.now() } : {}) });
    const section = this.section(id);
    if (section) this.link(section);
  }
  private change(id: string, patch: Partial<Section>) {
    const sections = this.state.sections.map((section) => section.id === id ? { ...section, ...patch } : section);
    // Films are a part of the entertainment news; a story shows in one of the two rows.
    const films = new Set(sections.find((section) => section.topic === "film")?.stories.map((story) => story.article.link));
    this.set({ sections: films.size ? sections.map((section) => section.topic === "entertainment" ? { ...section, stories: section.stories.filter((story) => !films.has(story.article.link)) } : section) : sections });
  }

  private aboutFilm(article: Article, topic: Topic | null | undefined) { return topic === "film" || topic === "entertainment" || matchesTopic(article, "film"); }
  private link(section: Section) {
    if (!this.known.length) return;
    const found: Record<string, Title> = {};
    for (const { article } of section.stories) if (!this.state.titles[article.link] && this.aboutFilm(article, section.topic)) { const title = findTitle(article, this.known); if (title) found[article.link] = title; }
    if (Object.keys(found).length) this.set({ titles: { ...this.state.titles, ...found } });
  }
  /** The viewer is at this story: worth a question to TMDB when its headline names a title. */
  focused(article: Article, section: string | null) {
    if (!this.links || this.state.titles[article.link] || !this.aboutFilm(article, this.section(section)?.topic)) return;
    const known = findTitle(article, this.known);
    void (known ? Promise.resolve(known) : lookUp(article, this.language)).then((title) => { if (title) this.set({ titles: { ...this.state.titles, [article.link]: title } }); }).catch(() => undefined);
  }
  /** A story without a picture came on screen; its own page usually has one. */
  needPicture = (article: Article) => {
    if (article.image || this.asked.has(article.link)) return;
    this.asked.add(article.link);
    void pagePicture(article).then((url) => { if (url) this.set({ pictures: { ...this.state.pictures, [article.link]: url } }); });
  };

  openStory(story: Story, section: string | null) {
    const queue = this.section(section)?.stories ?? [], index = queue.findIndex((other) => other.article.link === story.article.link);
    this.open(story.article, section, index >= 0 ? queue : [], index);
  }
  openArticle(article: Article) { this.open(article, null, [], -1); }
  beside(step: 1 | -1) {
    const reader = this.state.reader, story = reader && reader.index >= 0 ? reader.queue[reader.index + step] : undefined;
    if (reader && story) this.open(story.article, reader.section, reader.queue, reader.index + step);
  }
  private open(article: Article, section: string | null, queue: Story[], index: number) {
    const run = ++this.readerRun, marks = readMarks(readPrefs(this.profile).newsRead).filter((known) => known !== mark(article.link));
    marks.push(mark(article.link));
    writePrefs(this.profile, { newsRead: marks.slice(-400).join(",") });
    this.set({ reader: { article, section, queue, index, loading: true, full: null }, read: new Set(marks) });
    this.needPicture(article);
    this.focused(article, section);
    void fullArticle(article).catch(() => null).then((full) => {
      if (run !== this.readerRun || !this.state.reader) return;
      this.set({ reader: { ...this.state.reader, loading: false, full } });
      // The next story is ready by the time this one is read.
      const next = queue[index + 1]?.article;
      if (next && index >= 0) { this.needPicture(next); void fullArticle(next).catch(() => undefined); }
    });
  }
  close() { this.readerRun++; if (this.state.reader) this.set({ reader: null }); }
}

let open: { profile: string; news: News } | null = null;
export function newsOf(profile: string): News { return (open?.profile === profile ? open : open = { profile, news: new News(profile) }).news; }
export function useNews(news: News): NewsState { return useSyncExternalStore(news.subscribe, () => news.state); }
export type { News };
