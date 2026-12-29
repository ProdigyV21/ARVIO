// "Who's watching?": choosing, managing and unlocking profiles, and connecting to ARVIO Cloud.
import { useEffect, useLayoutEffect, useRef, useState, type CSSProperties } from "react";
import { glowOf } from "@/lib/avatars";
import { guardingProfile, isGuarded, needsParent } from "@/lib/parentGate";
import { pinAttempts } from "@/lib/pinAttempts";
import { startProfileChoose } from "@/lib/profileChoose";
import { hashProfilePin } from "@/lib/profilePin";
import { MAX_PROFILES } from "@/lib/store/profiles";
import { ProfileCloudSaveError, authClient, useAppPick } from "@/lib/store";
import type { Profile } from "@/lib/types";
import { exitApp } from "~/platform/tv";
import { F, focusElement, useKeys, type Press } from "~/ui/focus";
import { Avatar, Icon, useT } from "~/ui/kit";
import { toast } from "~/ui/Toast";
import { CloudSignIn } from "./CloudSignIn";
import { Editor } from "./Editor";
import { PinPad } from "./PinPad";
import { Glow, Heading, Pill, useReady } from "./parts";
import { adoptSession, restoreFailed, restored, store } from "./signIn";

/** A PIN that is asked for, and what it opens. */
interface PinRequest {
  profile: Profile;
  parent: boolean;
  title: string;
  open: (profile: Profile, pin: string) => void;
  /** "Forgot PIN?": first sign in to the account, then choose a new PIN. */
  step: "enter" | "account" | "new";
}
const locked = (profile: Profile) => Boolean(profile.isLocked && profile.pin);
const frame = () => new Promise((resolve) => requestAnimationFrame(resolve));

