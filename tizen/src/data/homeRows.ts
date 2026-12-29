// The rows of Home, in Android's order, loaded a few at a time while the focus comes near.
import { useEffect, useMemo, useState } from "react";
import { hidesWatched } from "@/lib/assistantCatalogRef";
import { collectionFolders, visibleHomeCatalogs } from "@/lib/collectionPresentation";
import { FAVORITE_TV_CATALOG_ID } from "@/lib/favoriteTv";
import { homeItemKey, HOME_WATCHLIST_ROW_ID, withHomeWatchlistRow } from "@/lib/homeRows";
import { dedupeReleases } from "@/lib/releaseName";
import { loadStored, saveStored } from "@/lib/storage";
import { useAppPick } from "@/lib/store";
import { loadCatalog } from "@/lib/tmdb";
import type { CatalogConfig, IptvChannel, MediaItem } from "@/lib/types";
import { useKidsFilter } from "@/lib/useKids";
import { BASED_ON_WATCHED_ROW_ID, COMING_UP_ROW_ID, useBasedOnWatched, useComingUp } from "./ownRows";

export interface HomeRow {
  id: string;
  title: string;
  kind: "titles" | "continue" | "collections" | "channels";
  items: MediaItem[];
  folders: CatalogConfig[];
  channels: IptvChannel[];
  poster: boolean;
  ranked: boolean;
  /** Ends in a "View all" card. */
  viewAll: boolean;
  catalog: CatalogConfig | null;
  /** Nothing to show yet. */
  loading: boolean;
}

const FIRST = 20, STEP = 20, MOST = 500;
const KEY = "arvio.tv.homeRows.v1";
const DAY = 86_400_000;
interface Loaded { items: MediaItem[]; more: boolean; limit: number; at: number; busy: boolean; failed: boolean }
const loaded = new Map<string, Loaded>();
const listeners = new Set<() => void>();
const changed = () => listeners.forEach((listener) => listener());
let restored = false;
let saveTimer = 0;
const cacheKey = (catalog: CatalogConfig, language: string) => `${language}|${catalog.id}|${catalog.sourceUrl ?? ""}|${catalog.addonCatalogId ?? ""}|${catalog.addonGenre ?? ""}`;

function restore() {
  if (restored) return;
  restored = true;
  for (const [key, value] of Object.entries(loadStored<Record<string, { items: MediaItem[]; more: boolean; at: number }>>(KEY, {}))) {
    if (value?.items?.length && Date.now() - value.at < DAY * 3) loaded.set(key, { items: value.items, more: value.more, at: 0, limit: value.items.length, busy: false, failed: false });
  }
}
function keep() {
  window.clearTimeout(saveTimer);
  saveTimer = window.setTimeout(() => {
    const entries = Array.from(loaded.entries()).filter(([, row]) => row.items.length && row.at).sort((a, b) => b[1].at - a[1].at).slice(0, 40);
    saveStored(KEY, Object.fromEntries(entries.map(([key, row]) => [key, { items: row.items.slice(0, FIRST), more: row.more || row.items.length > FIRST, at: row.at }])));
  }, 3000);
}

