// What was watched on the connected Plex, Jellyfin and Emby servers with other
// apps: watched titles, where a film was left and the next episode. The way
// back is reportHomeServerPlayback for plays and sendHomeServerWatchedMark for
// marks. The Android app does the same (HomeServerWatchSync).
import { pruneCompletedResume } from "./continueWatching";
import {
  ensureHomeServerSession, isHomeNetworkAddress, jellyfinFindItems, plexFindMetadataMatches, plexProviderIds,
  proxiedGet, proxiedPost, trimUrl, usableServers, withCurrentAddress, type PlexMetadata
} from "./homeserver";
import { loadStored, saveStored } from "./storage";
import type { HomeServerConfig, MediaItem } from "./types";

const PAGE = 200;
const NEXT_UP_MAX_AGE_MS = 90 * 24 * 60 * 60 * 1000;
/** Reading costs a few requests per server, so not with every refresh. */
const READ_INTERVAL_MS = 15 * 60 * 1000;
/** A slow server must not hold up Home; its answer is there for the next refresh. */
const MAX_WAIT_MS = 4_000;
/** ARVIO reports its own plays, so a server entry this little later says nothing new. */
const SERVER_LAG_MS = 2 * 60 * 1000;

interface WatchedTitle { key: string; at: number }
/** `items` are Continue Watching entries: started titles and next episodes. */
export interface HomeServerWatchState { watched: WatchedTitle[]; items: MediaItem[] }
interface StoredState { servers: string; at: number; byServer: Record<string, HomeServerWatchState> }

interface ServerTitle {
  id: string;
  title: string;
  isMovie: boolean;
  seriesId?: string;
  season?: number;
  episode?: number;
  year?: number;
  tmdbId?: number;
  watched: boolean;
  positionMs: number;
  durationMs: number;
  at: number;
}

const titleKey = (title: { isMovie: boolean; season?: number; episode?: number }, tmdbId: number) =>
  title.isMovie ? `movie:${tmdbId}` : `tv:${tmdbId}:${title.season}:${title.episode}`;

function toMediaItem(title: ServerTitle, series: ServerTitle, isUpNext: boolean): MediaItem | null {
  if (!series.tmdbId || (!title.isMovie && (title.season == null || title.episode == null))) return null;
  const progress = title.durationMs > 0 ? Math.floor(title.positionMs * 100 / title.durationMs) : 0;
  if (!isUpNext && (progress >= 90 || (progress < 3 && title.positionMs < 60_000))) return null;
  const minutesLeft = Math.ceil((title.durationMs - title.positionMs) / 60_000);
  return {
    id: series.tmdbId,
    title: title.isMovie ? title.title : `${series.title}: ${title.title}`,
    subtitle: title.isMovie ? "Movie" : `S${title.season} E${title.episode}`,
    mediaType: title.isMovie ? "movie" : "tv",
    image: "",
    backdrop: null,
    year: series.year ? String(series.year) : "",
    seasonNumber: title.isMovie ? null : title.season,
    episodeNumber: title.isMovie ? null : title.episode,
    episodeTitle: title.isMovie ? null : title.title,
    progress: isUpNext ? 0 : progress,
    resumePositionSeconds: Math.round(title.positionMs / 1000),
    durationSeconds: Math.round(title.durationMs / 1000),
    activityAt: title.at,
    isHomeServerProgress: true,
    ...(isUpNext ? { badge: "Up Next", timeRemainingLabel: "Up next" }
      : { timeRemainingLabel: minutesLeft > 0 ? `${minutesLeft}m left` : null })
  };
}

interface JellyfinWatchItem {
  Id: string; Name: string; Type?: string; ProductionYear?: number; RunTimeTicks?: number;
  SeriesId?: string; ParentIndexNumber?: number; IndexNumber?: number; ProviderIds?: Record<string, string>;
  UserData?: { Played?: boolean; PlaybackPositionTicks?: number; LastPlayedDate?: string };
}
type PlexWatchItem = PlexMetadata & {
  type?: string; duration?: number; viewOffset?: number; viewCount?: number; lastViewedAt?: number;
  grandparentRatingKey?: string; parentIndex?: number; index?: number;
};

