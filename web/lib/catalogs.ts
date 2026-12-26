import type { AppSettings, CatalogConfig } from "./types";
import { isYouTubeCatalogRef } from "./youtubeCollection";
import bundledDefaults from "./defaultCatalogs.json";
import sharedCollections from "./shared/default-collections.json";
import { collectionSlug, parseFolder } from "./customCollections";

const yearAgo = new Date(Date.now() - 365 * 86_400_000).toISOString().slice(0, 10);
/** Fills in "{yearAgo}", so "Top of the Year" always covers the past twelve months. */
const withDates = <T extends { sources: object[] }>(folder: T): T => ({
  ...folder,
  sources: folder.sources.map(source => "filters" in source && (source.filters as Record<string, unknown>).releaseDateGte === "{yearAgo}"
    ? { ...source, filters: { ...(source.filters as object), releaseDateGte: yearAgo } } : source)
});
const collectionRows = sharedCollections.collections;

/**
 * The tiles of the built-in collection rows. Like the APK, the app adds them to a profile's rows
 * itself: they are never saved or synced (see {@link storedCatalogs}).
 */
const defaultTiles: CatalogConfig[] = collectionRows.flatMap(row => row.folders.flatMap((folder, index) => {
  const railKey = "railKey" in row ? row.railKey as string : undefined;
  const tile = parseFolder(withDates(folder), index, railKey ?? "", "", "Kaptain");
  return tile ? [normalizedCatalog({
    ...tile, id: folder.id, isPreinstalled: true, collectionGroup: row.group, collectionRailKey: railKey, packId: undefined
  })] : [];
}));
const defaultTileIds = new Set(defaultTiles.map(tile => tile.id));
const railOfTile = new Map(collectionRows.flatMap(row => row.folders.map(folder => [folder.id, row.id] as const)));

/** Rows exported from MediaRepository.buildPreinstalledDefaults; checked by the APK tests. */
export const defaultRows = bundledDefaults as CatalogConfig[];
export const defaultCatalogs: CatalogConfig[] = [...defaultRows, ...defaultTiles];
export const DEFAULT_COLLECTIONS_DISABLED = "collection_defaults_disabled";
const defaultRailIds = new Set<string>(collectionRows.map(row => row.id));
/** The rows the earlier defaults did not have; they come after a profile's own rows. */
const extraRailIds = new Set<string>(collectionRows.filter(row => "railKey" in row).map(row => row.id));
const coreRailIds = [...defaultRailIds].filter(id => !extraRailIds.has(id));
const importedIdToRail = new Map<string, string>(collectionRows.map(row => [collectionSlug(row.packCollectionId), row.id]));
const IMPORT_PREFIX = /^custom_usercol_[0-9a-f]+_/;
/** A tile of these or of the earlier defaults. */
const TILE_ID = /^collection_(featured|service|genre|franchise|decade|network|kaptain)_./;
const EARLIER_RAIL_NAMES: Record<string, string> = {
  collection_rail_featured: "Featured", collection_rail_service: "Services", collection_rail_genre: "Genres",
  collection_rail_franchise: "Franchises", collection_rail_decade: "Decades"
};
/** What Android's old global switch hid. */
const LEGACY_DISABLED_IDS = ["collection_rail_service", "collection_rail_genre", "collection_rail_franchise",
  ...["netflix", "disneyplus", "apple_tvplus", "prime_video", "hbo_max", "hulu", "paramountplus", "peacock", "starz",
    "shudder", "mgmplus", "discoveryplus", "crunchyroll"].map(name => `collection_service_${name}`)];

const isKind = (catalog: CatalogConfig, kind: string) => String(catalog.kind ?? "").toUpperCase() === kind;

/** `catalogs` as they are saved in the browser and synced: without the tiles the app adds itself. */
export function storedCatalogs(catalogs: CatalogConfig[]): CatalogConfig[] {
  return catalogs.filter(catalog => !(isKind(catalog, "COLLECTION") && (catalog.isPreinstalled === true || TILE_ID.test(catalog.id))));
}

