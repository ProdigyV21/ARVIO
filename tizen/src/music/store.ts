// The Music page's state and what can be done on it (Android's MusicViewModel.kt).
import { useSyncExternalStore } from "react";
import {
  addMusicAddon, addToPlaylist, connectMusicServer, createPlaylist, deletePlaylist, disconnectMusicServer, hasMusicSources, activeServer, musicLibrary,
  recordMusicSearch, removeMusicAddon, updateCollections, type MusicLibraryState
} from "@/lib/music/library";
import { arrangeHome, isChartShelf, normalizeMusicText, trackScore } from "@/lib/music/text";
import type { MusicAlbum, MusicArtist, MusicSearchResult, MusicServerType, MusicShelf, MusicTrack } from "@/lib/music/types";
import { loadStored, saveStored } from "@/lib/storage";
import { artistsOf, chartsPlayableFrom, LIKED, lucky, TOP_SONGS, topList, withPin, type Pin } from "./rows";
import { findLyrics, type Lyrics } from "./lyrics";
import { isMissing, isPlaceholder, lookAhead, missingNow, songOf, type Song } from "./match";
import { playQueue, stop } from "./engine";
import { allAlbums, byAlias, byId, FREE_MUSIC_ADDON, hasOnlyFreeMusic, searchMusic, sourceNow } from "./source";

export type Tab = "home" | "mine" | "albums" | "artists" | "search";
export type MusicPage =
  | { kind: "album"; album: MusicAlbum; tracks: MusicTrack[]; loading: boolean; error: string | null }
  | { kind: "artist"; artist: MusicArtist; albums: MusicAlbum[]; loading: boolean; error: string | null }
  | { kind: "playlist"; id: string }
  | { kind: "shelf"; key: string; title: string; albums: MusicAlbum[] };
export const pageKey = (page: MusicPage) => page.kind === "album" ? `album:${page.album.id}` : page.kind === "artist" ? `artist:${page.artist.id}` : page.kind === "playlist" ? `playlist:${page.id}` : `shelf:${page.key}`;
export interface State {
  library: string | null; tab: Tab;
  busy: boolean; problem: string | null;
  loading: boolean; error: string | null; shelves: MusicShelf[]; topSongs: MusicTrack[]; chartsPlayable: boolean | null;
  albums: MusicAlbum[] | null; artists: MusicArtist[] | null;
  query: string; searching: boolean; results: MusicSearchResult | null; resultsQuery: string | null;
  pages: MusicPage[]; playerOpen: boolean; adding: MusicTrack[] | null; sourcePrompt: boolean; connecting: boolean;
  lyrics: { id: string; loading: boolean; failed: boolean; found: Lyrics | null } | null;
}
const EMPTY: State = {
  library: null, tab: "home", busy: false, problem: null, loading: false, error: null, shelves: [], topSongs: [], chartsPlayable: null, albums: null, artists: null,
  query: "", searching: false, results: null, resultsQuery: null, pages: [], playerOpen: false, adding: null, sourcePrompt: false, connecting: false, lyrics: null
};
let state = EMPTY;
const listeners = new Set<() => void>();
function set(patch: Partial<State>) { state = { ...state, ...patch }; listeners.forEach((listener) => listener()); }
const subscribe = (listener: () => void) => { listeners.add(listener); return () => { listeners.delete(listener); }; };
export const useMusicPage = () => useSyncExternalStore(subscribe, () => state);
export const musicPage = () => state;
const textOf = (error: unknown) => error instanceof Error && error.message ? error.message : "Error";

// ── The sources, and the start page they give ──

const sourcesOf = (library: MusicLibraryState) => { const server = activeServer(library); return JSON.stringify([server && [server.type, server.baseUrl, server.username], library.addons.map((addon) => addon.baseUrl)]); };
const signature = (library: MusicLibraryState) => JSON.stringify([library.profileKey, library.language, sourcesOf(library)]);
interface Saved { owner: string; shelves: MusicShelf[]; topSongs: MusicTrack[]; chartsPlayable: boolean | null; /** When all rows were there. */ at?: number }
const SAVED = "arvio.tv.music.home", PLAYABLE = "arvio.tv.music.playable";

