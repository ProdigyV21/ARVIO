// What Music plays from, with the few questions that only the TV asks: all albums, similar songs
// and the Latin name of an artist typed in another script.
import { browserCountry } from "@/lib/music/chartCatalog";
import { hasMusicSources, musicLibrary, musicSource, type MusicLibraryState } from "@/lib/music/library";
import { CHARTS_KEY, ChartsSource, CompositeMusicSource, EclipseAddonSource, JellyfinMusicSource, MusicAddonSource, SubsonicSource } from "@/lib/music/sources";
import { primaryArtist } from "@/lib/music/taste";
import { normalizeMusicText } from "@/lib/music/text";
import type { MusicAlbum, MusicArtist, MusicSearchResult, MusicTrack } from "@/lib/music/types";

export const FREE_MUSIC_ADDON = "https://resolve.arvio.tv/music/audius/manifest.json";
export const hasOnlyFreeMusic = (library: MusicLibraryState) => !library.server && !library.homeServer && library.addons.length > 0 && library.addons.every((addon) => `${addon.baseUrl}/manifest.json` === FREE_MUSIC_ADDON);

let charts: { language: string; source: CompositeMusicSource } | null = null;
/** All sources together; without any there are still the charts to look at. */
export function sourceNow(library = musicLibrary.get()): CompositeMusicSource {
  const own = hasMusicSources(library) ? musicSource(library) : null;
  if (own) return own.source;
  if (charts?.language !== library.language) {
    const country = browserCountry(Intl.DateTimeFormat().resolvedOptions().timeZone, navigator.languages?.length ? navigator.languages : [navigator.language]);
    charts = { language: library.language, source: new CompositeMusicSource([new ChartsSource(library.language, country, () => musicLibrary.get().taste)], [CHARTS_KEY]) };
  }
  return charts!.source;
}

const tagTrack = (key: string, track: MusicTrack): MusicTrack => ({ ...track, id: `${key}~${track.id}`, albumId: track.albumId ? `${key}~${track.albumId}` : null });
const tagAlbum = (key: string, album: MusicAlbum): MusicAlbum => ({ ...album, id: `${key}~${album.id}`, artistId: album.artistId ? `${key}~${album.artistId}` : null });
export const byId = <V extends { id: string }>(items: V[]) => { const seen = new Set<string>(); return items.filter((item) => !seen.has(item.id) && seen.add(item.id)); };

export async function allAlbums(source: CompositeMusicSource): Promise<MusicAlbum[]> {
  const asked: Array<Promise<MusicAlbum[]>> = [];
  for (let index = 0; source.source(index); index++) {
    const one = source.source(index), key = source.sourceKey(index);
    const albums = one instanceof SubsonicSource || one instanceof JellyfinMusicSource ? one.albums("ALPHABETICAL", 500)
      : one instanceof MusicAddonSource || one instanceof EclipseAddonSource ? one.shelves().then((shelves) => byId(shelves.flatMap((shelf) => shelf.albums)).filter((album) => !album.id.startsWith("catalog:"))) : null;
    if (albums) asked.push(albums.then((list) => list.map((album) => tagAlbum(key, album))));
  }
  const parts = await Promise.all(asked.map((part) => part.catch((error: unknown) => ({ error }))));
  const found = parts.flatMap((part) => Array.isArray(part) ? part : []);
  const failure = parts.find((part): part is { error: unknown } => !Array.isArray(part));
  if (!found.length && failure) throw failure.error;
  return found.sort((a, b) => a.name.toLowerCase().localeCompare(b.name.toLowerCase()));
}