function fromJellyfin(item: JellyfinWatchItem): ServerTitle {
  const ids = Object.fromEntries(Object.entries(item.ProviderIds ?? {}).map(([name, id]) => [name.toLowerCase(), id]));
  return {
    id: item.Id, title: item.Name, isMovie: item.Type === "Movie", seriesId: item.SeriesId,
    season: item.ParentIndexNumber, episode: item.IndexNumber, year: item.ProductionYear, tmdbId: Number(ids.tmdb) || undefined,
    watched: Boolean(item.UserData?.Played), positionMs: (item.UserData?.PlaybackPositionTicks ?? 0) / 10_000,
    durationMs: (item.RunTimeTicks ?? 0) / 10_000, at: Date.parse(item.UserData?.LastPlayedDate ?? "") || 0
  };
}

function fromPlex(item: PlexWatchItem): ServerTitle {
  return {
    id: item.ratingKey, title: item.title, isMovie: item.type === "movie", seriesId: item.grandparentRatingKey,
    season: item.parentIndex, episode: item.index, year: item.year, tmdbId: Number(plexProviderIds(item).tmdb) || undefined,
    watched: (item.viewCount ?? 0) > 0, positionMs: item.viewOffset ?? 0, durationMs: item.duration ?? 0, at: (item.lastViewedAt ?? 0) * 1000
  };
}

