import { defaultCatalogs } from "./catalogs";
import type { CatalogConfig } from "./types";

/** Home on a computer: default rows that belong together share one row with tabs, and every collection row shares one block. */
export type PcHomeRow =
  | { kind: "catalog"; id: string; catalog: CatalogConfig }
  | { kind: "tabs"; id: string; label: string; tabs: Array<{ label: string; catalog: CatalogConfig }> }
  | { kind: "collections"; id: "collections"; rails: CatalogConfig[] };

const TABBED_ROWS = [
  { id: "trending", label: "Trending", tabs: [
    { id: "trending_movies", label: "Movies" }, { id: "trending_tv", label: "Series" }, { id: "trending_anime", label: "Anime" }
  ] },
  { id: "top10", label: "Top 10 today", tabs: [
    { id: "top10_movies_today", label: "Movies" }, { id: "top10_shows_today", label: "Series" }
  ] }
];

export const isCollectionRail = (catalog: CatalogConfig) => String(catalog.kind).toUpperCase() === "COLLECTION_RAIL";

/** A renamed row keeps its own name, so it also keeps its own place. */
const keepsDefaultName = (catalog: CatalogConfig) =>
  defaultCatalogs.some((entry) => entry.id === catalog.id && entry.name === catalog.name);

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
      tabs.push({ label: tab.label, catalog: catalogs[next] });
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
