// What Search shows. Kept outside the page, so that coming back finds everything as it was.
import { useSyncExternalStore } from "react";
import type { KidsAgeLevel } from "@/lib/kids";
import { MIN_RECENT_SEARCH_LENGTH, recentSearchesKey, withRecentSearch } from "@/lib/searchModel";
import { loadStored, saveStored } from "@/lib/storage";
import type { OwnAiKey } from "@/lib/subtitleAi";
import type { InstalledAddon, MediaItem } from "@/lib/types";
import { answerSmart, askOwnAi, creditsOf, discover, searchAddons, searchTitles, searchYouTube, type PersonRow } from "./data";
import { browseRows, distinct, gridAsk, hasFilters, ranked, smartQuery, START_FILTERS, withKind, type Filters, type Found, type Kind } from "./model";

export interface Row { id: string; title: string; items: MediaItem[] }
export interface Grid { items: MediaItem[]; page: number; more: boolean; loading: boolean; failed: boolean; paused: boolean }
export interface State {
  profile: string;
  query: string;
  loading: boolean; error: boolean;
  /** Null until the first answer to this query. */
  items: Found[] | null; people: PersonRow[];
  /** The page of titles an AI, or a phrase such as "best horror movies", found. */
  ai: { reading: string; items: MediaItem[]; failed: boolean; smart: boolean } | null;
  youtube: { status: "idle" | "loading" | "loaded" | "failed"; items: MediaItem[] };
  filters: Filters;
  browse: Partial<Record<Kind, Row[]>>; browsing: boolean;
  grid: Grid;
  recent: string[];
}
export interface Settings { language: string; region: string; offered: boolean; ownKey: OwnAiKey | null; kids: KidsAgeLevel | null; addons: InstalledAddon[]; seen: (item: MediaItem) => boolean }

const NO_GRID: Grid = { items: [], page: 0, more: false, loading: false, failed: false, paused: false };
const NO_YOUTUBE: State["youtube"] = { status: "idle", items: [] };
const fresh = (profile: string): State => ({ profile, query: "", loading: false, error: false, items: null, people: [], ai: null, youtube: NO_YOUTUBE, filters: START_FILTERS, browse: {}, browsing: false, grid: NO_GRID, recent: loadStored<string[]>(recentSearchesKey(profile), []) });
let state: State = fresh("");
let settings: Settings = { language: "en-US", region: "US", offered: false, ownKey: null, kids: null, addons: [], seen: () => false };
const listeners = new Set<() => void>();
const set = (patch: Partial<State>) => { state = { ...state, ...patch }; listeners.forEach((listener) => listener()); };
export const useSearch = () => useSyncExternalStore((listener) => { listeners.add(listener); return () => { listeners.delete(listener); }; }, () => state);
export const peekSearch = () => state;

// Each kind of question has a number; an answer to an older one is dropped.
let asked = 0, grids = 0, tubes = 0, browses = 0;
let typing = 0, picking = 0;
/** The phrase to keep under Recent once it has results. */
let pending = "";

const keep = () => {
  const query = state.query.trim();
  if (!pending || pending.toLowerCase() !== query.toLowerCase() || !(state.items?.length || state.people.length || state.ai?.items.length)) return;
  pending = "";
  const recent = withRecentSearch(state.recent, query);
  saveStored(recentSearchesKey(state.profile), recent);
  set({ recent });
};

export function openSearch(profile: string, next: Settings) {
  const moved = state.profile !== profile, language = settings.language !== next.language;
  settings = next;
  if (moved) { asked++; grids++; tubes++; browses++; state = fresh(profile); listeners.forEach((listener) => listener()); }
  else if (language) set({ browse: {} });
  if (!state.query && !hasFilters(state.filters)) void browse();
}

export async function browse() {
  const { kind } = state.filters;
  if (state.browse[kind]) return;
  const mine = ++browses;
  set({ browsing: true, error: false });
  const rows = await Promise.all(browseRows(kind).map((row) => discover(row.ask, settings.language, row.page).then(({ items }): Row => ({ id: row.id, title: row.title, items: items.slice(0, 20) })).catch((): Row => ({ id: row.id, title: row.title, items: [] }))));
  if (mine !== browses) return;
  const filled = rows.filter((row) => row.items.length);
  set({ browsing: false, error: filled.length === 0, browse: filled.length ? { ...state.browse, [kind]: filled } : state.browse });
}