/** Throws when the server does not answer, so what was known of it is kept. */
async function readServer(saved: HomeServerConfig): Promise<HomeServerWatchState> {
  const server = await withCurrentAddress(saved);
  const base = trimUrl(server.url);
  let watched: ServerTitle[];
  let started: ServerTitle[];
  let readNextUp: () => Promise<ServerTitle[]>;
  let readSeries: (ids: string[]) => Promise<ServerTitle[]>;

  if (server.type === "plex") {
    const headers = { Accept: "application/json", "X-Plex-Token": server.token ?? "" };
    const get = async (path: string, params: Record<string, string> = {}) => ((await proxiedGet<{ MediaContainer?: { Metadata?: PlexWatchItem[] } }>(
      `${base}${path}?${new URLSearchParams({ ...params, "X-Plex-Token": server.token ?? "" })}`, headers
    ))?.MediaContainer?.Metadata ?? []).map(fromPlex);
    const list = async (filter: Record<string, string>) => (await Promise.all((server.collections ?? []).flatMap((library) => {
      const type = library.enabled === false ? null : /movie/i.test(library.type) ? "1" : /show/i.test(library.type) ? "4" : null;
      return type ? [get(`/library/sections/${library.id}/all`, {
        type, ...filter, sort: "lastViewedAt:desc", includeGuids: "1", "X-Plex-Container-Start": "0", "X-Plex-Container-Size": String(PAGE)
      })] : [];
    }))).flat();
    [watched, started] = await Promise.all([list({ unwatched: "0" }), list({ inProgress: "1" })]);
    readNextUp = () => get("/library/onDeck");
    readSeries = (ids) => get(`/library/metadata/${ids.join(",")}`, { includeGuids: "1" });
  } else {
    const session = await ensureHomeServerSession(server);
    if (!session) throw new Error("Not signed in");
    const get = async (path: string, params: Record<string, string>) => ((await proxiedGet<{ Items?: JellyfinWatchItem[] }>(
      `${base}${path}?${new URLSearchParams({ ...params, EnableImages: "false", api_key: session.token })}`
    ))?.Items ?? []).map(fromJellyfin);
    const list = (filter: string) => get(`/Users/${session.userId}/Items`, {
      Recursive: "true", IncludeItemTypes: "Movie,Episode", Filters: filter, SortBy: "DatePlayed", SortOrder: "Descending",
      Fields: "ProviderIds,UserDataLastPlayedDate", Limit: String(PAGE)
    });
    [watched, started] = await Promise.all([list("IsPlayed"), list("IsResumable")]);
    // Emby 4.10 answers with an empty list without LegacyNextUp. Jellyfin ignores it.
    readNextUp = () => get("/Shows/NextUp", { UserId: session.userId, Limit: "50", LegacyNextUp: "true" });
    readSeries = (ids) => get(`/Users/${session.userId}/Items`, { Ids: ids.join(","), Fields: "ProviderIds" });
  }

  watched = watched.filter((title) => title.watched);
  started = started.filter((title) => title.positionMs > 0);
  const lastWatched = new Map<string, number>();
  for (const { seriesId, at } of watched) {
    if (seriesId && at > Date.now() - NEXT_UP_MAX_AGE_MS) lastWatched.set(seriesId, Math.max(lastWatched.get(seriesId) ?? 0, at));
  }
  const nextUp = lastWatched.size ? (await readNextUp().catch(() => []))
    .filter((title) => title.positionMs <= 0 && title.seriesId && lastWatched.has(title.seriesId))
    .map((title) => ({ ...title, at: lastWatched.get(title.seriesId!)! })) : [];

  // Episodes only point at their series, which has the TMDB id.
  const seriesIds = [...new Set([...watched, ...started, ...nextUp].flatMap((title) => title.isMovie || !title.seriesId ? [] : [title.seriesId]))];
  const series = new Map<string, ServerTitle>();
  for (let start = 0; start < seriesIds.length; start += 50) {
    (await readSeries(seriesIds.slice(start, start + 50))).forEach((title) => series.set(title.id, title));
  }
  const ownerOf = (title: ServerTitle) => title.isMovie ? title : series.get(title.seriesId ?? "");
  const items = (titles: ServerTitle[], isUpNext: boolean) => titles.flatMap((title) => {
    const owner = ownerOf(title);
    const item = owner && toMediaItem(title, owner, isUpNext);
    return item ? [item] : [];
  });
  return {
    watched: watched.flatMap((title) => {
      const tmdbId = ownerOf(title)?.tmdbId;
      if (!tmdbId || (!title.isMovie && (title.season == null || title.episode == null))) return [];
      return [{ key: titleKey(title, tmdbId), at: title.at }];
    }),
    items: [...items(started, false), ...items(nextUp, true)].sort((a, b) => (b.activityAt ?? 0) - (a.activityAt ?? 0)).slice(0, 50)
  };
}

const accountOf = (server: HomeServerConfig) =>
  [server.serverId || trimUrl(server.url), server.type === "plex" ? server.userName : server.userId || server.username].join("|").toLowerCase();

const storageKey = (profileId?: string | null) => `arvio.homeServerWatch.${profileId ?? "local"}`;
const reads = new Map<string, Promise<void>>();

/**
 * What the servers of a profile remember, at most 15 minutes old when they answer in time.
 * A server that another profile uses with the same account is left out: it cannot tell the
 * two people apart.
 */
