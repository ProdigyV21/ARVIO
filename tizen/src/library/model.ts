// What the Library can show: its sections, the lists in them and the order of a list
// (Android's WatchlistViewModel.kt).
import type { HomeServerLibraryOption } from "@/lib/homeserver";
import { compareLibraryItems, type LibrarySort } from "@/lib/librarySort";
import type { CatalogConfig, MediaItem, MediaType } from "@/lib/types";
import type { VodLibrary } from "./vod";

export type Section = "watchlists" | "lists" | "servers" | "calendar";
export const SECTIONS: Array<{ id: Section; label: string }> = [
  { id: "watchlists", label: "Watchlists" }, { id: "lists", label: "My lists" }, { id: "servers", label: "Homeserver" }, { id: "calendar", label: "Calendar" }
];
export type Tracker = "Trakt" | "Simkl" | "MDBList" | "WeTrakr";
export type Source =
  | { kind: "mine"; id: "my_watchlist"; title: string; subtitle?: undefined }
  | { kind: "tracker"; id: string; title: string; subtitle: Tracker; list: string; /** "user/slug" of an MDBList list. */ path?: string; own: boolean }
  | { kind: "catalog"; id: string; title: string; subtitle?: string; catalog: CatalogConfig }
  | { kind: "server"; id: string; title: string; subtitle: string; library: HomeServerLibraryOption }
  | { kind: "iptv"; id: string; title: string; subtitle: "IPTV"; library: VodLibrary };

export const MINE: Source = { kind: "mine", id: "my_watchlist", title: "My watchlist" };
export const tracker = (subtitle: Tracker, list: string, title: string, own = false, path?: string): Source => ({ kind: "tracker", id: `tracker_${subtitle.toLowerCase()}_${list}`, title, subtitle, list, own, path });

/** The catalogs someone made or added, without those that show a list that is already here. */
export function catalogSources(catalogs: CatalogConfig[], trackers: Source[]): Source[] {
  const paths = trackers.map((source) => source.kind === "tracker" ? source.path?.toLowerCase() : undefined).filter(Boolean);
  return catalogs.filter((catalog) => !catalog.isPreinstalled && !/collection/i.test(catalog.kind ?? "") && !["preinstalled", "home-server"].includes(catalog.sourceType))
    .filter((catalog) => { const url = catalog.sourceUrl?.replace(/\/+$/, "").toLowerCase(); return !(/mdblist/i.test(catalog.sourceType) && paths.some((path) => url?.endsWith(`/lists/${path}`))); })
    .map((catalog): Source => ({ kind: "catalog", id: `catalog_${catalog.id}`, title: catalog.title || catalog.name, subtitle: serviceOf(catalog), catalog }));
}
function serviceOf(catalog: CatalogConfig): string | undefined {
  switch (catalog.sourceType.toLowerCase()) {
    case "trakt": return "Trakt";
    case "simkl": return "SIMKL";
    case "mdblist": return "MDBList";
    case "tmdb": return "TMDB";
    case "addon": return catalog.addonName || "Addon";
    default: return /simkl/i.test(catalog.sourceUrl ?? "") ? "Simkl" : undefined;
  }
}

export const SORTS: Array<{ value: LibrarySort; label: string }> = [
  { value: "added", label: "Recently added" }, { value: "title", label: "Title A-Z" }, { value: "rating", label: "Highest rated" },
  { value: "release-newest", label: "Newest release" }, { value: "release-oldest", label: "Oldest release" }
];
/** A list as it is shown. The order a service gives stays for "Recently added". */
export function arrange(items: MediaItem[], options: { query: string; type: MediaType | null; sort: LibrarySort; mine: boolean }): MediaItem[] {
  const query = options.query.toLowerCase();
  const shown = items.filter((item) => (!options.type || item.mediaType === options.type) && item.title.toLowerCase().includes(query));
  if (options.sort !== "added" || options.mine) shown.sort((a, b) => compareLibraryItems(a, b, options.sort));
  return shown;
}
export const itemKey = (item: MediaItem) => item.isHomeServer ? `home:${item.homeServerId ?? ""}:${item.homeServerItemId ?? item.id}` : `${item.mediaType}:${item.id}`;
export const columnsFor = (poster: boolean, collections: boolean) => collections ? 3 : poster ? 7 : 4;
