import { defaultCatalogs, legacyWebDefaultCatalogs } from "./catalogs";
import type { CatalogConfig } from "./types";

/** Home outside TV browsers: default rows that belong together share one row with tabs, and every collection row shares one block. */
export type PcHomeRow =
  | { kind: "catalog"; id: string; catalog: CatalogConfig }
  | { kind: "tabs"; id: string; label: string; tabs: Array<{ label: string; catalog: CatalogConfig }> }
  | { kind: "collections"; id: "collections"; rails: CatalogConfig[] };

/** `label` is a text of ours, so it gets translated; `film` is a film's own name and stays out of the translations. */
type TabbedRow = { id: string; label: string; tabs: Array<{ id: string; label?: string; film?: string }> };
const TABBED_ROWS: TabbedRow[] = [
  { id: "trending", label: "Trending", tabs: [
    { id: "trending_movies", label: "Movies" }, { id: "trending_tv", label: "Series" }, { id: "trending_anime", label: "Anime" }
  ] },
  { id: "top10", label: "Top 10 today", tabs: [
    { id: "top10_movies_today", label: "Movies" }, { id: "top10_shows_today", label: "Series" }
  ] },
  // Profiles from before the collections have a row per genre and per film series.
  { id: "genres", label: "Popular", tabs: [
    { id: "action", label: "Action" }, { id: "comedy", label: "Comedy" }, { id: "scifi", label: "Sci-Fi" }, { id: "thriller", label: "Thriller" },
    { id: "drama", label: "Drama" }, { id: "horror", label: "Horror" }, { id: "documentary", label: "Documentary" }, { id: "romance", label: "Romance" },
    { id: "animated", label: "Animation" }, { id: "family", label: "Family" }
  ] },
  { id: "film_series", label: "Collections", tabs: [
    { id: "bond", film: "James Bond" }, { id: "harry_potter", film: "Harry Potter" }, { id: "matrix", film: "The Matrix" },
    { id: "lotr", film: "The Lord of the Rings" }, { id: "jurassic", film: "Jurassic Park" }
  ] }
];

export const isCollectionRail = (catalog: CatalogConfig) => String(catalog.kind).toUpperCase() === "COLLECTION_RAIL";

/** A renamed row keeps its own name, so it also keeps its own place. */
const keepsDefaultName = (catalog: CatalogConfig) =>
  [...defaultCatalogs, ...legacyWebDefaultCatalogs].some((entry) => entry.id === catalog.id && entry.name === catalog.name);

export function pcHomeRows(catalogs: CatalogConfig[]): PcHomeRow[] {
  const rows: PcHomeRow[] = [];
  const rails = catalogs.filter(isCollectionRail);
  for (let index = 0; index < catalogs.length; index++) {
    const catalog = catalogs[index];
    if (isCollectionRail(catalog)) {
      if (catalog === rails[0]) rows.push({ kind: "collections", id: "collections", rails });
      continue;
    }
    const group = TABBED_ROWS.find((entry) => entry.tabs.some((tab) => tab.id === catalog.id));
    const tabs: Array<{ label: string; catalog: CatalogConfig }> = [];
    // Only neighbours: a row someone moved elsewhere stays where they put it.
    for (let next = index; group && next < catalogs.length; next++) {
      const tab = keepsDefaultName(catalogs[next]) && group.tabs.find((entry) => entry.id === catalogs[next].id);
      if (!tab) break;
      tabs.push({ label: tab.label ?? tab.film ?? "", catalog: catalogs[next] });
    }
    if (group && tabs.length > 1) {
      rows.push({ kind: "tabs", id: group.id, label: group.label, tabs });
      index += tabs.length - 1;
    } else rows.push({ kind: "catalog", id: catalog.id, catalog });
  }
  return rows;
}

/** The tab a row opens on: the last one picked, else its first. */
export function activeTab(row: Extract<PcHomeRow, { kind: "tabs" }>, picked: Readonly<Record<string, string>>) {
  return row.tabs.find((tab) => tab.catalog.id === picked[row.id]) ?? row.tabs[0];
}
