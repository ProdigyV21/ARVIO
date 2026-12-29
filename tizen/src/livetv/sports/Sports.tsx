// The Sports page (Android's SportsBoardPage.kt): filters, games in rows, and what OK does on a game.
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import { useLanguage } from "@/lib/i18n";
import { channelMemoryKeys, isNetworkEvent } from "@/lib/sportsExtras";
import { isReminded, localDayStart, SPORTS_DAY_OFFSETS, withReminder } from "@/lib/sportsFollows";
import { setSportsFailover } from "@/lib/sportsPreferences";
import { addonEventIsLive, resolveSportsAddon, type SportsAddonEvent, type SportsAddonStream } from "@/lib/sportsAddons";
import { loadStored, saveStored } from "@/lib/storage";
import type { IptvChannel } from "@/lib/types";
import { isOnAir } from "~/shims/sportsGuide";
import { F, focusElement, Overlay } from "~/ui/focus";
import { Icon, timeText, useClockFormat, useStable, useT, type T } from "~/ui/kit";
import { nav } from "~/ui/nav";
import { toast } from "~/ui/Toast";
import { PAGE_LIFT, PAGE_TOP } from "../Guide";
import type { Tile } from "../Multiview";
import type { Live } from "../useLive";
import { Board } from "./board";
import { BoardState, PILL_DAY, type Content, type Pill } from "./boardState";
import { Game as GameWindow } from "./Game";
import { canOpen, canRemind, cardOf, distinctKeys, gameChannels, isPlayable, ROW_DAY_LIVE, ROW_LIVE, rowsOf, sportsWithGames, sportTitle, steadyRows, timeLabels, titleOf, viewKey, type Game, type GameRow, type View } from "./hub";
import { TeamPages } from "./Teams";
import { useSports } from "./useSports";

/** Kept while the app is open: a game that plays takes the page away, and it comes back as it was. */
const kept: { profile: string; view: View; board: BoardState } = { profile: "", view: { filter: "all", day: null }, board: new BoardState() };
const VISITS = "arvio.tv.sports.hint", MAX_VISITS = 6;

export function streamChannel(source: SportsAddonEvent, stream: SportsAddonStream): IptvChannel {
  return { id: `sports-addon:${source.key}`, name: source.title, group: source.addonName, logo: source.artwork, streamUrl: stream.url, requestHeaders: stream.headers };
}

export interface SportsActions {
  /** Plays the first channel over the whole screen; the others take over when it fails. */
  play: (title: string, channels: IptvChannel[]) => void;
  addToMultiview: (tile: Tile) => void; openMultiview: () => void; onCandidates: (tiles: Tile[]) => void;
  onOpenCategories: () => void; onExitUp: () => void;
}

export function dayName(offset: number | null, now: number, language: string, t: T): string {
  if (offset === null) return t("Overview");
  if (offset === 0) return t("Today");
  if (offset === 1) return t("Tomorrow");
  if (offset === -1) return t("Yesterday");
  return dateText(localDayStart(now, offset), language);
}
/** "Sat 2 Jan" */
export function dateText(at: number, language: string): string {
  return ["weekday", "day", "month"].map((part) => new Intl.DateTimeFormat(language, { [part]: part === "day" ? "numeric" : "short" }).format(at).replace(/\.$/, "")).join(" ");
}

