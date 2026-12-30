// The film player of the TV app: loading picture, controls, seeking, menus, next episode.
// Layout, texts and keys follow Android's PlayerScreen.kt.
import { useEffect, useMemo, useRef, useState } from "react";
import { fetchJson, youTubeId } from "@/components/player/overlay/helpers";
import { useProgressTracking } from "@/components/player/overlay/useProgressTracking";
import { usePlayerEpisodeMetadata } from "@/components/player/usePlayerEpisodeMetadata";
import { chooseAutoplaySource, loadAutoplayPreference, rememberSuccessfulSource } from "@/lib/autoplaySelection";
import { verifyAutoplayCandidates } from "@/lib/autoplayVerify";
import { isDebridStream } from "~/shims/debridOf";
import { reportHomeServerPlayback, updateHomeServerPlaybackPosition } from "@/lib/homeServerPlayback";
import { sameLanguage } from "@/lib/languages";
import { activeSkipSegment, fetchMovieSkipSegments, fetchSkipSegments, isCreditsSegment, type SkipSegment } from "@/lib/playerSkipSegments";
import { subtitleLanguageLabel } from "@/lib/playerSubtitles";
import { recordSourceOutcome } from "@/lib/sourceReliability";
import { authClient, getPriorityConfig, useAppPick } from "@/lib/store";
import { getLogoUrl, getSeasonEpisodes, tmdb } from "@/lib/tmdb";
import { loadTrickplay, type Trickplay } from "@/lib/trickplay";
import type { EpisodeInfo, InstalledAddon, MediaItem, StreamSource } from "@/lib/types";
import { saveLocalProgress } from "~/data/localProgress";
import { usePrefs, useProfileId, writePrefs } from "~/data/prefs";
import { rememberSource } from "~/details/sourceFacts";
import { Sources } from "~/details/Sources";
import { keepAwake } from "~/platform/tv";
import { sourcePlace } from "~/data/sourceOrder";
import { browserAutoplayCandidates, setAutoplayLimits, setAutoplayPlace } from "~/shims/autoplayOrder";
import { useKeys, type Press } from "~/ui/focus";
import { Icon, Picker, useAccent, useStable, useT, Spinner } from "~/ui/kit";
import { nav } from "~/ui/nav";
import { toast } from "~/ui/Toast";
import { Buttons, ClockBlock, Failure, Filmstrip, QuickSeek, SeekBar, TitleBlock, UpNext, type FailAction, type PlayerButton } from "./Chrome";
import { Clip } from "./Clip";
import { createEngine, type Engine, type Fit } from "./engine";
import { BeatingLogo, LoadingScreen } from "./Loading";
import { LookPanel, TrackMenu, type Extra, type MenuState } from "./Panels";
import { endSession, patchSession, startSession, useSession } from "./session";
import { isTorrent, magnetOf, throughTorrServer, torrentCandidates } from "./start";
import { lookOf, SubtitleText } from "./subtitles";
import { aiProblem } from "./aiProblem";
import { useTracks } from "./useTracks";

type Episode = { season: number; episode: number };
const FITS: Array<[Fit, string]> = [["auto", "Auto"], ["fit", "Fit to Screen"], ["stretch", "Stretch"], ["crop", "Crop"]];
const stepOf = (repeats: number) => repeats >= 18 ? 60 : repeats >= 8 ? 30 : 10;
const BUFFER_LIMIT_MS = 25_000;
const HIDE_MS = 5_000;
const IDLE_MS = 3_600_000;
const SKIP_SHOWN_MS = 15_000;

export function Player() {
  const session = useSession();
  const { activeStream } = useAppPick("activeStream");
  const clip = activeStream?.url && (["arvio_trailer", "youtube", "arvio_youtube"].includes(activeStream.addonId ?? "")) ? youTubeId(activeStream.url) : null;
  if (clip) return <Clip key={clip} id={clip} />;
  return session.open || activeStream ? <Film /> : null;
}