// Retained only to recognize and migrate the old, uncustomized web defaults.
export const legacyWebDefaultCatalogs: CatalogConfig[] = [
  // The profile's favorite IPTV channels (see favoriteTv.ts), not a TMDB list.
  { id: "favorite_tv", name: "Favorite TV", sourceType: "preinstalled", mediaType: "tv", enabled: true, isPreinstalled: true },
  { id: "trending_movies", name: "Trending in Movies", sourceType: "mdblist", mediaType: "movie", sourceUrl: "https://mdblist.com/lists/snoak/trending-movies", enabled: true, isPreinstalled: true },
  { id: "trending_tv", name: "Trending in Shows", sourceType: "mdblist", mediaType: "tv", sourceUrl: "https://mdblist.com/lists/snoak/trakt-s-trending-shows", enabled: true, isPreinstalled: true },
  { id: "trending_anime", name: "Trending in Anime", sourceType: "mdblist", mediaType: "tv", sourceUrl: "https://mdblist.com/lists/snoak/trending-anime-shows", enabled: true, isPreinstalled: true },
  { id: "top10_movies_today", name: "Top 10 Movies Today", sourceType: "mdblist", mediaType: "movie", sourceUrl: "https://mdblist.com/lists/snoak/top-10-movies-of-the-day", enabled: true, isPreinstalled: true },
  { id: "top10_shows_today", name: "Top 10 Shows Today", sourceType: "mdblist", mediaType: "tv", sourceUrl: "https://mdblist.com/lists/snoak/top-10-shows-of-the-day", enabled: true, isPreinstalled: true },
  { id: "just_added", name: "Just Added", sourceType: "mdblist", mediaType: "movie", sourceUrl: "https://mdblist.com/lists/snoak/latest-movies-digital-release", enabled: true, isPreinstalled: true },
  { id: "latest_tv", name: "Latest Airing", sourceType: "mdblist", mediaType: "tv", sourceUrl: "https://mdblist.com/lists/snoak/latest-tv-shows", enabled: true, isPreinstalled: true },
  { id: "top_movies_week", name: "Top Movies This Week", sourceType: "mdblist", mediaType: "movie", sourceUrl: "https://mdblist.com/lists/linaspurinis/top-watched-movies-of-the-week", enabled: true, isPreinstalled: true },
  { id: "new_kdramas", name: "New in K-Dramas", sourceType: "mdblist", mediaType: "tv", sourceUrl: "https://mdblist.com/lists/snoak/latest-kdrama-shows", enabled: true, isPreinstalled: true },
  { id: "coming_soon", name: "Coming Soon", sourceType: "mdblist", mediaType: "movie", sourceUrl: "https://mdblist.com/lists/snoak/upcoming-movies", enabled: true, isPreinstalled: true },
  { id: "action", name: "Popular Action", sourceType: "mdblist", mediaType: "all", sourceUrl: "https://mdblist.com/lists/snoak/action-movies", enabled: true, isPreinstalled: true },
  { id: "comedy", name: "Popular Comedy", sourceType: "mdblist", mediaType: "all", sourceUrl: "https://mdblist.com/lists/snoak/comedy-movies", enabled: true, isPreinstalled: true },
  { id: "scifi", name: "Popular Sci-Fi", sourceType: "mdblist", mediaType: "all", sourceUrl: "https://mdblist.com/lists/snoak/science-fiction-movies", enabled: true, isPreinstalled: true },
  { id: "thriller", name: "Popular Thriller", sourceType: "mdblist", mediaType: "all", sourceUrl: "https://mdblist.com/lists/snoak/thriller-movies", enabled: true, isPreinstalled: true },
  { id: "drama", name: "Popular Drama", sourceType: "mdblist", mediaType: "all", sourceUrl: "https://mdblist.com/lists/snoak/drama-movies", enabled: true, isPreinstalled: true },
  { id: "horror", name: "Popular Horror", sourceType: "mdblist", mediaType: "all", sourceUrl: "https://mdblist.com/lists/snoak/horror-movies", enabled: true, isPreinstalled: true },
  { id: "documentary", name: "Popular Documentary", sourceType: "mdblist", mediaType: "all", sourceUrl: "https://mdblist.com/lists/snoak/popular-documentary-movies", enabled: true, isPreinstalled: true },
  { id: "romance", name: "Popular Romance", sourceType: "mdblist", mediaType: "all", sourceUrl: "https://mdblist.com/lists/snoak/popular-romance-movies", enabled: true, isPreinstalled: true },
  { id: "animated", name: "Popular Animated", sourceType: "mdblist", mediaType: "all", sourceUrl: "https://mdblist.com/lists/snoak/animationanime-movies", enabled: true, isPreinstalled: true },
  { id: "family", name: "Popular Family", sourceType: "mdblist", mediaType: "all", sourceUrl: "https://mdblist.com/lists/familytv133/family-kids-english-movies-rated-g-pg", enabled: true, isPreinstalled: true },
  { id: "bond", name: "James Bond Collection", sourceType: "mdblist", mediaType: "movie", sourceUrl: "https://mdblist.com/lists/hdlists/james-bond-movies", enabled: true, isPreinstalled: true },
  { id: "harry_potter", name: "Harry Potter Collection", sourceType: "mdblist", mediaType: "movie", sourceUrl: "https://mdblist.com/lists/thebirdod/harry-potter-collection", enabled: true, isPreinstalled: true },
  { id: "matrix", name: "The Matrix Collection", sourceType: "mdblist", mediaType: "movie", sourceUrl: "https://mdblist.com/lists/andyhawks/universe-the-matrix", enabled: true, isPreinstalled: true },
  { id: "lotr", name: "Lord of the Rings and Hobbit Collection", sourceType: "mdblist", mediaType: "movie", sourceUrl: "https://mdblist.com/lists/spudhead15/lord-of-the-rings-and-hobbit-collection", enabled: true, isPreinstalled: true },
  { id: "jurassic", name: "Jurassic Park Collection", sourceType: "mdblist", mediaType: "movie", sourceUrl: "https://mdblist.com/lists/purple_smurf/jurassic-park", enabled: true, isPreinstalled: true },
  { id: "tmdb_popular_movies", name: "Popular Movies", sourceType: "tmdb", mediaType: "movie", endpoint: "discover/movie", params: { sort_by: "popularity.desc" }, enabled: true, isPreinstalled: true },
  { id: "tmdb_popular_tv", name: "Popular Series", sourceType: "tmdb", mediaType: "tv", endpoint: "discover/tv", params: { sort_by: "popularity.desc" }, enabled: true, isPreinstalled: true }
];

