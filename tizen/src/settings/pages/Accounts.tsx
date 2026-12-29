// Accounts (Android's AccountsSettings.kt and SettingsActivationDialogs.kt): ARVIO Cloud, the
// services that keep track of what is watched, and what each of them is used for.
import { useCallback, useEffect, useRef, useState } from "react";
import { mdblistClient } from "@/lib/mdblist";
import { useAppPick } from "@/lib/store";
import type { TrackingPreferences } from "@/lib/sync";
import { weTrakrClient, type WeTrakrCode } from "@/lib/wetrakr";
import { CloudSignIn, Qr } from "~/profiles/CloudSignIn";
import { F, Overlay } from "~/ui/focus";
import { Icon, useNow, useStable, useT } from "~/ui/kit";
import { toast } from "~/ui/Toast";
import type { PageProps } from "./index";
import { Above, Single } from "../rows";
import { InputPage } from "../Setup";
import { ConfirmRemove } from "../SourceMenu";

type Service = "trakt" | "simkl" | "mdblist" | "wetrakr";
type Mode = TrackingPreferences["watchlistReadMode"];
interface Code { service: Service; code: string; url: string; qr: string; interval: number; expires: number }
const NAMES: Record<Service, string> = { trakt: "Trakt", simkl: "Simkl", mdblist: "MDBList", wetrakr: "WeTrakr" };
/** "Not yet" from a service while the viewer is still busy on the phone. */
const WAITING = /not approved|not been approved|pending|limiting|slow_down|approve/i;

