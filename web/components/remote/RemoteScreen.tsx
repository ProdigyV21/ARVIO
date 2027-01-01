"use client";
import "./remote.css";
import { ArrowRight, Check, Trash2, Tv, X } from "lucide-react";
import { useEffect, useMemo, useRef, useState, type FormEvent, type MutableRefObject } from "react";
import { availablePlans, PlanPicker } from "@/components/shell/PremiumPlans";
import { AuthClient, SESSION_KEY, sessionFromPortal } from "@/lib/auth";
import { config, getAuthPortalUrl } from "@/lib/config";
import { HttpError } from "@/lib/http";
import { LanguageProvider, useDirection, useLanguage, useTranslation } from "@/lib/i18n";
import { openLiveChannel } from "@/lib/liveSync";
import {
  homeTvs, inviteRemoteGuest, markRemoteUsed, readRemoteMessage, readTitleHash, remoteAccess, remoteCalls, remoteGuests, revokeRemoteGuest, saveHomeTvs, titleHash, tvAddress,
  type RemoteDevice, type RemoteGuest, type RemoteTitle
} from "@/lib/remote";
import remotePage from "@/lib/remotePage.json";
import { loadStored, removeStored, saveStored } from "@/lib/storage";
import { uiLocales } from "@/lib/uiLocale";