let homeTurn = 0;
/** Follows the profile, the language and the sources; called while the page (or its settings) is open. */
export function followLibrary() {
  const library = musicLibrary.get();
  if (!library.profileKey) return;
  const now = signature(library);
  if (now === state.library) return;
  const saved = loadStored<Saved | null>(SAVED, null), mine = saved?.owner === now ? saved : null, sameProfile = state.library !== null && JSON.parse(state.library)[0] === library.profileKey;
  set({ ...EMPTY, library: now, tab: sameProfile ? state.tab : "home", playerOpen: state.playerOpen, lyrics: state.lyrics, shelves: mine?.shelves ?? [], topSongs: mine?.topSongs ?? [], chartsPlayable: mine?.chartsPlayable ?? null });
  void loadHome();
  selectTab(state.tab);
}
const withTimeout = <V,>(work: Promise<V>, ms: number) => Promise.race([work, new Promise<null>((done) => window.setTimeout(() => done(null), ms))]);
export async function loadHome() {
  const library = musicLibrary.get(), turn = ++homeTurn, owner = signature(library), source = sourceNow(library), own = hasMusicSources(library);
  const answered = loadStored<[string, boolean] | null>(PLAYABLE, null);
  const known = !own ? null : hasOnlyFreeMusic(library) ? false : answered?.[0] === sourcesOf(library) ? answered[1] : null;
  set({ loading: true, error: null });
  // The viewer's own rows need not wait for the charts when those lead nowhere.
  if (known === false && !state.shelves.length) {
    for (let index = 0; source.source(index); index++) {
      const key = source.sourceKey(index);
      if (key === "charts") continue;
      void source.source(index).shelves().then((shelves) => {
        if (turn !== homeTurn || !state.loading || !shelves.length) return;
        const tagged = shelves.map((shelf) => ({ ...shelf, key: `${index}/${shelf.key}`, albums: shelf.albums.map((album) => ({ ...album, id: `${key}~${album.id}`, artistId: album.artistId ? `${key}~${album.artistId}` : null })) }));
        set({ shelves: [...state.shelves, ...tagged], chartsPlayable: false });
      }).catch(() => undefined);
    }
  }
  let shelves: MusicShelf[];
  const saved = loadStored<Saved | null>(SAVED, null), recent = saved?.owner === owner && Date.now() - (saved.at ?? 0) < 24 * 3600_000 ? saved : null;
  let lost: MusicShelf[] = [];
  try {
    const found = await source.shelves();
    // A source that is short of breath leaves rows out: those of earlier today stay.
    lost = (recent?.shelves ?? []).filter((shelf) => !isChartShelf(shelf.key) && !found.some((other) => other.key === shelf.key));
    shelves = arrangeHome([...found, ...lost]);
  } catch (error) { if (turn === homeTurn) set({ loading: false, error: textOf(error) }); return; }
  if (turn !== homeTurn) return;
  const chart = chartSongs(shelves, library).catch(() => ({ songs: [] as MusicTrack[], playable: null as boolean | null }));
  const ready = await withTimeout(chart, known === false ? 0 : !own || known !== null ? 1500 : 2500);
  if (turn !== homeTurn) return;
  set({ loading: false, shelves, topSongs: ready?.songs.length ? ready.songs : state.topSongs, chartsPlayable: ready?.playable ?? known });
  if (state.artists?.length === 0) set({ artists: knownArtists() });
  if (!ready) {
    const late = await chart;
    if (turn !== homeTurn) return;
    set({ topSongs: late.songs.length ? late.songs : state.topSongs, chartsPlayable: late.playable ?? known });
  }
  saveStored(SAVED, { owner, shelves, topSongs: state.topSongs, chartsPlayable: state.chartsPlayable, at: lost.length ? recent?.at : Date.now() } satisfies Saved);
}
async function chartSongs(shelves: MusicShelf[], library: MusicLibraryState): Promise<{ songs: MusicTrack[]; playable: boolean | null }> {
  const list = topList(shelves), source = sourceNow(library);
  if (!list) return { songs: [], playable: null };
  const songs = (await source.albumTracks(list.id).catch(() => [] as MusicTrack[])).slice(0, TOP_SONGS);
  if (!songs.length || !hasMusicSources(library)) return { songs, playable: null };
  if (hasOnlyFreeMusic(library)) return { songs, playable: false };
  await lookAhead(source, songs.map(songOf).filter((song): song is Song => song !== null), true);
  const playable = chartsPlayableFrom(songs.length, songs.filter((song) => isMissing(missingNow(), song)).length);
  saveStored(PLAYABLE, [sourcesOf(library), playable]);
  return { songs, playable };
}
const knownArtists = () => artistsOf([...musicLibrary.get().collections.favoriteAlbums, ...state.shelves.filter((shelf) => !isChartShelf(shelf.key)).flatMap((shelf) => shelf.albums), ...(state.albums ?? [])]);