async function deezer(query: string): Promise<any> {
  const response = await fetch(`/api/music/deezer?${query}`, { headers: { accept: "application/json" } });
  return response.ok ? response.json() : {};
}
const RADIO_SIZE = 25;
/** Songs like this one, for a queue that began with a single song. */
export async function radio(source: CompositeMusicSource, seed: MusicTrack): Promise<MusicTrack[]> {
  const home = source.route(seed.id), order: number[] = home ? [home[0]] : [];
  for (let index = 0; source.source(index); index++) if (index !== home?.[0]) order.push(index);
  for (const index of order) {
    const one = source.source(index), key = source.sourceKey(index), id = home && home[0] === index ? home[1] : seed.id;
    try {
      let tracks: MusicTrack[] = [];
      if (one instanceof SubsonicSource) {
        const answer = (await one["call"]("getSimilarSongs", { id, count: "50" })) as { similarSongs?: { song?: Array<Record<string, unknown>> } };
        tracks = (answer.similarSongs?.song ?? []).map((song) => one["parseTrack"](song));
      } else if (one instanceof JellyfinMusicSource) {
        const answer = await fetch(one["url"](`Items/${id}/InstantMix`, { UserId: one["config"].userId ?? "", Limit: "50" }), { headers: { accept: "application/json" } });
        tracks = answer.ok ? ((await answer.json()).Items ?? []).map((song: Record<string, unknown>) => one["parseTrack"](song)) : [];
      } else if (one instanceof ChartsSource) {
        const name = primaryArtist(seed.artist);
        if (!name) continue;
        const found = await deezer(`artist=${encodeURIComponent(name)}`);
        const mix = normalizeMusicText(String(found.name ?? "")) === normalizeMusicText(name) ? found.mixes?.[0]?.id as string | undefined : undefined;
        if (!mix) continue;
        const title = normalizeMusicText(seed.title);
        tracks = (await one.albumTracks(mix)).filter((track) => normalizeMusicText(track.title) !== title);
      }
      tracks = tracks.filter((track) => track.id !== id);
      if (tracks.length) return byId(tracks.map((track) => tagTrack(key, track))).filter((track) => track.id !== seed.id).slice(0, RADIO_SIZE);
    } catch { /* the next source */ }
  }
  return [];
}

// ── A name typed in another script (Android's MusicNameLookup.kt) ──

const foreign = (text: string) => /\p{L}/u.test(text.replace(/\p{Script=Latin}/gu, ""));
const isArtist = (artist: string, name: string) => { const wanted = normalizeMusicText(name); return Boolean(wanted) && ` ${normalizeMusicText(artist)} `.includes(` ${wanted} `); };
async function latinNames(query: string): Promise<string[]> {
  const ask = async (kind: string): Promise<any[]> => {
    try { return (await (await fetch(`/api/proxy?url=${encodeURIComponent(`https://api.deezer.com/search/${kind}?q=${encodeURIComponent(query)}&limit=5`)}`)).json()).data ?? []; } catch { return []; }
  };
  const [artists, tracks] = await Promise.all([ask("artist"), ask("track")]);
  const wanted = normalizeMusicText(query);
  const names = [artists[0]?.name, ...tracks.filter((track) => normalizeMusicText(String(track.title ?? "")) === wanted).map((track) => track.artist?.name)];
  const seen = new Set<string>();
  return names.filter((name): name is string => typeof name === "string" && /\p{L}/u.test(name) && !foreign(name) && !seen.has(normalizeMusicText(name)) && Boolean(seen.add(normalizeMusicText(name)))).slice(0, 2);
}
export async function searchMusic(source: CompositeMusicSource, query: string): Promise<MusicSearchResult & { aliases: string[] }> {
  const direct = source.search(query);
  const aliases = foreign(query) ? await latinNames(query) : [];
  const named = await Promise.all(aliases.map(async (name) => ({ name, found: await source.search(name) })));
  const own = await direct;
  const merge = <V extends { id: string }>(pick: (found: MusicSearchResult, name: string) => V[], rest: V[]) => byId([...named.flatMap(({ found, name }) => pick(found, name)), ...rest]);
  return {
    artists: merge<MusicArtist>((found, name) => found.artists.filter((artist) => normalizeMusicText(artist.name) === normalizeMusicText(name)), own.artists),
    albums: merge<MusicAlbum>((found, name) => found.albums.filter((album) => isArtist(album.artist, name)), own.albums),
    tracks: merge<MusicTrack>((found, name) => found.tracks.filter((track) => isArtist(track.artist, name)), own.tracks),
    playlists: own.playlists, aliases
  };
}
export const byAlias = (track: MusicTrack, aliases: string[]) => aliases.some((name) => isArtist(track.artist, name));