export function isDefaultCollection(catalog: CatalogConfig) {
  return catalog.isPreinstalled === true && (defaultRailIds.has(catalog.id) || defaultTileIds.has(catalog.id));
}

function matchesLegacyDefault(catalog: CatalogConfig, legacy: CatalogConfig) {
  return catalog.id === legacy.id && catalog.name === legacy.name && catalog.isPreinstalled === true &&
    String(catalog.kind ?? "STANDARD").toUpperCase() === "STANDARD" &&
    catalog.sourceType === legacy.sourceType && catalog.sourceUrl === legacy.sourceUrl &&
    catalog.endpoint === legacy.endpoint &&
    Object.keys(catalog.params ?? {}).length === Object.keys(legacy.params ?? {}).length &&
    Object.entries(legacy.params ?? {}).every(([key, value]) => catalog.params?.[key] === value);
}

function migrateLegacyWebDefaults(catalogs: CatalogConfig[], hidden: Set<string>) {
  const start = catalogs.findIndex(catalog => matchesLegacyDefault(catalog, legacyWebDefaultCatalogs[0]));
  if (start < 0 || !legacyWebDefaultCatalogs.every((legacy, index) =>
    catalogs[start + index] && matchesLegacyDefault(catalogs[start + index], legacy))) return catalogs;
  const before = catalogs.slice(0, start), after = catalogs.slice(start + legacyWebDefaultCatalogs.length);
  if ([...before, ...after].some(catalog => defaultRailIds.has(catalog.id))) return catalogs;
  const previous = new Map(catalogs.slice(start, start + legacyWebDefaultCatalogs.length).map(catalog => [catalog.id, catalog]));
  const allHidden = [...previous.values()].every(catalog => catalog.enabled === false || hidden.has(catalog.id));
  const migrated = defaultRows.map(catalog => {
    const old = previous.get(catalog.id);
    return old ? { ...catalog, ...old, sourceRef: catalog.sourceRef } : { ...catalog, enabled: !allHidden };
  });
  return [...before, ...migrated.map(normalizedCatalog), ...after];
}

