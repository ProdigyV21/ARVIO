// Live TV (Android's LiveTvScreen.kt): the guide with its preview, the category menu over it, and
// the same player over the whole screen.
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { prefetchAddonChannel } from "@/lib/addonLiveStreams";
import { channelListName, withChannelInFolder, withChannelMoved, withChannelName, withFolderMoved, withFolderName, withNewFolder } from "@/lib/iptvChannelEdits";
import { moveFavoriteChannel, toggleFavoriteChannel, toggleGroupKey } from "@/lib/iptvFavorites";
import { guidePlaylistIdOf } from "@/lib/iptvGuideFixes";
import { replacePlaylistGroupOrder } from "@/lib/iptvGroups";
import { groupKey } from "@/lib/iptv";
import { useLanguage } from "@/lib/i18n";
import { peekStartupChannel, takeStartupChannel } from "@/lib/liveTvStartup";
import { nextShowOf, programmeReminder, programmeReminderId, withProgrammeReminder } from "@/lib/programmeReminders";
import { requestSettings } from "@/lib/sourceSetup";
import { loadStored, saveStored } from "@/lib/storage";
import { useAppPick } from "@/lib/store";
import type { IptvChannel, IptvChannelFolder, IptvProgram, MediaItem } from "@/lib/types";
import { PinPad } from "~/profiles/PinPad";
import { F, focusRoot, useKeys } from "~/ui/focus";
import { useAccent, useNow, useStable, useT } from "~/ui/kit";
import { useNav, nav, usePage } from "~/ui/nav";
import { toast } from "~/ui/Toast";
import { focusBar } from "~/ui/TopBar";
import { Categories, categoryLabel } from "./Categories";
import { findCategory, type Category } from "./category";
import { ChannelMenu, EditDialogs, FilmDialog, GuideFix, Notice, ProgrammeDialog, type Action, type Edit } from "./Dialogs";
import { usePrefs } from "~/data/prefs";
import { AccountBusy, NumberEntry, PlaybackNotice, SourceWarning, type NoticeText } from "./Notices";
import { Full, savedPicture, type Replay } from "./Full";
import { Guide, PAGE_LIFT, PAGE_TOP, PREVIEW } from "./Guide";
import { GuideState, type Content, type Selection } from "./guideState";
import { catchupUrls } from "./catchup";
import { useLivePlayer } from "./livePlayer";
import { canReplay, clockText, MINUTE } from "./model";
import { boxOf, CAPACITY, cellCount, channelTile, Multiview, withTile, type Tile } from "./Multiview";
import { LiveSearch } from "./Search";
import { Sports } from "./sports/Sports";
import { appendChannelDigit, DIGIT_COMMIT_MS, zapTarget } from "@/lib/liveZap";
import { setSportsFailover } from "@/lib/sportsPreferences";
import { stage, useStage } from "./stage";
import { useLive } from "./useLive";
import { findFilm, mayHaveFilm } from "./vodMatch";

const FULL = { x: 0, y: 0, width: 1920, height: 1080 };
/** The first seconds after a list came in, every channel may still get a guide. */
const GUIDE_PATIENCE_MS = 30_000;
/** A wish from another page that is older than this no longer counts. */
const REQUEST_MS = 120_000;
type Shown = { channel: IptvChannel; program: IptvProgram };
const groupStore = (profile: string) => `arvio.tv.live.group:${profile}`;
/** Kept while the app is open, like the screen state Android saves. */
const kept: { profile: string; provider: string; unlocked: Set<string>; states: Map<string, GuideState> } = { profile: "", provider: "all", unlocked: new Set(), states: new Map() };