export function AccountsPage({ placed, work }: PageProps) {
  const t = useT();
  const app = useAppPick("auth", "signOut", "refreshData", "activeProfile", "traktConnected", "traktReconnect", "mdblistConnected", "simklConnected", "trackingPreferences", "updateTrackingPreferences", "deviceCode", "simklDeviceCode", "mdblistDeviceCode",
    "beginTrakt", "pollTrakt", "disconnectTrakt", "beginMdblist", "pollMdblist", "cancelMdblistLink", "connectMdblist", "disconnectMdblist", "beginSimkl", "pollSimkl", "disconnectSimkl");
  const { auth, traktConnected, simklConnected, mdblistConnected, trackingPreferences: tracking } = app;
  const [weTrakr, setWeTrakr] = useState(weTrakrClient.isConnected);
  const connected: Record<Service, boolean> = { trakt: traktConnected, simkl: simklConnected, mdblist: mdblistConnected, wetrakr: weTrakr };
  /** The service being connected: starting, or waiting for its code to be entered. */
  const [linking, setLinking] = useState<Service | null>(null), [weCode, setWeCode] = useState<WeTrakrCode | null>(null), [expires, setExpires] = useState(0);
  const [ended, setEnded] = useState<"expired" | "connected" | null>(null);
  const [asking, setAsking] = useState<"cloud" | "trakt" | "mdblist" | null>(null), [signingIn, setSigningIn] = useState(false), [key, setKey] = useState<string | null>(null), [checking, setChecking] = useState(false);
  const [syncing, setSyncing] = useState<"cloud" | "trakt" | null>(null), [synced, setSynced] = useState("");
  const profileId = app.activeProfile?.id;

  useEffect(() => {
    let live = true;
    weTrakrClient.setProfile(profileId ?? null);
    void weTrakrClient.restoreSession().catch(() => undefined).then(() => { if (live) setWeTrakr(weTrakrClient.isConnected); });
    return () => { live = false; };
  }, [profileId]);

  const { trakt: traktCode, simkl: simklCode, mdblist: mdblistCode } = { trakt: app.deviceCode, simkl: app.simklDeviceCode, mdblist: app.mdblistDeviceCode };
  const code: Code | null = linking === "trakt" && traktCode ? { service: linking, code: traktCode.user_code, url: traktCode.verification_url, qr: `${traktCode.verification_url.replace(/\/+$/, "")}/${traktCode.user_code}`, interval: traktCode.interval, expires }
    : linking === "simkl" && simklCode ? { service: linking, code: simklCode.user_code, url: simklCode.verification_url || "https://simkl.com/pin", qr: simklCode.verification_url || "https://simkl.com/pin", interval: simklCode.interval, expires }
      : linking === "mdblist" && mdblistCode ? { service: linking, code: mdblistCode.user_code, url: mdblistCode.verification_uri, qr: mdblistCode.verification_uri_complete || mdblistCode.verification_uri, interval: mdblistCode.interval, expires }
        : linking === "wetrakr" && weCode ? { service: linking, code: weCode.user_code, url: weCode.verification_url, qr: weCode.verification_url, interval: weCode.interval, expires } : null;

  const stop = useStable(() => { if (linking === "mdblist") app.cancelMdblistLink(); if (linking === "wetrakr" && !weTrakr) void weTrakrClient.disconnect().catch(() => undefined); setLinking(null); setWeCode(null); setEnded(null); });
  useEffect(() => stop, [stop]);
  const start = async (service: Service) => {
    setLinking(service);
    setEnded(null);
    setExpires(0);
    try {
      if (service === "trakt") await app.beginTrakt();
      else if (service === "simkl") await app.beginSimkl();
      else if (service === "mdblist") {
        if (!await mdblistClient.isOAuthConfigured()) { setLinking(null); setKey(""); return; }
        await app.beginMdblist();
      } else setWeCode(await weTrakrClient.begin());
    } catch (error) {
      setLinking(null);
      toast(t(error instanceof Error && error.message ? error.message : "Not connected"), "error");
      if (service === "mdblist") setKey("");
    }
  };
  const finish = useStable(async () => {
    if (linking === "wetrakr") {
      setWeTrakr(true);
      const mode = (value: Mode) => value === "auto" ? "wetrakr" as const : value;
      await app.updateTrackingPreferences({ writeToWeTrakr: true, watchlistReadMode: mode(tracking.watchlistReadMode), continueWatchingReadMode: mode(tracking.continueWatchingReadMode), watchedReadMode: mode(tracking.watchedReadMode) });
      void app.refreshData();
    }
    if (linking === "trakt") { setEnded("connected"); window.setTimeout(() => { setLinking(null); setEnded(null); }, 1500); return; }
    toast(linking === "simkl" ? t("Connected to Simkl!") : `${NAMES[linking!]}: ${t("Connected")}`, "success");
    setLinking(null);
    setWeCode(null);
  });
  const lifetime = linking === "trakt" ? traktCode?.expires_in : linking === "simkl" ? simklCode?.expires_in : linking === "mdblist" ? mdblistCode?.expires_in : weCode?.expires_in;
  useEffect(() => { if (code?.code) setExpires(Date.now() + Math.max(60, Number(lifetime) || 600) * 1000); }, [code?.code]); // eslint-disable-line react-hooks/exhaustive-deps
  // The service is asked whether the code was entered, as often as it allows.
  const ask = useStable((service: Service) => service === "trakt" ? app.pollTrakt() : service === "simkl" ? app.pollSimkl() : service === "mdblist" ? app.pollMdblist() : weTrakrClient.poll(weCode!).then((done) => { if (!done) throw new Error("pending"); }));
  useEffect(() => {
    if (!code || !expires || ended) return undefined;
    let live = true, wait = Math.max(5, Number(code.interval) || 5) * 1000, timer = 0;
    const round = async () => {
      if (Date.now() >= expires) { if (code.service === "trakt") setEnded("expired"); else { toast(t("Trakt activation code expired").replace("Trakt", NAMES[code.service]), "error"); stop(); } return; }
      try { await ask(code.service); if (live) void finish(); return; } catch (error) {
        if (!live) return;
        const text = error instanceof Error ? error.message : "";
        if (/limiting|slow_down/i.test(text)) wait += 5000;
        else if (/expired|denied|invalid|already used/i.test(text)) { toast(t(text), "error"); stop(); return; }
        else if (!WAITING.test(text) && navigator.onLine && code.service === "wetrakr") { toast(t(text), "error"); stop(); return; }
      }
      timer = window.setTimeout(round, wait);
    };
    timer = window.setTimeout(round, wait);
    return () => { live = false; window.clearTimeout(timer); };
  }, [code?.code, expires, ended]); // eslint-disable-line react-hooks/exhaustive-deps

  const dropWeTrakr = async () => {
    await weTrakrClient.disconnect().catch(() => undefined);
    setWeTrakr(false);
    const mode = (value: Mode) => value === "wetrakr" ? "auto" as const : value;
    await app.updateTrackingPreferences({ writeToWeTrakr: false, watchlistReadMode: mode(tracking.watchlistReadMode), continueWatchingReadMode: mode(tracking.continueWatchingReadMode), watchedReadMode: mode(tracking.watchedReadMode) });
  };
  const press = (service: Service) => {
    if (linking) { stop(); return; }
    if (!connected[service]) { void start(service); return; }
    if (service === "trakt" || service === "mdblist") setAsking(service);
    else if (service === "simkl") { app.disconnectSimkl(); toast(t("Disconnected from Simkl"), "success"); }
    else void dropWeTrakr();
  };
  const sync = async (which: "cloud" | "trakt") => {
    if (syncing) return;
    if (which === "cloud" && !auth) { toast(t("Sign in to ARVIO Cloud first"), "info"); return; }
    setSyncing(which);
    if (which === "cloud") toast(t("Forcing cloud sync..."), "info");
    try { await app.refreshData(); if (which === "cloud") { setSynced(t("Cloud sync complete and verified")); toast(t("Cloud sync complete"), "success"); } }
    catch { if (which === "cloud") setSynced(t("Upload complete, but restore failed")); } finally { setSyncing(null); }
  };
  const modes: Mode[] = [...(traktConnected && simklConnected ? ["both" as const] : []), ...(["trakt", "simkl", "wetrakr", "mdblist"] as const).filter((service) => connected[service])];
  const modeName = (mode: Mode) => mode === "both" ? "Trakt + Simkl" : mode === "auto" ? t("Automatic") : NAMES[mode as Service] ?? t("Automatic");
  const route = (feature: "watchlistReadMode" | "continueWatchingReadMode" | "watchedReadMode") => void app.updateTrackingPreferences({ [feature]: modes.length ? modes[(modes.indexOf(tracking[feature]) + 1) % modes.length] : "auto" });
  const tracker = (service: Service, title: string, about: string) => <Single id={service} title={title} about={about} connected={connected[service] ? t("Connected") : undefined} busy={linking === service} value={t("Connect")} onOk={() => press(service)} />;
  const writes = (service: "trakt" | "simkl" | "wetrakr", id: number, field: "writeToTrakt" | "writeToSimkl" | "writeToWeTrakr") => <Single id={id} title={t(`Update ${NAMES[service]} while watching`)} about={t(connected[service] ? `Send progress and watched changes to ${NAMES[service]}.` : `Connect ${NAMES[service]} to enable this.`)}
    on={connected[service] && tracking[field] === true} onOk={() => { if (connected[service]) void app.updateTrackingPreferences({ [field]: !tracking[field] }); }} />;
  const skip = placed.find((setting) => setting.id === 401)!;

  return <div className="set-singles is-wide">
    <Single id={0} title={t("ARVIO Cloud")} about={auth?.email ?? t("Optional account for syncing profiles, add-ons, catalogs and IPTV settings")} connected={auth ? t("Connected") : undefined} value={t("Connect")} onOk={() => auth ? setAsking("cloud") : setSigningIn(true)} />
    <Single id={14} title={t("Force Cloud Sync")} about={syncing === "cloud" ? t("Syncing local and cloud state now") : synced || t(auth ? "Upload local state, then restore from cloud now" : "Sign in to ARVIO Cloud to force sync")} value={t(syncing === "cloud" ? "Syncing" : "Sync")} onOk={() => void sync("cloud")} />
    <Single id={401} title={skip.title} about={skip.about} on={skip.on} onOk={() => work(skip)} />
    {tracker("trakt", "Trakt.tv", t(app.traktReconnect ? "Your Trakt authorization expired or was revoked. Connect Trakt again to resume syncing." : "Sync watch history, progress, and watchlist"))}
    {tracker("mdblist", t("MDBList"), t("Ratings, lists & watch tracking"))}
    {tracker("simkl", "Simkl", t("Full scrobble & anime tracking"))}
    {tracker("wetrakr", "WeTrakr", t("Watchlists, history & playback progress"))}
    <Single id={15} title={t("Force Trakt Sync")} about={t(syncing === "trakt" ? "Syncing Trakt data now…" : "Download full watch history, playback progress and continue watching from Trakt.tv")} value={t(syncing === "trakt" ? "Syncing" : "Sync")} onOk={() => void sync("trakt")} />
    <Single id={5} title={t("Watchlist source")} about={t("Choose which connected service supplies your watchlist.")} value={modeName(tracking.watchlistReadMode)} onOk={() => route("watchlistReadMode")} />
    <Single id={6} title={t("Continue Watching source")} about={t("Choose where playback progress and Up Next are loaded from.")} value={modeName(tracking.continueWatchingReadMode)} onOk={() => route("continueWatchingReadMode")} />
    <Single id={7} title={t("Watched history source")} about={t("Choose which connected service supplies watched badges.")} value={modeName(tracking.watchedReadMode)} onOk={() => route("watchedReadMode")} />
    {writes("trakt", 8, "writeToTrakt")}{writes("simkl", 9, "writeToSimkl")}{writes("wetrakr", 10, "writeToWeTrakr")}
    <Above>
      {(code || (linking === "trakt" && ended)) && <Activation code={code} ended={ended} onRetry={() => void start("trakt")} onClose={stop} onKey={() => { stop(); setKey(""); }} />}
      {key !== null && <InputPage title={t("Connect MDBList")} about={t("Get your API key from mdblist.com/preferences")} save={t("Connect")} busy={checking} onClose={() => setKey(null)}
        fields={[{ id: "field", label: t("Paste your MDBList API key"), value: key, onChange: setKey }]}
        onSave={() => { if (!key.trim() || checking) return; setChecking(true); void app.connectMdblist(key.trim()).then(() => setKey(null), (error: Error) => toast(t(error.message), "error")).finally(() => setChecking(false)); }} />}
      {signingIn && <CloudSignIn onClose={() => setSigningIn(false)} onDone={(restored) => { setSigningIn(false); toast(t(restored ? "Signed in and restored from cloud" : "Signed in successfully"), "success"); }} />}
      {asking && <ConfirmRemove title={t(asking === "cloud" ? "Disconnect ARVIO Cloud?" : asking === "trakt" ? "Disconnect Trakt.tv?" : "Disconnect MDBList?")} text={t(asking === "cloud" ? "You'll need to sign in again to sync your settings." : "Your watch history and lists will no longer sync.")} yes={t("Disconnect")}
        onYes={() => { if (asking === "cloud") app.signOut(); else if (asking === "trakt") app.disconnectTrakt(); else app.disconnectMdblist(); }} onClose={() => setAsking(null)} />}
    </Above>
  </div>;
}

