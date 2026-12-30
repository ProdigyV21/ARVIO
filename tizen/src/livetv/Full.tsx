// Live TV over the whole screen: the key plan, the bar with what is on, and the lists that open
// over the picture (Android's FullscreenHud, CatchupScrubber, LiveTrackPicker, FullscreenSources).
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import type { IptvChannel, IptvProgram } from "@/lib/types";
import type { MediaTrack } from "~/player/engine";
import { lookOf, SubtitleText, useSubtitleLines } from "~/player/subtitles";
import { codecName } from "~/player/tracks";
import { sameLanguage } from "@/lib/languages";
import { subtitleLanguageLabel } from "@/lib/playerSubtitles";
import { usePrefs } from "~/data/prefs";
import { F, focusElement, focusRoot, Keys, Overlay, useKeys } from "~/ui/focus";
import { Icon, Spinner, timeText, useClockFormat, useDate, useNow, useStable, useT } from "~/ui/kit";
import type { IconName } from "~/ui/icons";
import { ChannelGuide } from "./ChannelGuide";
import { canReplay, clockText, MINUTE, rangeText } from "./model";
import type { LivePlayer } from "./livePlayer";
import { QuickZap } from "./QuickZap";
import { Logo } from "./Search";
import type { Live } from "./useLive";

export interface Replay { channel: IptvChannel; program: IptvProgram; /** Where in the programme the open stream starts. */ offset: number }
export type Picture = "fit" | "crop" | "stretch";
const PICTURES: Array<[Picture, string]> = [["fit", "Picture: Fit"], ["crop", "Picture: Fill"], ["stretch", "Picture: Stretch"]];
const PICTURE_KEY = "arvio.tv.live.picture", AUDIO_KEY = "arvio.tv.live.audio";
export const savedPicture = (): Picture => { const saved = localStorage.getItem(PICTURE_KEY); return saved === "crop" || saved === "stretch" ? saved : "fit"; };
const INFO_MS = 5000, CONTROLS_MS = 8000, ZAP_GAP_MS = 150;
const SLEEP_STEPS = [0, 30, 60, 90, 120];

export function durationText(ms: number): string {
  const total = Math.max(0, Math.floor(ms / 1000)), hours = Math.floor(total / 3600);
  const two = (value: number) => String(value).padStart(2, "0");
  return `${hours ? `${hours}:` : ""}${two(Math.floor(total / 60) % 60)}:${two(total % 60)}`;
}
/** Short taps stay precise; holding the key speeds up until a step is a fortieth of the programme. */
const scrubStep = (streak: number, length: number) => streak <= 2 ? 10_000 : streak <= 6 ? 30_000 : streak <= 12 ? 60_000 : Math.max(120_000, Math.floor(length / 40 / MINUTE) * MINUTE);

const trackName = (track: MediaTrack, index: number) => {
  const language = track.language ? subtitleLanguageLabel(track.language) : "";
  return [language, track.label && track.label !== language && track.label !== track.language ? track.label : ""].filter(Boolean).join(" · ") || `#${index + 1}`;
};
const audioChoices = (): Record<string, string> => { try { return JSON.parse(localStorage.getItem(AUDIO_KEY) ?? "{}"); } catch { return {}; } };
const subtitleChoices = new Map<string, string>();

export interface FullActions {
  zap: (delta: 1 | -1) => boolean; previous: () => boolean; tune: (channel: IptvChannel) => void; exit: () => void; toLive: () => void;
  /** Opens a programme from the archive at a moment in it. */
  replayAt: (channel: IptvChannel, program: IptvProgram, offset: number) => void;
  onCategory: (id: string) => void; info: (channel: IptvChannel, program: IptvProgram) => void;
  /** The programme on air was chosen in the channel's own guide. */
  onAir: (channel: IptvChannel, program: IptvProgram) => void;
  picture: (picture: Picture) => void;
}

