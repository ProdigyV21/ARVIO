// What stands on Music's start page, and in which order (Android's MusicHome.kt and MusicLucky.kt).
import { isChartShelf, isPersonalShelf } from "@/lib/music/text";
import type { MusicTaste } from "@/lib/music/taste";
import type { MusicAlbum, MusicArtist, MusicCollections, MusicPlaylist, MusicShelf, MusicTrack } from "@/lib/music/types";

export const TOP_SONGS = 10;
export const chartsPlayableFrom = (checked: number, missing: number) => checked - missing >= Math.min(4, checked);
const plainChart = (shelf: MusicShelf) => isChartShelf(shelf.key) && !isPersonalShelf(shelf.key);

export type HomeRow =
  | { kind: "dial" } | { kind: "recent"; tracks: MusicTrack[] } | { kind: "top"; title: string; tracks: MusicTrack[] }
  | { kind: "favourites"; albums: MusicAlbum[] } | { kind: "covers"; shelf: MusicShelf; round: boolean } | { kind: "tiles"; shelves: MusicShelf[] };
const isMix = (album: MusicAlbum) => album.id.slice(album.id.indexOf("~") + 1).startsWith("mix:");
const covers = (shelf: MusicShelf): HomeRow => ({ kind: "covers", shelf, round: shelf.albums.length > 0 && shelf.albums.every(isMix) });
export const topList = (shelves: MusicShelf[]): MusicAlbum | undefined => shelves.find(plainChart)?.albums[0];
export const genresOf = (shelves: MusicShelf[]) => shelves.filter(plainChart).slice(1);
export const recentOf = (taste: MusicTaste) => (taste.recent ?? []).filter((song): song is MusicTrack => Boolean(song) && typeof (song as MusicTrack).id === "string" && typeof (song as MusicTrack).streamUrl === "string");

export function rowsOf(shelves: MusicShelf[], collections: MusicCollections, taste: MusicTaste, topSongs: MusicTrack[], playable: boolean | null): HomeRow[] {
  const charts = shelves.filter(plainChart), personal = shelves.filter((shelf) => isPersonalShelf(shelf.key)).map(covers), own = shelves.filter((shelf) => !isChartShelf(shelf.key)).map(covers);
  const lead = playable !== false ? charts[0] : undefined, tiles = charts.filter((shelf) => shelf !== lead), recent = recentOf(taste);
  return [
    { kind: "dial" },
    ...(recent.length ? [{ kind: "recent", tracks: recent } as const] : []),
    ...(playable === false ? own : []),
    ...(lead && topSongs.length ? [{ kind: "top", title: topList(shelves)?.name || lead.title || "", tracks: topSongs } as const] : []),
    ...(collections.favoriteAlbums.length ? [{ kind: "favourites", albums: collections.favoriteAlbums } as const] : []),
    ...personal, ...(lead ? [covers(lead)] : []), ...(playable !== false ? own : []),
    ...(tiles.length ? [{ kind: "tiles", shelves: tiles } as const] : [])
  ];
}
/** What the large headline shows until the remote is on something. */
export function featuredOf(shelves: MusicShelf[], playable: boolean | null): { shelf: MusicShelf; album: MusicAlbum } | null {
  const charts = shelves.find(plainChart), own = shelves.find((shelf) => !isChartShelf(shelf.key) && shelf.albums.some((album) => album.coverUrl));
  const shelf = playable !== false ? charts ?? own : own ?? charts;
  if (!shelf) return null;
  const withCover = shelf.albums.filter((album) => album.coverUrl), pool = withCover.length ? withCover : shelf.albums, now = new Date();
  const day = Math.floor((now.getTime() - now.getTimezoneOffset() * 60_000) / 86_400_000), few = pool.slice(0, 5);
  const album = shelf === charts ? pool[0] : few[day % Math.max(1, few.length)];
  return album ? { shelf, album } : null;
}
export function artistsOf(albums: MusicAlbum[]): MusicArtist[] {
  const found = new Map<string, MusicArtist>();
  for (const album of albums) {
    if (!album.artistId?.trim() || !album.artist.trim()) continue;
    const had = found.get(album.artistId);
    if (had) had.coverUrl = had.coverUrl ?? album.coverUrl;
    else found.set(album.artistId, { id: album.artistId, name: album.artist, coverUrl: album.coverUrl });
  }
  return Array.from(found.values()).sort((a, b) => a.name.toLowerCase().localeCompare(b.name.toLowerCase()));
}

