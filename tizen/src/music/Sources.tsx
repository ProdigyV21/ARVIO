// Where Music plays from: adding an add-on or an own server, and the list of them in Settings
// (Android's TvConnectView and MusicSources.kt).
import { useEffect, useRef, useState } from "react";
import { musicLibrary, syncMusicProfile, useMusicLibrary } from "@/lib/music/library";
import type { MusicServerType } from "@/lib/music/types";
import { useAppPick } from "@/lib/store";
import { Choices, Pill } from "~/ui/Choices";
import { F, focusElement, Overlay } from "~/ui/focus";
import type { IconName } from "~/ui/icons";
import { Icon, Spinner, useAccent, useT, type T } from "~/ui/kit";
import { isPale, textOn } from "./cover";
import { Field } from "./Field";
import { serverText } from "./Library";
import { Chip, Round } from "./parts";
import { addAddon, closePrompt, connect, connectView, disconnect, removeAddon, startWithFreeMusic, useMusicPage } from "./store";

type Kind = "addon" | MusicServerType;
const KINDS: Array<[Kind, string]> = [["addon", "Add-on"], ["SUBSONIC", "Navidrome"], ["JELLYFIN", "Jellyfin"]];
export function Connect({ onTop }: { onTop?: () => void }) {
  const t = useT(), { busy, problem } = useMusicPage();
  const [kind, setKind] = useState<Kind>("addon"), [url, setUrl] = useState(""), [name, setName] = useState(""), [password, setPassword] = useState("");
  const addon = kind === "addon", ready = Boolean(url.trim()) && (addon || Boolean(name.trim())) && !busy;
  const first = useRef<HTMLDivElement | null>(null);
  useEffect(() => { focusElement(first.current, true); }, []);
  const submit = () => { if (!ready) return; if (kind === "addon") void addAddon(url.trim()); else void connect(kind, url.trim(), name.trim(), password); };
  return <div className="m-connect">
    <div>
      <span><Icon name="libraryMusic" size={42} /></span>
      <h1>{t("Your own music in ARVIO")}</h1>
      <p>{t("Play music from music add-ons you add, just like film add-ons, or from your own server (Navidrome and other Subsonic servers, or Jellyfin). ARVIO itself does not provide any music.")}</p>
      <small>{t("Music add-ons you add on your phone show up on this TV too. Or add a source here with the remote.")}</small>
    </div>
    <div>
      <div className="m-kinds" data-group="" onFocus={onTop}><Round icon="arrowBack" onOk={() => connectView(false)} />{KINDS.map(([value, label]) => <Chip key={value} label={t(label)} chosen={value === kind} elementRef={value === "addon" ? first : undefined} onOk={() => setKind(value)} />)}</div>
      <Field value={url} onChange={setUrl} label={t(addon ? "Add-on address" : "Server address")} placeholder={t(addon ? "https://…/manifest.json" : "e.g. 192.168.1.10:4533")} onDone={addon ? submit : undefined} />
      {!addon && <><Field value={name} onChange={setName} label={t("Username")} /><Field value={password} onChange={setPassword} label={t("Password")} password onDone={submit} /></>}
      {problem && <em>{t(addon ? "Could not add the add-on: %1$s" : "Could not connect: %1$s", problem)}</em>}
      <div className="m-connect-end">{busy ? <Spinner size={28} /> : <Pill label={t(addon ? "Add an add-on" : "Connect")} icon="libraryMusic" filled off={!ready} onOk={submit} />}</div>
    </div>
  </div>;
}

/** Nothing to play from yet: free music, or an own source. */
export function SourcePrompt() {
  const t = useT(), { busy, problem } = useMusicPage();
  return <Choices stay title={t("Music needs a source")} onClose={closePrompt}
    text={busy ? t("Connecting…") : problem ? t("Could not add the add-on: %1$s", problem) : t("Start right away with Audius, where artists share their music for free. Or add your own server or music add-on. ARVIO itself does not provide any music.")}
    items={[
      { label: t("Start with free music (Audius)"), icon: "play", run: () => void startWithFreeMusic() },
      { label: t("Add your own source"), icon: "libraryMusic", run: () => { closePrompt(); connectView(true); } }, { label: t("Cancel"), icon: "close", run: closePrompt }
    ]} />;
}

// ── In Settings ──

/** Keeps Music's sources those of this profile, wherever they are shown. */
export function useMusicSources() {
  const { auth, activeProfile, settings } = useAppPick("auth", "activeProfile", "settings"), library = useMusicLibrary();
  useEffect(() => { syncMusicProfile(auth?.userId, activeProfile?.id, settings.language || "en-US", settings.homeServers); }, [auth?.userId, activeProfile?.id, settings.language, settings.homeServers]);
  return library;
}
const serverName = (t: T, type: MusicServerType) => t(type === "JELLYFIN" ? "Jellyfin" : "Navidrome");
export const sourceNames = (t: T, { server, addons }: Pick<ReturnType<typeof musicLibrary.get>, "server" | "addons">) => [server && serverName(t, server.type), ...addons.map((addon) => addon.name)].filter(Boolean).join(", ") || t("No sources yet");

export function MusicSources({ onClose }: { onClose: () => void }) {
  const t = useT(), library = useMusicSources(), { connecting } = useMusicPage(), accent = useAccent(), { server } = library;
  useEffect(() => () => connectView(false), []);
  const pale = isPale(accent), row = (key: string, icon: IconName, title: string, about: string, action: string, onOk: () => void) =>
    <div key={key} className="m-source"><Icon name={icon} size={22} /><span className="grow"><b>{title}</b><small>{about}</small></span><F className="m-source-out" onOk={onOk}>{action}</F></div>;
  return <Overlay className="music m-sources" onClose={() => { if (connecting) connectView(false); else onClose(); }}>
    <div className="m-sources-in" style={{ ["--accent" as string]: accent, ["--on-accent" as string]: textOn(accent), ["--fill" as string]: pale ? "rgba(255, 255, 255, .3)" : accent }}>
      {connecting ? <Connect /> : <>
        <div className="m-sources-top"><F className="m-back" onOk={onClose}><Icon name="arrowBack" size={24} /></F><h1>{t("Music sources")}</h1></div>
        <div className="m-sources-list" data-scroll="y">
          {!server && !library.addons.length && <p>{t("No sources yet")}</p>}
          {server && row("server", "dns", serverName(t, server.type), t("Connected to %1$s as %2$s", serverText(server.baseUrl), server.username), t("Disconnect server"), disconnect)}
          {library.addons.map((addon) => row(addon.baseUrl, "extension", addon.name, serverText(addon.baseUrl).split("/")[0], t("Remove"), () => removeAddon(addon.baseUrl)))}
          <F className="m-source-add" auto onOk={() => connectView(true)}><Icon name="add" size={24} /><span>{t("Add source")}</span></F>
        </div>
      </>}
    </div>
  </Overlay>;
}
