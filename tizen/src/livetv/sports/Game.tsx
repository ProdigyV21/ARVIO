// The window of a game (Android's SportsGameSheet.kt): both teams, what else can be done with the
// game on the left, and its channels or the details of the game on the right.
import { useEffect, useMemo, useState, type ReactNode } from "react";
import { channelMemoryKeys, gameDetailsEmpty, isNetworkEvent, parseSportsGameDetails, standingsAround, type SportsGameDetails } from "@/lib/sportsExtras";
import { followKey, followOptions, followsTeam, isFinished, isReminded } from "@/lib/sportsFollows";
import { addonEventIsLive, type SportsAddonEvent, type SportsAddonStream } from "@/lib/sportsAddons";
import { loadSportsGame } from "@/lib/sportsArtwork";
import type { useSportsPreferences } from "@/lib/sportsPreferences";
import { channelPlaylistId } from "@/lib/stalkerPortals";
import type { IptvChannel } from "@/lib/types";
import { isOnAir } from "~/shims/sportsGuide";
import { F, Overlay } from "~/ui/focus";
import type { IconName } from "~/ui/icons";
import { Icon, Spinner, useT } from "~/ui/kit";
import { traitsOf } from "../category";
import { Logo } from "../Search";
import type { Live } from "../useLive";
import { canOpen, canRemind, competitionOf, fallbackColor, followName, gameChannels, leagueName, scoreOf, sportTitle, teamsOf, titleOf, type Game as SportsGame } from "./hub";
import { Mark, useLook, useTeamColor } from "./Mark";
import { streamChannel } from "./Sports";

interface Action { key: string; label: string; icon: IconName; on?: boolean; run: () => void }

export function Game({ game, last, now, time, live, prefs, resolve, onClose, onRemind, onPlay, onMultiview }: {
  /** null: it is no longer in the guide. */ game: SportsGame | null; last: SportsGame; now: number; time: string; live: Live; prefs: ReturnType<typeof useSportsPreferences>;
  resolve: (source: SportsAddonEvent) => Promise<SportsAddonStream[]>; onClose: () => void; onRemind: (on: boolean) => void; onPlay: (channels: IptvChannel[]) => void; onMultiview: () => void;
}) {
  const t = useT();
  const [info, setInfo] = useState(false);
  const event = game ?? last, network = isNetworkEvent(event), onAir = Boolean(game) && isOnAir(event, now), playable = Boolean(game) && canOpen(event, now);
  const channels = game ? gameChannels(event, prefs.channelMemory, now) : [];
  const addons = useMemo(() => {
    const groups = new Map<string, SportsAddonEvent[]>();
    (game?.addonSources ?? []).forEach((source) => { const group = groups.get(source.installation); if (group) group.push(source); else groups.set(source.installation, [source]); });
    return Array.from(groups.values());
  }, [game]);
  const some = channels.length > 0 || addons.length > 0, toChannels = some && (playable || network);

  const actions: Action[] = [];
  if (!network) {
    const reminded = isReminded(prefs.reminders, event.id);
    if (canRemind(event, now)) actions.push({ key: "remind", label: t(reminded ? "Reminder on" : "Remind me"), icon: reminded ? "bell" : "notificationsO", on: reminded, run: () => onRemind(!reminded) });
    if (playable && some) actions.push({ key: "multiview", label: t("Watch in multiview"), icon: "gridView", run: onMultiview });
    for (const option of followOptions(event)) {
      const key = followKey(option), on = prefs.follows.some((follow) => followKey(follow) === key);
      actions.push({ key, label: t(on ? "Following %1$s" : "Follow %1$s", followName(option)), icon: on ? "star" : "starBorder", on, run: () => prefs.toggleFollow(option) });
    }
    if (!isFinished(event) && followsTeam(event, prefs.follows)) actions.push({ key: "alerts", label: t(prefs.scoreAlerts ? "Score alerts on" : "Score alerts"), icon: "trophy", on: prefs.scoreAlerts, run: () => prefs.setScoreAlerts(!prefs.scoreAlerts) });
    if (event.fixture) actions.push({ key: "info", label: t(info ? "Channels" : "Game info"), icon: info ? "tv" : "info", run: () => setInfo(!info) });
  }
  return <Overlay className="game-scrim" onClose={onClose}><div className="game">
    <Header event={event} now={now} time={time} live={onAir} />
    <div className="game-body">
      {actions.length > 0 && <div className="game-actions" data-group="" data-scroll="y" data-edge="0">
        {actions.map((action, index) => <F key={action.key} className={`game-action ${action.on ? "is-on" : ""}`} auto={index === 0 && !toChannels} onOk={action.run}><Icon name={action.icon} size={17} /><span>{action.label}</span></F>)}
      </div>}
      <div className="game-side">
        {info && event.fixture && !network ? <Info id={event.fixture.id} teams={teamsOf(event)} /> : <>
          <div className="game-heading"><b>{t(addons.length ? "Sources" : onAir ? "Channels" : "Scheduled channels")}</b><span>{addons.length ? t("Sources: %1$d", channels.length + addons.length) : t(channels.length === 1 ? "%1$d channel" : "%1$d channels", channels.length)}</span></div>
          <div className="game-list" data-group="" data-scroll="y" data-edge="0">
            <Channels event={event} channels={channels} live={live} memory={prefs.channelMemory} network={network} auto={toChannels} onPlay={(channel) => { if (playable) onPlay([channel, ...channels.filter(({ id }) => id !== channel.id)]); }} />
            {addons.map((group, index) => <Addon key={group[0].installation} group={group} resolve={resolve} auto={toChannels && !channels.length && index === 0}
              playable={(playable || group.some((source) => addonEventIsLive(source, now))) && group.some(({ startsAt }) => startsAt === undefined || startsAt <= now)} onPlay={(source, stream) => onPlay([streamChannel(source, stream)])} />)}
          </div>
          {game && !some && <p className="game-none">{t("No matching channels in your playlists.")}</p>}
        </>}
        {!game && <p className="game-gone">{t("This event is no longer in the available guide.")}</p>}
      </div>
    </div>
  </div></Overlay>;
}