export function LiveTv({ hidden }: { hidden: boolean }) {
  const t = useT();
  const language = useLanguage();
  const { activeChannel, activeStream, playChannel, playCatchup, closePlayer, activeProfile, openDetails, addons } = useAppPick("activeChannel", "activeStream", "playChannel", "playCatchup", "closePlayer", "activeProfile", "openDetails", "addons");
  const profile = activeProfile?.id ?? "local";
  if (kept.profile !== profile) Object.assign(kept, { profile, provider: "all", unlocked: new Set<string>(), states: new Map() });
  const { guideFilms } = usePrefs();
  const { bar, barFocused } = useNav();
  const [, go] = usePage();
  const { full, multi, from, wanted: request } = useStage();
  const now = useNow(30_000);
  const accent = useAccent();
  useEffect(() => { document.documentElement.style.setProperty("--accent", accent); }, [accent]);

  const [category, setCategory] = useState<string | null>(null);
  const [provider, setProvider] = useState(kept.provider);
  const [unlocked, setUnlocked] = useState(kept.unlocked);
  kept.provider = provider; kept.unlocked = unlocked;
  const hint = category ?? "all";
  const live = useLive(hint, provider, unlocked);
  const { settings, updateSettings, channels, shown, favorites, session } = live;

  // ── Which group and channel it opens on ──
  useEffect(() => {
    if (category !== null || (!channels.length && live.hasSources)) return;
    // Without a list of channels the games of a sports add-on are all there is.
    if (!live.hasSources && live.hasSports) { setCategory("sports"); return; }
    if (favorites.length) setCategory("fav");
    else if (settings.favoriteChannelIds.length && live.waiting) return;
    else {
      const last = loadStored<string>(groupStore(profile), "all");
      if (last !== "all" && !findCategory(live.tree, last) && live.waiting) return;
      setCategory(findCategory(live.tree, last) && last !== "sports" ? last : "all");
    }
  }, [category, channels.length, favorites.length, live.hasSources, live.hasSports, live.waiting, live.tree, settings.favoriteChannelIds.length, profile]);
  useEffect(() => {
    // The group went away: hidden, locked, or its list was removed.
    if (category && !live.waiting && channels.length && !findCategory(live.tree, category)) setCategory("all");
  }, [category, live.tree, live.waiting, channels.length]);
  useEffect(() => { if (category) saveStored(groupStore(profile), category); }, [category, profile]);

  /** The games take the place of the guide, and nothing plays beside them. */
  const sports = hint === "sports";
  const [sportsStart, setSportsStart] = useState(0);
  const [candidates, setCandidates] = useState<Tile[]>([]);

  // ── Playing ──
  const [replay, setReplay] = useState<(Replay & { startAt: number; others: string[] }) | null>(null);
  const tuned = replay && !activeChannel ? replay.channel : activeChannel;
  const playing = tuned ? live.index.get(tuned.id) ?? tuned : null;
  const tune = useStable((channel: IptvChannel, whole = false) => {
    setReplay(null);
    // The scores of a game are told again once something else plays.
    if (!backup.current?.channels.some(({ id }) => id === channel.id)) setSportsFailover(null, null);
    if (activeChannel?.id !== channel.id) void playChannel(channel);
    else if (player.status === "failed" || player.status === "busy") player.retry();
    if (whole) stage.set({ full: true });
  });
  // The archive opens on whole minutes; the player skips the seconds that are left.
  const watchProgramme = useStable((channel: IptvChannel, program: IptvProgram, at: number = 0) => {
    const offset = Math.floor(at / MINUTE) * MINUTE;
    const part = offset ? { ...program, startUtcMillis: program.startUtcMillis + offset } : program;
    setReplay({ channel, program, offset, startAt: (at - offset) / 1000, others: catchupUrls(settings, channel, part).slice(1) });
    playCatchup(channel, part);
    stage.set({ full: true });
  });
  /** The channels that take over when the playing one fails, for a game with channels of its own. */
  const backup = useRef<{ title: string; channels: IptvChannel[] } | null>(null);
  const play = useStable((title: string, list: IptvChannel[], whole = false) => { backup.current = { title, channels: list }; tune(list[0], whole); });

  // ── Multiview: the player shows the tile with the sound ──
  const [tiles, setTiles] = useState<{ list: Tile[]; audio: number }>({ list: [], audio: 0 });
  /** What played before multiview, and whether Back on the whole screen returns to it. */
  const beside = useRef<{ before: IptvChannel | null; back: boolean }>({ before: null, back: false });
  const hear = useStable((list: Tile[], audio: number) => {
    setTiles({ list, audio });
    const tile = list[audio];
    if (!tile) return;
    const start = (extra: IptvChannel[]) => { const all = [tile.channel, ...(tile.alternates ?? []), ...extra].filter(({ streamUrl, addonTv, stalker }) => streamUrl || addonTv || stalker); if (all.length) play(tile.title, all); };
    if (tile.channel.streamUrl || tile.channel.addonTv || tile.channel.stalker || !tile.resolve) start([]);
    else void tile.resolve().then(start);
  });
  const openMulti = useStable((list: Tile[], audio: number) => { if (!multi) beside.current = { before: replay ? null : activeChannel, back: false }; stage.set({ multi: true, full: false }); hear(list, audio); });
  const closeMulti = useStable(() => { stage.set({ multi: false }); const { before } = beside.current; if (before && !sports) tune(before); });
  const addToMulti = useStable((tile: Tile) => {
    const next = withTile(tiles.list, tile, playing && !replay ? channelTile(playing) : null);
    if (!next) toast(t(tile.key.startsWith("game:") ? "Multiview is full: this device can show %1$d games at once." : "Multiview is full: this device can show %1$d channels at once.", CAPACITY));
    const list = next ?? tiles.list;
    openMulti(list, Math.max(0, list.findIndex(({ key }) => key === tile.key)));
  });
  const started = useRef(false);
  useEffect(() => {
    if (hidden) { started.current = false; if (activeChannel || replay) closePlayer(); return; }
    if (stage.get().wanted) return;
    if (sports) {
      started.current = false;
      if (!full && !multi) { setSportsFailover(null, null); if (activeChannel || replay) { setReplay(null); closePlayer(); } }
      return;
    }
    if (started.current || !channels.length || category === null) return;
    if (activeChannel) { started.current = true; takeStartupChannel(); return; }
    const asked = peekStartupChannel();
    const wanted = (asked && live.index.get(asked)) || live.index.get(session.lastChannelId ?? "");
    if (!wanted && (asked || session.lastChannelId) && live.waiting) return;
    const first = wanted ?? favorites[0] ?? shown[0];
    if (!first) return;
    started.current = true;
    takeStartupChannel();
    tune(first, Boolean(asked && wanted));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [hidden, sports, full, multi, channels.length, category, live.waiting, shown.length, favorites.length, activeChannel, live.index]);
  // A reminder, or another page, wants a game or a programme: the first of its channels that is here.
  useEffect(() => {
    if (!request || hidden) return;
    const found = request.channelIds.map((id) => live.index.get(id)).filter((channel): channel is IptvChannel => Boolean(channel));
    if (!found.length && request.channelIds.length && (live.waiting || (live.hasSources && !channels.length)) && Date.now() - request.at < REQUEST_MS) return;
    stage.set({ wanted: null, multi: false, from: null });
    if (Date.now() - request.at > REQUEST_MS) return;
    if (!found.length) { stage.set({ full: false }); setCategory("sports"); setDrawer(null); return; }
    started.current = true;
    play(request.title, found, true);
    setSportsFailover(null, request.eventId.replace(/^sportsdb:/, ""));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [request, hidden, live.waiting, live.index, channels.length, now]);
  useEffect(() => () => { closePlayer(); setSportsFailover(null, null); stage.set({ full: false, multi: false, from: null }); }, []); // eslint-disable-line react-hooks/exhaustive-deps

  // The page and the menu bar move together, and the picture of the TV's player with them.
  const lifted = !bar && !barFocused;
  const offset = useRef(lifted ? PAGE_LIFT : 0);
  const [place, setPlace] = useState(offset.current);
  useEffect(() => {
    const target = lifted ? PAGE_LIFT : 0, start = offset.current;
    if (start === target) return undefined;
    const began = performance.now();
    let frame = 0, last = 0;
    const step = (at: number) => {
      const part = Math.min(1, (at - began) / 260), eased = 1 - (1 - part) ** 4;
      offset.current = part < 1 ? Math.round(start + (target - start) * eased) : target;
      // Every move of the TV's own picture costs a call into the system: about 20 a second is enough.
      if (part === 1 || at - last > 48) { last = at; setPlace(offset.current); }
      if (part < 1) frame = requestAnimationFrame(step);
    };
    frame = requestAnimationFrame(step);
    return () => cancelAnimationFrame(frame);
  }, [lifted]);
  const box = full ? FULL : multi ? boxOf(cellCount(tiles.list.length), tiles.audio) : { x: PREVIEW.left, y: PAGE_TOP + PREVIEW.top - place, width: PREVIEW.width, height: PREVIEW.height };
  const [picture, setPicture] = useState(savedPicture);
  const player = useLivePlayer(hidden ? null : activeStream, {
    box, fit: full ? picture : "fit", startAt: replay?.startAt, others: replay?.others, userAgent: settings.customUserAgent || undefined, xtreamOrigin: tuned ? live.xtreamOriginOf(tuned.id) : null,
    onEnded: () => { if (replay) tune(replay.channel); }
  });

  // ── The guide ──
  const listKey = `${live.provider}|${hint}`;
  const state = useMemo(() => { let found = kept.states.get(profile); if (!found) kept.states.set(profile, found = new GuideState(Date.now())); return found; }, [profile]);
  const listSince = useRef(Date.now());
  useEffect(() => { if (channels.length) listSince.current = Date.now(); }, [live.signature, channels.length > 0]); // eslint-disable-line react-hooks/exhaustive-deps
  const patient = now - listSince.current < GUIDE_PATIENCE_MS;
  const content = useMemo<Content>(() => ({
    channels: shown, listKey, now, guideOf: (id) => live.guide[id], favorites: live.favoriteIds, reminded: live.reminded, playingId: playing?.id ?? null,
    isLoading: (channel) => !live.guide[channel.id]?.now && !live.settled.has(channel.id) && patient && Boolean(channel.tvgId || channel.name)
  }), [shown, listKey, now, live.guide, live.favoriteIds, live.reminded, live.settled, playing?.id, patient]);
  const asking = useRef(0);
  const askGuide = useStable(() => { live.want(shown.slice(Math.max(0, state.top - 4), state.top + state.fullRows + 10)); });
  const askSoon = useCallback(() => { window.clearTimeout(asking.current); asking.current = window.setTimeout(askGuide, 140); }, [askGuide]);
  useEffect(() => { askGuide(); }, [shown, askGuide, now, live.settled.size === 0]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => () => window.clearTimeout(asking.current), []);
  useEffect(() => { if (playing) live.want([playing]); }, [playing?.id, now]); // eslint-disable-line react-hooks/exhaustive-deps

  // An add-on needs seconds to hand out a stream: it is asked once the cursor rests on a channel.
  const resting = useRef(0);
  const onSelection = useStable((selection: Selection) => {
    askSoon();
    window.clearTimeout(resting.current);
    if (selection.channel.addonTv) resting.current = window.setTimeout(() => prefetchAddonChannel(selection.channel, addons), 600);
  });
  useEffect(() => () => window.clearTimeout(resting.current), []);

  // ── Windows ──
  const [drawer, setDrawer] = useState<"left" | "back" | null>(null);
  const [menu, setMenu] = useState<IptvChannel | null>(null);
  const [edit, setEdit] = useState<Edit | null>(null);
  const [fixing, setFixing] = useState<IptvChannel | null>(null);
  const [programme, setProgramme] = useState<Shown | null>(null);
  const [film, setFilm] = useState<(Shown & { item: MediaItem }) | null>(null);
  const [searching, setSearching] = useState(false);
  const [notice, setNotice] = useState(false);
  const [pin, setPin] = useState<{ entry: Category; open: boolean } | null>(null);
  const lookup = useRef(0);
  const cancelLookup = () => { lookup.current++; };

  const remind = useStable((channel: IptvChannel, program: IptvProgram) => {
    const reminder = programmeReminder([channel.id], program);
    if (!reminder) return;
    const on = !live.reminded.has(programmeReminderId(channel.id, program));
    live.updateReminders((list) => withProgrammeReminder(list, reminder, on));
    toast(on ? t("Reminder set for %1$s", clockText(program.startUtcMillis)) : t("Reminder removed"));
  });
  const select = useStable((selection: Selection) => {
    const { channel, program } = selection;
    cancelLookup();
    if (selection.live) {
      const same = playing?.id === channel.id && !replay;
      if (!same || !program || !guideFilms || !mayHaveFilm(channel)) return tune(channel, true);
      const id = lookup.current;
      void findFilm(program, language).then((item) => {
        if (id !== lookup.current) return;
        if (item && program.endUtcMillis > Date.now()) setFilm({ channel, program, item }); else tune(channel, true);
      });
      return undefined;
    }
    if (!program) return undefined;
    if (program.startUtcMillis <= Date.now()) return watchProgramme(channel, program);
    return remind(channel, program);
  });

  const changeFolders = (change: (folders: IptvChannelFolder[]) => IptvChannelFolder[]) => updateSettings({ iptvChannelFolders: change(live.folders) });
  const folderId = hint.startsWith("folder:") ? hint.slice(7) : null;
  const channelActions = (channel: IptvChannel): Action[] => {
    const guide = live.guide[channel.id], current = guide?.now && guide.now.endUtcMillis > Date.now() ? guide.now : undefined, next = nextShowOf(guide);
    const favorite = live.favoriteIds.has(channel.id), list = shown;
    return [
      ...(current && canReplay(channel, current, Date.now()) ? [{ label: "Watch from the start", icon: "replay" as const, run: () => watchProgramme(channel, current) }] : []),
      ...(next ? [{ label: "Next show · Remind me", icon: "notificationsO" as const, run: () => setProgramme({ channel, program: next }) }] : []),
      ...(favorite ? [
        { label: "Move up", icon: "keyUp" as const, run: () => updateSettings({ favoriteChannelIds: moveFavoriteChannel(settings.favoriteChannelIds, channel.id, -1, live.index) }) },
        { label: "Move down", icon: "keyDown" as const, run: () => updateSettings({ favoriteChannelIds: moveFavoriteChannel(settings.favoriteChannelIds, channel.id, 1, live.index) }) }] : []),
      { label: favorite ? "Remove from favorites" : "Add to favorites", icon: favorite ? "starBorder" as const : "star" as const, run: () => updateSettings({ favoriteChannelIds: toggleFavoriteChannel(settings.favoriteChannelIds, channel.id, live.index) }) },
      { label: "Watch in multiview", icon: "gridView", run: () => addToMulti(channelTile(channel)) },
      ...(folderId ? [
        { label: "Move up in folder", icon: "keyUp" as const, run: () => changeFolders((all) => withChannelMoved(all, folderId, channel, -1, list)) },
        { label: "Move down in folder", icon: "keyDown" as const, run: () => changeFolders((all) => withChannelMoved(all, folderId, channel, 1, list)) },
        { label: "Remove from folder", icon: "removeCircleO" as const, run: () => changeFolders((all) => withChannelInFolder(all, folderId, channel, false)) }] : []),
      { label: "Folders", icon: "folder", run: () => setEdit({ kind: "folders", channel }) },
      { label: "Rename channel", icon: "edit", run: () => setEdit({ kind: "rename", channel }) },
      ...(channel.name !== channelListName(channel) ? [{ label: "Restore original name", icon: "replay" as const, run: () => rename(channel, "") }] : []),
      { label: "Fix guide", icon: "schedule", run: () => setFixing(channel) },
      ...(channel.group?.trim() && !folderId ? [{ label: "Hide group", icon: "visibilityOff" as const, run: () => updateSettings({ hiddenGroupIds: toggleGroupKey(settings.hiddenGroupIds, groupKey(channel)) }) }] : [])
    ];
  };
  const rename = (channel: IptvChannel, name: string) => updateSettings({ iptvChannelNames: withChannelName(settings.iptvChannelNames, channel, name) });

  const openDrawer = (by: "left" | "back") => { cancelLookup(); setDrawer(by); };
  const enterGroup = (id: string, keepOpen = false) => { setCategory(id); if (id === "sports") setSportsStart((count) => count + 1); if (!keepOpen) setDrawer(null); };
  const lockKeys = settings.lockedIptvGroupIds ?? [];
  const setLocked = (key: string) => {
    updateSettings({ lockedIptvGroupIds: toggleGroupKey(lockKeys, key) });
    setUnlocked((current) => { const next = new Set(current); next.delete(key); return next; });
  };
  const moveGroup = (entry: Category, to: "top" | "up" | "down") => {
    const keys = live.tree.groups.filter((group) => group.source === entry.source).map((group) => group.group!);
    const at = keys.indexOf(entry.group!), goal = to === "top" ? 0 : Math.max(0, Math.min(keys.length - 1, at + (to === "up" ? -1 : 1)));
    keys.splice(goal, 0, keys.splice(at, 1)[0]);
    updateSettings({ groupOrder: replacePlaylistGroupOrder(settings.groupOrder, keys) });
  };

  // ── The whole screen ──
  const [poke, setPoke] = useState(0);
  const zap = useStable((delta: 1 | -1) => {
    const list = shown.length ? shown : channels, next = zapTarget(list, playing?.id, delta);
    if (next) tune(next);
    return Boolean(next);
  });
  const trail = useRef<{ now: IptvChannel | null; before: IptvChannel | null }>({ now: null, before: null });
  useEffect(() => { if (activeChannel && trail.current.now?.id !== activeChannel.id) trail.current = { now: activeChannel, before: trail.current.now }; }, [activeChannel]);

  // A number typed on the remote: the open folder's own numbers first, else the provider's.
  const [typed, setTyped] = useState("");
  const typing = useRef({ at: 0, timer: 0 });
  const found = useMemo(() => {
    if (!typed) return [];
    const own = folderId ? shown.filter((channel) => (channel.number ?? "").startsWith(typed)).map((channel) => ({ channel, number: channel.number! })) : [];
    return own.length ? own : channels.filter((channel) => live.numbers.get(channel.id)!.startsWith(typed)).map((channel) => ({ channel, number: live.numbers.get(channel.id)! }));
  }, [typed, folderId, shown, channels, live.numbers]);
  const exact = found.find(({ number }) => number === typed)?.channel;
  const typeDigit = (digit: number) => { const at = Date.now(); setTyped(appendChannelDigit(typed, digit, typing.current.at, at)); typing.current.at = at; };
  const commitTyped = useStable(() => {
    const goal = exact ?? (found.length === 1 ? found[0].channel : undefined);
    setTyped("");
    if (!goal) return;
    tune(goal, sports);
    if (full) setPoke((value) => value + 1); else state.jumpTo(goal.id);
  });
  useEffect(() => {
    if (!typed) return undefined;
    if (exact && found.length === 1) { commitTyped(); return undefined; }
    typing.current.timer = window.setTimeout(commitTyped, DIGIT_COMMIT_MS);
    return () => window.clearTimeout(typing.current.timer);
  }, [typed]); // eslint-disable-line react-hooks/exhaustive-deps

  // ── What the player has to say ──
  const [busyGone, setBusyGone] = useState(false);
  const [text, setText] = useState<NoticeText | null>(null);
  const { status, reconnecting, failure } = player;
  const tried = useRef<{ key: string; ids: Set<string> }>({ key: "", ids: new Set() });
  useEffect(() => {
    if (status !== "busy") setBusyGone(false);
    if (status === "busy" && busyGone) { setText({ tone: "warning", title: t("This account is full"), detail: t("Press OK to try again.") }); return undefined; }
    if (!playing || !activeStream || status === "playing" || status === "busy") { setText(null); return undefined; }
    if (status === "loading") {
      setText(reconnecting ? { tone: "warning", title: t("Retrying source"), detail: t(failure || "The source did not start") }
        : { tone: "info", title: t(replay && replay.offset ? "Seeking catch-up" : "Starting live stream"), detail: playing.name });
      return undefined;
    }
    // Failed for good: another copy of the channel takes over, each of them once.
    const own = backup.current?.channels.some(({ id }) => id === playing.id) ? backup.current : null;
    const copies = replay ? [] : own ? own.channels : live.copiesOf(playing);
    if (!tried.current.ids.has(playing.id)) tried.current = { key: own?.title ?? playing.name, ids: new Set() };
    tried.current.ids.add(playing.id);
    const next = tried.current.ids.size <= 8 ? copies.find((copy) => !tried.current.ids.has(copy.id)) : undefined;
    if (!next) { setText({ tone: "error", title: t(replay ? "Catch-up unavailable" : "Playback failed"), detail: t(failure || "Provider did not return a playable stream.") }); return undefined; }
    setText({ tone: "warning", title: t("Channel failed. Trying %1$s…", next.name), detail: tried.current.key });
    const timer = window.setTimeout(() => { tried.current.ids.add(next.id); tune(next); }, 1500);
    return () => window.clearTimeout(timer);
  }, [status, reconnecting, failure, playing?.id, replay, activeStream, busyGone]); // eslint-disable-line react-hooks/exhaustive-deps

  const exit = useStable(() => {
    if (beside.current.back && tiles.list.length) { beside.current.back = false; stage.set({ full: false, multi: true }); hear(tiles.list, tiles.audio); return; }
    if (from === "home") { stage.set({ full: false, from: null }); go("home"); return; }
    stage.set({ full: false });
    if (playing) state.jumpTo(playing.id);
  });
  const empty = !live.hasSources && !channels.length && !live.hasSports;
  const accountBusy = status === "busy" && !busyGone && !hidden;
  const windowOpen = Boolean(accountBusy || menu || edit || fixing || programme || film || searching || notice || pin);
  useKeys((press) => {
    if (focusRoot() !== document.body) return false;
    if (press.key === "digit" && !drawer && !multi && !barFocused) { typeDigit(press.digit ?? 0); return true; }
    if (full || multi || barFocused) return false;
    if (press.key === "backLong" && playing) { stage.set({ full: true }); return true; }
    if (press.key !== "back" || empty) return false;
    if (drawer === "left") { setDrawer(null); return true; }
    nav.showBar();
    if (drawer === "back") { setDrawer(null); go("home"); return true; }
    openDrawer("back");
    return true;
  }, !hidden, 0);

  const title = useMemo(() => { const entry = findCategory(live.tree, hint); return entry ? categoryLabel(entry, t) : t("All Channels"); }, [live.tree, hint, t]);
  const sourceName = (id: string) => live.sources.find((source) => source.id === id)?.name ?? settings.iptvPlaylists.find((source) => source.id === id)?.name;

  if (empty && !live.loading) return <div className="page live-empty" style={hidden ? { visibility: "hidden" } : undefined}>
    <p>{t("No IPTV playlist configured.")}</p>
    <F className="live-empty-button" auto={!hidden && !barFocused} onKey={(press) => { if (press.key !== "up") return false; focusBar(); return true; }} onOk={() => { requestSettings("tv"); nav.aimSettings("tv"); go("settings"); }}>{t("Open settings")}</F>
  </div>;
  return (
    <div className={`page live ${full ? "is-full" : ""} ${multi ? "is-multi" : ""}`} style={hidden ? { visibility: "hidden" } : undefined}>
      <div className={`live-page ${lifted ? "is-lifted" : ""}`}>
        {sports ? <Sports live={live} now={now} awake={!hidden && !full} active={!hidden && !full && !multi && !drawer} covered={windowOpen} lifted={lifted} multi={multi} startSignal={sportsStart} actions={{
          play: (title, list) => play(title, list, true), addToMultiview: addToMulti, onCandidates: setCandidates, onOpenCategories: () => openDrawer("left"), onExitUp: () => { nav.showBar(); focusBar(); },
          openMultiview: () => { if (tiles.list.length) openMulti(tiles.list, tiles.audio); else openMulti([], 0); }
        }} /> : <Guide state={state} content={content} title={title} selectedId={playing?.id ?? null} active={!hidden && !full && !multi && !drawer} covered={windowOpen} rowCount={settings.guideRowCount || undefined} lifted={lifted}
          player={player} playing={playing} waiting={live.waiting}
          actions={{
            onSelection, onSelect: select, onMenu: (channel) => { cancelLookup(); setMenu(channel); }, onOpenCategories: () => openDrawer("left"),
            onExitUp: () => { nav.showBar(); focusBar(); },
            onKeyMoved: (key, row) => { cancelLookup(); if (key === "down") nav.hideBar(); else if (row === 0) nav.showBar(); }
          }} />}
      </div>
      <Categories open={!hidden && !full && !multi && drawer !== null} lifted={lifted} tree={live.tree} selected={hint} sources={live.sources} provider={live.provider} locked={live.locked} actions={{
        onSelect: (entry, keepOpen) => { if (entry.group && live.locked.has(entry.group)) setPin({ entry, open: true }); else enterGroup(entry.id, keepOpen); },
        onLeave: () => setDrawer(null),
        onSearch: () => setSearching(true),
        onProvider: (id) => { setProvider(id); setCategory("all"); },
        onFolder: (id) => setEdit({ kind: "folder", id }),
        onMove: moveGroup,
        onHide: (entry) => updateSettings({ hiddenGroupIds: toggleGroupKey(settings.hiddenGroupIds, entry.group!) }),
        onLock: (entry) => { if (!activeProfile?.pin) setNotice(true); else if (lockKeys.includes(entry.group!)) setPin({ entry, open: false }); else setLocked(entry.group!); }
      }} />
      {full && !hidden && playing && <Full live={live} player={player} playing={playing} replay={replay} category={hint} title={title} picture={picture} covered={windowOpen} poke={poke} actions={{
        zap, tune, exit, picture: setPicture, replayAt: watchProgramme, onCategory: setCategory, toLive: () => { if (replay) tune(replay.channel); },
        previous: () => { const { before } = trail.current; if (!before) return false; tune(live.index.get(before.id) ?? before); return true; },
        info: (channel, program) => setProgramme({ channel, program }), onAir: (channel, program) => select({ channel, program, live: true, loading: false })
      }} />}
      {full && !hidden && !playing && <F className="live-full" auto onKey={(press) => { if (press.key === "back") exit(); return true; }} />}
      {!hidden && <NumberEntry typed={typed} matches={found.length} exact={exact?.name} low={!full && !lifted} />}
      {!hidden && !multi && live.hasSources && <SourceWarning lifted={lifted || full} />}
      {!hidden && !multi && text && <PlaybackNotice text={text} full={full} />}
      {accountBusy && <AccountBusy usage={player.usage} onRetry={() => player.retry()} onPlay={() => player.retry(true)} onClose={() => setBusyGone(true)} />}

      {multi && !hidden && !full && <Multiview tiles={tiles.list} audio={tiles.audio} status={player.status} candidates={candidates} catalog={sports ? null : { channels, favorites, group: shown, nowTitle: (id) => { const guide = live.guide[id]; return guide?.now && guide.now.endUtcMillis > Date.now() ? guide.now.title : undefined; } }}
        onAudio={(audio) => hear(tiles.list, audio)} onTiles={(list, audio) => { if (list.length) hear(list, audio); else { setTiles({ list: [], audio: 0 }); closeMulti(); } }}
        onFullscreen={(tile) => { beside.current.back = true; const index = tiles.list.indexOf(tile); if (index !== tiles.audio) hear(tiles.list, index); stage.set({ multi: false, full: true }); }} onClose={closeMulti} />}

      {menu && <ChannelMenu title={menu.name} actions={channelActions(menu)} onClose={() => setMenu(null)} />}
      {edit && <EditDialogs key={edit.kind} edit={edit} folders={live.folders} onOpen={setEdit} rename={rename} change={{
        toggle: (id, channel, inside) => changeFolders((all) => withChannelInFolder(all, id, channel, inside)),
        create: (name, channel) => changeFolders((all) => withNewFolder(all, crypto.randomUUID?.() ?? `f${Date.now()}`, name, channel)),
        rename: (id, name) => changeFolders((all) => withFolderName(all, id, name)),
        move: (id, by) => changeFolders((all) => withFolderMoved(all, id, by)),
        numbers: (id, own) => changeFolders((all) => all.map((folder) => folder.id === id ? { ...folder, listNumbers: own } : folder)),
        remove: (id) => changeFolders((all) => all.filter((folder) => folder.id !== id))
      }} />}
      {fixing && <GuideFix channel={fixing} channels={live.named} guide={live.guide} fixes={{ sources: settings.iptvGuideSources ?? {}, offsets: settings.iptvGuideOffsets ?? {} }} sourceName={sourceName} onClose={() => setFixing(null)}
        onPick={(id) => { const next = { ...settings.iptvGuideSources }; if (id) next[fixing.id] = id; else delete next[fixing.id]; updateSettings({ iptvGuideSources: next }); setFixing(null); }}
        onOffset={(playlist, minutes) => { const next = { ...settings.iptvGuideOffsets }; if (minutes) next[playlist] = minutes; else delete next[playlist]; updateSettings({ iptvGuideOffsets: next }); }} />}
      {programme && <ProgrammeDialog {...programme} now={now} reminded={live.reminded.has(programmeReminderId(programme.channel.id, programme.program))} onRemind={() => remind(programme.channel, programme.program)} onWatch={() => tune(programme.channel, true)} onClose={() => setProgramme(null)} />}
      {film && <FilmDialog {...film} onWatch={() => tune(film.channel, true)} onFilm={() => void openDetails(film.item)} onClose={() => setFilm(null)} />}
      {searching && <LiveSearch channels={channels} guide={live.guide} onClose={() => setSearching(false)} onPick={(channel) => { setSearching(false); setCategory(`grp:${groupKey(channel)}`); setDrawer(null); tune(channel); state.jumpTo(channel.id); }} />}
      {notice && <Notice title={t("Profile PIN required")} text={t("Set a PIN on this profile before locking TV groups.")} onClose={() => setNotice(false)} />}
      {pin && <PinPad title={t("Enter PIN to open this group")} storedPin={activeProfile?.pin ?? undefined} onClose={() => setPin(null)} onPin={() => {
        const { entry, open } = pin;
        setPin(null);
        if (open) { setUnlocked((current) => new Set([...Array.from(current), entry.group!])); enterGroup(entry.id); } else setLocked(entry.group!);
      }} />}
    </div>
  );
}
