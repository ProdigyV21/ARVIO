// Everything the title page knows: details, episodes, progress, collection, reviews.
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { loadDetails, loadReviews, loadSeasonEpisodes, translateReviews, type ReviewRequest } from "../../../web/components/details/detailsLoaders";
import { getContinueWatching } from "@/lib/cloud";
import { useLanguage } from "@/lib/i18n";
import { useKidsFilter } from "@/lib/useKids";
import { mdblistClient, type MdbExternalRating } from "@/lib/mdblist";
import { collectResumePoints, episodeProgressMap, firstUnwatchedEpisode, isResumable, type ResumePoint } from "@/lib/playerResume";
import { authClient, getPriorityConfig, useAppPick } from "@/lib/store";
import { mapTmdbItem, tmdb } from "@/lib/tmdb";
import type { EpisodeInfo, MediaItem, ReviewPage, WatchHistoryEntry } from "@/lib/types";
import { useT } from "~/ui/kit";

const clock = (total: number) => { const h = Math.floor(total / 3600), m = Math.floor(total % 3600 / 60), s = String(Math.floor(total % 60)).padStart(2, "0"); return h ? `${h}:${String(m).padStart(2, "0")}:${s}` : `${m}:${s}`; };
export const secondsOf = (point: ResumePoint | undefined) => !point ? 0 : point.positionSeconds > 0 ? point.positionSeconds : Math.round(point.durationSeconds * point.percent / 100);
export interface PlayTarget { label: string; season: number | null; episode: number | null; seconds: number }