export function Full({ live, player, playing, replay, category, title, picture, covered, poke, actions }: {
  live: Live; player: LivePlayer; playing: IptvChannel; replay: Replay | null; category: string; title: string; picture: Picture; covered: boolean;
  /** Goes up whenever something outside wants the bar to show. */ poke: number; actions: FullActions;
}) {
  const t = useT();
  const prefs = usePrefs();
  const { engine, status, paused } = player;
  const [controls, setControls] = useState(false);
  const [seen, setSeen] = useState(true);
  const [list, setList] = useState<"zap" | "guide" | "audio" | "subtitles" | "sources" | null>(null);
  const [guideOf, setGuideOf] = useState<{ channel: IptvChannel; fromZap: boolean } | null>(null);
  const base = useRef<HTMLDivElement>(null);

  // ── When the bar shows ──
  const [touched, setTouched] = useState(0);
  const touch = useStable(() => { setSeen(true); setTouched((value) => value + 1); });
  const hide = useStable(() => { setSeen(false); setControls(false); });
  const [target, setTarget] = useState<number | null>(null);
  useEffect(() => { touch(); }, [poke, playing.id, replay?.program, touch]);
  useEffect(() => {
    if (!seen || target !== null) return undefined;
    const timer = window.setTimeout(hide, controls ? CONTROLS_MS : INFO_MS);
    return () => window.clearTimeout(timer);
  }, [seen, touched, controls, target !== null, hide]); // eslint-disable-line react-hooks/exhaustive-deps
  const panel = useRef<HTMLElement>(null);
  useLayoutEffect(() => {
    if (list || covered) return;
    if (!controls) focusElement(base.current);
    else if (!panel.current?.contains(document.activeElement)) focusElement(panel.current?.querySelector(".is-big"));
  }, [controls, list, covered]);

  // ── What is on, and where in it ──
  const now = useNow(1000);
  const guide = live.guide[playing.id];
  const program = replay ? replay.program : guide?.now && guide.now.endUtcMillis > now ? guide.now : undefined;
  const next = replay ? undefined : guide?.now && guide.now.endUtcMillis > now ? guide.next : undefined;
  const length = replay ? Math.max(1000, Math.min(now, replay.program.endUtcMillis) - replay.program.startUtcMillis) : 0;
  const position = () => replay ? Math.min(length, replay.offset + (engine?.currentTime ?? 0) * 1000) : program ? Math.max(0, Date.now() - program.startUtcMillis) : (engine?.currentTime ?? 0) * 1000;
  const repeatable = !replay && Boolean(program && canReplay(playing, program, now));
  const seekable = Boolean(replay) || repeatable;

  const seekTo = useStable((to: number) => {
    touch();
    if (replay) {
      const at = Math.max(0, Math.min(length - 1000, to)), inStream = (at - replay.offset) / 1000, total = engine?.duration ?? NaN;
      if (engine && inStream >= 0 && Number.isFinite(total) && total > 0 && inStream < total - 1) { engine.currentTime = inStream; if (engine.paused) void engine.play(); } else actions.replayAt(replay.channel, replay.program, at);
      return;
    }
    if (program && repeatable && to < position()) actions.replayAt(playing, program, Math.max(0, to));
  });
  // Every press only moves the mark on the bar; the stream is asked once, after the presses stop.
  const scrub = useRef({ at: 0, streak: 0, timer: 0 });
  const commit = useStable(() => {
    window.clearTimeout(scrub.current.timer);
    if (target === null) return false;
    scrub.current.streak = 0;
    setTarget(null);
    seekTo(target);
    return true;
  });
  const nudge = useStable((direction: 1 | -1, repeat: boolean) => {
    const own = scrub.current, at = performance.now();
    if (repeat && at - own.at < 120) return;
    own.streak = target !== null && at - own.at <= 1200 ? own.streak + 1 : 1;
    own.at = at;
    setTarget(Math.max(0, Math.min(length - 1000, (target ?? position()) + direction * scrubStep(own.streak, length))));
    window.clearTimeout(own.timer);
    own.timer = window.setTimeout(commit, 700);
    touch();
  });
  useEffect(() => { window.clearTimeout(scrub.current.timer); setTarget(null); }, [replay?.program, playing.id]);
  useEffect(() => () => window.clearTimeout(scrub.current.timer), []);

  const toggle = useStable(() => { if (!engine) return; if (engine.paused) void engine.play(); else engine.pause(); touch(); });
  const restart = useStable(() => { if (seekable) seekTo(0); else { player.retry(); touch(); } });

  // ── Sound and subtitles ──
  const [tracks, setTracks] = useState<{ audio: MediaTrack[]; text: MediaTrack[] }>({ audio: [], text: [] });
  const [, redraw] = useState(0);
  const [text, setText] = useState<number | null>(null);
  useEffect(() => {
    if (!engine) return undefined;
    const read = () => {
      const audio = engine.audioTracks(), lines = engine.textTracks();
      setTracks({ audio, text: lines });
      const wanted = audioChoices()[playing.id], pick = wanted ? audio.find((track, index) => trackName(track, index) === wanted) : audio.length > 1 && live.settings.audioLanguage && !/^(auto|original)/i.test(live.settings.audioLanguage) ? audio.find((track) => sameLanguage(track.language, live.settings.audioLanguage)) : undefined;
      if (pick && pick.id !== engine.audioId()) engine.selectAudio(pick.id);
      const own = subtitleChoices.get(playing.id), language = live.settings.defaultSubtitle;
      const line = own !== undefined ? lines.find((track, index) => trackName(track, index) === own) : language && !/^(off|none|disabled|no subtitles)$/i.test(language) ? lines.find((track) => /^forced$/i.test(language) ? /forced/i.test(track.label) : sameLanguage(track.language, language)) : undefined;
      setText(line?.id ?? null);
      engine.selectText(line?.id ?? null);
    };
    read();
    engine.addEventListener("tracks", read); engine.addEventListener("loadedmetadata", read);
    return () => { engine.removeEventListener("tracks", read); engine.removeEventListener("loadedmetadata", read); };
  }, [engine, playing.id, live.settings.audioLanguage, live.settings.defaultSubtitle]);
  const lines = useSubtitleLines(text !== null ? engine : null, null, 0);

  // ── Sleep timer ──
  const [sleep, setSleep] = useState(0);
  useEffect(() => {
    if (!sleep) return undefined;
    const timer = window.setTimeout(() => { setSleep(0); engine?.pause(); actions.exit(); }, sleep * MINUTE);
    return () => window.clearTimeout(timer);
  }, [sleep, engine]); // eslint-disable-line react-hooks/exhaustive-deps

  // ── Keys ──
  const lastZap = useRef(0);
  useKeys((press) => {
    if (covered || focusRoot() !== document.body) return false;
    if (seen) touch();
    const { key, repeat } = press;
    if (replay) {
      if (key === "rw" || key === "ff") { nudge(key === "rw" ? -1 : 1, repeat); return true; }
      if (!controls && (key === "left" || key === "right")) { nudge(key === "left" ? -1 : 1, repeat); return true; }
      if (!controls && key === "ok" && commit()) return true;
    }
    if (key === "playpause" || key === "play" || key === "pause") { if (key === "playpause" || (key === "play") === paused) toggle(); return true; }
    const delta = key === "chup" || (key === "up" && !replay) ? 1 : key === "chdown" || (key === "down" && !replay) ? -1 : 0;
    if (delta) {
      if (!repeat && performance.now() - lastZap.current >= ZAP_GAP_MS) { lastZap.current = performance.now(); if (actions.zap(delta)) touch(); }
      return true;
    }
    if (key === "backLong") { actions.exit(); return true; }
    if (key === "back") {
      if (controls) hide(); else if (replay) actions.toLive(); else actions.exit();
      return true;
    }
    if (key === "guide") { openGuide(playing, false); return true; }
    if (key === "info") { touch(); return true; }
    if (!controls) {
      if (key === "left") { if (!repeat) setList("zap"); return true; }
      if (key === "right") { if (!repeat && actions.previous()) touch(); return true; }
      if (key === "ok") { if (status === "failed" || status === "busy") player.retry(); else setControls(true); touch(); return true; }
      return key !== "okLong" && key !== "digit";
    }
    return false;
  }, true, 1);

  const openGuide = (channel: IptvChannel, fromZap: boolean) => { setGuideOf({ channel, fromZap }); setList("guide"); };
  const back = () => { setList(null); touch(); };

  // ── The bar ──
  const at = target ?? position();
  const total = replay ? replay.program.endUtcMillis - replay.program.startUtcMillis : program ? program.endUtcMillis - program.startUtcMillis : (engine && Number.isFinite(engine.duration) ? engine.duration : 0) * 1000;
  const progress = total > 0 ? Math.max(0, Math.min(1, at / total)) : 0;
  const left = program && !replay ? Math.max(0, Math.ceil((program.endUtcMillis - now) / MINUTE)) : null;
  const size = engine?.videoSize(), sound = tracks.audio.find((track) => track.id === engine?.audioId());
  const channels = { 1: "1.0", 2: "2.0", 6: "5.1", 8: "7.1" }[sound?.channels ?? 0] ?? "";
  const tech = status === "playing" ? [size?.height ? `${size.height}p` : "", [channels, codecName(sound?.codec ?? "").toLowerCase().replace("-", "")].filter(Boolean).join(" ")].filter(Boolean) : [];
  const loading = status === "loading";
  const busy = useLate(loading, 350), slow = useLate(loading, 6000);
  const group = playing.group?.trim() || title;
  const plain = !list;
  // The playback buttons stay in the middle and only slide aside when the others reach them; with
  // no room at all the others get a line of their own above.
  const buttons = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    const bar = buttons.current;
    if (!bar) return;
    const [start, middle, end] = Array.from(bar.children).map((group) => (group as HTMLElement).offsetWidth), width = bar.offsetWidth;
    const split = start + middle + end + 64 > width, limit = split ? width - middle : width - end - 32 - middle;
    bar.classList.toggle("is-split", split);
    (bar.children[1] as HTMLElement).style.left = `${Math.max(start + 32, Math.min((width - middle) / 2, limit))}px`;
  });
  return <>
    <F className="live-full" elementRef={base} auto />
    {text !== null && plain && <SubtitleText lines={lines} look={lookOf(live.settings, prefs)} raised={seen} />}
    {plain && busy && <div className="hud-busy"><div><Spinner size={40} stroke={3} /></div>{slow && !(seen && controls) && <p>{t("Still connecting…")}</p>}</div>}
    <div className={`hud ${seen && plain ? "is-on" : ""}`}>
      <header><span>{group.toUpperCase()}</span><HudClock /></header>
      <footer ref={panel} className={controls ? "has-controls" : ""}>
        <div className="hud-info">
          <Logo channel={playing} className="hud-logo" />
          <div>
            <div className="hud-line">{!replay && !paused && <span className="hud-live"><i />{t("LIVE")}</span>}{live.numbers.get(playing.id) && <span className="hud-number">{live.numbers.get(playing.id)}</span>}<span className="hud-name">{playing.name}</span></div>
            <h2 className={program?.title ? "" : "is-long"}>{program?.title || playing.name || t("No programme data")}</h2>
            <div className="hud-line is-wide">
              {program && <span className="hud-time">{rangeText(program.startUtcMillis, program.endUtcMillis)}</span>}
              {left !== null && <span className="hud-left">{left >= 60 ? t("%1$d h %2$d min left", Math.floor(left / 60), left % 60) : t("%1$d min left", left)}</span>}
              {tech.length > 0 && <span className="hud-tech">{tech.map((part, index) => <span key={part}>{index > 0 && <i />}{part}</span>)}</span>}
            </div>
            {program?.description?.trim() && <p>{program.description.trim()}</p>}
            {next && <div className="hud-line"><span className="hud-next">{t("Next %1$s", clockText(next.startUtcMillis))}</span><span className="hud-next-title">{next.title}</span></div>}
          </div>
        </div>
        {!controls && <div className="hud-progress"><i style={{ width: `${progress * 100}%` }} /></div>}
        {!controls && target !== null && total > 0 && <div className="hud-scrub">{durationText(at)} / {durationText(total)}</div>}
        {controls && <Keys onKey={() => false} className="hud-controls">
          <F className="hud-seek" off={!seekable} onKey={(press) => {
            if (press.key === "up") { setList("zap"); return true; }
            if (press.key === "left" || press.key === "right") { if (replay) nudge(press.key === "left" ? -1 : 1, press.repeat); else seekTo(position() + (press.key === "left" ? -10_000 : 10_000)); return true; }
            return press.key === "ok" && commit();
          }}><span><i style={{ width: `${progress * 100}%` }} /><b style={{ left: `${progress * 100}%` }} /></span></F>
          <div className="hud-times"><span>{durationText(at)}</span>{total > 0 && <span>{durationText(total)}</span>}</div>
          <div ref={buttons} className="hud-buttons" data-group="" data-lock="x">
            <div><Round icon="replay" onOk={restart} /></div>
            <div className="is-middle">
              <Round icon="skipPrevious" onOk={() => { actions.zap(-1); touch(); }} />
              {seekable && <Round icon="replay10" onOk={() => { if (replay) nudge(-1, false); else seekTo(position() - 10_000); }} />}
              <Round icon={paused ? "play" : "pause"} big auto onOk={toggle} />
              {replay && <Round icon="forward10" onOk={() => nudge(1, false)} />}
              <Round icon="skipNext" onOk={() => { actions.zap(1); touch(); }} />
            </div>
            <div className="is-end">
              {replay && <F className="hud-chip is-red" onOk={actions.toLive}><Icon name="record" size={18} />{t("Back to live")}</F>}
              {tracks.audio.length > 0 && <Round icon="audio" onOk={() => setList("audio")} />}
              {tracks.text.length > 0 && <Round icon="closedCaption" onOk={() => setList("subtitles")} />}
              <Round icon="aspect" value={t(PICTURES.find(([kind]) => kind === picture)![1])} onOk={() => { const [kind] = PICTURES[(PICTURES.findIndex(([own]) => own === picture) + 1) % 3]; localStorage.setItem(PICTURE_KEY, kind); actions.picture(kind); }} />
              <Round icon="bedtime" active={sleep > 0} value={sleep ? t("Sleep: %1$d min", sleep) : t("Sleep timer")} onOk={() => setSleep(SLEEP_STEPS[(SLEEP_STEPS.indexOf(sleep) + 1) % SLEEP_STEPS.length])} />
              {!replay && <Round icon="swapHoriz" onOk={() => setList("sources")} />}
              <Round icon="viewList" onOk={() => openGuide(playing, false)} />
            </div>
          </div>
        </Keys>}
      </footer>
    </div>

    {list === "zap" && <QuickZap live={live} playing={playing} category={category} onCategory={actions.onCategory} onClose={() => setList(null)} onPick={(channel) => { setList(null); actions.tune(channel); touch(); }} onGuide={(channel) => openGuide(channel, true)} />}
    {list === "guide" && guideOf && <ChannelGuide live={live} channel={guideOf.channel} replay={replay?.channel.id === guideOf.channel.id ? replay.program : null} onZap={() => setList("zap")}
      onClose={() => { if (guideOf.fromZap) setList("zap"); else back(); }} onInfo={(chosen) => actions.info(guideOf.channel, chosen)}
      onPick={(chosen) => { setList(null); if (chosen.endUtcMillis <= Date.now()) actions.replayAt(guideOf.channel, chosen, 0); else actions.onAir(guideOf.channel, chosen); touch(); }} />}
    {list === "audio" && <Tracks title={t("Audio")} icon="audio" channel={playing.name} options={tracks.audio.map((track, index) => ({ key: track.id, label: trackName(track, index), on: track.id === engine?.audioId() }))} onClose={back}
      onPick={(id) => { const index = tracks.audio.findIndex((track) => track.id === id); engine?.selectAudio(id as number); try { localStorage.setItem(AUDIO_KEY, JSON.stringify({ ...audioChoices(), [playing.id]: trackName(tracks.audio[index], index) })); } catch { /* full */ } redraw((value) => value + 1); }} />}
    {list === "subtitles" && <Tracks title={t("Subtitles")} icon="subtitles" channel={playing.name} options={[{ key: null, label: t("Off"), on: text === null }, ...tracks.text.map((track, index) => ({ key: track.id, label: trackName(track, index), on: track.id === text }))]} onClose={back}
      onPick={(id) => { const index = tracks.text.findIndex((track) => track.id === id); subtitleChoices.set(playing.id, index < 0 ? "" : trackName(tracks.text[index], index)); setText(id); engine?.selectText(id); }} />}
    {list === "sources" && <Sources live={live} channel={playing} onClose={back} onPick={(channel) => { setList(null); if (channel.id !== playing.id) actions.tune(channel); touch(); }} />}
  </>;
}