function isValidCatalog(catalog: CatalogConfig | null | undefined): catalog is CatalogConfig {
  if (!catalog || typeof catalog !== "object") return false;
  if (!String(catalog.id ?? "").trim()) return false;
  if (!String(catalog.name ?? catalog.title ?? "").trim()) return false;
  if (!String(catalog.sourceType ?? "").trim()) return false;
  return true;
}

function normalizedSourceType(value: unknown): CatalogConfig["sourceType"] {
  const raw = String(value ?? "").trim().toLowerCase().replace(/_/g, "-");
  if (raw === "preinstalled") return "preinstalled";
  if (raw === "trakt") return "trakt";
  if (raw === "simkl") return "simkl";
  if (raw === "mdblist" || raw === "mdb-list") return "mdblist";
  if (raw === "addon") return "addon";
  if (raw === "home-server" || raw === "homeserver") return "home-server";
  if (raw === "template") return "template";
  if (raw === "youtube") return "youtube";
  if (raw === "tmdb") return "tmdb";
  return "preinstalled";
}

function normalizedLayout(catalog: CatalogConfig): CatalogConfig["layout"] {
  const shape = String(catalog.collectionTileShape ?? "").trim().toLowerCase();
  if (shape === "poster") return "poster";
  return catalog.layout ?? "landscape";
}

function normalizedCatalog(catalog: CatalogConfig): CatalogConfig {
  return {
    ...catalog,
    id: String(catalog.id).trim(),
    name: String(catalog.name ?? catalog.title).trim(),
    title: String(catalog.name ?? catalog.title).trim(),
    // Android recognizes its YouTube row by the sourceRef as well; an unknown type must not hide it.
    sourceType: isYouTubeCatalogRef(catalog.sourceRef) ? "youtube" : normalizedSourceType(catalog.sourceType),
    layout: normalizedLayout(catalog),
    enabled: catalog.enabled !== false
  };
}

// Old web builds seeded per-service mdblist rows (garycrawfordgc lists) that are
// now dead or stale, and those entries were synced into user clouds. The real
// service rows are the APK's collection catalogs — drop the legacy ones anywhere
// they appear so services never show twice.
function isLegacyServiceCatalog(catalog: CatalogConfig) {
  if (String(catalog.sourceUrl ?? "").includes("garycrawfordgc")) return true;
  return catalog.sourceType === "mdblist" && ["netflix", "disney", "prime", "hbo", "apple_tv", "hulu", "paramount"].includes(catalog.id);
}

/**
 * A saved list with the rows added since it was saved. Only for a list that shows built-in
 * collections: rows a profile removed or hid stay away, and so do rows it imported itself.
 */
function withCurrentCollectionRows(catalogs: CatalogConfig[], hidden: Set<string>) {
  const imported = new Set(catalogs.flatMap(catalog => {
    if (!isKind(catalog, "COLLECTION_RAIL") || !catalog.packId?.startsWith("usercol_")) return [];
    const row = importedIdToRail.get(String(catalog.collectionRailKey ?? "").replace(IMPORT_PREFIX, ""));
    return row ? [row] : [];
  }));
  const rows = catalogs.filter(catalog => !imported.has(catalog.id)).map(catalog => {
    // Rows still carrying the name of the earlier defaults take the new one; a name of the user's own stays.
    if (EARLIER_RAIL_NAMES[catalog.id] !== catalog.name) return catalog;
    const name = defaultRows.find(row => row.id === catalog.id)!.name;
    return { ...catalog, name, title: name };
  });
  const present = new Set(rows.map(row => row.id));
  const showsCore = catalogs.some(catalog => coreRailIds.includes(catalog.id) && catalog.enabled && !hidden.has(catalog.id));
  if (!showsCore || [...extraRailIds].some(id => present.has(id) || hidden.has(id))) return rows;
  return [...rows, ...defaultRows.filter(row => extraRailIds.has(row.id) && !imported.has(row.id)).map(normalizedCatalog)];
}