/** The code to enter on a phone, with the time it stays good. */
function Activation({ code, ended, onRetry, onClose, onKey }: { code: Code | null; ended: "expired" | "connected" | null; onRetry: () => void; onClose: () => void; onKey: () => void }) {
  const t = useT(), now = useNow(1000);
  const opened = useRef(0);
  const left = code && code.expires ? Math.max(0, code.expires - Date.now()) : 0;
  if (code && code.expires && !opened.current) opened.current = Math.max(1, left);
  const service = code?.service ?? "trakt";
  const text = useCallback((url: string) => service === "simkl" ? t("Visit %1$s on your phone or computer and enter this code:", /user_code=/.test(url) ? "simkl.com/pin" : url) : service === "mdblist" ? t("Visit %1$s on your phone or computer and enter this code:", url)
    : t("Scan the QR code with your phone. It already contains the code. Or open %1$s and enter it.", url), [service, t]);
  void now;
  return <Overlay onClose={onClose} className="scrim"><div className="activation">
    <h2>{t(service === "trakt" ? "Connect Trakt.tv" : `Connect ${NAMES[service]}`)}</h2>
    {ended ? <div className="activation-end"><span className={ended === "connected" ? "is-good" : ""}><Icon name={ended === "connected" ? "check" : "timer"} size={26} /></span><b>{t(ended === "connected" ? "Trakt connected" : "Trakt activation code expired")}</b></div>
      : <><p>{text(code!.url)}</p><div className="activation-code"><div className="setup-qr"><Qr text={code!.qr} /></div><div className="grow">
        <strong>{code!.code}</strong>
        <small><span className="grow">{t("Waiting for authorization")}</span>{code!.expires > 0 && <b>{Math.floor(left / 60000)}:{String(Math.floor(left / 1000) % 60).padStart(2, "0")}</b>}</small>
        {code!.expires > 0 && <i><i style={{ width: `${left / opened.current * 100}%` }} /></i>}
      </div></div></>}
    {ended !== "connected" && <div className="activation-buttons" data-group="">
      {ended === "expired" && <F className="activation-button is-main" auto onOk={onRetry}><span>{t("Retry")}</span></F>}
      <F className={`activation-button ${ended ? "" : "is-main"}`} auto={!ended} onOk={onClose}><span>{t("Cancel")}</span></F>
      {service === "mdblist" && <F className="activation-button" onOk={onKey}><span>{t("Enter API Key manually")}</span></F>}
    </div>}
  </div></Overlay>;
}