/** True once `on` has lasted `ms`. */
function useLate(on: boolean, ms: number): boolean {
  const [late, setLate] = useState(false);
  useEffect(() => {
    if (!on) { setLate(false); return undefined; }
    const timer = window.setTimeout(() => setLate(true), ms);
    return () => window.clearTimeout(timer);
  }, [on, ms]);
  return on && late;
}

function HudClock() {
  const now = useNow(1000), format = useClockFormat();
  const day = useDate();
  return <span>{day(now, { weekday: "short" })} {day(now, { day: "numeric" })} {day(now, { month: "short" })}{"\u00a0\u00a0"}{timeText(now, format)}</span>;
}

function Round({ icon, onOk, big = false, auto, value, active }: { icon: IconName; onOk: () => void; big?: boolean; auto?: boolean; value?: string; active?: boolean }) {
  return <F className={`hud-round ${big ? "is-big" : ""}`} auto={auto} onOk={onOk}><Icon name={icon} size={big ? 32 : 24} />{active && <em />}{value && <small>{value}</small>}</F>;
}

function Tracks({ title, icon, channel, options, onPick, onClose }: { title: string; icon: IconName; channel: string; options: Array<{ key: number | null; label: string; on: boolean }>; onPick: (key: number | null) => void; onClose: () => void }) {
  const first = Math.max(0, options.findIndex((option) => option.on));
  return <Overlay className="hud-scrim" onClose={onClose}>
    <div className="hud-tracks">
      <header><Icon name={icon} size={22} className="is-accent" /><div><h3>{title}</h3><small>{channel}</small></div></header>
      <div data-scroll="y" data-edge="12" data-group="" data-lock="all">
        {options.map((option, index) => <F key={String(option.key)} auto={index === first} className={`hud-track ${option.on ? "is-chosen" : ""}`} onOk={() => { onPick(option.key); onClose(); }}><span>{option.on && <Icon name="check" size={20} />}</span>{option.label}</F>)}
      </div>
    </div>
  </Overlay>;
}