export function useHomeRows(active = true) {
  const { categories, watchlist, catalogConfigs, homeServerRows, favoriteTvChannels, settings, addons, isSeen } = useAppPick(
    "categories", "watchlist", "catalogConfigs", "homeServerRows", "favoriteTvChannels", "settings", "addons", "isSeen");
  const kids = useKidsFilter();
  const [version, renew] = useState(0);
  restore();
  useEffect(() => { const listener = () => renew((count) => count + 1); listeners.add(listener); return () => { listeners.delete(listener); }; }, []);

  const comingUp = useComingUp(active);
  const based = useBasedOnWatched(active && visibleHomeCatalogs(catalogConfigs).some((catalog) => catalog.id === BASED_ON_WATCHED_ROW_ID));

  const rows = useMemo(() => {
    const poster = settings.cardLayoutMode === "poster";
    const base = { folders: [], channels: [], poster, ranked: false, viewAll: false, catalog: null, loading: false };
    const result: HomeRow[] = [];
    for (const category of withHomeWatchlistRow(categories, watchlist, settings.watchlistOnHome === true)) {
      const items = kids.filter(category.items);
      if (!items.length) continue;
      result.push({ ...base, id: category.id, title: category.title, items, kind: category.id === "continue_watching" ? "continue" : "titles",
        poster: category.layout ? category.layout === "poster" : poster, viewAll: category.id !== "continue_watching" && items.length >= 15 });
    }
    const upcoming = kids.filter(comingUp);
    if (upcoming.length) {
      const after = result.map((row) => row.id === "continue_watching" || row.id === HOME_WATCHLIST_ROW_ID).lastIndexOf(true) + 1;
      result.splice(after, 0, { ...base, id: COMING_UP_ROW_ID, title: "Coming Up", kind: "titles", items: upcoming, viewAll: upcoming.length >= 15 });
    }
    const channels = (): HomeRow | null => kids.active || !favoriteTvChannels.length ? null : { ...base, id: FAVORITE_TV_CATALOG_ID, title: "Favorite TV", kind: "channels", items: [], channels: favoriteTvChannels, poster: false };
    let hasChannels = false;
    for (const catalog of visibleHomeCatalogs(catalogConfigs)) {
      if (catalog.id === FAVORITE_TV_CATALOG_ID) {
        hasChannels = true;
        const row = channels();
        if (row) result.push({ ...row, title: catalog.name || row.title });
        continue;
      }
      if (String(catalog.kind).toUpperCase() === "COLLECTION_RAIL") {
        const folders = collectionFolders(catalog, catalogConfigs);
        result.push({ ...base, id: catalog.id, title: catalog.name, kind: "collections", items: [], folders, catalog,
          poster: folders.length > 0 && folders.every((folder) => String(folder.collectionTileShape).toUpperCase() === "POSTER") });
        continue;
      }
      if (catalog.id === BASED_ON_WATCHED_ROW_ID) {
        const items = kids.filter(based);
        if (items.length) result.push({ ...base, id: catalog.id, title: catalog.name, kind: "titles", items, poster: catalog.layout ? catalog.layout === "poster" : poster });
        continue;
      }
      const row = loaded.get(cacheKey(catalog, settings.language));
      let items = kids.filter(dedupeReleases(row?.items ?? []));
      if (hidesWatched(catalog)) items = items.filter((item) => !isSeen(item));
      // A row without titles leaves Home once it is known to be empty.
      if (!items.length && row && !row.busy && row.at && !row.failed) continue;
      if (!items.length && row?.failed) continue;
      const ranked = /top 10/i.test(catalog.name) || /^(ranked_|top10_)/.test(catalog.id);
      result.push({ ...base, id: catalog.id, title: catalog.name, items, kind: "titles", catalog, ranked, loading: !items.length,
        poster: catalog.layout ? catalog.layout === "poster" : poster, viewAll: items.length >= 15 && (!row?.more || items.length >= MOST) });
    }
    if (!hasChannels && !catalogConfigs.some((catalog) => catalog.id === FAVORITE_TV_CATALOG_ID)) { const row = channels(); if (row) result.push(row); }
    for (const category of homeServerRows) {
      const items = kids.filter(category.items);
      if (items.length) result.push({ ...base, id: category.id, title: category.title, items, kind: "titles", poster: category.layout ? category.layout === "poster" : poster, viewAll: items.length >= 15 });
    }
    return result;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [categories, watchlist, catalogConfigs, homeServerRows, favoriteTvChannels, settings.language, settings.cardLayoutMode, settings.watchlistOnHome, isSeen, kids, version, comingUp, based]);

  /** Loads a row, or more of it when `upTo` comes near its end. */
  const load = (row: HomeRow, upTo = 0, most = MOST) => {
    if (!row.catalog || row.kind !== "titles") return;
    const key = cacheKey(row.catalog, settings.language);
    const now = loaded.get(key);
    if (now?.busy || (now?.failed && Date.now() - now.at < 60_000)) return;
    const fresh = now && Date.now() - now.at < 30 * 60_000;
    const needsMore = Boolean(now?.at && now.more && now.items.length < most && upTo + 12 > now.items.length);
    if (fresh && !needsMore) return;
    const limit = needsMore ? now!.limit + STEP : Math.max(FIRST, now?.limit ?? 0) * (hidesWatched(row.catalog) && !now ? 3 : 1);
    loaded.set(key, { items: now?.items ?? [], more: now?.more ?? false, at: now?.at ?? 0, limit: now?.limit ?? limit, busy: true, failed: false });
    void loadCatalog(row.catalog, settings.language, addons, settings.homeServers, { limit }).then((category) => {
      const items = category?.items ?? [];
      const grown = !needsMore || items.length > now!.items.length;
      loaded.set(key, { items: items.length ? items : now?.items ?? [], more: Boolean(category?.hasMore) && grown, limit, at: Date.now(), busy: false, failed: false });
      keep();
      changed();
    }).catch(() => {
      loaded.set(key, { items: now?.items ?? [], more: false, limit, at: Date.now(), busy: false, failed: true });
      changed();
    });
  };
  return { rows, load };
}

/** Home refreshes itself every 10 minutes: rows ask their source again when they are next seen. */
export function refreshHomeRows() {
  loaded.forEach((row) => { if (row.at && Date.now() - row.at > 10 * 60_000) row.at = 1; });
  changed();
}
export { homeItemKey, HOME_WATCHLIST_ROW_ID };