const GUEST_LINK = "arvio.web.remote.guest";
const LAST_TV = "arvio.web.remote.tv";
/** A ticket opens the relay for five minutes. */
const RENEW_MS = 4 * 60_000;
const PRESS_KEEPS_MS = 5_000;
const TVS_REPORT_MS = 3_000;
const LOST_AFTER_MS = 3_000;
type Calls = ReturnType<typeof remoteCalls>;
/** What the TV's page finds here: its calls, and the buttons only a page inside ARVIO has. */
type PageHost = Pick<Calls, "call"> & { wanted?: RemoteTitle | null; opened?: () => void; close?: () => void; tvs?: () => void; guests?: () => void };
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
  const [ready, setReady] = useState(false);
  const [closed, setClosed] = useState<Closed>(null);
  const [connected, setConnected] = useState(false);
  /** Gone for longer than a renewal takes. */
  const [lost, setLost] = useState(false);
  const [devices, setDevices] = useState<RemoteDevice[]>([]);
  const [chosen, setChosen] = useState("");
  const [shown, setShown] = useState<RemoteDevice>();
  const [panel, setPanel] = useState(false);
  /** Asked again after a visit to the checkout. */
  const [visit, setVisit] = useState(0);
  const channel = useRef<ReturnType<typeof openLiveChannel> | null>(null);
  const calls = useRef<Calls | null>(null);
  /** Pressed while the channel was coming back. */
  const waiting = useRef<Array<{ text: string; at: number }>>([]);

  useEffect(() => {
    const { hash } = window.location;
    if (hash.startsWith("#guest=")) saveStored(GUEST_LINK, hash.slice(7));
    const session = config.selfHosted ? null : sessionFromPortal(hash);
    if (session) { saveStored(SESSION_KEY, session); auth.session = session; }
    setWanted(readTitleHash(hash));
    // A guest link is a key: it does not stay in the address bar and the history.
    if (hash) window.history.replaceState(null, "", window.location.pathname);
    setGuestLink(loadStored<string | null>(GUEST_LINK, null));
    setChosen(loadStored(LAST_TV, ""));
    setReady(true);
    // A new link pasted into this tab changes only the hash, which loads nothing by itself.
    const reload = () => window.location.reload();
    window.addEventListener("hashchange", reload);
    return () => window.removeEventListener("hashchange", reload);
  }, [auth]);

  useEffect(() => {
    if (!ready || config.selfHosted) return;
    if (!guestLink && !auth.isAuthenticated) { setClosed("signedOut"); return; }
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
        calls.current?.reconnected();
        // Every TV reports to a remote that joins; one that does not went away while nobody could say so.
        settled = setTimeout(() => setDevices((known) => known.filter(({ at }) => at >= since)), TVS_REPORT_MS);
      },
      onText: (text) => { calls.current?.hear(text); setDevices((known) => readRemoteMessage(known, text)); }
    });
    channel.current = opened;
    // Closing reports a lost connection too.
    return () => { opened.close(); clearTimeout(settled); channel.current = null; setDevices([]); setLost(false); };
  }, [auth, guestLink, ready, visit]);

  useEffect(() => {
    if (closed !== "premium") return;
    const again = () => { if (!document.hidden) setVisit((count) => count + 1); };
    document.addEventListener("visibilitychange", again);
    return () => document.removeEventListener("visibilitychange", again);
  }, [closed]);

  // Closing it gives the keyboard back to the TV.
  useEffect(() => { if (!panel) document.querySelector<HTMLIFrameElement>(".rc-tv-page iframe")?.contentWindow?.focus(); }, [panel]);
  // A TV that drops out stays on screen, out of reach, until it returns or another one is picked: no press may land on a TV nobody chose.
  const device = devices.find(({ id }) => id === chosen) ?? devices.find(({ id }) => id === shown?.id) ?? (devices.length ? shown : undefined) ?? devices[0];
  useEffect(() => setShown(device), [device]);
  useEffect(() => { if (device && !guestLink) markRemoteUsed(); }, [device, guestLink]);
  const send = (to: string, command: Record<string, unknown>) => {
    // The TV in use stays the one in use when the one picked last time turns up.
    if (command.t !== "browse") setChosen(to);
    const text = JSON.stringify({ to, command });
    // Looking something up is asked again by itself (remoteCalls.reconnected).
    if (!channel.current?.send(text) && command.t !== "browse") waiting.current = [...waiting.current.slice(-4), { text, at: Date.now() }];
  };
  // Somebody with TVs of their own gets back to them from a guest link. For anybody else the link is all there is.
  const close = !guestLink ? () => window.location.assign("/") : auth.isAuthenticated ? () => { removeStored(GUEST_LINK); setGuestLink(null); } : undefined;

  // Stays when the TV goes: a guest link is shown only once.
  const tvs = panel && <Panel devices={devices} chosen={device?.id} auth={guestLink ? null : auth} onChoose={(id) => { setChosen(id); saveStored(LAST_TV, id); setPanel(false); }} onClose={() => setPanel(false)} />;
  return <>{device ? (
    <TvRemote key={device.id} device={device} lost={lost || !devices.includes(device)} send={send} calls={calls} host={{ wanted, opened: () => setWanted(null), close, tvs: () => setPanel(true), ...(guestLink ? {} : { guests: () => setPanel(true) }) }} />
  ) : (
    <main className="rc">
      <header className="rc-head">
        <h1>{t("TV remote")}</h1>
        {close && <button type="button" className="rc-icon" aria-label={t("Close")} onClick={close}><X /></button>}
      </header>
      {!config.selfHosted && ready && (closed ? <ClosedNote reason={closed} /> : (
        <section className="rc-card rc-center">
          <Tv aria-hidden="true" />
          <h2>{connected ? t("No TV is connected") : t("Looking for your TVs...")}</h2>
          <p>{guestLink ? t("Ask your host to open ARVIO on the TV.") : t("Open ARVIO on the TV and turn on Settings > System > Phone remote > Control from ARVIO Web, anywhere.")}</p>
        </section>
      ))}
      {ready && !guestLink && <HomeTvs wanted={wanted} />}
    </main>
  )}{tvs}</>;
}

/** Keyed by the TV: another one starts the page anew. */
function TvRemote({ device, lost, send, calls, host }: { device: RemoteDevice; lost: boolean; send: (to: string, command: Record<string, unknown>) => void; calls: MutableRefObject<Calls | null>; host: Omit<PageHost, "call"> }) {
  const [mine] = useState(() => remoteCalls((command) => send(device.id, command)));
  useEffect(() => { calls.current = mine; return () => { calls.current = null; }; }, [calls, mine]);
  useEffect(() => mine.update(device, lost), [mine, device, lost]);
  // One object for the life of the page.
  const [page] = useState<PageHost>(() => ({ ...host, call: mine.call }));
  return <main className="rc-tv-page"><TvPage host={page} /></main>;
}