export function useTitle(item: MediaItem) {
  const t = useT();
  const { settings, continueWatching, activeProfile, addons, isWatched, mdblistConnected } = useAppPick("settings", "continueWatching", "activeProfile", "addons", "isWatched", "mdblistConnected");
  const config = useMemo(() => getPriorityConfig(settings), [settings]);
  const [details, setDetails] = useState<MediaItem>(item);
  const [ready, setReady] = useState(false);
  const series = item.mediaType === "tv";
  useEffect(() => {
    let active = true;
    setDetails(item);
    const whole = (found: MediaItem) => series ? Boolean(found.seasons?.length) : Boolean(found.cast?.length || found.related?.length || found.trailerUrl);
    void (async () => {
      for (let attempt = 0; attempt < 3 && active; attempt++) {
        const found = await loadDetails(item, config).catch(() => null);
        if (!active) return;
        if (found) setDetails((now) => ({ ...found, seasonNumber: now.seasonNumber ?? found.seasonNumber, episodeNumber: now.episodeNumber ?? found.episodeNumber, resumePositionSeconds: now.resumePositionSeconds ?? found.resumePositionSeconds, progress: now.progress ?? found.progress }));
        if (found && whole(found)) break;
        if (attempt < 2) await new Promise((done) => setTimeout(done, 900 * (attempt + 1)));
      }
      if (active) setReady(true);
    })();
    return () => { active = false; };
  }, [item, config, series]);

  // Where the person stopped, from every place that knows it.
  const [history, setHistory] = useState<WatchHistoryEntry[]>([]);
  useEffect(() => {
    if (!authClient.session) return undefined;
    let active = true;
    void getContinueWatching(authClient, activeProfile?.id ?? null, addons).then((rows) => { if (active) setHistory(rows.filter((row) => row.media_type === item.mediaType && (row.show_tmdb_id === item.id || row.show_tmdb_id === item.tmdbId))); }).catch(() => undefined);
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [item.id, item.mediaType, activeProfile?.id]);
  const points = useMemo(() => collectResumePoints(details, { self: item, continueWatching, history }), [details, item, continueWatching, history]);
  const seenEpisode = useCallback((season: number, episode: number) => isWatched(details, season, episode), [details, isWatched]);
  const progress = useMemo(() => episodeProgressMap(points, seenEpisode), [points, seenEpisode]);

  const seasons = useMemo(() => (details.seasons ?? []).filter((season) => season.seasonNumber > 0 || settings.includeSpecials || item.seasonNumber === 0), [details.seasons, settings.includeSpecials, item.seasonNumber]);
  const loadSeason = useCallback((season: number) => loadSeasonEpisodes(details.id, season, "en-US", config, { tvdbId: details.tvdbId, anilistId: details.anilistId, isAnime: details.isAnime }).catch(() => [] as EpisodeInfo[]),
    [details.id, details.tvdbId, details.anilistId, details.isAnime, config]);
  const [bySeason, setBySeason] = useState<Record<number, EpisodeInfo[]>>({});
  const asked = useRef(new Set<number>());
  const wantSeason = useCallback((season: number) => {
    if (asked.current.has(season)) return;
    asked.current.add(season);
    void loadSeason(season).then((episodes) => { if (!episodes.length) asked.current.delete(season); setBySeason((all) => ({ ...all, [season]: episodes })); });
  }, [loadSeason]);

  // The next episode: in progress, else the first unwatched one that has aired.
  const latest = series ? points.find((point) => point.season != null && point.episode != null && (point.upNext || isResumable(point)) && !seenEpisode(point.season, point.episode)) : undefined;
  const [first, setFirst] = useState<{ season: number; episode: number } | null>(null);
  const regular = useMemo(() => seasons.map((season) => season.seasonNumber).filter((season) => season > 0), [seasons]);
  useEffect(() => {
    if (!series || latest || !regular.length) return undefined;
    let active = true;
    void (async () => {
      for (const season of regular) {
        const episodes = await loadSeason(season);
        if (!active) return;
        const found = firstUnwatchedEpisode(episodes, seenEpisode);
        if (found) return setFirst({ season: found.seasonNumber, episode: found.episodeNumber });
      }
    })();
    return () => { active = false; };
  }, [series, Boolean(latest), regular, loadSeason, seenEpisode]);

  const target = useMemo<PlayTarget>(() => {
    if (!series) {
      const point = points.find((candidate) => candidate.season == null);
      const at = point && isResumable(point) && !details.isWatched && !isWatched(details) ? secondsOf(point) : 0;
      return { label: at > 0 ? t("Continue at %1$s", clock(at)) : t("Play"), season: null, episode: null, seconds: at };
    }
    if (item.seasonNumber != null && item.episodeNumber != null && !latest && !seenEpisode(item.seasonNumber, item.episodeNumber)) return { label: t("Continue S%1$dE%2$d", item.seasonNumber, item.episodeNumber), season: item.seasonNumber, episode: item.episodeNumber, seconds: 0 };
    if (latest) {
      const at = latest.upNext ? 0 : secondsOf(latest);
      return { label: at > 0 ? t("Continue S%1$dE%2$d at %3$s", latest.season!, latest.episode!, clock(at)) : t("Continue S%1$dE%2$d", latest.season!, latest.episode!), season: latest.season, episode: latest.episode, seconds: at };
    }
    if (first) return { label: first.season === 1 && first.episode === 1 ? t("Start S1E1") : t("Continue S%1$dE%2$d", first.season, first.episode), ...first, seconds: 0 };
    return { label: seasons.length ? t("Start S1E1") : t("Play"), season: 1, episode: 1, seconds: 0 };
  }, [series, points, details, isWatched, item, latest, first, seenEpisode, seasons.length, t]);

  // The films of the same collection.
  const { filter: allowed } = useKidsFilter();
  const [collection, setCollection] = useState<MediaItem[]>([]);
  const [collectionName, setCollectionName] = useState("");
  useEffect(() => {
    if (series || item.id <= 0) return undefined;
    let active = true;
    void (async () => {
      const own = await tmdb<{ belongs_to_collection?: { id: number } | null }>(`movie/${item.id}`);
      if (!own.belongs_to_collection) return;
      const found = await tmdb<{ name?: string; parts?: Array<Record<string, any>> }>(`collection/${own.belongs_to_collection.id}`);
      const parts = (found.parts ?? []).sort((a, b) => String(a.release_date || "9999").localeCompare(String(b.release_date || "9999"))).map((part) => mapTmdbItem(part as never, "movie"));
      if (active && parts.length > 1) { setCollection(parts); setCollectionName(found.name ?? ""); }
    })().catch(() => undefined);
    return () => { active = false; };
  }, [series, item.id]);

  const [ratings, setRatings] = useState<MdbExternalRating[]>([]);
  useEffect(() => {
    if (!mdblistConnected || !mdblistClient.isConnected || item.id <= 0) return undefined;
    let active = true;
    void mdblistClient.externalRatings(item.mediaType, item.id).then((found) => { if (active) setRatings(found); }).catch(() => undefined);
    return () => { active = false; };
  }, [item.id, item.mediaType, mdblistConnected]);

  return { details, ready, series, seasons, bySeason, wantSeason, points, progress, target, collection: useMemo(() => allowed(collection), [allowed, collection]), related: useMemo(() => allowed(details.related ?? []), [allowed, details.related]), ratings, collectionName };
}

/** The reviews of the title, or of the episode in view. Translated once someone looks at them. */
export function useReviews(details: MediaItem, episode: { season: number; episode: number } | null, look: boolean) {
  const language = useLanguage();
  const [ownScope, setOwnScope] = useState(false);
  const scope = ownScope && episode ? episode : null;
  const request = useMemo<ReviewRequest | null>(() => details.id > 0 && details.imdbId !== undefined ? { mediaType: details.mediaType, id: details.id, imdbId: details.imdbId, language, ...(scope ? { season: scope.season, episode: scope.episode } : {}) } : null,
    [details.id, details.imdbId, details.mediaType, language, scope?.season, scope?.episode]);
  const [page, setPage] = useState<ReviewPage | null>(null);
  const [titlePage, setTitlePage] = useState<ReviewPage | null>(null);
  const [translating, setTranslating] = useState(false);
  useEffect(() => {
    if (!request) return undefined;
    let active = true;
    if (request.season != null) setPage(null);
    void loadReviews(request).then((found) => { if (active) { setPage(found); if (request.season == null) setTitlePage(found); } }).catch(() => undefined);
    return () => { active = false; };
  }, [request]);
  useEffect(() => {
    if (!look || !request || !page?.pending) return undefined;
    let active = true;
    setTranslating(true);
    void translateReviews(request, page).then((found) => { if (active) { setPage(found); if (request.season == null) setTitlePage(found); } }).catch(() => undefined).finally(() => { if (active) setTranslating(false); });
    return () => { active = false; };
  }, [look, request, page]);
  return { page, titlePage, translating, ownScope: Boolean(scope), setOwnScope };
}
