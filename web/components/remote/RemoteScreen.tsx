"use client";
import "./remote.css";
import {
  ArrowRight, ChevronDown, ChevronLeft, ChevronRight, ChevronUp, Home, Move, Pause, Play, RotateCcw, RotateCw, SkipBack, SkipForward, Trash2, Tv, Undo2, Volume1, Volume2, VolumeX, X
} from "lucide-react";
import { useEffect, useMemo, useRef, useState, type CSSProperties, type FormEvent, type PointerEvent, type ReactNode } from "react";
import { AuthClient } from "@/lib/auth";
import { config } from "@/lib/config";
import { HttpError } from "@/lib/http";
import { LanguageProvider, useTranslation } from "@/lib/i18n";
import { openLiveChannel } from "@/lib/liveSync";
import {
  homeTvs, inviteRemoteGuest, isPlaying, markRemoteUsed, openCommand, positionNow, readRemoteMessage, readTitleHash, remoteAccess, remoteGuests, revokeRemoteGuest, saveHomeTvs, titleHash, trackNames, tvAddress,
  type RemoteDevice, type RemoteGuest, type RemoteTitle, type RemoteTrack
} from "@/lib/remote";
import { loadStored, removeStored, saveStored } from "@/lib/storage";
import { uiLocales } from "@/lib/uiLocale";

const GUEST_LINK = "arvio.web.remote.guest";
const NO_PAD = "arvio.web.remote.noPad";
/** A ticket opens the relay for five minutes. */
const RENEW_MS = 4 * 60_000;
const PRESS_KEEPS_MS = 5_000;
const TVS_REPORT_MS = 3_000;
const LOST_AFTER_MS = 3_000;
type Command = { t: string; [field: string]: unknown };
type Send = (command: Command) => void;
/** Why there is no cloud remote: not signed in, no Premium, or a guest link that ended. */
type Closed = "signedOut" | "premium" | "linkEnded" | null;

export function RemoteScreen() {
  const [language, setLanguage] = useState("en");
  useEffect(() => { setLanguage(loadStored<{ contentLanguage?: string }>("arvio.web.settings", {}).contentLanguage || navigator.language || "en"); }, []);
  return <LanguageProvider language={language}><Remote /></LanguageProvider>;
}