/** The page every TV serves at home, app/src/main/assets/remote/index.html: one remote, two ways to the TV. */
function TvPage({ host, preview }: { host: PageHost; preview?: boolean }) {
  const t = useTranslation();
  const language = useLanguage();
  const rtl = useDirection() === "rtl";
  const html = useMemo(() => {
    const texts = Object.fromEntries(Object.entries({ ...remotePage.texts, guests: "Guests" }).map(([key, text]) => [key, t(text)]));
    // Embedded in a <script>: "</" must not close it early.
    const setup = JSON.stringify({ web: true, lang: uiLocales()?.[0] ?? language, rtl, texts }).replace(/</g, "\\u003c");
    return remotePage.html.replace("url(/inter.ttf)", "local(Inter)").replace("/*CONFIG*/null", () => setup);
  }, [t, language, rtl]);
  return <iframe className="rc-page" title={t("TV remote")} srcDoc={html} ref={(frame) => { if (frame) Object.assign(frame, { arvio: host }); }}
    onLoad={({ currentTarget: frame }) => {
      if (preview) return;
      // A page in a frame is not told about the notch and the home bar.
      const { paddingTop, paddingBottom } = getComputedStyle(frame.parentElement!);
      frame.contentDocument?.documentElement.style.setProperty("--top", paddingTop);
      frame.contentDocument?.documentElement.style.setProperty("--bottom", paddingBottom);
      // Not away from the panel, which stays open while a TV comes back.
      if (!document.querySelector("dialog[open]")) frame.contentWindow?.focus();
    }} />;
}

const PREVIEW_ART = `data:image/svg+xml,${encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 160 90"><defs><linearGradient id="a" x2="0" y2="1"><stop stop-color="#1c2559"/><stop offset=".55" stop-color="#b0567d"/><stop offset="1" stop-color="#ffb27a"/></linearGradient></defs><path fill="url(#a)" d="M0 0h160v90H0z"/><circle cx="104" cy="40" r="11" fill="#ffe9c4"/><path fill="#5a3a68" d="M0 62l30-22 24 18 28-26 34 30 20-14 24 16v26H0z"/><path fill="#2a2046" d="M0 74l38-16 34 14 40-18 48 20v16H0z"/></svg>')}`;
const PREVIEW: PageHost = {
  call: async (path) => {
    const body = path.startsWith("/browse/") ? { watching: [], saved: [], rows: [] } : path === "/state?v=" ? {
      v: "1", device: "TV", playback: { title: "The Long Way Home", subtitle: "S1 E4", artwork: PREVIEW_ART, playing: true, position: 1_260_000, duration: 3_120_000, speed: 1, audio: [], subtitles: [], sources: [], next: true, previous: true }
    } : await new Promise<never>(() => {});
    return { ok: true, status: 200, json: async () => body };
  }
};

function ClosedNote({ reason }: { reason: NonNullable<Closed> }) {
  const t = useTranslation();
  const [plan, setPlan] = useState(() => availablePlans()[0]);
  if (reason === "linkEnded") return <section className="rc-card rc-center"><h2>{t("This link has ended")}</h2><p>{t("Ask your host for a new one.")}</p></section>;
  const signIn = `${getAuthPortalUrl()}?redirect_uri=${encodeURIComponent(`${window.location.origin}/remote`)}`;
  return (
    <section className="rc-offer">
      <div className="rc-preview" inert aria-hidden="true"><TvPage host={PREVIEW} preview /></div>
      <div className="rc-pitch">
        <h2>{t("Control your TVs from anywhere")}</h2>
        <p>{t("With ARVIO Premium you control every TV of your account from any browser, wherever you are, and hand guests a link that ends by itself.")}</p>
        <p>{t("Browse and search, pick an episode or a channel, and steer what plays.")}</p>
        {reason === "signedOut" && <a className="rc-main" href={signIn}>{t("Sign in")}</a>}
        {config.paywallEnabled && <PlanPicker plan={plan} onChange={setPlan}>
          <a className="paywall-primary" href={`/?premium_plan=${plan}`}>{plan === "yearly" ? t("Get the 12-month pass") : plan === "lifetime" ? t("Get lifetime Premium") : t("Subscribe monthly")} <ArrowRight size={16} /></a>
        </PlanPicker>}
      </div>
    </section>
  );
}