export function selectTab(tab: Tab) {
  set({ tab });
  const from = state.library, still = () => state.library === from;
  if (tab === "albums" && !state.albums) void allAlbums(sourceNow()).then((albums) => { if (still()) set({ albums }); }, () => { if (still()) set({ albums: [] }); });
  if (tab === "artists" && !state.artists) void sourceNow().artists().then((artists) => { if (still()) set({ artists: artists.length ? artists : knownArtists() }); }, () => { if (still()) set({ artists: [] }); });
}

// ── Search ──

let searchTimer = 0, settled = 0, searchTurn = 0;
export function setQuery(query: string) {
  window.clearTimeout(searchTimer);
  window.clearTimeout(settled);
  const turn = ++searchTurn;
  if (!query.trim()) { set({ query, searching: false, results: null, resultsQuery: null }); return; }
  set({ query });
  searchTimer = window.setTimeout(async () => {
    set({ searching: true });
    const found = await searchMusic(sourceNow(), query.trim()).catch(() => ({ artists: [], albums: [], tracks: [], playlists: [], aliases: [] as string[] }));
    if (turn !== searchTurn) return;
    const score = (track: MusicTrack) => trackScore(query, track) + (byAlias(track, found.aliases) ? 4 : 0);
    const tracks = found.tracks.map((track, index) => ({ track, index, score: score(track) })).sort((a, b) => b.score - a.score || a.index - b.index).map(({ track }) => track);
    // An artist that was typed in another script counts as typed exactly.
    const named = found.artists.filter((artist) => found.aliases.some((name) => normalizeMusicText(name) === normalizeMusicText(artist.name)));
    set({ searching: false, results: { ...found, artists: byId([...named, ...found.artists]), tracks }, resultsQuery: query });
    if (found.artists.length || found.albums.length || tracks.length || found.playlists.length) settled = window.setTimeout(() => recordMusicSearch(query), 2500);
  }, 300);
}

// ── Pages ──

function show(page: MusicPage): boolean {
  const last = state.pages[state.pages.length - 1];
  if (last && pageKey(last) === pageKey(page)) return false;
  set({ pages: [...state.pages, page] });
  return true;
}
export function openAlbum(album: MusicAlbum) {
  if (!show({ kind: "album", album, tracks: [], loading: true, error: null })) return;
  const source = sourceNow(), update = (patch: { tracks?: MusicTrack[]; error?: string }) => set({ pages: state.pages.map((page) => page.kind === "album" && page.album.id === album.id ? { ...page, loading: false, ...patch } : page) });
  void source.albumTracks(album.id).then((tracks) => {
    update({ tracks });
    const songs = tracks.map(songOf).filter((song): song is Song => song !== null).slice(0, 20);
    if (songs.length && hasMusicSources(musicLibrary.get())) void lookAhead(source, songs);
  }, (error: unknown) => update({ error: textOf(error) }));
}
export function openArtist(artist: MusicArtist) {
  if (!show({ kind: "artist", artist, albums: [], loading: true, error: null })) return;
  const update = (patch: { albums?: MusicAlbum[]; error?: string }) => set({ pages: state.pages.map((page) => page.kind === "artist" && page.artist.id === artist.id ? { ...page, loading: false, ...patch } : page) });
  void sourceNow().artistAlbums(artist.id).then((albums) => update({ albums }), (error: unknown) => update({ error: textOf(error) }));
}
export const openArtistOf = (album: MusicAlbum) => { if (album.artistId?.trim()) openArtist({ id: album.artistId, name: album.artist, coverUrl: null }); };
export const openPlaylist = (id: string) => { show({ kind: "playlist", id }); };
export const openShelf = (key: string, title: string, albums: MusicAlbum[]) => { show({ kind: "shelf", key, title, albums }); };
export const openPin = (pin: Pin) => pin.type === "PLAYLIST" ? openPlaylist(pin.id) : pin.type === "ARTIST" ? openArtist({ id: pin.id, name: pin.name, coverUrl: pin.coverUrl }) : openAlbum({ id: pin.id, name: pin.name, artist: pin.subtitle, artistId: pin.artistId, coverUrl: pin.coverUrl });
export const closePage = () => set({ pages: state.pages.slice(0, -1) });

