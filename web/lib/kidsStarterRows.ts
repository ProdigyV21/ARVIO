// Rows a kids profile starts with, once: the regular ones are mostly for adults and shrink to a few
// cards once filtered. Same rows and ids as Android's KidsStarterCatalogs.kt, so a profile that
// is used on both gets them only once.
import type { CatalogConfig } from "./types";

const STARTERS = [
  { id: "kids_movies", name: "Movies for Kids", path: "10751-family/movie" },
  { id: "kids_shows", name: "Kids Shows", path: "10762-kids/tv" },
  { id: "kids_animated", name: "Animated Favorites", path: "16-animation/movie" },
  { id: "kids_family_shows", name: "Family Shows", path: "10751-family/tv" }
] as const;

/** [catalogs] with the starter rows that are not in it yet at the end. */
export function withKidsStarterRows(catalogs: CatalogConfig[], nameOf: (name: string) => string): CatalogConfig[] {
  const added = STARTERS.flatMap(({ id, name, path }): CatalogConfig[] => {
    const sourceUrl = `https://www.themoviedb.org/genre/${path}`;
    if (catalogs.some((row) => row.id === id || row.sourceUrl?.toLowerCase() === sourceUrl)) return [];
    const [genre, scope] = path.split("/");
    return [{ id, name: nameOf(name), title: nameOf(name), sourceType: "tmdb", sourceUrl, sourceRef: `tmdb:genre:${parseInt(genre, 10)}:${scope}`, enabled: true }];
  });
  return added.length ? [...catalogs, ...added] : catalogs;
}