export async function homeServerWatchState(
  servers: HomeServerConfig[],
  serversOfOtherProfiles: HomeServerConfig[],
  profileId?: string | null
): Promise<HomeServerWatchState> {
  const shared = new Set(serversOfOtherProfiles.map(accountOf));
  const own = usableServers(servers ?? []).filter((server) => !shared.has(accountOf(server)) &&
    // Out of reach from the web, unless plex.tv knows another address.
    (!isHomeNetworkAddress(server.url) || Boolean(server.accountToken)));
  if (!own.length) return { watched: [], items: [] };
  const key = storageKey(profileId);
  const signature = own.map((server) => `${server.id}|${accountOf(server)}`).sort().join("\n");
  const stored = () => {
    const state = loadStored<StoredState | null>(key, null);
    return state?.servers === signature && state.byServer ? state : null;
  };
  const known = stored();
  if (!known || Date.now() - known.at > READ_INTERVAL_MS) {
    const readKey = `${key}\n${signature}`;
    let read = reads.get(readKey);
    if (!read) {
      read = Promise.all(own.map(async (server) => [server.id, await readServer(server).catch(() => null)] as const)).then((answers) => {
        const byServer = { ...stored()?.byServer };
        for (const [id, state] of answers) if (state) byServer[id] = state;
        saveStored(key, { servers: signature, at: Date.now(), byServer } satisfies StoredState);
      }).finally(() => reads.delete(readKey));
      reads.set(readKey, read);
    }
    await Promise.race([read, new Promise((resolve) => setTimeout(resolve, MAX_WAIT_MS))]);
  }
  const states = Object.values(stored()?.byServer ?? {});
  return { watched: states.flatMap((state) => state.watched), items: states.flatMap((state) => state.items) };
}

/**
 * Continue Watching with what the servers remember. A server entry only replaces another one of
 * the same title when it was watched later.
 */
export function mergeHomeServerProgress(items: MediaItem[], state: HomeServerWatchState): MediaItem[] {
  if (!state.items.length && !state.watched.length) return items;
  const showKey = (item: MediaItem) => `${item.mediaType}:${item.id}`;
  const episodeKey = (item: MediaItem) => `${showKey(item)}:${item.seasonNumber}:${item.episodeNumber}`;
  const finished = new Map(state.watched.filter(({ at }) => at > 0).map(({ key, at }) => [key, at]));
  const merged = new Map(pruneCompletedResume(items, finished).map((item) => [showKey(item), item]));
  for (const item of [...state.items].sort((a, b) => (a.activityAt ?? 0) - (b.activityAt ?? 0))) {
    const existing = merged.get(showKey(item));
    if (!existing) merged.set(showKey(item), item);
    else if ((item.activityAt ?? 0) > (existing.activityAt ?? 0) + (existing.isHomeServerProgress ? 0 : SERVER_LAG_MS)) {
      merged.set(showKey(item), episodeKey(existing) === episodeKey(item)
        ? { ...existing, progress: item.progress, resumePositionSeconds: item.resumePositionSeconds, durationSeconds: item.durationSeconds,
          activityAt: item.activityAt, timeRemainingLabel: item.timeRemainingLabel }
        : item);
    }
  }
  return [...merged.values()].sort((a, b) => (b.activityAt ?? 0) - (a.activityAt ?? 0));
}

/** Marking a season gives a mark per episode, and those go out together. */
const MARK_DELAY_MS = 1_500;

type MarkedTitle = { mediaType: MediaItem["mediaType"]; id: number; season?: number | null; episode?: number | null };

const waitingMarks = new Map<string, { episodes: Set<number>; timer: ReturnType<typeof setTimeout> }>();

/** Passes a watched mark made here on to every server that has the title. */
export function sendHomeServerWatchedMark(
  servers: HomeServerConfig[],
  title: MarkedTitle,
  watched: boolean,
  profileId?: string | null
): void {
  const isMovie = title.mediaType === "movie";
  if (title.id <= 0 || !servers?.length || (!isMovie && (title.season == null || title.episode == null))) return;
  rememberMark(title, watched, profileId);
  const key = JSON.stringify([profileId, title.mediaType, title.id, isMovie ? null : title.season, watched]);
  const episodes = waitingMarks.get(key)?.episodes ?? new Set<number>();
  if (!isMovie) episodes.add(title.episode!);
  clearTimeout(waitingMarks.get(key)?.timer);
  waitingMarks.set(key, {
    episodes,
    timer: setTimeout(() => {
      waitingMarks.delete(key);
      void markOnServers(servers, title, episodes, watched);
    }, MARK_DELAY_MS)
  });
}