function Header({ event, now, time, live }: { event: SportsGame; now: number; time: string; live: boolean }) {
  const t = useT();
  const teams = teamsOf(event), round = event.fixture?.round?.trim();
  const about = [competitionOf(event) ?? t(sportTitle(event.sportId)), event.fixture?.venue?.trim(), round && round !== "0" ? t("Round %1$s", round) : ""].filter(Boolean).join("  ·  ");
  const when = <span className="game-time">{live && <i />}{time}</span>;
  if (teams.length !== 2) return <div className="game-head is-title"><small>{about}</small><h2>{titleOf(event)}</h2>{when}</div>;
  return <Teams home={teams[0]} away={teams[1]} event={event} about={about} score={scoreOf(event, now)} when={when} />;
}
function Teams({ home, away, event, about, score, when }: { home: string; away: string; event: SportsGame; about: string; score: { home: number; away: number } | null; when: ReactNode }) {
  const art = event.teamArtwork, homeLook = useLook(home, art?.homeBadge, event.sportId), awayLook = useLook(away, art?.awayBadge, event.sportId);
  const left = useTeamColor(homeLook, home), right = useTeamColor(awayLook, away, fallbackColor(home));
  return <div className="game-head">
    <div className="game-tint" style={{ background: `linear-gradient(90deg, ${left}, transparent 42%, transparent 58%, ${right})` }} />
    <small>{about}</small>
    <div className="game-teams"><b>{home}</b><Mark name={home} badge={art?.homeBadge} sport={event.sportId} size={44} /><span className="game-score">{score && <strong>{score.home} – {score.away}</strong>}{when}</span><Mark name={away} badge={art?.awayBadge} sport={event.sportId} size={44} /><b>{away}</b></div>
  </div>;
}

function Channels({ event, channels, live, memory, network, auto, onPlay }: { event: SportsGame; channels: IptvChannel[]; live: Live; memory: Record<string, string>; network: boolean; auto: boolean; onPlay: (channel: IptvChannel) => void }) {
  const t = useT();
  const remembered = channelMemoryKeys(event).map((key) => memory[key]).find(Boolean), possible = new Set((event.possibleChannels ?? []).map(({ id }) => id));
  return <>{channels.map((channel, index) => {
    const source = live.sources.find(({ id }) => id === channelPlaylistId(channel.id))?.name ?? channel.group, quality = traitsOf(channel).quality;
    const kind = channel.id === remembered && channels.length > 1 ? "Last used" : network ? "League network" : possible.has(channel.id) ? "Possible broadcast" : "Guide match";
    return <F key={channel.id} className="game-channel" auto={auto && index === 0} onOk={() => onPlay(channel)}>
      <Logo channel={channel} /><span className="grow"><b>{channel.name}</b><small>{source} · {t(kind)}</small></span>
      {quality && <u>{quality}</u>}{channel.language?.trim() && <u>{channel.language.toUpperCase()}</u>}<Icon name="chevronRight" size={18} className="is-rest" /><Icon name="play" size={18} className="is-focus" />
    </F>;
  })}</>;
}