function Remote() {
  const t = useTranslation();
  const auth = useMemo(() => new AuthClient(), []);
  const [guestLink, setGuestLink] = useState<string | null>(null);
  const [wanted, setWanted] = useState<RemoteTitle | null>(null);
  /** The TV that was told to play it: another one may have it open already. */
  const [asked, setAsked] = useState("");
  const [ready, setReady] = useState(false);
  const [closed, setClosed] = useState<Closed>(null);
  const [connected, setConnected] = useState(false);
  /** Gone for longer than a renewal takes. */
  const [lost, setLost] = useState(false);
  const [devices, setDevices] = useState<RemoteDevice[]>([]);
  const [chosen, setChosen] = useState("");
  /** Without the pad this is a now-playing screen: the picture leads. */
  const [noPad, setNoPad] = useState(false);
  const channel = useRef<ReturnType<typeof openLiveChannel> | null>(null);
  /** Pressed while the channel was coming back. */
  const waiting = useRef<Array<{ text: string; at: number }>>([]);

  useEffect(() => {
    const { hash } = window.location;
    if (hash.startsWith("#guest=")) saveStored(GUEST_LINK, hash.slice(7));
    setWanted(readTitleHash(hash));
    // A guest link is a key: it does not stay in the address bar and the history.
    if (hash) window.history.replaceState(null, "", window.location.pathname);
    setGuestLink(loadStored<string | null>(GUEST_LINK, null));
    setNoPad(loadStored(NO_PAD, false));
    setReady(true);
    // A new link pasted into this tab changes only the hash, which loads nothing by itself.
    const reload = () => window.location.reload();
    window.addEventListener("hashchange", reload);
    return () => window.removeEventListener("hashchange", reload);
  }, []);

  useEffect(() => {
    if (!ready || config.selfHosted) return;
    if (!guestLink && !auth.isAuthenticated) { setClosed("signedOut"); return; }
    setClosed(null);
    let settled: ReturnType<typeof setTimeout> | undefined;
    const opened = openLiveChannel({
      access: async () => {
        try {
          return await remoteAccess(auth, guestLink);
        } catch (error) {
          const status = error instanceof HttpError ? error.status : 0;
          if (status !== 403 && status !== 401) throw error;
          if (guestLink) removeStored(GUEST_LINK);
          setClosed(guestLink ? "linkEnded" : status === 401 ? "signedOut" : "premium");
          setDevices([]);
          return null;
        }
      },
      renewMs: RENEW_MS,
      onConnected: (on) => {
        setConnected(on);
        clearTimeout(settled);
        if (!on) { settled = setTimeout(() => setLost(true), LOST_AFTER_MS); return; }
        setLost(false);
        setClosed(null);
        const since = Date.now();
        for (const { text, at } of waiting.current.splice(0)) if (since - at < PRESS_KEEPS_MS) opened.send(text);
        // Every TV reports to a remote that joins; one that does not went away while nobody could say so.
        settled = setTimeout(() => setDevices((known) => known.filter(({ at }) => at >= since)), TVS_REPORT_MS);
      },
      onText: (text) => setDevices((known) => readRemoteMessage(known, text))
    });
    channel.current = opened;
    // Closing reports a lost connection too.
    return () => { opened.close(); clearTimeout(settled); channel.current = null; setDevices([]); setLost(false); };
  }, [auth, guestLink, ready]);

  const device = devices.find(({ id }) => id === chosen) ?? devices[0];
  useEffect(() => { if (device && !guestLink) markRemoteUsed(); }, [device, guestLink]);
  // Asked for until it plays: a TV that wants to know who is watching opens nothing, and cannot say so.
  useEffect(() => { if (wanted && device?.id === asked && isPlaying(device.playback, wanted)) setWanted(null); }, [asked, device, wanted]);
  const artwork = device?.playback?.artwork?.startsWith("https://") ? device.playback.artwork : "";
  const send: Send = (command) => {
    if (!device) return;
    const text = JSON.stringify({ to: device.id, command });
    if (!channel.current?.send(text)) waiting.current = [...waiting.current.slice(-4), { text, at: Date.now() }];
  };

  return (
    <main className={`rc${noPad ? " is-cast" : ""}`}>
      {artwork && <div className="rc-room" key={artwork} aria-hidden="true"><img src={artwork} alt="" referrerPolicy="no-referrer" />{!device!.playback!.live && <img src={artwork} alt="" referrerPolicy="no-referrer" />}</div>}
      <header className="rc-head">
        {device && <i className={connected ? "is-on" : ""} />}
        <h1>{device?.name ?? t("TV remote")}</h1>
        <span role="status">{device && lost && t("Looking for your TVs...")}</span>
        {device && <button type="button" className="rc-icon" aria-label={t("Navigation pad")} aria-pressed={!noPad} onClick={() => { setNoPad(!noPad); saveStored(NO_PAD, !noPad); }}><Move /></button>}
        {!guestLink ? <a className="rc-icon" href="/" aria-label={t("Close")}><X /></a>
          // Somebody with TVs of their own gets back to them. For anybody else the link is all there is.
          : auth.isAuthenticated && <button type="button" className="rc-icon" aria-label={t("Close")} onClick={() => { removeStored(GUEST_LINK); setGuestLink(null); }}><X /></button>}
      </header>
      {!config.selfHosted && ready && (closed ? <ClosedNote reason={closed} /> : !device ? (
        <section className="rc-card rc-center">
          <Tv aria-hidden="true" />
          <h2>{connected ? t("No TV is connected") : t("Looking for your TVs...")}</h2>
          <p>{guestLink ? t("Ask your host to open ARVIO on the TV.") : t("Open ARVIO on the TV and turn on Settings > System > Phone remote > Control from ARVIO Web, anywhere.")}</p>
        </section>
      ) : <>
        {devices.length > 1 && <div className="rc-devices" role="radiogroup" aria-label={t("TVs")}>
          {devices.map(({ id, name, playback }) => <button type="button" role="radio" aria-checked={id === device.id} key={id} onClick={() => setChosen(id)}>
            <strong>{name}</strong>{playback && <span>{playback.title}</span>}
          </button>)}
        </div>}
        {wanted && <section className="rc-card rc-wanted">
          <p>{t("Play {title} on {device}?", { title: wanted.title, device: device.name })}</p>
          <div className="rc-row">
            <button type="button" className="rc-main" onClick={() => { send(openCommand(wanted)); setAsked(device.id); }}>{t("Play")}</button>
            <button type="button" onClick={() => setWanted(null)}>{t("Not now")}</button>
          </div>
        </section>}
        <Controls device={device} noPad={noPad} send={send} />
        {!guestLink && <Guests auth={auth} />}
      </>)}
      {ready && !guestLink && (config.selfHosted || closed || !device) && <HomeTvs wanted={wanted} />}
    </main>
  );
}