/** The same channel in every list that has it: another quality, or another provider. */
function Sources({ live, channel, onPick, onClose }: { live: Live; channel: IptvChannel; onPick: (channel: IptvChannel) => void; onClose: () => void }) {
  const t = useT();
  const copies = useMemo(() => live.copiesOf(channel), [live, channel]);
  const many = live.sources.length > 1;
  return <Overlay className="hud-sources" onClose={onClose}>
    <aside>
      <h2>{t("Choose source")}</h2>
      <p>{channel.name}</p>
      {copies.length < 2 ? <div className="hud-none">{t("No other sources found for this channel.")}</div>
        : <div className="hud-copies" data-scroll="y" data-edge="16" data-group="">
          {copies.map((copy) => {
            const source = many ? live.sources.find((entry) => copy.id.startsWith(`${entry.id}:`))?.name : undefined, group = copy.group?.trim() || t("Ungrouped");
            return <F key={copy.id} auto={copy.id === channel.id} className={`hud-copy ${copy.id === channel.id ? "is-chosen" : ""}`} onOk={() => onPick(copy)}><i /><span><b>{copy.name}</b><small>{source ? `${source} · ${group}` : group}</small></span></F>;
          })}
        </div>}
      <F className="hud-chip" auto={copies.length < 2} onOk={onClose}><Icon name="close" size={18} />{t("Cancel")}</F>
    </aside>
  </Overlay>;
}
