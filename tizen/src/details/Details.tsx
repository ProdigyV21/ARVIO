// The page of a film or series: picture, title, buttons, and rows under them (Android's DetailsScreen.kt).
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import { isDebridStream } from "~/shims/debridOf";
import { clearPlayOnOpen, peekPlayOnOpen } from "@/lib/playIntent";
import { episodeKey } from "@/lib/playerResume";
import { useAppPick } from "@/lib/store";
import { syncSeasonWatched } from "@/lib/sync";
import type { EpisodeInfo, MediaItem, PersonCredit, StreamSource } from "@/lib/types";
import { AddToList, useCanAddToList } from "~/home/AddToList";
import { Backdrop, CinematicHero } from "~/home/Hero";
import { usePrefs } from "~/data/prefs";
import { getSession, patchSession, startSession } from "~/player/session";
import { isTorrent, throughTorrServer } from "~/player/start";
import { F, focusElement, focusRoot, useKeys } from "~/ui/focus";
import type { IconName } from "~/ui/icons";
import { Icon, Img, sized, Spinner, useAccent, useDate, useStable, useT } from "~/ui/kit";
import { Menu } from "~/ui/Menu";
import { MediaCard, useKindDate } from "~/ui/MediaCard";
import { nav, useNav } from "~/ui/nav";
import { Strip } from "~/ui/Strip";
import { toast } from "~/ui/Toast";
import { focusBar } from "~/ui/TopBar";
import { Person } from "./Person";
import { ReviewReader, ReviewsRow, scopeCount } from "./Reviews";
import { rememberSource } from "./sourceFacts";
import { Sources } from "./Sources";
import { useReviews, useTitle } from "./useTitle";

type Section = "buttons" | "seasons" | "episodes" | "ratings" | "cast" | "scope" | "reviews" | "collection" | "similar";
const BROWSE: Section[] = ["ratings", "cast", "scope", "reviews", "collection", "similar"];
const PAGE = 12;