function ClosedNote({ reason }: { reason: NonNullable<Closed> }) {
  const t = useTranslation();
  if (reason === "linkEnded") return <section className="rc-card rc-center"><h2>{t("This link has ended")}</h2><p>{t("Ask your host for a new one.")}</p></section>;
  return (
    <section className="rc-card rc-center">
      <h2>{t("Control your TVs from anywhere")}</h2>
      <p>{t("With ARVIO Premium you control every TV of your account from any browser, wherever you are, and hand guests a link that ends by itself.")}</p>
      <a className="rc-main" href={reason === "premium" ? "/?view=settings" : "/"}>{reason === "premium" ? t("See ARVIO Premium") : t("Sign in")}</a>
    </section>
  );
}

/** The free remote each TV serves on its own network. */
function HomeTvs({ wanted }: { wanted: RemoteTitle | null }) {
  const t = useTranslation();
  const [tvs, setTvs] = useState<string[]>([]);
  const [typed, setTyped] = useState("");
  useEffect(() => setTvs(homeTvs()), []);
  const save = (next: string[]) => { setTvs(next); saveHomeTvs(next); };
  const address = tvAddress(typed);
  const add = (event: FormEvent) => {
    event.preventDefault();
    if (!address) return;
    save([address, ...tvs.filter((known) => known !== address)]);
    setTyped("");
  };
  return (
    <section className="rc-card">
      <h2>{t("On your home network")}</h2>
      <p>{t("Free, without an account. On the TV, turn on Settings > System > Phone remote. Scan the code there, or enter the address it shows.")}</p>
      {tvs.map((tv) => <div className="rc-row" key={tv}>
        <a className="rc-tv" href={`http://${tv}/${wanted ? titleHash(wanted) : ""}`} rel="noreferrer"><Tv aria-hidden="true" /><span dir="ltr">{tv}</span><ArrowRight aria-hidden="true" /></a>
        <button type="button" className="rc-icon" aria-label={t("Remove")} onClick={() => save(tvs.filter((known) => known !== tv))}><Trash2 /></button>
      </div>)}
      <form className="rc-row" onSubmit={add}>
        <input dir="ltr" inputMode="url" autoComplete="off" value={typed} placeholder="192.168.1.20:8120" aria-label={t("Address shown on the TV")} onChange={(event) => setTyped(event.target.value)} />
        <button type="submit" disabled={!address}>{t("Add")}</button>
      </form>
    </section>
  );
}

const REPEATS = new Set(["up", "down", "left", "right", "volumeup", "volumedown", "rewind", "forward"]);
const KEYS: Record<string, string> = { ArrowUp: "up", ArrowDown: "down", ArrowLeft: "left", ArrowRight: "right", Enter: "ok", Escape: "back", Backspace: "back", " ": "playpause" };