// ── Playing ──

export const setPlayerOpen = (playerOpen: boolean) => set({ playerOpen });
/** Nothing to play from: the choice between free music and an own source. */
function needsSource(tracks?: MusicTrack[]): boolean {
  if (hasMusicSources(musicLibrary.get()) || tracks?.some((track) => !isPlaceholder(track.streamUrl))) return false;
  set({ sourcePrompt: true, problem: null });
  return true;
}
export function play(tracks: MusicTrack[], index = 0) { if (tracks[index] && !needsSource([tracks[index]])) playQueue(tracks, index); }
export function shuffle(tracks: MusicTrack[]) { if (!needsSource(tracks)) playQueue(tracks, 0, true); }
export async function playAlbums(albums: MusicAlbum[], mixed = false) {
  if (!albums.length || needsSource()) return;
  const source = sourceNow(), parts = await Promise.all(albums.slice(0, 8).map((album) => source.albumTracks(album.id).catch(() => [] as MusicTrack[])));
  playQueue(byId(parts.flat()), 0, mixed);
}
/** False: nothing answered, also not for another pick. */
export async function surpriseMe(): Promise<boolean> {
  for (let attempt = 0; attempt < 3; attempt++) {
    const { collections, taste } = musicLibrary.get(), pick = lucky(collections, taste, state.shelves);
    if (!pick) return false;
    if (needsSource("tracks" in pick ? pick.tracks : undefined)) return true;
    const tracks = "tracks" in pick ? pick.tracks : await sourceNow().albumTracks(pick.album.id).then((found) => found.slice().sort(() => Math.random() - 0.5), () => [] as MusicTrack[]);
    if (tracks.length) { playQueue(tracks); set({ playerOpen: true }); return true; }
  }
  return false;
}
export function loadLyrics(track: MusicTrack) {
  if (state.lyrics?.id === track.id && !state.lyrics.failed) return;
  set({ lyrics: { id: track.id, loading: true, failed: false, found: null } });
  const done = (found: Lyrics | null) => { if (state.lyrics?.id === track.id) set({ lyrics: { id: track.id, loading: false, failed: !found, found } }); };
  void findLyrics(track).then(done, () => done(null));
}

// ── What the viewer keeps ──

export const togglePin = (pin: Pin) => updateCollections((collections) => withPin(collections, pin));
export const askPlaylist = (adding: MusicTrack[] | null) => set({ adding: adding?.length ? adding : null });
export function intoPlaylist(id: string, tracks: MusicTrack[]) { set({ adding: null }); addToPlaylist(id, tracks); }
export function newPlaylist(name: string, tracks: MusicTrack[] = []) { set({ adding: null }); createPlaylist(name, tracks); }
export function dropPlaylist(id: string) {
  set({ pages: state.pages.filter((page) => page.kind !== "playlist" || page.id !== id) });
  deletePlaylist(id);
  updateCollections((collections) => collections.pins ? { ...collections, pins: collections.pins.filter((pin) => { const { type, id: pinned } = (pin ?? {}) as Partial<Pin>; return type !== "PLAYLIST" || pinned !== id || id === LIKED; }) } : collections);
}

// ── Sources ──

export const closePrompt = () => set({ sourcePrompt: false });
export const connectView = (connecting: boolean) => set({ connecting, problem: null });
async function attempt(work: () => Promise<unknown>) {
  if (state.busy) return;
  set({ busy: true, problem: null });
  // A new source renews the whole page; only a failure is left to tell.
  try { await work(); set({ busy: false, connecting: false, sourcePrompt: false }); } catch (error) { set({ busy: false, problem: textOf(error) }); }
}
export const addAddon = (url: string) => attempt(() => addMusicAddon(url));
export const startWithFreeMusic = () => addAddon(FREE_MUSIC_ADDON);
export const connect = (type: MusicServerType, url: string, username: string, password: string) => attempt(() => connectMusicServer(type, url, username, password));
export function disconnect() { stop(); disconnectMusicServer(); }
export function removeAddon(baseUrl: string) { stop(); removeMusicAddon(baseUrl); }