/**
 * Imports made before sources kept their names list each source under the folder's name on the TV:
 * "New Movies" nineteen times. The same folder of the built-in row has the names.
 */
function withSourceNames(catalog: CatalogConfig): CatalogConfig {
  const sources = catalog.collectionSources ?? [];
  if (sources.length < 2 || !catalog.packId?.startsWith("usercol_") || sources.some(source => source.title)) return catalog;
  const row = importedIdToRail.get(String(catalog.collectionRailKey ?? "").replace(IMPORT_PREFIX, ""));
  const tile = row && defaultTiles.find(tile => railOfTile.get(tile.id) === row && tile.name === catalog.name);
  return tile ? { ...catalog, collectionSources: tile.collectionSources } : catalog;
}

/** The rows to show for a saved list, hidden ones switched off, followed by the built-in rows' tiles. */
export function mergeCatalogs(saved: CatalogConfig[] | undefined, hiddenIds: string[] = [], hiddenAddonIds: string[] = []) {
  // A saved empty list is intentional, just as it is on Android. Only a new
  // installation without a saved list should receive the defaults.
  const cleaned = storedCatalogs((saved ?? defaultRows).filter(isValidCatalog))
    .map(normalizedCatalog)
    .filter((catalog) => !(
      ["sports", "popular_live_tv"].includes(catalog.id) &&
      catalog.sourceType === "preinstalled" &&
      !catalog.sourceUrl?.trim() && !catalog.sourceRef?.trim() && !catalog.addonId?.trim()
    ))
    .filter((catalog) => !isLegacyServiceCatalog(catalog));
  const hidden = new Set(hiddenIds);
  const defaultsDisabled = hidden.has(DEFAULT_COLLECTIONS_DISABLED) || LEGACY_DISABLED_IDS.every(id => hidden.has(id));
  const migrated = migrateLegacyWebDefaults(cleaned, hidden);
  const rows = defaultsDisabled ? migrated : withCurrentCollectionRows(migrated, hidden);
  const hiddenAddons = new Set(hiddenAddonIds);
  const seen = new Set<string>();
  const shown = rows.filter(catalog => {
    if (seen.has(catalog.id)) return false;
    seen.add(catalog.id);
    return true;
  }).map(catalog => ({
    ...catalog,
    enabled: catalog.enabled !== false && !hidden.has(catalog.id) &&
      !(defaultsDisabled && isDefaultCollection(catalog)) &&
      !(catalog.sourceType === "addon" && hiddenAddons.has(catalog.id)) &&
      !(isKind(catalog, "COLLECTION_RAIL") &&
        hidden.has(`collection_row_${String(catalog.collectionRailKey || catalog.collectionGroup).toLowerCase()}`))
  }));
  const tiles = defaultTiles.filter(tile => seen.has(railOfTile.get(tile.id)!));
  return [...shown.map(withSourceNames), ...tiles.map(tile => hidden.has(tile.id) ? { ...tile, enabled: false } : tile)];
}

/** A saved list as it is, followed by the built-in rows {@link mergeCatalogs} adds to it. */
export function withAddedDefaults(saved: CatalogConfig[], hiddenIds: string[]) {
  const present = new Set(saved.map(catalog => catalog.id));
  return [...saved, ...storedCatalogs(mergeCatalogs(saved, hiddenIds)).filter(catalog => !present.has(catalog.id))];
}