// ---- Filters
export function setFilters(next: Filters, wait = 350) {
  if (next === state.filters) return;
  set({ filters: next });
  refresh(wait);
}
export const chooseKind = (kind: Kind) => { if (kind !== state.filters.kind) setFilters(withKind(state.filters, kind)); };
export const clearFilters = () => setFilters({ ...START_FILTERS, kind: state.filters.kind, matchAll: state.filters.matchAll }, 0);
function refresh(wait: number) {
  window.clearTimeout(picking);
  grids++;
  if (state.query.trim()) return;
  if (!hasFilters(state.filters)) { set({ grid: NO_GRID }); void browse(); return; }
  browses++;
  set({ browsing: false, error: false, grid: { ...NO_GRID, loading: true } });
  picking = window.setTimeout(() => void loadGrid(true), wait);
}
export async function loadGrid(first = false) {
  const before = state.grid;
  if (!first && (before.loading || !before.more)) return;
  const mine = ++grids;
  const ask = gridAsk(state.filters, settings.region);
  const hide = state.filters.hideWatched;
  let page = first ? 0 : before.page, more = true, items = first ? [] : before.items, added = 0;
  set({ grid: { ...before, items, loading: true, failed: false, paused: false } });
  try {
    // With watched titles hidden, a page can come up empty; look a few pages further, then wait for a press.
    for (let tries = 0; tries < (hide ? 5 : 1) && more && added === 0; tries++) {
      const answer = await discover(ask, settings.language, page + 1);
      if (mine !== grids) return;
      page++;
      more = page < answer.pages;
      const next = distinct([...items, ...(hide ? answer.items.filter((item) => !settings.seen(item)) : answer.items)]);
      added = next.length - items.length;
      items = next;
    }
    set({ grid: { items, page, more, loading: false, failed: false, paused: more && added === 0 } });
  } catch { if (mine === grids) set({ grid: { items, page, more: true, loading: false, failed: true, paused: false } }); }
}

// ---- Searching
export function type(query: string) {
  if (query === state.query) return;
  window.clearTimeout(typing);
  asked++; tubes++;
  if (!query.trim()) {
    set({ query, loading: false, error: false, items: null, people: [], ai: null, youtube: NO_YOUTUBE });
    refresh(0);
    return;
  }
  window.clearTimeout(picking);
  grids++; browses++;
  set({ query, loading: true, browsing: false, error: false, items: null, people: [], ai: null, youtube: NO_YOUTUBE });
  typing = window.setTimeout(() => void search(), 260);
}
export async function search() {
  window.clearTimeout(typing);
  const query = state.query.trim();
  if (!query || (state.items && !state.error)) return;
  const mine = ++asked;
  const current = () => mine === asked;
  const { language } = settings;
  // The assistant answers such a phrase better than this guess.
  const smart = settings.offered ? null : smartQuery(query);
  set({ loading: true, error: false });
  if (smart) {
    try {
      const items = await answerSmart(smart, language);
      if (current()) set({ loading: false, ai: { reading: smart.reading, items, failed: false, smart: true } });
    } catch { if (current()) set({ loading: false, ai: { reading: smart.reading, items: [], failed: false, smart: true } }); }
    if (current()) keep();
    return;
  }
  const own = searchAddons(query, settings.addons).catch((): MediaItem[] => []);
  let found: { items: Found[]; people: PersonRow[] };
  try { found = await searchTitles(query, language); }
  catch {
    const items = await own;
    if (!current()) return;
    if (!items.length) { set({ loading: false, error: true }); return; }
    found = { items, people: [] };
  }
  if (!current()) return;
  const later = found.people.filter((person) => !person.items.length);
  set({ items: found.items, people: found.people.filter((person) => person.items.length), loading: !found.items.length && later.length === found.people.length && later.length > 0 });
  keep();
  await Promise.all([
    own.then((items) => { if (current() && items.length) { set({ loading: false, items: ranked(query, distinct([...(state.items ?? []), ...items])) }); keep(); } }),
    (async () => {
      for (const person of later) {
        const items = await creditsOf(person.id, language);
        if (!current()) return;
        if (items.length) set({ loading: false, people: [...state.people, { ...person, items }] });
        keep();
      }
    })()
  ]);
  if (current()) set({ loading: false });
}
export async function askAi() {
  const query = state.query.trim(), key = settings.ownKey;
  if (!query || !key) return;
  window.clearTimeout(typing);
  const mine = ++asked;
  pending = query;
  set({ loading: true, error: false, items: null, people: [], ai: { reading: query, items: [], failed: false, smart: false } });
  const answer = await askOwnAi(key, query, settings.language);
  if (mine !== asked) return;
  set({ loading: false, ai: answer ? { reading: answer.reading || query, items: answer.items, failed: false, smart: false } : { reading: query, items: [], failed: true, smart: false } });
  keep();
}
export async function askYouTube() {
  const query = state.query.trim();
  if (!query || state.youtube.status === "loading" || (state.youtube.status === "loaded" && state.youtube.items.length)) return;
  const mine = ++tubes;
  set({ youtube: { status: "loading", items: [] } });
  try {
    const items = await searchYouTube(query, settings.language, settings.kids);
    if (mine === tubes) set({ youtube: { status: "loaded", items } });
  } catch { if (mine === tubes) set({ youtube: { status: "failed", items: [] } }); }
}

// ---- Recent searches
/** Kept on "done" and when a result is opened, never while someone is still typing. */
export function remember() {
  const query = state.query.trim();
  if (query.length < MIN_RECENT_SEARCH_LENGTH) return;
  pending = query;
  keep();
}
export function searchAgain(query: string) { type(query); pending = query.trim(); void search(); }
export function clearRecent() { saveStored(recentSearchesKey(state.profile), []); set({ recent: [] }); }