export function Profiles({ connect = false }: { connect?: boolean }) {
  const t = useT();
  const { profiles, activeProfile, manageMode, setManageMode, selectProfile, updateProfile, backToProfiles, auth } = useAppPick("profiles", "activeProfile", "manageMode", "setManageMode", "selectProfile", "updateProfile", "backToProfiles", "auth");
  const [editing, setEditing] = useState<{ profile: Profile | null } | null>(null);
  const [request, setRequest] = useState<PinRequest | null>(null);
  const [cloud, setCloud] = useState(connect);
  const [failed, setFailed] = useState(restoreFailed);
  const [syncing, setSyncing] = useState(false);
  const [opening, setOpening] = useState<string | null>(null);
  const busy = useRef(false);
  const latest = useRef(selectProfile);
  latest.current = selectProfile;
  // The kids profile whose parent PIN was given: not asked again for it until the parent is done
  // managing or adding, because then the device goes back to the child.
  const unlocked = useRef<string | null>(null);
  useEffect(() => { if (!manageMode && !editing && !request) unlocked.current = null; }, [manageMode, editing, request]);
  const ready = useReady(`${Boolean(editing)}${request?.step}${cloud}`);
  const ifReady = (action: () => void) => { if (ready() && !busy.current) action(); };

  // On the one that was used last here.
  const last = profiles.find((profile) => profile.id === activeProfile?.id)
    ?? profiles.reduce<Profile | null>((best, profile) => (profile.lastUsedAt ?? 0) > (best?.lastUsedAt ?? 0) ? profile : best, null);
  const [created, setCreated] = useState<string | null>(null);
  const [lit, setLit] = useState<{ id: string | null; x: number }>({ id: null, x: 0.5 });
  const light = profiles.find((profile) => profile.id === (lit.id ?? last?.id)) ?? profiles[0];
  const tileOf = (id: string) => document.querySelector<HTMLElement>(`[data-profile-id="${CSS.escape(id)}"]`);
  const covered = Boolean(editing || request || cloud);
  const ids = profiles.map((profile) => profile.id).join(" ");
  // A new profile, or the first moment: on the one that was used last. A closed window gives the
  // focus back by itself, unless what opened it is gone.
  const settled = useRef(false);
  useLayoutEffect(() => {
    if (covered) return undefined;
    const place = () => {
      if (created && tileOf(created)) { focusElement(tileOf(created), true); setCreated(null); return; }
      const focus = document.activeElement;
      if (focus && focus !== document.body && focus.isConnected) return;
      focusElement(tileOf(last?.id ?? profiles[0]?.id ?? "add") ?? tileOf("add"), true);
    };
    if (!settled.current) { settled.current = true; place(); return undefined; }
    const timer = window.setTimeout(place, 40);
    return () => window.clearTimeout(timer);
  }, [ids, covered, created]); // eslint-disable-line react-hooks/exhaustive-deps

  useKeys(({ key }) => {
    if (key !== "back") return false;
    if (busy.current) return true;
    if (manageMode) setManageMode(false); else exitApp();
    return true;
  }, !covered);

  /** Plays the choose animation and opens Home underneath it. */
  const enter = async (profile: Profile, pin?: string) => {
    if (busy.current) return;
    busy.current = true;
    const tile = tileOf(profile.id)?.querySelector<HTMLElement>(".tile-picture");
    const choose = tile ? startProfileChoose(tile, glowOf(profile), Boolean(profile.isKidsProfile)) : null;
    setOpening(profile.id);
    try {
      await choose?.arrived;
      // Until the account's profiles are read, this is the list of the last time.
      if (!store().cloudProfilesHydrated) await restored(15_000);
      await latest.current(profile, pin);
      // Not opened (its message says why): this screen is still there.
      for (let frames = 0; frames < 40 && document.querySelector(".profiles"); frames++) await frame();
      if (document.querySelector(".profiles")) choose?.cancel();
      else await choose?.leave();
    } catch { choose?.cancel(); } finally { busy.current = false; setOpening(null); }
  };

  /** What a kids profile's parent PIN guards: true when `action` waits for that PIN. */
  const askParentFirst = (action: () => void, target?: Profile) => {
    const guard = guardingProfile(profiles, last?.id ?? null);
    if (!guard || guard.id === unlocked.current || (target && !needsParent(guard, target))) return false;
    setRequest({ profile: guard, parent: true, step: "enter", title: t("Ask a grown-up for the parent PIN"), open: () => { unlocked.current = guard.id; action(); } });
    return true;
  };
  const askPin = (profile: Profile, open: PinRequest["open"]) => setRequest({ profile, parent: false, step: "enter", title: t("Hi %1$s, enter your PIN", profile.name), open });
  const openProfile = (profile: Profile) => {
    if (askParentFirst(() => openProfile(profile), profile)) return;
    if (locked(profile)) askPin(profile, (opened, pin) => void enter(opened, pin)); else void enter(profile);
  };
  const editProfile = (profile: Profile) => {
    // A kids profile's restrictions belong to the parent: their PIN opens the editor, not its own.
    if (isGuarded(profile) && profile.id !== unlocked.current) setRequest({ profile, parent: true, step: "enter", title: t("Parent PIN"), open: (opened) => { unlocked.current = opened.id; setEditing({ profile: opened }); } });
    else if (!isGuarded(profile) && locked(profile)) askPin(profile, (opened) => setEditing({ profile: opened }));
    else setEditing({ profile });
  };
  const add = () => { if (!askParentFirst(() => setEditing({ profile: null }))) setEditing({ profile: null }); };
  const manage = () => { if (manageMode || !askParentFirst(() => setManageMode(true))) setManageMode(!manageMode); };

  const saveNewPin = async (pending: PinRequest, pin: string) => {
    const hashed = await hashProfilePin(pin);
    const updated: Profile = pending.parent ? { ...pending.profile, parentPin: hashed } : { ...pending.profile, pin: hashed, isLocked: true };
    pinAttempts.clear(pending.parent ? pending.profile.parentPin : pending.profile.pin);
    let saved = updated;
    try { saved = await updateProfile(updated); } catch (error) {
      if (!(error instanceof ProfileCloudSaveError)) return toast(t("Could not save this profile."), "error", true);
      saved = error.profile;
    }
    setRequest(null);
    pending.open(saved, pin);
  };
  const retry = async () => {
    if (syncing || !authClient.session) return;
    setSyncing(true);
    const worked = await adoptSession(authClient.session);
    setSyncing(false);
    setFailed(!worked);
    toast(t(worked ? "Cloud sync complete" : "Signed in, but cloud restore failed"), worked ? "success" : "error", true);
  };
  useEffect(() => { let open = true; if (auth) void restored().then((worked) => { if (open) setFailed(!worked && restoreFailed()); }); return () => { open = false; }; }, [auth]);
  const closeCloud = () => { setCloud(false); if (connect) backToProfiles(); };

  // Down goes to the first button, also from the outer tiles.
  const down = ({ key }: Press) => key === "down" && focusElement(document.querySelector(".profiles-column > .profile-pill"));
  const chosen = profiles.findIndex((profile) => profile.id === opening);
  const away = (index: number): CSSProperties => ({ ["--far" as string]: Math.abs(index - chosen) });
  return <div className={`profiles ${opening ? "is-opening" : ""}`}>
    {light && !opening && <Glow color={glowOf(light)} x={lit.x} y={0.48} />}
    <div className="profiles-column">
      <img className="profiles-wordmark profiles-around" src="arvio-wordmark.svg" alt="ARVIO" />
      <div className="profiles-around"><Heading large>{t(manageMode ? "Manage Profiles" : "Who's watching?")}</Heading></div>
      <div className="profile-tiles" data-scroll="x" data-edge="96" data-group="" data-lock="x" data-keep="">
        {profiles.map((profile, index) => <div key={profile.id} className={`tile-place ${index === chosen ? "is-chosen" : ""}`} style={{ animationDelay: `${100 + 55 * index}ms`, ...away(index) }}>
          <F className="profile-tile" onKey={down} data-profile-id={profile.id} start={profile.id === last?.id}
            onFocus={(event) => { const box = event.currentTarget.getBoundingClientRect(); setLit({ id: profile.id, x: (box.left + box.width / 2) / 1920 }); }}
            onOk={() => ifReady(() => manageMode ? editProfile(profile) : openProfile(profile))}>
            <div className="tile-picture">
              <div className="avatar-visual"><Avatar profile={profile} letter={56} /></div>
              {manageMode ? <span className="tile-edit"><Icon name="edit" size={30} /></span> : locked(profile) && <span className="tile-lock"><Icon name="lock" size={14} /></span>}
            </div>
            <b>{profile.name}</b>
            <small>{profile.isKidsProfile && profile.name.toLowerCase() !== t("Kids").toLowerCase() && <i>{t("Kids")}</i>}</small>
          </F>
        </div>)}
        {profiles.length < MAX_PROFILES && <div className="tile-place" style={{ animationDelay: `${100 + 55 * profiles.length}ms`, ...away(profiles.length) }}>
          <F className="profile-tile" onKey={down} data-profile-id="add" onOk={() => ifReady(add)}><div className="tile-picture is-add"><Icon name="add" size={42} /></div><b>{t("Add Profile")}</b><small /></F>
        </div>}
      </div>
      <Pill className="profiles-around" label={t(manageMode ? "Done" : "Manage Profiles")} onOk={() => ifReady(manage)} />
      {auth && failed ? <>
        <p className="profiles-failed profiles-around">{t("Signed in, but cloud restore failed")}</p>
        <Pill className="profiles-around" label={t(syncing ? "Syncing" : "Retry")} icon="refresh" off={syncing} onOk={() => void retry()} />
      </> : !auth && <Pill className="profiles-around profiles-cloud" label={t("Connect to ARVIO Cloud")} icon="cloud" onOk={() => ifReady(() => setCloud(true))} />}
    </div>
    {request?.step === "enter" && <PinPad key={request.profile.id} title={request.title} profile={request.profile} storedPin={request.parent ? request.profile.parentPin : request.profile.pin}
      onClose={() => setRequest(null)} onPin={(pin) => { setRequest(null); request.open(request.profile, pin); }} onForgot={auth ? () => setRequest({ ...request, step: "account" }) : undefined} />}
    {request?.step === "account" && <CloudSignIn reason={t("Sign in to your ARVIO account to choose a new PIN.")} onClose={() => setRequest(null)}
      onVerified={(same) => { if (same) setRequest({ ...request, step: "new" }); else { setRequest(null); toast(t("That is not the account used on this device."), "error", true); } }} />}
    {request?.step === "new" && <PinPad key="new" title={request.parent ? t("Set a parent PIN for this kids profile") : t("Set Profile PIN")} hint={request.parent ? t("Protects Settings, the other profiles and changes to this one. Watching never asks for it.") : undefined}
      profile={request.profile} onClose={() => setRequest(null)} onPin={(pin) => void saveNewPin(request, pin)} />}
    {editing && <Editor initial={editing.profile} onClose={() => setEditing(null)} onCreated={setCreated} />}
    {cloud && !request && <CloudSignIn onClose={closeCloud} onDone={closeCloud} />}
  </div>;
}