function Key({ name, label, press, className, disabled, children }: { name: string; label: string; press: (key: string) => void; className?: string; disabled?: boolean; children: ReactNode }) {
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined);
  const byPointer = useRef(false);
  const stop = () => clearTimeout(timer.current);
  useEffect(() => stop, []);
  const again = () => { press(name); timer.current = setTimeout(again, 130); };
  return <button type="button" className={className} aria-label={label} disabled={disabled}
    onPointerDown={(event) => { if (event.button) return; byPointer.current = true; press(name); if (REPEATS.has(name)) { stop(); timer.current = setTimeout(again, 400); } }}
    onPointerUp={stop} onPointerLeave={stop} onPointerCancel={stop} onContextMenu={(event) => event.preventDefault()}
    onClick={() => { if (!byPointer.current) press(name); byPointer.current = false; }}>{children}</button>;
}

const STEP = 42;
/** Buttons and a swipe surface at once: a finger that moves steers, one that does not presses, a flick runs on. */
function Pad({ press, children }: { press: (key: string) => void; children: ReactNode }) {
  const touch = useRef<{ x: number; y: number; key?: string; moved?: string; repeated: boolean; trail: Array<{ x: number; y: number; t: number }> } | null>(null);
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined);
  const coast = useRef<Array<ReturnType<typeof setTimeout>>>([]);
  const halt = () => { clearTimeout(timer.current); coast.current.forEach(clearTimeout); coast.current = []; };
  useEffect(() => halt, []);
  const light = ({ currentTarget: pad, clientX, clientY }: PointerEvent<HTMLDivElement>) => {
    const box = pad.getBoundingClientRect();
    pad.style.setProperty("--x", `${((clientX - box.left) / box.width) * 100}%`);
    pad.style.setProperty("--y", `${((clientY - box.top) / box.height) * 100}%`);
  };
  const down = (event: PointerEvent<HTMLDivElement>) => {
    if (event.button || touch.current) return;
    halt();
    event.currentTarget.setPointerCapture(event.pointerId);
    event.currentTarget.classList.add("is-touched");
    light(event);
    const key = (event.target as Element).closest<HTMLElement>("[data-key]")?.dataset.key;
    const from = touch.current = { x: event.clientX, y: event.clientY, key, repeated: false as boolean, trail: [{ x: event.clientX, y: event.clientY, t: event.timeStamp }] };
    if (!key || !REPEATS.has(key)) return;
    const again = () => { from.repeated = true; press(key); timer.current = setTimeout(again, 130); };
    timer.current = setTimeout(again, 400);
  };
  const move = (event: PointerEvent<HTMLDivElement>) => {
    const from = touch.current;
    if (!from || from.repeated) return;
    light(event);
    from.trail = [...from.trail, { x: event.clientX, y: event.clientY, t: event.timeStamp }].filter(({ t }) => event.timeStamp - t < 90);
    const dx = event.clientX - from.x, dy = event.clientY - from.y;
    if (Math.max(Math.abs(dx), Math.abs(dy)) < STEP) return;
    clearTimeout(timer.current);
    from.x = event.clientX;
    from.y = event.clientY;
    from.moved = Math.abs(dx) > Math.abs(dy) ? (dx > 0 ? "right" : "left") : dy > 0 ? "down" : "up";
    press(from.moved);
  };
  const end = (event: PointerEvent<HTMLDivElement>) => {
    const from = touch.current;
    touch.current = null;
    clearTimeout(timer.current);
    event.currentTarget.classList.remove("is-touched");
    if (!from || from.repeated || event.type === "pointercancel") return;
    const { moved } = from;
    if (!moved) { if (from.key) press(from.key); return; }
    const first = from.trail[0], took = first ? event.timeStamp - first.t : 0;
    if (!took) return;
    const across = moved === "left" || moved === "right" ? event.clientX - first.x : event.clientY - first.y;
    const speed = (across / took) * (moved === "left" || moved === "up" ? -1 : 1);
    for (let i = 0, at = 0; i < Math.min(6, Math.floor((speed * 199) / 150)); i++) coast.current.push(setTimeout(press, at += 60 + i * i * 14, moved));
  };
  // From a keyboard or a screen reader a click has no pointer behind it.
  return <div className="rc-pad" dir="ltr" onPointerDown={down} onPointerMove={move} onPointerUp={end} onPointerCancel={end} onContextMenu={(event) => event.preventDefault()}
    onClick={(event) => { const key = (event.target as Element).closest<HTMLElement>("[data-key]")?.dataset.key; if (key && event.detail === 0) press(key); }}>{children}</div>;
}