export function Sports({ live, now, awake, active, covered, lifted, multi, startSignal, actions }: {
  live: Live; now: number; /** On screen, or behind multiview: keeps reading. */ awake: boolean; active: boolean; covered: boolean; lifted: boolean; multi: boolean; /** Changes when Sports was chosen in the menu. */ startSignal: number; actions: SportsActions;
}) {
  const t = useT();
  const language = useLanguage(), clock = useClockFormat();
  const profile = live.profileId ?? "local";
  if (kept.profile !== profile) Object.assign(kept, { profile, view: { filter: "all", day: null }, board: new BoardState() });
  const state = kept.board;
  const [view, setView] = useState(kept.view);
  kept.view = view;
  const sports = useSports(live, awake, view.day, now);
  const { events, networks, fixtures, prefs } = sports, { follows, reminders, channelMemory } = prefs;

  // ── What is on the page ──
  // The schedule comes before the guide: until someone moves, the games go straight to their own place.
  const steady = useRef<{ view: string; rows: GameRow[] }>({ view: "", rows: [] });
  const rows = useMemo(() => {
    const next = rowsOf(view, events, networks, fixtures, follows, now, t), key = viewKey(view);
    const shown = steady.current.view === key && state.moved ? steadyRows(steady.current.rows, next) : next;
    steady.current = { view: key, rows: shown };
    return shown;
  }, [view, events, networks, fixtures, follows, now, t]);
  const waiting = !rows.length && (sports.searching || sports.dayBusy), browsing = view.day !== null || view.filter !== "all";
  const times = useMemo(() => timeLabels(now, (at) => timeText(at, clock), language, t), [now, clock, language, t]);
  const games = useRef(new Map<string, Game>());
  const cards = useMemo(() => {
    const byKey = new Map<string, Game>();
    const list = rows.map((row) => {
      const keys = distinctKeys(row.events);
      return { id: row.id, title: row.title, count: row.total, big: row.id === ROW_LIVE || row.id === ROW_DAY_LIVE, cards: row.events.map((event, index) => {
        const key = `${row.id}|${keys[index]}`;
        byKey.set(key, event);
        return cardOf(event, key, row.title, now, times(event), isReminded(reminders, event.id));
      }) };
    });
    games.current = byKey;
    return list;
  }, [rows, now, times, reminders]);
  const sportPills = useMemo(() => sportsWithGames(view, events, fixtures, now), [view, events, fixtures, now]).join("|");
  const teams = follows.some(({ kind }) => kind === "team"), again = !rows.length && !waiting && !browsing;
  const pills = useMemo<Pill[]>(() => {
    const some = (id: string, label: string, dot?: boolean): Pill => ({ key: id, label, dot, selected: view.filter === id });
    return [
      { key: PILL_DAY, label: `${dayName(view.day, now, language, t)} ▾`, selected: view.day !== null },
      some("all", t("All sports")), some("live", t("Live now"), true), some("mine", t("Your teams")),
      ...(sportPills ? sportPills.split("|").map((id) => some(id, t(sportTitle(id)))) : []),
      ...(again ? [{ key: "tool-retry", label: t("Retry"), tool: true }] : []),
      ...(teams ? [{ key: "tool-teams", label: t("Team pages"), tool: true }] : []),
      { key: "tool-multiview", label: t("Multiview"), tool: true }
    ];
  }, [view, sportPills, teams, again, t, language, new Date(now).getDate()]); // eslint-disable-line react-hooks/exhaustive-deps
  const content = useMemo<Content>(() => ({ view: viewKey(view), pills, rows: cards, loading: waiting }), [view, pills, cards, waiting]);

  // ── The drawing ──
  const own = useRef<HTMLDivElement>(null), canvas = useRef<HTMLDivElement>(null), board = useRef<Board | null>(null);
  const [onGame, setOnGame] = useState(false);
  useLayoutEffect(() => { const drawn = new Board(canvas.current!, state); board.current = drawn; return () => { drawn.destroy(); board.current = null; }; }, [state]);
  const height = 1080 - PAGE_TOP + (lifted ? PAGE_LIFT : 0);
  useLayoutEffect(() => { board.current!.layout(height); }, [height, state]);
  useLayoutEffect(() => { state.update(content); setOnGame(Boolean(state.card())); }, [state, content]);
  const begun = useRef(startSignal);
  useLayoutEffect(() => { if (begun.current !== startSignal) { begun.current = startSignal; state.startOver(); } }, [startSignal, state]);
  const [focused, setFocused] = useState(false);
  const [day, setDay] = useState(false), [pages, setPages] = useState(false), [selected, setSelected] = useState<{ game: Game } | null>(null);
  const windowOpen = covered || day || pages || Boolean(selected);
  useEffect(() => { board.current!.setActive(active && (focused || windowOpen)); }, [active, focused, windowOpen, state]);
  const opened = useRef(false);
  useEffect(() => { if (active && !windowOpen && (!opened.current || !nav.get().barFocused)) { opened.current = true; focusElement(own.current); } }, [active, windowOpen]);

  // ── What OK does ──
  const latest = (game: Game) => events.find(({ id }) => id === game.id) ?? rows.reduce<Game | undefined>((found, row) => found ?? row.events.find(({ id }) => id === game.id), undefined);
  const resolve = useStable(async (source: SportsAddonEvent) => resolveSportsAddon(source, sports.addons, new AbortController().signal));
  const play = useStable((game: Game, list: IptvChannel[]) => {
    actions.play(titleOf(game), list);
    setSportsFailover(null, game.id);
    if (!list[0].id.startsWith("sports-addon:")) prefs.rememberChannel(channelMemoryKeys(game), list[0].id);
  });
  /** The channels of the first add-on that has something to play. */
  const addonChannels = useStable(async (game: Game): Promise<IptvChannel[]> => {
    const all = game.addonSources ?? [], begunNow = all.filter((source) => addonEventIsLive(source, Date.now()) || source.startsAt === undefined || source.startsAt <= Date.now());
    for (const source of begunNow.length ? begunNow : all) {
      const stream = (await resolve(source).catch(() => [])).find(isPlayable);
      if (stream) return [streamChannel(source, stream)];
    }
    return [];
  });
  const looking = useRef(0);
  const openGame = useStable((game: Game) => {
    const at = Date.now(), sources = gameChannels(game, channelMemory, at);
    if (canOpen(game, at) && sources.length) return play(game, sources);
    if (canOpen(game, at) && game.addonSources?.length) {
      const turn = ++looking.current;
      void addonChannels(game).then((list) => { if (turn !== looking.current) return; if (list.length) play(game, list); else setSelected({ game }); });
      return undefined;
    }
    if (!canRemind(game, at)) return setSelected({ game });
    const on = !isReminded(reminders, game.id);
    remind(game, on);
    const start = game.programme.startUtcMillis, ahead = Math.round((localDayStart(start, 0) - localDayStart(at, 0)) / 86_400_000);
    toast(on ? t("Reminder set for %1$s", `${dayName(ahead, at, language, t)} ${timeText(start, clock)}`) : t("Reminder removed"));
    return undefined;
  });
  const remind = (game: Game, on: boolean) => prefs.updateReminders((list) => withReminder(list, game, on));
  const tileOf = (game: Game): Tile | null => {
    const [first, ...alternates] = gameChannels(game, channelMemory, Date.now());
    const source = game.addonSources?.[0];
    if (!first && !source) return null;
    return { key: `game:${game.id}`, title: titleOf(game), channel: first ?? { id: `sports-addon:${source!.key}`, name: titleOf(game), group: source!.addonName, logo: game.artwork, streamUrl: "" }, alternates: alternates.slice(0, 7), subtitle: first?.name ?? source!.addonName, resolve: source ? () => addonChannels(game) : undefined };
  };
  useEffect(() => { if (multi) actions.onCandidates(events.filter((game) => !isNetworkEvent(game) && isOnAir(game, now)).map(tileOf).filter((tile): tile is Tile => Boolean(tile))); }, [multi, events, now]); // eslint-disable-line react-hooks/exhaustive-deps
  const pickPill = (key: string) => {
    if (key === PILL_DAY) setDay(true);
    else if (key === "tool-retry") sports.retry();
    else if (key === "tool-teams") setPages(true);
    else if (key === "tool-multiview") actions.openMultiview();
    else setView({ filter: key, day: key === "live" ? null : view.day });
  };

  // ── The hint about holding OK, on the first visits ──
  const [hint, setHint] = useState(false);
  const learned = () => { if (loadStored<number>(VISITS, 0) < MAX_VISITS) saveStored(VISITS, MAX_VISITS); setHint(false); };
  useEffect(() => {
    if (!active || loadStored<number>(VISITS, 0) >= MAX_VISITS) return undefined;
    const timers = [window.setTimeout(() => setHint(true), 1200), window.setTimeout(() => { setHint(false); saveStored(VISITS, Math.max(loadStored<number>(VISITS, 0) + 1, 1)); }, 10_200)];
    return () => timers.forEach((timer) => window.clearTimeout(timer));
  }, [active]);

  const moved = () => { looking.current++; setOnGame(Boolean(state.card())); };
  const details = () => { const card = state.card(), game = card && games.current.get(card.key); if (game) { learned(); setSelected({ game }); } else { const pill = state.pill(); if (pill) pickPill(pill.key); } };
  const shown = selected ? latest(selected.game) : undefined;
  return <div className="sports">
    <F className="sports-board" elementRef={own} off={!active} onFocus={() => setFocused(true)} onBlur={() => setFocused(false)} style={{ height }} onKey={(press) => {
      if (!active) return false;
      const { key, repeat } = press;
      switch (key) {
        case "down": state.moveRows(1); nav.hideBar(); moved(); return true;
        case "up": { const onPills = state.pill(); if (!state.moveRows(-1)) { if (!repeat) actions.onExitUp(); } else if (!onPills && state.pill()) nav.showBar(); moved(); return true; }
        case "right": state.moveColumns(1); moved(); return true;
        case "left": if (!state.moveColumns(-1) && !repeat) actions.onOpenCategories(); moved(); return true;
        case "ok": { const pill = state.pill(), card = state.card(), game = card && games.current.get(card.key); if (pill) pickPill(pill.key); else if (game) openGame(game); return true; }
        case "okLong": case "menu": if (!repeat) details(); return true;
        default: return false;
      }
    }}>
      <div ref={canvas} className="board" />
      {!rows.length && !waiting && <p className="sports-empty">{t(view.filter === "mine" ? "No games for the teams you follow right now. Open any game and choose Follow." : browsing ? "No games for this day and filter."
        : sports.failed ? "Schedule unavailable" : "No games on your channels right now. Sports channels with a TV guide or a sports add-on fill this page.")}</p>}
      <span className={`sports-hint ${hint && active && onGame && !windowOpen ? "is-on" : ""}`}>{t("Hold OK: more info")}</span>
    </F>
    {day && <DayPicker day={view.day} now={now} onClose={() => setDay(false)} onPick={(offset) => { setDay(false); setView({ day: offset, filter: offset !== null && view.filter === "live" ? "all" : view.filter }); }} />}
    {pages && <TeamPages follows={follows} onClose={() => setPages(false)} />}
    {selected && <GameWindow game={shown ?? null} last={selected.game} now={now} time={times(shown ?? selected.game)} live={live} prefs={prefs} resolve={resolve} onClose={() => setSelected(null)}
      onRemind={(on) => remind(shown ?? selected.game, on)} onPlay={(list) => { setSelected(null); play(shown ?? selected.game, list); }}
      onMultiview={() => { const tile = tileOf(shown ?? selected.game); setSelected(null); if (tile) actions.addToMultiview(tile); }} />}
  </div>;
}

function DayPicker({ day, now, onPick, onClose }: { day: number | null; now: number; onPick: (day: number | null) => void; onClose: () => void }) {
  const t = useT(), language = useLanguage();
  const row = (offset: number | null) => {
    const near = offset !== null && Math.abs(offset) <= 1, chosen = offset === day;
    return <F key={String(offset)} className={`sports-day ${chosen ? "is-chosen" : ""}`} auto={chosen} onOk={() => onPick(offset)}>
      <b>{dayName(offset, now, language, t)}</b>{near && <span>{dateText(localDayStart(now, offset!), language)}</span>}{chosen && <Icon name="check" size={18} />}
    </F>;
  };
  return <Overlay className="scrim is-light" onClose={onClose}><div className="sports-days">
    <h3>{t("Choose a day")}</h3>
    <div className="sports-days-list" data-group="" data-lock="all" data-scroll="y" data-edge="110">{row(null)}{SPORTS_DAY_OFFSETS.map(row)}</div>
  </div></Overlay>;
}