async function markOnServers(servers: HomeServerConfig[], title: MarkedTitle, episodes: Set<number>, watched: boolean): Promise<void> {
  const isMovie = title.mediaType === "movie";
  const target = { title: "", tmdbId: title.id };
  await Promise.all(usableServers(servers).map(async (saved) => {
    try {
      const server = await withCurrentAddress(saved);
      if (isHomeNetworkAddress(server.url)) return;
      const base = trimUrl(server.url);
      const ofEpisode = (item: { parentIndex?: number; index?: number }) => item.parentIndex === title.season && item.index != null && episodes.has(item.index);
      // What the server already has stays as it is: another mark would count as a second viewing.
      if (server.type === "plex") {
        const headers = { Accept: "application/json", "X-Plex-Token": server.token ?? "" };
        const token = `X-Plex-Token=${encodeURIComponent(server.token ?? "")}`;
        const matches = await plexFindMetadataMatches(server, target, [isMovie ? 1 : 2]) as PlexWatchItem[];
        const items = isMovie ? matches : (await Promise.all(matches.map(async (series) => (await proxiedGet<{ MediaContainer?: { Metadata?: PlexWatchItem[] } }>(
          `${base}/library/metadata/${series.ratingKey}/allLeaves?${token}`, headers))?.MediaContainer?.Metadata ?? []))).flat().filter(ofEpisode);
        await Promise.all(items.filter((item) => (item.viewCount ?? 0) > 0 !== watched).map((item) => proxiedGet(
          `${base}/:/${watched ? "scrobble" : "unscrobble"}?key=${item.ratingKey}&identifier=com.plexapp.plugins.library&${token}`, headers).catch(() => undefined)));
        return;
      }
      const session = await ensureHomeServerSession(server);
      if (!session) return;
      const token = `api_key=${encodeURIComponent(session.token)}`;
      const matches = await jellyfinFindItems(server, session, target, isMovie ? "Movie" : "Series") as JellyfinWatchItem[];
      const items = isMovie ? matches : (await Promise.all(matches.map(async (series) => (await proxiedGet<{ Items?: JellyfinWatchItem[] }>(
        `${base}/Shows/${series.Id}/Episodes?UserId=${session.userId}&Season=${title.season}&EnableImages=false&${token}`))?.Items ?? [])))
        .flat().filter((item) => ofEpisode({ parentIndex: item.ParentIndexNumber, index: item.IndexNumber }));
      await Promise.all(items.filter((item) => Boolean(item.UserData?.Played) !== watched).map((item) => {
        const played = `${base}/Users/${session.userId}/PlayedItems/${item.Id}`;
        // The proxy only passes GET and POST; each server has its own POST to take a mark away.
        const [url, body] = watched ? [played, {}]
          : server.type === "emby" ? [`${played}/Delete`, {}]
            : [`${base}/Users/${session.userId}/Items/${item.Id}/UserData`, { Played: false }];
        return proxiedPost(`${url}?${token}`, body).catch(() => undefined);
      }));
    } catch {
      // A server that is off must not undo the mark here.
    }
  }));
}

/** Keeps the last read in step with a mark made here, or the next refresh would bring the old state back. */
function rememberMark(title: MarkedTitle, watched: boolean, profileId?: string | null) {
  const key = storageKey(profileId);
  const stored = loadStored<StoredState | null>(key, null);
  if (!stored?.byServer) return;
  const isMovie = title.mediaType === "movie";
  const marked = titleKey({ isMovie, season: title.season ?? undefined, episode: title.episode ?? undefined }, title.id);
  for (const state of Object.values(stored.byServer)) {
    state.watched = state.watched.filter((entry) => entry.key !== marked);
    if (!watched) continue;
    state.watched.push({ key: marked, at: Date.now() });
    state.items = state.items.filter((item) => item.id !== title.id || item.mediaType !== title.mediaType ||
      (!isMovie && (item.seasonNumber !== title.season || item.episodeNumber !== title.episode)));
  }
  saveStored(key, stored);
}