function Controls({ device, noPad, send }: { device: RemoteDevice; noPad: boolean; send: Send }) {
  const t = useTranslation();
  const [text, setText] = useState("");
  const press = (key: string) => { navigator.vibrate?.(12); send(key === "home" ? { t: "home" } : { t: "key", k: key }); };
  const latest = useRef(press);
  latest.current = press;
  useEffect(() => {
    const listen = (event: KeyboardEvent) => {
      const key = KEYS[event.key];
      if (!key || event.ctrlKey || event.metaKey || event.altKey || (event.target as Element).closest?.("input,select,button,a,summary")) return;
      event.preventDefault();
      latest.current(key);
    };
    document.addEventListener("keydown", listen);
    return () => document.removeEventListener("keydown", listen);
  }, []);
  const key = (name: string, label: string, icon: ReactNode, className?: string, disabled?: boolean) => <Key name={name} label={label} press={press} className={className} disabled={disabled}>{icon}</Key>;
  const playback = device.playback;
  return (
    <div className={`rc-controls${playback ? " is-playing" : ""}`}>
      {playback && <section className="rc-now">
        <div className="rc-title">
          {playback.live && playback.artwork?.startsWith("https://") && <img src={playback.artwork} alt="" referrerPolicy="no-referrer" />}
          <div><strong>{playback.title}</strong><span>{playback.subtitle}</span></div>
        </div>
        {!playback.live && <>
          {playback.duration > 0 && <Timeline device={device} send={send} />}
          <div className="rc-transport" dir="ltr">
            {key("previous", t("Previous episode"), <SkipBack />, undefined, !playback.previous)}
            {key("rewind", t("Rewind"), <><RotateCcw /><span>10</span></>)}
            {key("playpause", playback.playing ? t("Pause") : t("Play"), playback.playing ? <Pause /> : <Play />, "rc-play")}
            {key("forward", t("Fast forward"), <><RotateCw /><span>10</span></>)}
            {key("next", t("Next episode"), <SkipForward />, undefined, !playback.next)}
          </div>
        </>}
        {playback.live && <div className="rc-volume rc-zap" dir="ltr">
          <button type="button" onClick={() => send({ t: "channelstep", by: -1 })}>CH −</button>
          <button type="button" aria-label={t("Last channel")} disabled={!playback.previous} onClick={() => send({ t: "lastchannel" })}><Undo2 /></button>
          <button type="button" onClick={() => send({ t: "channelstep", by: 1 })}>CH +</button>
        </div>}
      </section>}
      {!noPad && <Pad press={press}>
        {([["up", t("Up"), <ChevronUp />], ["left", t("Left"), <ChevronLeft />], ["ok", "OK", "OK"], ["right", t("Right"), <ChevronRight />], ["down", t("Down"), <ChevronDown />]] as const)
          .map(([name, label, icon]) => <button type="button" key={name} data-key={name} className={`is-${name}`} aria-label={label}>{icon}</button>)}
      </Pad>}
      <div className="rc-row rc-keys">
        {!noPad && <>{key("back", t("Back"), <Undo2 />)}{key("home", t("Home"), <Home />)}</>}
        <div className="rc-volume" dir="ltr">{key("volumedown", t("Volume down"), <Volume1 />)}{key("mute", t("Mute"), <VolumeX />)}{key("volumeup", t("Volume up"), <Volume2 />)}</div>
      </div>
      {!noPad && <form className="rc-row" onSubmit={(event) => { event.preventDefault(); if (text) send({ t: "text", v: text }); setText(""); }}>
        <input value={text} maxLength={500} autoComplete="off" enterKeyHint="send" placeholder={t("Type on the TV")} aria-label={t("Type on the TV")} onChange={(event) => setText(event.target.value)} />
        <button type="submit" className="rc-icon" aria-label={t("Send")}><ArrowRight /></button>
      </form>}
      {playback && !playback.live && <Options device={device} send={send} />}
    </div>
  );
}