function Film() {
  const t = useT();
  const accent = useAccent();
  const prefs = usePrefs();
  const profile = useProfileId();
  const session = useSession();
  const { activeStream, selected, selectedEpisode, streams, busy, settings, addons, playStream, closePlayer, closeDetails, setSection, advanceEpisode, prefetchNextEpisode, loadEpisodeStreams, openDetails } = useAppPick("activeStream", "selected", "selectedEpisode", "streams", "busy", "settings", "addons", "playStream", "closePlayer", "closeDetails", "setSection", "advanceEpisode", "prefetchNextEpisode", "loadEpisodeStreams", "openDetails");
  const { autoSourceFailover: failover } = usePrefs();
  const [engine] = useState(createEngine);
  useEffect(() => () => engine.destroy(), [engine]);

  const item = selected ?? session.item;
  const isShow = item?.mediaType === "tv";
  const episode: Episode | null = isShow ? selectedEpisode ?? session.episode : null;
  const titleKey = item ? `${item.mediaType}:${item.id}${episode ? `:${episode.season}:${episode.episode}` : ""}` : "";
  const auto = session.auto || Boolean(activeStream?.autoSelect);

  // ── The film itself ──
  const [started, setStarted] = useState(false);
  const startedRef = useRef(false);
  startedRef.current = started;
  const [paused, setPaused] = useState(false);
  const [stalled, setStalled] = useState(false);
  const [at, setAt] = useState(0);
  const [length, setLength] = useState(0);
  const [failure, setFailure] = useState<string | null>(null);
  const [notice, setNotice] = useState("");
  const [changing, setChanging] = useState(false);
  const base = activeStream?.playbackSession?.startOffset ?? 0;
  const tried = useRef(new Set<string>());
  const resumeAt = useRef(0);
  useEffect(() => { tried.current = new Set(); }, [titleKey]);

  useEffect(() => {
    setStarted(false); setStalled(false); setAt(0); setLength(0); setSeek(null);
    if (!activeStream?.url) return;
    setFailure(null); setChanging(false); setPaused(false);
    const startAt = Math.max(0, (activeStream.resumePositionSeconds ?? 0) - (activeStream.playbackSession?.startOffset ?? 0));
    resumeAt.current = activeStream.resumePositionSeconds ?? 0;
    engine.setFit(prefs.aspect);
    engine.open(activeStream.url, { startAt, headers: activeStream.behaviorHints?.proxyHeaders?.request ?? undefined, userAgent: settings.customUserAgent || undefined, ultraHd: /2160|4k|uhd/i.test(`${activeStream.quality} ${activeStream.source}`) });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [activeStream]);

  /** The next torrent that opens, at most three tries. */
  const nextTorrent = useStable(async (signal?: AbortSignal): Promise<StreamSource | null> => {
    for (const stream of torrentCandidates(streams, settings, prefs.torrents, tried.current).slice(0, 3)) {
      tried.current.add(magnetOf(stream));
      const ready = await throughTorrServer(stream, settings, true, signal).catch(() => null);
      if (signal?.aborted) return null;
      if (ready) return ready;
    }
    return null;
  });
  const failed = useStable((message: string) => {
    const stream = activeStream;
    if (!stream) return;
    engine.pause();
    engine.dispatchEvent(new Event("arvio-playback-failed"));
    recordSourceOutcome(stream, false);
    const from = started ? engine.currentTime + base : resumeAt.current;
    // A source ARVIO chose itself makes way for the next one; a source someone picked does not.
    if (auto) {
      tried.current.add(stream.originalUrl ?? stream.url ?? "");
      const next = !failover ? undefined : browserAutoplayCandidates(streams, tried.current)[0];
      if (next) {
        const reason = t(message).replace(/\.$/, "");
        setNotice(t("%1$s — switching to %2$s…", reason, next.addonName));
        void playStream({ ...next, autoSelect: true, resumePositionSeconds: from }, { forceBrowser: true });
        return;
      }
      void nextTorrent().then((torrent) => torrent ? void playStream({ ...torrent, autoSelect: true, resumePositionSeconds: from }, { forceBrowser: true }) : setFailure(message));
      return;
    }
    setFailure(message);
  });
  useEffect(() => { if (!notice) return undefined; const timer = window.setTimeout(() => setNotice(""), 2500); return () => window.clearTimeout(timer); }, [notice]);

  useEffect(() => {
    const on = (type: string, run: () => void) => { engine.addEventListener(type, run); return () => engine.removeEventListener(type, run); };
    const off = [
      on("playing", () => { setFailure(null); setStarted(true); setStalled(false); setPaused(false); setLength(engine.duration || 0); }), on("play", () => setPaused(false)), on("pause", () => setPaused(true)),
      on("loadedmetadata", () => setLength(engine.duration || 0)), on("waiting", () => setStalled(true)), on("seeked", () => { setAt(Math.floor(engine.currentTime)); setStalled(false); }),
      on("timeupdate", () => { setAt(Math.floor(engine.currentTime)); setStalled(false); setLength((old) => Math.abs(old - (engine.duration || 0)) > 1 ? engine.duration || 0 : old); }),
      on("error", () => failed(/FORMAT|SUPPORT|CODEC/i.test(engine.error) ? "Video format not supported by this device" : "Source failed to play")), on("ended", () => { if (engine.currentTime > 5 && startedRef.current) setEnded(true); else { engine.currentTime = 0; void engine.play(); } })
    ];
    return () => off.forEach((run) => run());
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [engine, failed]);
  // A source that says nothing for too long counts as broken.
  const waitingFor = Boolean(activeStream?.url) && !failure && (!started || stalled) && !paused;
  useEffect(() => {
    if (!waitingFor) return undefined;
    const timer = window.setTimeout(() => failed(started ? "Source failed to play" : "Source did not start in time. Try another source."), BUFFER_LIMIT_MS);
    return () => window.clearTimeout(timer);
  }, [waitingFor, activeStream, started, failed]);
  useEffect(() => { if (started && activeStream) { rememberSuccessfulSource(activeStream); recordSourceOutcome(activeStream, true); patchSession({ search: false, failed: null }); } }, [started, activeStream]);
  useEffect(() => {
    const showing = started && !failure;
    document.documentElement.classList.toggle("is-playing", showing);
    keepAwake(showing && !paused);
    return () => { document.documentElement.classList.remove("is-playing"); keepAwake(false); };
  }, [started, failure, paused]);

  // ── Finding a source by itself ──
  const live = useRef({ streams, busy });
  live.current = { streams, busy };
  useEffect(() => { setAutoplayLimits(settings); }, [settings]);
  // "One by one": the first three and a half seconds are for the first source alone.
  const place = useMemo(() => settings.streamSearchMode === "sequential" ? sourcePlace(settings, addons) : null, [settings, addons]);
  useEffect(() => { setAutoplayPlace(place); }, [place]);
  const searchKey = session.search && !activeStream ? `${titleKey}:${session.seconds}` : "";
  const searchedOnce = useRef(false);
  useEffect(() => {
    if (!searchKey) return undefined;
    const controller = new AbortController();
    searchedOnce.current = Boolean(live.current.busy);
    const since = Date.now();
    void chooseAutoplaySource({
      candidates: () => { const list = browserAutoplayCandidates(live.current.streams, tried.current); return place && live.current.busy && Date.now() - since < 3500 ? list.filter((stream) => place(stream) === 0) : list; },
      // The search starts a moment after Play; an empty list before that is no answer yet.
      searching: () => { if (live.current.busy) searchedOnce.current = true; return Boolean(live.current.busy) || (!searchedOnce.current && !live.current.streams.length && Date.now() - since < 3000); },
      preference: place ? {} : loadAutoplayPreference(), isDebrid: isDebridStream, methodOf: () => "direct", verify: verifyAutoplayCandidates, signal: controller.signal
    }).then(async ({ stream: direct }) => {
      const stream = direct ?? (controller.signal.aborted ? null : await nextTorrent(controller.signal));
      if (controller.signal.aborted) return;
      if (!stream) return patchSession({ search: false, failed: "No streams found for this content. The add-ons may not have sources for this title." });
      if (item) rememberSource(item.mediaType, item.id, episode?.season, episode?.episode, stream);
      patchSession({ search: false });
      void playStream({ ...stream, autoSelect: true, resumePositionSeconds: session.seconds }, { forceBrowser: true });
    });
    return () => controller.abort();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [searchKey]);

  // ── Leaving ──
  const leave = useStable(() => {
    engine.dispatchEvent(new Event("arvio-tracking-stop"));
    engine.pause();
    closePlayer();
    endSession();
  });
  // Left paused for an hour, perhaps with the TV off: go back without saving, because someone may
  // have watched on elsewhere (IdleReturnCoordinator.kt).
  useEffect(() => {
    let active = Date.now();
    const look = () => {
      if (!engine.paused) active = Date.now();
      else if (!document.hidden && Date.now() - active >= IDLE_MS) { engine.duration = NaN; closePlayer(); endSession(); }
    };
    const key = () => { active = Date.now(); };
    const timer = window.setInterval(look, 30_000);
    window.addEventListener("keydown", key, true);
    document.addEventListener("visibilitychange", look);
    return () => { window.clearInterval(timer); window.removeEventListener("keydown", key, true); document.removeEventListener("visibilitychange", look); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [engine]);
  // The store gave up on this title (it already said why).
  const wasActive = useRef(false);
  useEffect(() => {
    if (activeStream) { wasActive.current = true; return undefined; }
    if (!wasActive.current && (session.search || session.failed)) return undefined;
    const timer = window.setTimeout(() => { if (!changing && !session.search) setFailure((old) => old ?? "Source failed to play"); }, 22_000);
    return () => window.clearTimeout(timer);
  }, [activeStream, changing, session.search, session.failed]);

  // ── The next episode ──
  const [next, setNext] = useState<(EpisodeInfo & { season: number }) | null>(null);
  const priority = useMemo(() => getPriorityConfig(settings), [settings]);
  const showId = item ? item.tmdbId ?? item.id : 0;
  useEffect(() => {
    setNext(null);
    if (!isShow || !episode || !showId) return undefined;
    let on = true;
    const load = (season: number) => getSeasonEpisodes(showId, season, settings.language || "en-US", priority).catch(() => [] as EpisodeInfo[]);
    const aired = (entry: EpisodeInfo | undefined) => entry && !(entry.airDate && Date.parse(entry.airDate) > Date.now()) ? entry : undefined;
    void (async () => {
      const here = await load(episode.season);
      let season = episode.season;
      let found = here.find((entry) => entry.episodeNumber === episode.episode + 1);
      if (!found && here.length) { season += 1; found = (await load(season))[0]; }
      if (on && aired(found)) setNext({ ...found!, season });
    })();
    return () => { on = false; };
  }, [isShow, showId, episode?.season, episode?.episode, priority, settings.language]);
  const near = started && length > 0 && length - at < 90 && Boolean(next);
  useEffect(() => { if (near && settings.autoPlayNext) prefetchNextEpisode(); }, [near, settings.autoPlayNext, prefetchNextEpisode]);
  const [ended, setEnded] = useState(false);
  const [countdown, setCountdown] = useState<number | null>(null);
  const [upNextAt, setUpNextAt] = useState(0);
  useEffect(() => {
    if (!ended) return;
    setEnded(false);
    if (settings.autoPlayNext && next) { setUpNextAt(0); setCountdown(10); } else leave();
  }, [ended, settings.autoPlayNext, next, leave]);
  const toNext = useStable(async () => {
    if (changing) return;
    setCountdown(null);
    if (!next) return toast(t("You have reached the last available episode."));
    engine.dispatchEvent(new Event("arvio-tracking-stop"));
    engine.pause();
    setControls(false); setMenu(null);
    setChanging(true);
    patchSession({ open: true, auto: true });
    if (!await advanceEpisode()) { setChanging(false); setStarted(false); setFailure("No streams found for this content. The add-ons may not have sources for this title."); }
  });
  const toPrevious = useStable(() => {
    if (!isShow || !item || !episode || episode.episode < 2) return;
    engine.dispatchEvent(new Event("arvio-tracking-stop"));
    engine.pause();
    const to = { season: episode.season, episode: episode.episode - 1 };
    closePlayer();
    void loadEpisodeStreams(item, to.season, to.episode);
    startSession({ item, episode: to, auto: true, search: true });
  });
  useEffect(() => {
    if (countdown === null) return undefined;
    if (countdown <= 0) { void toNext(); return undefined; }
    const timer = window.setTimeout(() => setCountdown((left) => left === null ? null : left - 1), 1000);
    return () => window.clearTimeout(timer);
  }, [countdown, toNext]);

  // ── Skip intro ──
  const [segments, setSegments] = useState<SkipSegment[]>([]);
  const imdbId = item?.imdbId ?? null;
  const seconds = isShow ? 0 : Math.round(length);
  useEffect(() => {
    setSegments([]);
    if (!imdbId || !started) return undefined;
    const controller = new AbortController();
    void (episode ? fetchSkipSegments({ imdbId, season: episode.season, episode: episode.episode }, { fetchJson, introDbUrl: (url) => url, signal: controller.signal }) : fetchMovieSkipSegments({ imdbId, durationSeconds: seconds }, { fetchJson, signal: controller.signal })).then((list) => { if (!controller.signal.aborted) setSegments(list); }).catch(() => undefined);
    return () => controller.abort();
  }, [imdbId, started, episode?.season, episode?.episode, seconds]);
  const found = started ? activeSkipSegment(segments, (at + base) * 1000) : null;
  // A part that was skipped does not offer itself again until another one came by.
  const [skipped, setSkipped] = useState<SkipSegment | null>(null);
  useEffect(() => { setSkipped((old) => found && old === found ? old : null); }, [found]);
  const segment = found && found !== skipped ? found : null;
  // A film with a scene in or after its credits leaves that choice to the viewer.
  const [scene, setScene] = useState(true);
  const credits = !isShow && segments.some(isCreditsSegment);
  useEffect(() => {
    setScene(true);
    if (!credits || !prefs.autoSkipOutro || !showId) return undefined;
    let on = true;
    void tmdb<{ keywords?: Array<{ name?: string }> }>(`/movie/${showId}/keywords`).then((answer) => { if (on) setScene((answer.keywords ?? []).some((word) => /creditsstinger/i.test(word.name ?? ""))); }).catch(() => undefined);
    return () => { on = false; };
  }, [credits, prefs.autoSkipOutro, showId]);
  const [skipOld, setSkipOld] = useState(false);
  useEffect(() => { setSkipOld(false); if (!segment) return undefined; const timer = window.setTimeout(() => setSkipOld(true), SKIP_SHOWN_MS); return () => window.clearTimeout(timer); }, [segment]);
  const skipLabel = !segment ? "" : isCreditsSegment(segment) ? t("Skip Ending") : /recap/i.test(segment.type) ? t("Skip Recap") : /intro|op/i.test(segment.type) ? t("Skip Intro") : t("Skip");

  // ── Controls ──
  const [controls, setControls] = useState(false);
  const [zone, setZone] = useState<"buttons" | "track" | "skip">("buttons");
  const [touched, setTouched] = useState(0);
  const buttons = useMemo<PlayerButton[]>(() => [
    { id: "subtitles", icon: "closedCaption", size: 28, glyph: 19, before: 0 }, { id: "look", icon: "tune", size: 28, glyph: 19, before: 14 }, { id: "sources", icon: "folder", size: 28, glyph: 19, before: 14 },
    { id: "back", icon: "replay10", size: 30, glyph: 22, before: 18 }, { id: "play", icon: paused ? "play" : "pause", size: 38, glyph: 28, before: 14 }, { id: "forward", icon: "forward10", size: 30, glyph: 22, before: 14 },
    { id: "aspect", icon: "aspect", size: 28, glyph: 19, before: 18 }, ...(isShow ? [{ id: "next", icon: "skipNext", size: 28, glyph: 19, before: 14 } as PlayerButton] : [])
  ], [paused, isShow]);
  const PLAY = 4;
  const [button, setButton] = useState(PLAY);
  const [menu, setMenu] = useState<MenuState | null>(null);
  const [panel, setPanel] = useState<number | null>(null);
  const [sourcesOpen, setSourcesOpen] = useState(false);
  const [secondOpen, setSecondOpen] = useState(false);
  const [fitText, setFitText] = useState("");
  const [failAt, setFailAt] = useState(0);
  const show = (to: typeof zone = "buttons", index = PLAY) => { setControls(true); setZone(to); setButton(index); setTouched((value) => value + 1); };

  // ── Seeking ──
  const [seek, setSeekState] = useState<{ to: number; from: number; browsing: boolean; quick: boolean; resume: boolean } | null>(null);
  const skipShown = Boolean(segment) && (!skipOld || controls) && !seek?.browsing;
  const skipOn = skipShown && (controls ? zone === "skip" : true);
  const seekRef = useRef(seek);
  function setSeek(value: typeof seek) { seekRef.current = value; setSeekState(value); }
  const lastStep = useRef(0);
  const repeats = useRef(0);
  const seekTimer = useRef(0);
  const jump = (to: number) => { const most = (engine.duration || length) - 1; engine.currentTime = Math.max(0, most > 0 ? Math.min(most, to) : to); setAt(Math.floor(Math.max(0, to))); };
  const commit = useStable(() => { const now = seekRef.current; window.clearTimeout(seekTimer.current); if (!now) return; if (now.browsing) { jump(now.to); if (now.resume) void engine.play(); } setSeek(null); });
  const cancelSeek = () => { const now = seekRef.current; window.clearTimeout(seekTimer.current); setSeek(null); if (now?.browsing && now.resume) void engine.play(); };
  const step = (direction: 1 | -1, repeat: boolean, quick: boolean) => {
    if (!length) return;
    repeats.current = repeat ? repeats.current + 1 : 0;
    const amount = direction * stepOf(repeats.current);
    const now = performance.now();
    const old = now - lastStep.current < 2200 || seekRef.current?.browsing ? seekRef.current : null;
    lastStep.current = now;
    const from = old?.from ?? engine.currentTime;
    const to = Math.max(0, Math.min(length - 1, (old?.to ?? engine.currentTime) + amount));
    const browsing = !quick || Boolean(old?.browsing) || Math.abs(to - from) >= 20;
    const resume = old?.browsing ? old.resume : !engine.paused;
    if (browsing) { if (!old?.browsing) engine.pause(); } else jump(to);
    setSeek({ to, from, browsing, quick, resume });
    window.clearTimeout(seekTimer.current);
    seekTimer.current = window.setTimeout(commit, browsing ? 2000 : 1500);
    if (!quick) setTouched((value) => value + 1);
  };
  useEffect(() => () => window.clearTimeout(seekTimer.current), []);
  const togglePlay = () => { if (engine.paused) void engine.play(); else engine.pause(); };

  useEffect(() => {
    if (!controls || paused || menu || panel !== null || sourcesOpen || secondOpen || seek?.browsing) return undefined;
    const timer = window.setTimeout(() => setControls(false), HIDE_MS);
    return () => window.clearTimeout(timer);
  }, [controls, paused, menu, panel, sourcesOpen, secondOpen, seek?.browsing, touched]);

  // ── Pictures along the seek bar ──
  const [pictures, setPictures] = useState<Trickplay | null>(null);
  useEffect(() => {
    setPictures(null);
    if (!started || !activeStream?.homeServer && activeStream?.addonId !== "home_server") return undefined;
    const controller = new AbortController();
    let mine: Trickplay | null = null;
    const size = engine.videoSize();
    void loadTrickplay(activeStream, settings.homeServers ?? [], size.height ? size.width / size.height : 16 / 9, controller.signal).then((found) => { if (controller.signal.aborted) found?.destroy(); else { mine = found; setPictures(found); } }).catch(() => undefined);
    return () => { controller.abort(); mine?.destroy(); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [started, activeStream]);

  // ── Subtitles and sound ──
  const tracks = useTracks({ engine, started, stream: activeStream, item, episode, addons, settings, prefs, titleKey, onProblem: (text) => void aiProblem(text).then((words) => toast(t(words))), onNotice: ([text, ...values]) => toast(t(text, ...values.map((value) => value === "Built-in" ? t(value) : value))) });
  const look = useMemo(() => lookOf(settings, prefs), [settings, prefs]);
  const extras = (group: { name: string; choices: Array<{ language: string }> }): Extra[] => !sameLanguage(group.choices[0]?.language, tracks.target) ? [] : [
    ...(tracks.canMatch ? [{ key: "match" as const, label: t(tracks.matching ? "Scanning…" : "Find Best Match"), badge: t("Auto"), detail: t("Auto-pick the best-synced subtitle"), chosen: tracks.matching }] : []),
    ...(tracks.aiReady ? [{ key: "ai" as const, label: t(group.name), badge: "AI", chosen: tracks.ai }] : [])];
  // The person's own language is always in the list when AI can make it.
  const groups = useMemo(() => tracks.aiReady && !tracks.groups.some((group) => sameLanguage(group.choices[0]?.language, tracks.target))
    ? [{ name: subtitleLanguageLabel(tracks.target), choices: [] }, ...tracks.groups] : tracks.groups, [tracks.aiReady, tracks.groups, tracks.target]);
  const extrasOf = (group: (typeof groups)[number]) => group.choices.length ? extras(group) : [{ key: "ai" as const, label: t(group.name), badge: "AI", chosen: tracks.ai }];
  const openMenu = () => {
    const language = tracks.ai ? 1 : tracks.chosen ? groups.findIndex((group) => group.choices.some((choice) => choice.key === tracks.chosen!.key)) + 1 : 0;
    const track = language && !tracks.ai ? extrasOf(groups[language - 1]).length + groups[language - 1].choices.findIndex((choice) => choice.key === tracks.chosen?.key) : 0;
    setMenu({ tab: 0, side: 0, language, track: Math.max(0, track), audio: Math.max(0, tracks.audio.findIndex((entry) => entry.id === tracks.audioId)) });
  };
  const menuKey = ({ key, repeat }: Press) => {
    if (!menu) return;
    const group = groups[menu.language - 1];
    const rows = group ? extrasOf(group).length + group.choices.length : 0;
    const close = () => { setMenu(null); show("buttons", 0); };
    if (key === "back") return close();
    if (menu.tab === 1) {
      if (key === "up") setMenu({ ...menu, audio: Math.max(0, menu.audio - 1) });
      if (key === "down") setMenu({ ...menu, audio: Math.min(tracks.audio.length - 1, menu.audio + 1) });
      if (key === "left" && !repeat) setMenu({ ...menu, tab: 0, side: 0 });
      if (key === "ok") { const track = tracks.audio[menu.audio]; if (track) tracks.pickAudio(track.id); close(); }
      return;
    }
    if (menu.side === 0) {
      if (key === "up" && menu.language > 0) setMenu({ ...menu, language: menu.language - 1, track: 0 });
      if (key === "down" && menu.language < groups.length) setMenu({ ...menu, language: menu.language + 1, track: 0 });
      if ((key === "right" || key === "ok") && group) setMenu({ ...menu, side: 1 });
      else if (key === "right" && !repeat) setMenu({ ...menu, tab: 1 });
      else if (key === "ok") { tracks.pick(null); close(); }
      return;
    }
    if (key === "up") setMenu({ ...menu, track: Math.max(0, menu.track - 1) });
    if (key === "down") setMenu({ ...menu, track: Math.min(rows - 1, menu.track + 1) });
    if (key === "left") setMenu({ ...menu, side: 0 });
    if (key === "right" && !repeat) setMenu({ ...menu, tab: 1 });
    if (key === "ok" && group) {
      const extra = extrasOf(group)[menu.track];
      if (extra?.key === "match") tracks.findMatch(); else if (extra) tracks.pickAi(); else tracks.pick(group.choices[menu.track - extrasOf(group).length] ?? null);
      close();
    }
  };
  const panelKey = ({ key }: Press) => {
    if (panel === null) return;
    if (key === "back") { setPanel(null); show("buttons", 1); return; }
    if (key === "up") setPanel(Math.max(0, panel - 1));
    if (key === "down") setPanel(Math.min(3, panel + 1));
    const way = key === "left" ? -1 : key === "right" ? 1 : 0;
    if (panel === 3) { if (key === "ok" || way) setSecondOpen(true); return; }
    if (!way) return;
    if (panel === 0) tracks.setOffset(tracks.offset + way * 100);
    if (panel === 1) writePrefs(profile, { subtitleSizePct: Math.max(50, Math.min(250, look.size + way * 10)) });
    if (panel === 2) writePrefs(profile, { subtitleVerticalPct: Math.max(1, Math.min(88, look.vertical + way)) });
  };

  // ── The error window ──
  const problem = session.failed ?? failure;
  const streamAddons = useMemo(() => addons.some((addon) => addon.enabled !== false && hasStreams(addon)) || Boolean(settings.homeServers?.some((server) => server.enabled)), [addons, settings.homeServers]);
  const setup = Boolean(session.failed) && !streamAddons;
  const nothing = /^No streams/.test(problem ?? "");
  const actions = useMemo<FailAction[]>(() => [
    ...(setup ? [] : [{ id: "retry", label: t("Retry"), icon: "refresh" as const }]), ...(setup || nothing ? [{ id: "addons", label: t("Manage add-ons") }] : []), { id: "back", label: t("Back") }
  ], [setup, nothing, t]);
  useEffect(() => { setFailAt(0); }, [problem]);
  const act = (id: string) => {
    if (id === "back") return leave();
    if (id === "addons") { leave(); closeDetails(); nav.aimSettings("addons"); setSection("settings"); return; }
    setFailure(null);
    tried.current = new Set();
    if (activeStream?.url) { void playStream({ ...activeStream, resumePositionSeconds: resumeAt.current }, { forceBrowser: true }); return; }
    if (!item) return leave();
    if (episode) void loadEpisodeStreams(item, episode.season, episode.episode); else void openDetails(item);
    startSession({ item, episode, seconds: session.seconds, auto: true, search: true });
  };

  const press = (id: string) => {
    setTouched((value) => value + 1);
    if (id === "subtitles") openMenu();
    if (id === "look") setPanel(0);
    if (id === "sources") { if (item && episode && !streams.length) void loadEpisodeStreams(item, episode.season, episode.episode); setSourcesOpen(true); }
    if (id === "back") jump(engine.currentTime - 10);
    if (id === "forward") jump(engine.currentTime + 10);
    if (id === "play") togglePlay();
    if (id === "next") void toNext();
    if (id === "aspect") {
      const [fit, name] = FITS[(FITS.findIndex(([value]) => value === prefs.aspect) + 1) % FITS.length];
      writePrefs(profile, { aspect: fit });
      engine.setFit(fit);
      setFitText(t(name));
    }
  };
  useEffect(() => { if (!fitText) return undefined; const timer = window.setTimeout(() => setFitText(""), 1500); return () => window.clearTimeout(timer); }, [fitText]);
  const pass = () => { if (!segment) return; jump(segment.endMs / 1000 + .5 - base); setSkipped(segment); };
  const skip = () => { if (!segment) return; pass(); setControls(false); };
  useEffect(() => {
    if (!segment || paused || seek?.browsing || (at + base) * 1000 < segment.startMs) return;
    if (isCreditsSegment(segment) ? prefs.autoSkipOutro && (isShow || !scene) : prefs.autoSkipIntro && /^(intro|op|mixed-op|recap)$/i.test(segment.type)) pass();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [segment, paused, seek?.browsing, at, scene, prefs.autoSkipIntro, prefs.autoSkipOutro]);

  useKeys((event) => {
    const { key, repeat } = event;
    if (problem) {
      if (key === "left") setFailAt((index) => Math.max(0, index - 1));
      if (key === "right") setFailAt((index) => Math.min(actions.length - 1, index + 1));
      if (key === "ok" && !repeat) act(actions[failAt]?.id ?? "back");
      if (key === "back") leave();
      return true;
    }
    if (key === "stop") { leave(); return true; }
    if (countdown !== null) {
      if (key === "left") setUpNextAt(0);
      if (key === "right") setUpNextAt(1);
      if (key === "ok" && upNextAt === 0) void toNext();
      if (key === "back" || key === "ok" && upNextAt === 1) leave();
      return true;
    }
    if (!started) { if (key === "back") leave(); return true; }
    if (key === "play") { commit(); void engine.play(); show(); return true; }
    if (key === "pause") { cancelSeek(); engine.pause(); show(); return true; }
    if (key === "playpause") { if (seekRef.current?.browsing) commit(); else togglePlay(); show(); return true; }
    if (key === "next") { if (isShow) void toNext(); return true; }
    if (key === "previous") { toPrevious(); return true; }
    if (menu) { menuKey(event); return true; }
    if (panel !== null) { panelKey(event); return true; }
    if (key === "ff" || key === "rw") { setControls(false); step(key === "ff" ? 1 : -1, repeat, true); return true; }
    if (seek?.browsing) {
      if (key === "left" || key === "right") step(key === "left" ? -1 : 1, repeat, seek.quick);
      else if (key === "ok") commit();
      else if (key === "back") cancelSeek();
      else if (key === "up" && !seek.quick) { cancelSeek(); setZone("buttons"); setButton(PLAY); }
      return true;
    }
    if (!controls) {
      if (key === "back") { if (seek) cancelSeek(); else leave(); }
      else if (skipOn && key === "ok") skip();
      else if (key === "left" || key === "right") step(key === "left" ? -1 : 1, repeat, true);
      else if (key === "ok") { if (seek) commit(); else { togglePlay(); show(); } }
      else { if (seek) cancelSeek(); show(key === "up" && skipShown ? "skip" : "buttons"); }
      return true;
    }
    setTouched((value) => value + 1);
    if (key === "back") { setControls(false); return true; }
    if (zone === "skip") { if (key === "ok") skip(); else if (key === "down") { setZone("buttons"); setButton(PLAY); } return true; }
    if (zone === "track") {
      if (key === "left" || key === "right") step(key === "left" ? -1 : 1, repeat, false);
      if (key === "up") { setZone("buttons"); setButton(PLAY); }
      if (key === "ok") commit();
      return true;
    }
    if (key === "left") setButton((index) => (index + buttons.length - 1) % buttons.length);
    if (key === "right") setButton((index) => (index + 1) % buttons.length);
    if (key === "down") setZone("track");
    if (key === "up" && skipShown) setZone("skip");
    if (key === "ok" && !repeat) press(buttons[button]?.id ?? "");
    return true;
  }, !sourcesOpen && !secondOpen, 20);

  // ── Words on the loading picture ──
  const [logo, setLogo] = useState<string | null>(null);
  const logoKey = item ? `${item.mediaType}:${showId}` : "";
  useEffect(() => { setLogo(null); if (!item || item.isHomeServer && !item.tmdbId) return undefined; let on = true; void getLogoUrl({ mediaType: item.mediaType, id: showId }).then((url) => { if (on) setLogo(url ?? null); }).catch(() => undefined); return () => { on = false; }; /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [logoKey]);
  const all = addons.filter((addon) => addon.enabled !== false && hasStreams(addon)).length;
  const answered = new Set(streams.map((stream) => stream.addonId)).size;
  const phase = notice || (activeStream?.url ? stalled || !length ? t("Loading video stream…") : t("Starting playback…")
    : changing || session.search ? !busy && !streams.length ? t("Preparing sources") : streams.length ? t("Found %1$d sources (%2$d/%3$d)", streams.length, Math.min(answered, all), all) : t("Searching %1$d/%2$d sources", Math.min(answered, all), all) : t("Preparing stream"));
  const share = activeStream?.url ? length ? .92 : .75 : session.search || changing ? .08 + .5 * (all ? Math.min(1, answered / all) : 0) : .62;
  const overview = usePlayerEpisodeMetadata(item, episode, priority, false);
  const metaText = episode ? `${t("Season %1$d", episode.season)} | ${t("Episode %1$d", episode.episode)}` : item?.year ? String(item.year) : "";
  const title = (isShow && item?.episodeTitle) || item?.title || "";
  const shownAt = seek && !seek.quick ? seek.to : at;
  const controlsShown = controls && started && !menu && !sourcesOpen && !problem && countdown === null;
  const source = activeStream ? [activeStream.addonName, activeStream.behaviorHints?.filename || activeStream.source].filter(Boolean).join(" • ") : "";
  const secondLanguage = prefs.secondLine ? subtitleLanguageLabel(prefs.secondLine) : t("Off");

  return <div className="player">
    {activeStream && item && <Tracking key={activeStream.url} engine={engine} stream={activeStream} item={item} episode={episode} next={next} />}
    {!started && <LoadingScreen backdrop={item?.backdrop ?? item?.image} logo={logo} progress={settings.showLoadingStats ? share : null} phase={phase} />}
    {started && !problem && <>
      {tracks.secondLines.length > 0 && <SubtitleText lines={tracks.secondLines} look={{ ...look, size: look.size * .85, color: "#ffcd3c", vertical: look.vertical + 5.6 * look.size / 100 * Math.max(1, tracks.lines.join("\n").split("\n").length) }} raised={controlsShown || Boolean(seek?.quick)} />}
      <SubtitleText lines={tracks.lines} look={look} raised={controlsShown || Boolean(seek?.quick)} />
      {stalled && !seek && !paused && <div className="player-wait"><BeatingLogo logo={logo} /></div>}
      <div className={`player-ui ${controlsShown ? "is-on" : ""}`}>
        <div className={`player-top ${paused ? "is-paused" : ""}`} />
        <div className="player-head">
          <TitleBlock logo={logo} title={title} meta={metaText} overview={overview ?? ""} stream={activeStream} paused={paused} />
          <ClockBlock left={length - at} />
        </div>
        <div className="player-bottom">
          {pictures && seek?.browsing && !seek.quick && <div className="player-strip"><Filmstrip at={seek.to + base} frames={pictures.at} /></div>}
          <Buttons buttons={buttons} on={zone === "buttons" ? button : -1} />
          <SeekBar at={shownAt + base} length={length + base} on={zone === "track"} />
        </div>
      </div>
      {seek?.quick && !controlsShown && <QuickSeek at={seek.to + base} length={length + base} strip={pictures && seek.browsing ? pictures.at : null} />}
      {skipShown && !menu && panel === null && <div className={`skip ${controlsShown ? "is-raised" : ""} ${skipOn ? "is-on" : ""}`}>{skipLabel}</div>}
      {fitText && <div className="aspect">{fitText}</div>}
      {tracks.translating && <div className="player-pill is-ai"><Icon name="autoAwesome" size={12} />{t("AI is translating the subtitles…")}</div>}
      {started && tracks.matching && <div className="player-pill is-match"><Spinner size={14} /><span>{t("Adjusting subtitles…")}</span></div>}
      {notice && <div className="player-pill">{notice}</div>}
      {menu && <TrackMenu menu={menu} groups={groups} extras={extrasOf as never} chosen={tracks.ai ? null : tracks.chosen} source={source} audio={tracks.audio} audioAt={tracks.audio.findIndex((entry) => entry.id === tracks.audioId)} />}
      {panel !== null && <LookPanel row={panel} delay={tracks.offset} size={look.size} vertical={look.vertical} second={secondLanguage} accent={accent} />}
      {countdown !== null && next && <UpNext show={item?.title ?? ""} episode={t("Episode %1$d", next.episodeNumber)} season={next.season} number={next.episodeNumber} image={item?.backdrop} seconds={countdown} on={upNextAt} />}
    </>}
    {problem && <Failure setup={setup} title={setup ? t("Add-on Setup Required") : t("Playback Error")} text={t(setup ? "Configure and install video add-ons in Settings to stream content" : problem)} actions={actions} on={failAt} />}
    {sourcesOpen && item && <Sources item={item} episode={episode} current={activeStream} onClose={() => { setSourcesOpen(false); show("buttons", 2); }} onPlay={(stream) => {
      setSourcesOpen(false);
      const seconds = engine.currentTime + base;
      void (async () => {
        let ready = stream;
        if (isTorrent(stream)) { try { ready = await throughTorrServer(stream, settings, prefs.torrents); } catch (error) { toast(t((error as Error).message)); return; } }
        rememberSource(item.mediaType, item.id, episode?.season, episode?.episode, stream);
        patchSession({ auto: false });
        void playStream({ ...ready, autoSelect: false, resumePositionSeconds: seconds }, { forceBrowser: true });
      })();
    }} />}
    {secondOpen && <Picker title={t("Subtitles in two languages")} level={30} value={prefs.secondLine} onClose={() => setSecondOpen(false)} onPick={(secondLine) => writePrefs(profile, { secondLine })}
      choices={[{ value: "", label: t("Off") }, ...tracks.languages.map(([name, language]) => ({ value: language, label: t(name) }))]} />}
  </div>;
}

const hasStreams = (addon: InstalledAddon) => addon.resources.some((resource) => (typeof resource === "string" ? resource : resource.name) === "stream");

/** Saves the position, tells Trakt and the like, and reports to the person's own media server. */
function Tracking({ engine, stream, item, episode, next }: { engine: Engine; stream: StreamSource; item: MediaItem; episode: Episode | null; next: (EpisodeInfo & { season: number }) | null }) {
  const { settings, addons, activeProfile, setToast } = useAppPick("settings", "addons", "activeProfile", "setToast");
  const video = useRef(engine as unknown as HTMLVideoElement);
  const saved = useRef(0);
  const no = useRef(false);
  const advance = useRef(async () => false);
  const nothing = useStable(() => undefined);
  useProgressTracking({ activeProfileId: activeProfile?.id ?? null, addons, canAdvance: false, item, lastSavedRef: saved, liveTv: false, nextDismissed: no, onAdvanceRef: advance, onToast: setToast, selectedEpisode: episode, setEnded: nothing, setNextCountdown: nothing, setShowControls: nothing, settings, stream, upNextShownRef: no, videoRef: video });
  // Without an account the position stays on this TV.
  const local = useStable(() => { if (!authClient.session && !item.isHomeServer) saveLocalProgress(activeProfile?.id ?? null, item, episode, engine.currentTime + (stream.playbackSession?.startOffset ?? 0), engine.duration + (stream.playbackSession?.startOffset ?? 0), next); });
  useEffect(() => { ["pause", "arvio-tracking-stop"].forEach((type) => engine.addEventListener(type, local)); return () => ["pause", "arvio-tracking-stop"].forEach((type) => engine.removeEventListener(type, local)); }, [engine, local]);
  const live = useRef(settings);
  live.current = settings;
  useEffect(() => {
    if (!stream.playbackSession) return undefined;
    const offset = stream.playbackSession.startOffset ?? 0;
    let position = offset, begun = false, over = false;
    const facts = () => ({ positionSeconds: position, durationSeconds: engine.duration + offset, paused: engine.paused });
    const report = (event: "start" | "progress" | "stop") => void reportHomeServerPlayback(stream, live.current, event, facts()).catch(() => undefined);
    const capture = () => { if (engine.readyState) position = engine.currentTime + offset; updateHomeServerPlaybackPosition(stream, facts()); };
    const playing = () => { capture(); begun = true; report("start"); };
    const paused = () => { capture(); if (begun) report("progress"); };
    const stop = () => { if (over) return; capture(); over = true; report("stop"); };
    const all: Array<[string, () => void]> = [["timeupdate", capture], ["playing", playing], ["pause", paused], ["ended", stop], ["arvio-playback-failed", stop]];
    all.forEach(([type, run]) => engine.addEventListener(type, run));
    const timer = window.setInterval(() => { capture(); if (begun && !engine.paused) report("progress"); }, 15_000);
    return () => { window.clearInterval(timer); all.forEach(([type, run]) => engine.removeEventListener(type, run)); stop(); };
  }, [engine, stream]);
  return null;
}