function Panel({ devices, chosen, auth, onChoose, onClose }: { devices: RemoteDevice[]; chosen?: string; auth: AuthClient | null; onChoose: (id: string) => void; onClose: () => void }) {
  const t = useTranslation();
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => { const element = dialog.current; if (element && !element.open) element.showModal(); }, []);
  return (
    <dialog ref={dialog} className="rc rc-panel" aria-label={t("TVs")} onClose={onClose} onClick={(event) => { if (event.target === event.currentTarget) dialog.current?.close(); }}>
      <div className="rc-sheet">
        <header className="rc-head">
          <h1>{t("TVs")}</h1>
          <button type="button" className="rc-icon" aria-label={t("Close")} onClick={() => dialog.current?.close()}><X /></button>
        </header>
        <div className="rc-devices">
          {devices.map(({ id, name, playback }) => <button type="button" aria-pressed={id === chosen} key={id} onClick={() => onChoose(id)}>
            <Tv aria-hidden="true" /><span><strong>{name}</strong>{playback && <small>{playback.title}</small>}</span>{id === chosen && <Check aria-hidden="true" />}
          </button>)}
        </div>
        {auth && <Guests auth={auth} />}
      </div>
    </dialog>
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

function Guests({ auth }: { auth: AuthClient }) {
  const t = useTranslation();
  const [guests, setGuests] = useState<RemoteGuest[]>([]);
  const [name, setName] = useState("");
  const [hours, setHours] = useState(4);
  const [link, setLink] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const attempt = (work: () => Promise<void>) => { setBusy(true); setNote(""); void work().catch(() => setNote(t("That did not work. Try again."))).finally(() => setBusy(false)); };
  const load = async () => setGuests(await remoteGuests(auth));
  // eslint-disable-next-line react-hooks/exhaustive-deps
  useEffect(() => attempt(load), []);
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
    <section className="rc-guests">
      <h2>{t("Guests")}</h2>
      <p>{t("A guest needs no account. Whoever has the link can see and use everything in ARVIO on your TVs until it ends or you take it back.")}</p>
      {guests.map((guest) => <div className="rc-row" key={guest.id}>
        <span className="rc-guest"><strong>{guest.name || t("Guest")}</strong> {t("until {time}", { time: until(guest.expiresAt) })}</span>
        <button type="button" disabled={busy} onClick={() => attempt(async () => { await revokeRemoteGuest(auth, guest.id); setLink(""); await load(); })}>{t("End")}</button>
      </div>)}
      {link && <div className="rc-row"><input readOnly dir="ltr" value={link} aria-label={t("Link for your guest")} onFocus={(event) => event.target.select()} />
        <button type="button" className="rc-main" onClick={share}>{t("Share")}</button></div>}
      <form className="rc-row" onSubmit={invite}>
        <input value={name} maxLength={40} autoComplete="off" placeholder={t("Name")} aria-label={t("Name of your guest")} onChange={(event) => setName(event.target.value)} />
        <select value={hours} aria-label={t("How long the link works")} onChange={(event) => setHours(Number(event.target.value))}>
          {([[1, 1, "hour"], [4, 4, "hour"], [24, 1, "day"], [168, 1, "week"]] as const).map(([value, count, unit]) => <option key={value} value={value}>{count.toLocaleString(uiLocales(), { style: "unit", unit, unitDisplay: "long" })}</option>)}
        </select>
        <button type="submit" disabled={busy}>{t("Invite")}</button>
      </form>
      <p role="status">{note}</p>
    </section>
  );
}