const clock = (ms: number) => {
  const s = Math.max(0, Math.floor(ms / 1000)), h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60;
  return `${h ? `${h}:${String(m).padStart(2, "0")}` : m}:${String(s % 60).padStart(2, "0")}`;
};

function Timeline({ device, send }: { device: RemoteDevice; send: Send }) {
  const t = useTranslation();
  const [now, setNow] = useState(Date.now);
  const [dragged, setDragged] = useState<number | null>(null);
  useEffect(() => { const timer = setInterval(() => setNow(Date.now()), 500); return () => clearInterval(timer); }, []);
  // The TV's next report takes over from where the finger let go.
  useEffect(() => setDragged(null), [device.at]);
  const duration = device.playback!.duration;
  const position = dragged ?? positionNow(device, Math.max(now, device.at));
  const seek = () => { if (dragged !== null) send({ t: "seek", ms: Math.round(dragged) }); };
  return (
    <div className="rc-timeline">
      <input type="range" min={0} max={duration} step={1000} value={position} style={{ "--at": `${(position / duration) * 100}%` } as CSSProperties} aria-label={t("Position")} aria-valuetext={clock(position)}
        onChange={(event) => setDragged(Number(event.target.value))} onPointerUp={seek} onKeyUp={seek} />
      <span>{clock(position)}</span>
      <span>{t("Ends at {time}", { time: new Date(now + (duration - position) / device.playback!.speed).toLocaleTimeString(uiLocales(), { hour: "numeric", minute: "2-digit" }) })}</span>
      <span>-{clock(duration - position)}</span>
    </div>
  );
}

function Options({ device, send }: { device: RemoteDevice; send: Send }) {
  const t = useTranslation();
  const playback = device.playback!;
  const chosen = (tracks: RemoteTrack[]) => tracks.findIndex((track) => track.selected);
  const pick = (label: string, value: number, options: Array<[number, string]>, change: (value: number) => void) => (
    <label><span>{label}</span><select value={value} onChange={(event) => change(Number(event.target.value))}>
      {options.length <= 12 ? options.map(([option, name]) => <option key={option} value={option}>{name}</option>)
        : [...new Set(options.map(([, name]) => language(name)))].map((group) => <optgroup key={group} label={group}>
          {options.filter(([, name]) => language(name) === group).map(([option, name]) => <option key={option} value={option}>{name}</option>)}
        </optgroup>)}
    </select></label>
  );
  const chips = (label: string, value: number, options: Array<[number, string]>, change: (value: number) => void) => (
    <div className="rc-chips" role="group" aria-label={label}><span>{label}</span><div>
      {options.map(([option, name]) => <button type="button" key={option} aria-pressed={option === value} onClick={() => change(option)}>{name}</button>)}
    </div></div>
  );
  /** Hundreds of subtitles are found by their language first: "English 1", "English · Forced". */
  const language = (name: string) => name.split(/ [-·] | \d+$/)[0];
  const tracks = (list: RemoteTrack[]) => trackNames(list).map((name, index): [number, string] => [index, name]);
  const left = playback.sleepLeft ? Math.max(1, Math.round(playback.sleepLeft / 60_000)) : 0;
  const delay = (by: number) => send({ t: "subtitledelay", ms: Math.max(-120_000, Math.min(120_000, playback.subtitleDelay + by)) });
  return (
    <details className="rc-card rc-options">
      <summary>{t("Playback options")}</summary>
      {playback.subtitles.length > 0 && pick(t("Subtitles"), chosen(playback.subtitles), [[-1, t("Off")], ...tracks(playback.subtitles)], (i) => send({ t: "subtitle", i, label: playback.subtitles[i]?.label }))}
      {chosen(playback.subtitles) >= 0 && <div className="rc-stepper"><span>{t("Subtitle timing")}</span>
        <button type="button" aria-label={t("Earlier")} onClick={() => delay(-250)}>−</button>
        <output dir="ltr">{(playback.subtitleDelay / 1000).toFixed(2)} s</output>
        <button type="button" aria-label={t("Later")} onClick={() => delay(250)}>+</button></div>}
      {playback.audio.length > 1 && pick(t("Audio"), chosen(playback.audio), tracks(playback.audio), (i) => send({ t: "audio", i, label: playback.audio[i]?.label }))}
      {chips(t("Speed"), playback.speed, [0.5, 0.75, 1, 1.25, 1.5, 1.75, 2].map((speed) => [speed, `${speed}×`]), (v) => send({ t: "speed", v }))}
      {chips(t("Sleep timer"), left, [[0, t("Off")], ...[...new Set([...(left ? [left] : []), 15, 30, 45, 60, 90, 120])].map((min): [number, string] => [min, `${min} min`])], (min) => send({ t: "sleep", min }))}
    </details>
  );
}