const shuffled = <V,>(items: V[]) => items.map((item) => ({ item, at: Math.random() })).sort((a, b) => a.at - b.at).map(({ item }) => item);
const any = <V,>(items: V[]) => items[Math.floor(Math.random() * items.length)];
/** "Surprise me": the viewer's own songs or an album of their sources, else something from the charts. */
export function lucky(collections: MusicCollections, taste: MusicTaste, shelves: MusicShelf[]): { tracks: MusicTrack[] } | { album: MusicAlbum } | null {
  const seen = new Set<string>(), own = [...collections.favoriteTracks, ...recentOf(taste), ...collections.playlists.flatMap((list) => list.tracks)].filter((track) => !seen.has(track.id) && seen.add(track.id));
  const albums = (keep: (shelf: MusicShelf) => boolean) => shelves.filter(keep).flatMap((shelf) => shelf.albums);
  const sources = albums((shelf) => !isChartShelf(shelf.key)), personal = albums((shelf) => isPersonalShelf(shelf.key)), charts = albums((shelf) => isChartShelf(shelf.key));
  const songs = own.length >= 8 ? { tracks: shuffled(own).slice(0, 50) } : null, album = sources.length ? { album: any(sources) } : null;
  if (songs && album) return Math.random() < 0.5 ? songs : album;
  return songs ?? album ?? (own.length ? { tracks: shuffled(own) } : personal.length ? { album: any(personal) } : charts.length ? { album: any(charts.slice(0, 40)) } : null);
}

// ── Speed dial ──

export interface Pin { type: "ALBUM" | "PLAYLIST" | "ARTIST"; id: string; name: string; subtitle: string; coverUrl: string | null; artistId: string | null }
export const LIKED = "liked";
const firstCover = (tracks: MusicTrack[]) => tracks.find((track) => track.coverUrl)?.coverUrl ?? null;
export const pinOf = {
  album: (album: MusicAlbum): Pin => ({ type: "ALBUM", id: album.id, name: album.name, subtitle: album.artist, coverUrl: album.coverUrl, artistId: album.artistId }),
  artist: (artist: MusicArtist): Pin => ({ type: "ARTIST", id: artist.id, name: artist.name, subtitle: "", coverUrl: artist.coverUrl, artistId: null }),
  playlist: (list: Pick<MusicPlaylist, "id" | "name" | "tracks">): Pin => ({ type: "PLAYLIST", id: list.id, name: list.name, subtitle: "", coverUrl: firstCover(list.tracks), artistId: null })
};
const pinsOf = (collections: MusicCollections) => (collections.pins ?? []).filter((pin): pin is Pin => Boolean(pin) && typeof (pin as Pin).id === "string" && ["ALBUM", "PLAYLIST", "ARTIST"].includes((pin as Pin).type));
export const isPinned = (collections: MusicCollections, type: Pin["type"], id: string) => pinsOf(collections).some((pin) => pin.type === type && pin.id === id);
export const withPin = (collections: MusicCollections, pin: Pin): MusicCollections => ({
  ...collections, pins: isPinned(collections, pin.type, pin.id) ? pinsOf(collections).filter((other) => other.type !== pin.type || other.id !== pin.id) : [pin, ...pinsOf(collections)].slice(0, 8)
});
/** The viewer's own playlists show their name and cover of now; a deleted one is left out. */
export const visiblePins = (collections: MusicCollections): Pin[] => pinsOf(collections).flatMap((pin) => {
  if (pin.type !== "PLAYLIST" || pin.id === LIKED) return [pin];
  const list = collections.playlists.find((playlist) => playlist.id === pin.id);
  return list ? [{ ...pinOf.playlist(list), coverUrl: firstCover(list.tracks) ?? pin.coverUrl }] : [];
});