function Addon({ group, playable, resolve, auto, onPlay }: { group: SportsAddonEvent[]; playable: boolean; resolve: (source: SportsAddonEvent) => Promise<SportsAddonStream[]>; auto: boolean; onPlay: (source: SportsAddonEvent, stream: SportsAddonStream) => void }) {
  const t = useT();
  const [found, setFound] = useState<Array<{ source: SportsAddonEvent; stream: SportsAddonStream }> | null>(null), [busy, setBusy] = useState(false);
  const ask = async () => {
    if (busy) return;
    setBusy(true);
    // Every listing of this add-on for the game, one list without repeats.
    const lists = await Promise.all(group.map((source) => resolve(source).then((streams) => streams.map((stream) => ({ source, stream })), () => [])));
    const seen = new Set<string>();
    setFound(lists.reduce<Array<{ source: SportsAddonEvent; stream: SportsAddonStream }>>((all, list) => all.concat(list), []).filter(({ stream }) => !seen.has(stream.url) && seen.add(stream.url)));
    setBusy(false);
  };
  return <>
    <F className="game-addon" auto={auto} onOk={() => void ask()}><Icon name="tv" size={22} /><span className="grow"><b>{group[0].addonName}</b><small>{t(found && !found.length ? "No sources returned. Select to retry." : "Broadcast listed by add-on")}</small></span>{busy ? <Spinner size={18} /> : <Icon name="chevronRight" size={20} />}</F>
    {found?.map(({ source, stream }) => <F key={stream.url} className="game-stream" onOk={() => { if (!busy && playable && !stream.external) onPlay(source, stream); }}><span className="grow"><b>{stream.name}</b>{stream.description && <small>{stream.description}</small>}{stream.external && <small>{t("Opens in browser")}</small>}</span><Icon name="play" size={20} /></F>)}
  </>;
}

function Info({ id, teams }: { id: string; teams: string[] }) {
  const t = useT();
  const [state, setState] = useState<{ busy: boolean; info: SportsGameDetails | null }>({ busy: true, info: null });
  useEffect(() => {
    let on = true;
    setState({ busy: true, info: null });
    void loadSportsGame(id).then(parseSportsGameDetails, () => null).then((info) => { if (on) setState({ busy: false, info }); });
    return () => { on = false; };
  }, [id]);
  const { info, busy } = state;
  if (busy) return <div className="info"><p className="info-busy"><Spinner size={18} />{t("Loading game details…")}</p></div>;
  if (!info || gameDetailsEmpty(info)) return <div className="info"><F className="info-line is-quiet" auto>{t("No more details for this game yet.")}</F></div>;
  let first = true;
  const auto = () => { const was = first; first = false; return was; };
  const forms = ([[teams[0], info.homeForm], [teams[1], info.awayForm]] as Array<[string | undefined, string[]]>).filter(([team, form]) => team && form.length);
  return <div className="info" data-group="" data-scroll="y" data-edge="0">
    {info.periods.length > 0 && <><h4>{t("Score per period")}</h4><F className="info-line" auto={auto()}><div className="info-periods">
      <p className="is-head"><b />{info.periods.map(({ label }, index) => <span key={index}>{label}</span>)}</p>
      <p><b>{teams[0]}</b>{info.periods.map(({ home }, index) => <span key={index}>{home}</span>)}</p>
      <p><b>{teams[1]}</b>{info.periods.map(({ away }, index) => <span key={index}>{away}</span>)}</p>
    </div></F></>}
    {forms.length > 0 && <><h4>{t("Form")}</h4>{forms.map(([team, form], at) => <F key={at} className="info-line" auto={auto()}><b className="grow">{team}</b>{form.map((result, index) => <i key={index} className={`info-form is-${result.toLowerCase()}`}>{result}</i>)}</F>)}</>}
    {info.headToHead.length > 0 && <><h4>{t("Head to head")}</h4>{info.headToHead.map((match, index) => <F key={index} className="info-line" auto={auto()}><small>{match.date}</small><b>{match.homeTeam}&nbsp; {match.homeScore} – {match.awayScore} &nbsp;{match.awayTeam}</b></F>)}</>}
    {info.standings.length > 0 && <><h4>{[t("Standings"), info.standingsTitle && leagueName(info.standingsTitle)].filter(Boolean).join(" · ")}</h4>
      <p className="info-row is-head"><i>#</i><b />{["P", "W", "D", "L", "+/-", "Pts"].map((label) => <span key={label}>{label}</span>)}</p>
      {standingsAround(info.standings).map((row) => <F key={`${row.rank}-${row.team}`} className="info-line" auto={auto()}><p className={`info-row ${row.highlight ? "is-own" : ""}`}><i>{row.rank}</i><b>{row.team}</b>{[row.played, row.won, row.drawn, row.lost, row.difference, row.points].map((value, index) => <span key={index}>{value ?? "–"}</span>)}</p></F>)}</>}
  </div>;
}