export function Details({ item, hidden }: { item: MediaItem; hidden: boolean }) {
  const t = useT();
  const accent = useAccent();
  const { barFocused } = useNav();
  const prefs = usePrefs();
  const { settings, streams, busy, selectedEpisode, activeStream, watchlist, toggleWatchlist, toggleWatched, isWatched, loadEpisodeStreams, closeDetails, openDetails, playStream, playTrailer } = useAppPick("settings", "streams", "busy", "selectedEpisode", "activeStream", "watchlist", "toggleWatchlist", "toggleWatched", "isWatched", "loadEpisodeStreams", "closeDetails", "openDetails", "playStream", "playTrailer");
  const title = useTitle(item);
  const { details, series, seasons, target, collection, related, ratings, progress } = title;
  const canList = useCanAddToList();

  // ── Season and episode in view ──
  const [picked, setPicked] = useState<number | null>(null);
  const season = picked ?? target.season ?? seasons.find((entry) => entry.seasonNumber > 0)?.seasonNumber ?? seasons[0]?.seasonNumber ?? 1;
  useEffect(() => { if (series && seasons.length) title.wantSeason(season); }, [series, seasons.length, season, title.wantSeason]);
  const episodes = series ? title.bySeason[season] : undefined;
  const [episodeAt, setEpisodeAt] = useState<number | null>(null);
  const startAt = Math.max(0, episodes?.findIndex((entry) => season === target.season && entry.episodeNumber === target.episode) ?? 0);
  const episodeIndex = Math.min(episodeAt ?? startAt, Math.max(0, (episodes?.length ?? 1) - 1));
  const episode = episodes?.[episodeIndex] ?? null;

  // ── Focus: a row, and a place in every row ──
  const [section, setSection] = useState<Section>("buttons");
  const [button, setButton] = useState(0);
  const [places, setPlaces] = useState<Partial<Record<Section, number>>>({});
  const held = useRef(false);
  const lastStep = useRef(0);
  const [overlay, setOverlay] = useState<{ kind: "sources"; episode: { season: number; episode: number } | null; seconds: number } | { kind: "list" } | { kind: "person"; person: PersonCredit } | { kind: "review"; at: number } | { kind: "episode"; episode: EpisodeInfo } | { kind: "season"; season: number } | null>(null);
  const reviews = useReviews(details, series && episode ? { season, episode: episode.episodeNumber } : null, section === "cast" || section === "scope" || section === "reviews");
  const rated = settings.showEpisodeRatings ? (episodes ?? []).filter((entry) => Number(entry.imdbRating) > 0) : [];
  const ratingPages = rated.length ? Math.ceil((episodes ?? []).length / PAGE) : 0;
  const cast = details.cast ?? [];
  const hasReviews = Boolean(reviews.titlePage?.reviews.length || reviews.page?.reviews.length);
  const episodesShown = series && (!title.ready || seasons.length > 0);
  const manySeasons = series && seasons.length > 1;
  const sections = useMemo<Section[]>(() => [
    "buttons", ...(manySeasons ? ["seasons" as const] : []), ...(episodes?.length ? ["episodes" as const] : []), ...(ratingPages ? ["ratings" as const] : []),
    ...(cast.length ? ["cast" as const] : []), ...(hasReviews && series && episode ? ["scope" as const] : []), ...(hasReviews && reviews.page?.reviews.length ? ["reviews" as const] : []),
    ...(collection.length ? ["collection" as const] : []), ...(related.length ? ["similar" as const] : [])
  ], [series, manySeasons, episodes?.length, ratingPages, cast.length, hasReviews, episode, reviews.page?.reviews.length, collection.length, related.length]);
  // Another episode or season: back to the reviews of the whole series.
  const [scopeAt, setScopeAt] = useState(0);
  useEffect(() => { setScopeAt(0); reviews.setOwnScope(false); /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [season, episode?.episodeNumber]);
  const at = sections.includes(section) ? section : "buttons";
  const seasonIndex = Math.max(0, seasons.findIndex((entry) => entry.seasonNumber === season));
  const [seasonFocus, setSeasonFocus] = useState<number | null>(null);
  const seasonAt = seasonFocus ?? seasonIndex;
  const seasonTimer = useRef(0);
  const showSeason = (number: number) => { if (number !== season) { setPicked(number); setEpisodeAt(null); setPlaces((all) => ({ ...all, ratings: 0 })); if (number !== target.season) setEpisodeAt(0); } };
  const place = (name: Section) => name === "buttons" ? button : name === "seasons" ? seasonAt : name === "episodes" ? episodeIndex : name === "scope" ? scopeAt : places[name] ?? 0;
  const count = (name: Section) => name === "buttons" ? buttons.length : name === "seasons" ? seasons.length : name === "episodes" ? episodes?.length ?? 0 : name === "ratings" ? ratingPages : name === "cast" ? cast.length : name === "scope" ? scopeCount(series) : name === "reviews" ? reviews.page?.reviews.length ?? 0 : name === "collection" ? collection.length : related.length;
  const go = (name: Section, to: number) => {
    if (name === "buttons") return setButton(to);
    if (name === "seasons") { setSeasonFocus(to); window.clearTimeout(seasonTimer.current); seasonTimer.current = window.setTimeout(() => showSeason(seasons[to].seasonNumber), 100); return undefined; }
    if (name === "episodes") return setEpisodeAt(to);
    if (name === "scope") return setScopeAt(to);
    return setPlaces((all) => ({ ...all, [name]: to }));
  };
  useEffect(() => () => window.clearTimeout(seasonTimer.current), []);

  // ── Playing ──
  const secondsFor = (at: { season: number; episode: number } | null) => {
    if (!at) return target.seconds;
    if (at.season === target.season && at.episode === target.episode) return target.seconds;
    const point = progress.get(episodeKey(at.season, at.episode));
    return point ? point.positionSeconds || Math.round(point.durationSeconds * point.percent / 100) : 0;
  };
  const start = useStable(async (stream: StreamSource, at: { season: number; episode: number } | null, seconds: number, auto: boolean) => {
    startSession({ item: details, episode: at, seconds, auto });
    let ready = stream;
    if (isTorrent(stream)) {
      try { ready = await throughTorrServer(stream, settings, prefs.torrents); } catch (error) { patchSession({ failed: t((error as Error).message) }); return; }
      if (!getSession().open) return;
    }
    rememberSource(item.mediaType, item.id, at?.season, at?.episode, stream);
    void playStream({ ...ready, autoSelect: auto, resumePositionSeconds: seconds }, { forceBrowser: true });
  });
  const openSources = (at: { season: number; episode: number } | null, seconds = secondsFor(at)) => {
    if (at && !(selectedEpisode?.season === at.season && selectedEpisode.episode === at.episode && streams.length)) void loadEpisodeStreams(details, at.season, at.episode);
    setOverlay({ kind: "sources", episode: at, seconds });
  };
  const play = (at: { season: number; episode: number } | null, fresh = false) => {
    const seconds = fresh ? 0 : secondsFor(at);
    if (item.isHomeServer && !series && streams.length) return void start(streams[0], at, seconds, true);
    if (!settings.autoPlaySingleSource) return openSources(at, seconds);
    if (at && !(selectedEpisode?.season === at.season && selectedEpisode.episode === at.episode && streams.length)) void loadEpisodeStreams(details, at.season, at.episode);
    startSession({ item: details, episode: at, seconds, auto: true, search: true });
  };
  const shownEpisode = series ? episode ? { season, episode: episode.episodeNumber } : target.season != null ? { season: target.season, episode: target.episode! } : null : null;
  const chosenEpisode = episodeAt !== null && shownEpisode ? shownEpisode : series && target.season != null ? { season: target.season, episode: target.episode! } : null;

  // "Play" on a card or the billboard starts here at once.
  const intent = useRef(peekPlayOnOpen(item));
  useEffect(() => {
    const wanted = intent.current;
    if (!wanted) return undefined;
    const run = (at: { season: number; episode: number } | null) => { intent.current = null; clearPlayOnOpen(); play(at); };
    if (!series) { run(null); return undefined; }
    if (title.ready && target.season != null && (target.label !== t("Start S1E1") || !wanted.season)) { run({ season: target.season, episode: target.episode! }); return undefined; }
    const timer = window.setTimeout(() => { if (intent.current) run({ season: wanted.season ?? 1, episode: wanted.episode ?? 1 }); }, 4000);
    return () => window.clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [series, title.ready, target]);

  // ── Buttons ──
  const listed = watchlist.some((entry) => entry.mediaType === item.mediaType && entry.id === item.id);
  const watchedAt = series ? shownEpisode : null;
  const watched = isWatched(details, watchedAt?.season, watchedAt?.episode);
  const playLabel = chosenEpisode && episodeAt !== null && !(chosenEpisode.season === target.season && chosenEpisode.episode === target.episode)
    ? t(progress.has(episodeKey(chosenEpisode.season, chosenEpisode.episode)) ? "Continue S%1$dE%2$d" : "Play S%1$dE%2$d", chosenEpisode.season, chosenEpisode.episode) : target.label;
  const buttons: Array<{ icon: IconName; label: string; run: () => void; dim?: boolean }> = [
    { icon: "play", label: playLabel, run: () => play(chosenEpisode) },
    { icon: "list", label: t("Sources"), run: () => openSources(chosenEpisode) },
    { icon: "movie", label: t("Trailer"), dim: !details.trailerUrl, run: () => details.trailerUrl ? playTrailer(details) : toast(t("No trailer available")) },
    { icon: watched ? "check" : "visibility", label: t(watched ? "Watched" : "Mark Watched"), run: () => void toggleWatched(details, watchedAt?.season, watchedAt?.episode) },
    { icon: listed ? "bookmark" : "bookmarkBorder", label: t("Watchlist"), run: () => void toggleWatchlist(details) },
    ...(collection.length ? [{ icon: "star" as const, label: t("View Collection"), run: () => setSection("collection") }] : []),
    ...(canList ? [{ icon: "playlistAdd" as const, label: t("Add to list"), run: () => setOverlay({ kind: "list" }) }] : [])
  ];

  // ── Keys ──
  const sentinel = useRef<HTMLDivElement>(null);
  const focusPage = useStable(() => focusElement(sentinel.current));
  // Every page has its own menu bar on Android: the one below finds it as it was.
  useEffect(() => { const { bar } = nav.get(); nav.showBar(); return () => { if (!bar && !nav.get().barFocused) nav.hideBar(); }; }, []);
  useEffect(() => { if (!hidden && !overlay && focusRoot() === document.body && !barFocused) focusPage(); /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [hidden, overlay]);
  const updateSeason = async (number: number, seen: boolean) => {
    const all = title.bySeason[number] ?? [];
    const changed = all.filter((entry) => isWatched(details, number, entry.episodeNumber) !== seen);
    try {
      await syncSeasonWatched({ mediaType: "tv", tmdbId: details.id, isAnime: details.originalLanguage === "ja" && Boolean(details.genreIds?.includes(16)) } as never, number, changed.map((entry) => entry.episodeNumber), seen);
      for (const entry of changed) await toggleWatched(details, number, entry.episodeNumber, true);
      toast(t(seen ? "Season marked as watched" : "Season marked as unwatched"));
    } catch { toast(t("Could not update the season")); }
  };
  const activate = () => {
    const index = place(at);
    if (at === "buttons") return buttons[Math.min(index, buttons.length - 1)].run();
    if (at === "seasons") return showSeason(seasons[index].seasonNumber);
    if (at === "episodes" && episode) return play({ season, episode: episode.episodeNumber });
    if (at === "cast") return setOverlay({ kind: "person", person: cast[index] });
    if (at === "scope") { reviews.setOwnScope(scopeAt === 1); setPlaces((all) => ({ ...all, reviews: 0 })); return undefined; }
    if (at === "reviews") return setOverlay({ kind: "review", at: index });
    if (at === "collection") return void openDetails(collection[index]);
    if (at === "similar") return void openDetails(related[index]);
    return undefined;
  };
  useKeys((press) => {
    if (focusRoot() !== document.body) return false;
    const { key, repeat } = press;
    if (key === "back") { nav.showBar(); if (barFocused) focusPage(); closeDetails(); return true; }
    if (barFocused) { if (key === "down") { focusPage(); return true; } return false; }
    if (key === "down") nav.hideBar();
    if (key === "up" || key === "down") {
      if (repeat) return true;
      const index = sections.indexOf(at);
      if (key === "up" && index === 0) { nav.showBar(); focusBar(); return true; }
      const next = sections[index + (key === "up" ? -1 : 1)];
      if (next) { held.current = false; if (next === "buttons") nav.showBar(); setSection(next); if (next === "seasons") setSeasonFocus(null); }
      return true;
    }
    if (key === "left" || key === "right") {
      const now = performance.now();
      if (repeat && now - lastStep.current < 80) return true;
      lastStep.current = now;
      held.current = repeat;
      const to = place(at) + (key === "left" ? -1 : 1);
      if (to >= 0 && to < count(at)) go(at, to);
      return true;
    }
    if (key === "ok") { activate(); return true; }
    if (key === "play" || key === "playpause") { play(at === "episodes" && episode ? { season, episode: episode.episodeNumber } : chosenEpisode); return true; }
    if (key === "menu" || key === "okLong") {
      if (at === "episodes" && episode) setOverlay({ kind: "episode", episode });
      else if (at === "seasons") setOverlay({ kind: "season", season: seasons[seasonAt].seasonNumber });
      else if (key === "okLong") return false;
      return true;
    }
    return false;
  }, !hidden, 5);

  // ── Place of the rows ──
  const browsing = BROWSE.includes(at);
  const hero = useRef<HTMLDivElement>(null);
  const list = useRef<HTMLDivElement>(null);
  const [heroEnd, setHeroEnd] = useState(560);
  useLayoutEffect(() => {
    const measure = () => { const box = hero.current; if (box) setHeroEnd(box.offsetTop + box.offsetHeight); };
    measure();
    const watcher = new ResizeObserver(measure);
    if (hero.current) watcher.observe(hero.current);
    return () => watcher.disconnect();
  }, []);
  const poster = settings.cardLayoutMode === "poster";
  const wanted = (episodesShown ? 252 : poster && (collection.length || related.length) ? 226 : 210) * 2;
  const resting = Math.min(1080 - heroEnd - (episodesShown ? 16 : 24), wanted);
  const height = browsing ? Math.max(resting, wanted + 270) : resting;
  const clip = height - (episodesShown ? 24 : 0);
  const [scroll, setScroll] = useState(0);
  const refs = useRef<Partial<Record<Section, HTMLElement | null>>>({});
  useLayoutEffect(() => {
    const first = sections.find((name) => name !== "buttons" && refs.current[name]);
    const focused = at === "buttons" ? null : at === "episodes" ? refs.current.seasons ?? refs.current.episodes : at === "reviews" ? refs.current.scope ?? refs.current.reviews : refs.current[at];
    setScroll(focused && focused !== refs.current[first!] ? Math.max(0, Math.min(focused.offsetTop - 12, list.current!.offsetHeight - clip)) : 0);
  }, [at, sections, clip, reviews.page]);
  const mark = (name: Section) => (element: HTMLElement | null) => { refs.current[name] = element; };
  const focusedIn = (name: Section) => at === name && !barFocused && !overlay && !hidden;
  const heroStyle = { transform: `translate3d(0,${resting - height}px,0)`, opacity: browsing ? 0.35 : 1 };

  return (
    <div className="page title" style={{ ["--accent" as string]: accent, visibility: hidden ? "hidden" : undefined }}>
      <div className={`title-backdrop ${browsing ? "is-dim" : ""}`}><Backdrop url={details.backdrop || item.backdrop || details.image} look="plain" /></div>
      <F className="sentinel" elementRef={sentinel} auto={!hidden} />
      <div className={`title-front ${browsing ? "is-browsing" : ""}`}><div ref={hero} className={`title-hero ${episodesShown ? "is-compact" : ""}`} style={heroStyle}>
        <div className="title-top"><CinematicHero shown={{ item: details, title: details.title, overview: details.overview, backdrop: null }} /></div>
        {ratings.length > 0 && <div className="title-ratings">{ratings.map((rating) => <span key={rating.source}><i>{rating.label}</i>{rating.value}</span>)}</div>}
        <div className="title-buttons">
          {buttons.map((entry, index) => { const on = focusedIn("buttons") && index === Math.min(button, buttons.length - 1); return <span key={index} className={`title-button ${on ? "is-on" : ""}`} style={{ opacity: entry.dim ? .4 : 1, background: on ? accent : undefined }}><Icon name={entry.icon} size={20} /><b>{entry.label}</b></span>; })}
        </div>
      </div>
      </div>
      <div className="title-rows" style={{ height: 1080, transform: `translate3d(0,${1080 - height}px,0)` }}>
        <div className="title-clip" style={{ height: clip }}><div ref={list} className="title-list" style={{ transform: `translate3d(0,${-scroll}px,0)` }}>
          {manySeasons && <section ref={mark("seasons")}><Seasons seasons={seasons.map((entry) => ({ number: entry.seasonNumber, name: entry.seasonNumber > 0 ? `${t("Season")} ${entry.seasonNumber}` : entry.name, done: Boolean(title.bySeason[entry.seasonNumber]?.length) && title.bySeason[entry.seasonNumber].every((one) => isWatched(details, entry.seasonNumber, one.episodeNumber)) }))} at={seasonAt} chosen={seasonIndex} focused={focusedIn("seasons")} /></section>}
          {episodesShown && <section ref={mark("episodes")} className="title-episodes">
            {episodes?.length ? <Strip key={season} count={episodes.length} at={episodeIndex} width={584} gap={32} height={352} held={held.current} style={{ paddingTop: 12 }}>
              {(index) => <Episode episode={episodes[index]} season={season} watched={isWatched(details, season, episodes[index].episodeNumber)} percent={progress.get(episodeKey(season, episodes[index].episodeNumber))?.percent ?? 0} chosen={index === episodeIndex} blur={settings.spoilerBlur} />}
            </Strip> : episodes ? <p className="title-none">{t("No episodes found")}</p> : <div className="strip" style={{ height: 352, paddingTop: 12 }}>{[0, 1, 2, 3].map((index) => <div key={index} className="episode is-empty" style={{ position: "absolute", left: index * 616, width: 584 }} />)}</div>}
            {episodes?.length ? <div className={`title-ring is-episode ${focusedIn("episodes") ? "is-on" : ""}`} /> : null}
          </section>}
          {ratingPages > 0 && <section ref={mark("ratings")}><Ratings episodes={episodes!} season={manySeasons ? season : null} page={place("ratings")} pages={ratingPages} focused={focusedIn("ratings")} /></section>}
          {cast.length > 0 && <section ref={mark("cast")} className="is-titled">
            <h3>{t("Cast")}</h3>
            <Strip count={cast.length} at={place("cast")} width={180} gap={32} height={251} held={held.current} style={{ paddingTop: 20 }}>
              {(index) => <div className={`cast ${focusedIn("cast") && index === place("cast") ? "is-on" : ""}`}><span><Img src={sized(cast[index].image, 144, "profile")} fallback={<em>{cast[index].name.slice(0, 1).toUpperCase()}</em>} /></span><b>{cast[index].name}</b><small>{cast[index].character}</small></div>}
            </Strip>
          </section>}
          {hasReviews && <ReviewsRow state={reviews} series={series} episode={shownEpisode} at={place("reviews")} held={held.current} focused={focusedIn("reviews")} scopeAt={focusedIn("scope") ? scopeAt : -1} markScope={mark("scope")} markRow={mark("reviews")} />}
          {collection.length > 0 && <Titles ref_={mark("collection")} title={title.collectionName} items={collection} at={place("collection")} held={held.current} poster={poster} focused={focusedIn("collection")} />}
          {related.length > 0 && <Titles ref_={mark("similar")} title={t("More Like This")} items={related} at={place("similar")} held={held.current} poster={poster} focused={focusedIn("similar")} logos />}
          <div style={{ height: 48 }} />
        </div></div>
      </div>
      {overlay?.kind === "sources" && !activeStream && <Sources item={details} episode={overlay.episode} current={null} onClose={() => setOverlay(null)} onPlay={(stream) => void start(stream, overlay.episode, overlay.seconds, false)} />}
      {overlay?.kind === "list" && <AddToList item={details} onClose={() => setOverlay(null)} />}
      {overlay?.kind === "person" && <Person person={overlay.person} onClose={() => setOverlay(null)} onOpen={(next) => { setOverlay(null); void openDetails(next); }} />}
      {overlay?.kind === "review" && reviews.page && <ReviewReader page={reviews.page} at={overlay.at} onClose={(last) => { setOverlay(null); setPlaces((all) => ({ ...all, reviews: last })); }} />}
      {overlay?.kind === "episode" && <Menu title={overlay.episode.name || `${t("Episode")} ${overlay.episode.episodeNumber}`} text={t("S%1$d:E%2$d", season, overlay.episode.episodeNumber)} onClose={() => setOverlay(null)} items={[
        { label: t("Play"), icon: "play", run: () => play({ season, episode: overlay.episode.episodeNumber }) },
        { label: t("Select Source"), icon: "list", run: () => openSources({ season, episode: overlay.episode.episodeNumber }) },
        isWatched(details, season, overlay.episode.episodeNumber) ? { label: t("Mark as Unwatched"), icon: "visibilityOff", run: () => void toggleWatched(details, season, overlay.episode.episodeNumber) } : { label: t("Mark as Watched"), icon: "check", run: () => void toggleWatched(details, season, overlay.episode.episodeNumber) }
      ]} />}
      {overlay?.kind === "season" && <Menu title={t("Season %1$d", overlay.season)} text={t("Quick Actions")} onClose={() => setOverlay(null)} items={[
        { label: t("Mark Season Watched"), icon: "check", run: () => void updateSeason(overlay.season, true) },
        { label: t("Mark Season Unwatched"), icon: "visibilityOff", run: () => void updateSeason(overlay.season, false) }
      ]} />}
    </div>
  );
}

function Seasons({ seasons, at, chosen, focused }: { seasons: Array<{ number: number; name: string; done: boolean }>; at: number; chosen: number; focused: boolean }) {
  const strip = useRef<HTMLDivElement>(null);
  const [shift, setShift] = useState(0);
  useLayoutEffect(() => {
    const element = strip.current;
    const pill = element?.children[at] as HTMLElement | undefined;
    if (element && pill) setShift(element.scrollWidth > 1824 ? pill.offsetLeft : 0);
  }, [at, seasons.length]);
  return <div className="seasons"><div ref={strip} style={{ transform: `translate3d(${-shift}px,0,0)` }}>
    {seasons.map((season, index) => <span key={season.number} className={`season ${focused && index === at ? "is-on" : ""} ${index === chosen ? "is-chosen" : ""}`}><b>{season.name}{season.done && <em><Icon name="check" size={8} /></em>}</b></span>)}
  </div></div>;
}

function Episode({ episode, season, watched, percent, chosen, blur }: { episode: EpisodeInfo; season: number; watched: boolean; percent: number; chosen: boolean; blur: boolean }) {
  const t = useT();
  const date = useDate();
  const upcoming = Boolean(episode.airDate && Date.parse(episode.airDate) > Date.now());
  const hide = blur && !watched;
  const length = episode.runtime ? `${episode.runtime}m` : "";
  const aired = episode.airDate ? new Date(`${episode.airDate.slice(0, 10)}T00:00:00`) : null;
  const rating = Number(episode.imdbRating) > 0 ? episode.imdbRating : "";
  return <div className={`episode ${chosen ? "is-chosen" : ""}`}>
    <Img src={sized(episode.still, 584, "still")} className={`cover ${hide ? "is-blurred" : ""}`} />
    <div className="episode-shade" />
    <span className="episode-code">{`S${season} • E${String(episode.episodeNumber).padStart(2, "0")}`}</span>{watched && <span className="episode-seen"><Icon name="check" size={16} /></span>}
    {rating && <span className="episode-rating"><img src="logos/logo_imdb_rectangle.svg" alt="" />{rating}</span>}
    <div className={`episode-text ${percent > 0 ? "has-progress" : ""}`}>
      <b>{episode.name || `${t("Episode")} ${episode.episodeNumber}`}</b>
      <small className={upcoming ? "is-upcoming" : ""}>{[aired && !Number.isNaN(aired.getTime()) ? `${aired.getDate()} ${date(aired, { month: "short" })} ${aired.getFullYear()}` : "", length].filter(Boolean).join(" · ")}</small>
      {!hide && <p>{episode.overview || t("No episode synopsis available.")}</p>}
    </div>
    {percent > 0 && <div className="episode-progress"><i style={{ width: `${percent}%` }} /></div>}
  </div>;
}

const COLOURS: Array<[number, string]> = [[9, "#186a3b"], [8, "#28b463"], [7.5, "#f4d03f"], [7, "#f39c12"], [6, "#e74c3c"], [0.01, "#633974"]];
function Ratings({ episodes, season, page, pages, focused }: { episodes: EpisodeInfo[]; season: number | null; page: number; pages: number; focused: boolean }) {
  const t = useT();
  return <div className="episode-ratings">
    <h3>{t("Episode Ratings")}</h3><small>{`${season === null ? "" : `${t("Season")} ${season} • `}${episodes.length} ${t("Episodes").toLowerCase()}`}</small>
    <div className="ratings-row"><Icon name={page > 0 ? "chevronLeft" : "circle"} size={page > 0 ? 24 : 6} style={{ opacity: focused ? 1 : 0 }} />
      <div key={page} className="ratings-page">{episodes.slice(page * PAGE, page * PAGE + PAGE).map((episode) => {
        const rating = Number(episode.imdbRating) || 0;
        return <span key={episode.episodeNumber} style={{ background: COLOURS.find(([least]) => rating >= least)?.[1] ?? "#2a2a2a", color: rating >= 7 && rating < 8 ? "#1d1d1f" : "#fff" }}><i>{`E${episode.episodeNumber}`}</i><b>{rating > 0 ? rating.toFixed(1) : "–"}</b></span>;
      })}</div>
      <Icon name={page < pages - 1 ? "chevronRight" : "circle"} size={page < pages - 1 ? 24 : 6} style={{ opacity: focused ? 1 : 0 }} /></div>
  </div>;
}

function Titles({ title, items, at, held, poster, focused, logos = false, ref_ }: { logos?: boolean; title: string; items: MediaItem[]; at: number; held: boolean; poster: boolean; focused: boolean; ref_: (element: HTMLElement | null) => void }) {
  const kindDate = useKindDate();
  const width = poster ? 252 : 420, tall = poster ? 378 : 236, below = poster ? 130 : 90, bleed = poster ? 36 : 28;
  return <section ref={ref_} className="titles is-titled"><h3>{title}</h3>
    <Strip count={items.length} at={at} width={width} gap={28} height={tall + bleed + below} held={held} style={{ paddingTop: bleed }} keyOf={(index) => `${items[index].mediaType}${items[index].id}`}>
      {(index) => <MediaCard item={items[index]} width={width / 2} wide={!poster} focused={false} sub={kindDate(items[index])} lines={poster ? 2 : 1} logo={logos} />}
    </Strip>
    <div className={`title-ring ${focused ? "is-on" : ""}`} style={{ width: width + 6, height: tall + 6, bottom: below - 3 }} />
  </section>;
}