function Guests({ auth }: { auth: AuthClient }) {
  const t = useTranslation();
  const [guests, setGuests] = useState<RemoteGuest[] | null>(null);
  const [name, setName] = useState("");
  const [hours, setHours] = useState(4);
  const [link, setLink] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const attempt = (work: () => Promise<void>) => { setBusy(true); setNote(""); void work().catch(() => setNote(t("That did not work. Try again."))).finally(() => setBusy(false)); };
  const load = async () => setGuests(await remoteGuests(auth));
  const invite = (event: FormEvent) => {
    event.preventDefault();
    attempt(async () => {
      setLink(`${window.location.origin}/remote#guest=${(await inviteRemoteGuest(auth, name, hours)).link}`);
      setName("");
      await load();
    });
  };
  const share = () => attempt(async () => {
    if (navigator.share) return void await navigator.share({ url: link }).catch(() => {});
    await navigator.clipboard.writeText(link);
    setNote(t("Link copied"));
  });
  const until = (date: string) => new Date(date).toLocaleString(uiLocales(), { weekday: "short", hour: "2-digit", minute: "2-digit" });
  return (
    <details className="rc-card rc-guests" onToggle={(event) => { if (event.currentTarget.open && !guests) attempt(load); }}>
      <summary>{t("Guests")}</summary>
      <p>{t("A guest needs no account. Whoever has the link can use everything in ARVIO on your TVs until it ends or you take it back.")}</p>
      {guests?.map((guest) => <div className="rc-row" key={guest.id}>
        <span className="rc-guest"><strong>{guest.name || t("Guest")}</strong> {t("until {time}", { time: until(guest.expiresAt) })}</span>
        <button type="button" disabled={busy} onClick={() => attempt(async () => { await revokeRemoteGuest(auth, guest.id); setLink(""); await load(); })}>{t("End")}</button>
      </div>)}
      {link && <div className="rc-row"><input readOnly dir="ltr" value={link} aria-label={t("Link for your guest")} onFocus={(event) => event.target.select()} />
        <button type="button" className="rc-main" onClick={share}>{t("Share")}</button></div>}
      <form className="rc-row" onSubmit={invite}>
        <input value={name} maxLength={40} autoComplete="off" placeholder={t("Name")} aria-label={t("Name of your guest")} onChange={(event) => setName(event.target.value)} />
        <select value={hours} aria-label={t("How long the link works")} onChange={(event) => setHours(Number(event.target.value))}>
          {[[1, "1 hour"], [4, "4 hours"], [24, "1 day"], [168, "1 week"]].map(([value, label]) => <option key={value} value={value}>{t(String(label))}</option>)}
        </select>
        <button type="submit" disabled={busy}>{t("Invite")}</button>
      </form>
      <p role="status">{note}</p>
    </details>
  );
}