/** Every built-in collection row on or off. The tiles follow their row, so only rows are hidden. */
export function setDefaultCollectionsEnabled(catalogs: CatalogConfig[], hiddenIds: string[], enabled: boolean) {
  const next = catalogs.map(catalog => isDefaultCollection(catalog) && (enabled || isKind(catalog, "COLLECTION_RAIL"))
    ? { ...catalog, enabled } : catalog);
  const hidden = updateHiddenCatalogIds(next, hiddenIds.filter(id => id !== DEFAULT_COLLECTIONS_DISABLED && !(enabled && TILE_ID.test(id))));
  if (!enabled) hidden.push(DEFAULT_COLLECTIONS_DISABLED);
  return { catalogs: next, hiddenIds: hidden };
}

/**
 * Append missing built-in collections (rails + folders) without removing or
 * resetting custom lists, addon rows or imported collections.
 */
export function addMissingDefaultCollections(catalogs: CatalogConfig[], hiddenIds: string[]) {
  const existingIds = new Set(catalogs.map(catalog => catalog.id));
  const missing = defaultCatalogs
    .filter(catalog => isDefaultCollection(catalog) && !existingIds.has(catalog.id))
    .map(catalog => normalizedCatalog({ ...catalog, enabled: true }));
  const missingIds = new Set<string>();
  for (const catalog of missing) {
    missingIds.add(catalog.id);
    const key = catalog.collectionRailKey || catalog.collectionGroup;
    if (key && isKind(catalog, "COLLECTION_RAIL")) {
      missingIds.add(`collection_row_${key.toLowerCase()}`);
    }
  }
  return {
    catalogs: [...catalogs, ...missing],
    hiddenIds: hiddenIds.filter(id => id !== DEFAULT_COLLECTIONS_DISABLED && !missingIds.has(id))
  };
}

export function updateHiddenCatalogIds(catalogs: CatalogConfig[], hiddenIds: string[] = []) {
  const present = new Set(catalogs.map(catalog => catalog.id));
  for (const catalog of catalogs) {
    const key = catalog.collectionRailKey || catalog.collectionGroup;
    if (key && String(catalog.kind).toUpperCase() === "COLLECTION_RAIL") {
      present.add(`collection_row_${key.toLowerCase()}`);
    }
  }
  // Keep tombstones for deleted/unavailable catalogs so discovery on another
  // device cannot restore them after an unrelated reorder or rename.
  return [...new Set([
    ...hiddenIds.filter(id => !present.has(id)),
    ...catalogs.filter(catalog => !catalog.enabled).map(catalog => catalog.id)
  ])];
}

/** The settings to save for a new list of Home rows (tiles included), with what is hidden kept in step. */
export function catalogsPatch(
  settings: Pick<AppSettings, "hiddenCatalogIds" | "hiddenAddonCatalogIds" | "hiddenHomeServerCatalogIds">,
  next: CatalogConfig[],
  hiddenIds = settings.hiddenCatalogIds
): Pick<AppSettings, "catalogs" | "hiddenCatalogIds" | "hiddenAddonCatalogIds" | "hiddenHomeServerCatalogIds"> {
  const homeServer = next.filter((catalog) => catalog.sourceType === "home-server");
  const standard = next.filter((catalog) => catalog.sourceType !== "home-server");
  // Rows only: a tile stays on while its row is hidden.
  const clearedDefaultsMarker = next.some((catalog) => isKind(catalog, "COLLECTION_RAIL") && isDefaultCollection(catalog) && catalog.enabled)
    ? hiddenIds.filter((id) => id !== DEFAULT_COLLECTIONS_DISABLED)
    : hiddenIds;
  return {
    catalogs: storedCatalogs(next),
    hiddenCatalogIds: updateHiddenCatalogIds(standard, clearedDefaultsMarker),
    hiddenAddonCatalogIds: updateHiddenCatalogIds(standard.filter((catalog) => catalog.sourceType === "addon"), settings.hiddenAddonCatalogIds),
    hiddenHomeServerCatalogIds: updateHiddenCatalogIds(homeServer, settings.hiddenHomeServerCatalogIds)
  };
}
