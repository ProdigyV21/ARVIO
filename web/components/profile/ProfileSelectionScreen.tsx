"use client";
import "./profiles.css";
import { useTranslation } from "@/lib/i18n";


import { Cloud, LockKeyhole, Pencil, Plus } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { authClient, ProfileCloudSaveError, useAppPick } from "@/lib/store";
import { config } from "@/lib/config";
import { glowOf } from "@/lib/avatars";
import { guardingProfile, isGuarded, needsParent } from "@/lib/parentGate";
import { pinAttempts } from "@/lib/pinAttempts";
import { startProfileChoose } from "@/lib/profileChoose";
import { hashProfilePin } from "@/lib/profilePin";
import type { Profile } from "@/lib/types";
import { ForgotPinDialog } from "./ForgotPinDialog";
import { ProfileAvatarVisual } from "./ProfileAvatar";
import { ProfileDialog } from "./ProfileDialog";
import { PinDialog } from "./PinDialog";

/** A PIN that is asked for, and what it opens. */
interface PinRequest {
  profile: Profile;
  parent: boolean;
  title: string;
  open: (profile: Profile, pin: string) => void;
  /** "Forgot PIN?": first the password of the account, then a new PIN. */
  step: "enter" | "password" | "new";
}

const nextFrame = () => new Promise((resolve) => requestAnimationFrame(resolve));

export function ProfileSelectionScreen() {
  const translateUi = useTranslation();
  const {
    profiles, avatarImages, activeProfile, manageMode, setManageMode,
    selectProfile, createProfile, updateProfile, deleteProfile,
    goToLogin, auth, setToast
  } = useAppPick("profiles", "avatarImages", "activeProfile", "manageMode", "setManageMode", "selectProfile", "createProfile", "updateProfile", "deleteProfile", "goToLogin", "auth", "setToast");

  const [dialog, setDialog] = useState<{ mode: "add" | "edit"; profile?: Profile; error?: string | null } | null>(null);
  const [request, setRequest] = useState<PinRequest | null>(null);
  const [openingId, setOpeningId] = useState<string | null>(null);
  const row = useRef<HTMLDivElement>(null);
  const focused = useRef(false);
  // The kids profile whose parent PIN was given: not asked again for it until the parent is done
  // managing or adding, because then the device goes back to the child.
  const unlockedId = useRef<string | null>(null);
  useEffect(() => { if (!manageMode && !dialog && !request) unlockedId.current = null; }, [manageMode, dialog, request]);

  // Remote users start on the profile they used last.
  const lastUsed = profiles.find((profile) => profile.id === activeProfile?.id)
    ?? profiles.reduce<Profile | null>((best, profile) => (profile.lastUsedAt ?? 0) > (best?.lastUsedAt ?? 0) ? profile : best, null) ?? profiles[0] ?? null;
  const [litId, setLitId] = useState<string | null>(null);
  const [litAt, setLitAt] = useState("50vw");
  const lit = profiles.find((profile) => profile.id === litId) ?? lastUsed;
  const tileOf = (id: string) => row.current?.querySelector<HTMLElement>(`[data-profile-id="${CSS.escape(id)}"]`) ?? null;
  const light = (profile: Profile, button: HTMLElement) => {
    const box = button.getBoundingClientRect();
    setLitId(profile.id);
    setLitAt(`${Math.round((box.x + box.width / 2) / window.innerWidth * 100)}vw`);
  };
  useEffect(() => {
    if (focused.current || !lastUsed || dialog) return;
    const button = tileOf(lastUsed.id);
    if (button) { button.focus({ preventScroll: true }); focused.current = true; }
  }, [lastUsed, dialog]);

  // Back from the PIN pad or the editor: to the button that opened it.
  const opener = useRef<HTMLElement | null>(null);
  const covered = Boolean(request || dialog);
  useEffect(() => {
    if (!covered && document.activeElement === document.body && opener.current?.isConnected) opener.current.focus({ preventScroll: true });
  }, [covered]);

  const saveError = (error: unknown) => error instanceof ProfileCloudSaveError
    ? translateUi("Saved on this device, but ARVIO Cloud could not be reached. Try again to sync it to your other devices.")
    : error instanceof Error && error.message === "You can have up to 5 profiles." ? translateUi("You can have up to 5 profiles.")
    : translateUi("Could not save this profile.");

  /** Plays the choose animation and opens Home underneath it. */
  const enter = async (profile: Profile, pin?: string) => {
    if (openingId) return;
    const tile = tileOf(profile.id)?.querySelector<HTMLElement>(".avatar-tile");
    const choose = tile ? startProfileChoose(tile, glowOf(profile), Boolean(profile.isKidsProfile)) : null;
    setOpeningId(profile.id);
    try {
      await choose?.arrived;
      await selectProfile(profile, pin);
      // Not opened (its toast says why): this screen is still there.
      for (let frames = 0; frames < 40 && document.querySelector(".profile-shell"); frames++) await nextFrame();
      if (document.querySelector(".profile-shell")) choose?.cancel();
      else await choose?.leave();
    } catch { choose?.cancel(); }
    finally { setOpeningId(null); }
  };

  /** What a kids profile's parent PIN guards: runs [action] at once, or after that PIN. */
  const askParentFirst = (action: () => void, target?: Profile) => {
    const guard = guardingProfile(profiles, activeProfile?.id ?? null);
    if (!guard || guard.id === unlockedId.current || (target && !needsParent(guard, target))) return false;
    setRequest({ profile: guard, parent: true, step: "enter", title: translateUi("Ask a grown-up for the parent PIN"), open: () => { unlockedId.current = guard.id; action(); } });
    return true;
  };

  const openProfile = (profile: Profile) => {
    if (openingId || askParentFirst(() => openProfile(profile), profile)) return;
    if (profile.isLocked && profile.pin) {
      setRequest({ profile, parent: false, step: "enter", title: translateUi("Hi {value0}, enter your PIN", { value0: profile.name }), open: (opened, pin) => void enter(opened, pin) });
      return;
    }
    void enter(profile);
  };
  const editProfile = (profile: Profile) => {
    // A kids profile's restrictions belong to the parent: their PIN opens the editor, not its own.
    if (isGuarded(profile)) {
      if (profile.id === unlockedId.current) setDialog({ mode: "edit", profile });
      else setRequest({ profile, parent: true, step: "enter", title: translateUi("Parent PIN"), open: (opened) => { unlockedId.current = opened.id; setDialog({ mode: "edit", profile: opened }); } });
    } else if (profile.isLocked && profile.pin) {
      setRequest({ profile, parent: false, step: "enter", title: translateUi("Hi {value0}, enter your PIN", { value0: profile.name }), open: (opened) => setDialog({ mode: "edit", profile: opened }) });
    } else setDialog({ mode: "edit", profile });
  };
  const addProfile = () => { if (!askParentFirst(() => setDialog({ mode: "add" }))) setDialog({ mode: "add" }); };
  const toggleManage = () => { if (manageMode || !askParentFirst(() => setManageMode(true))) setManageMode(!manageMode); };

  const saveNewPin = async (pending: PinRequest, pin: string) => {
    const hashed = await hashProfilePin(pin);
    const updated: Profile = pending.parent ? { ...pending.profile, parentPin: hashed } : { ...pending.profile, pin: hashed, isLocked: true };
    pinAttempts.clear(pending.parent ? pending.profile.parentPin : pending.profile.pin);
    let saved = updated;
    try { saved = await updateProfile(updated); }
    catch (error) {
      setToast(saveError(error));
      if (!(error instanceof ProfileCloudSaveError)) return;
      saved = error.profile;
    }
    setRequest(null);
    pending.open(saved, pin);
  };

  return (
    <main className={`profile-shell ${openingId ? "is-opening" : ""}`} style={lit ? { ["--glow" as string]: glowOf(lit), ["--glow-x" as string]: litAt } : undefined}>
      <div className="profile-light" aria-hidden="true" />
      <div className="profile-center" onFocus={(event) => { opener.current = event.target; }}>
        <img className="profile-wordmark" src="/arvio-wordmark.svg" alt="ARVIO" />
        <h1 className="profile-heading">{manageMode ? translateUi("Manage Profiles") : translateUi("Who's watching?")}</h1>

        <div className="profile-row" ref={row}>
          {profiles.map((profile) => (
            <button
              type="button"
              key={profile.id}
              className={`profile-pick ${openingId === profile.id ? "is-chosen" : ""}`}
              data-autofocus={profile.id === lastUsed?.id ? "" : undefined}
              data-profile-id={profile.id}
              onClick={() => manageMode ? editProfile(profile) : openProfile(profile)}
              onFocus={(event) => light(profile, event.currentTarget)}
              onMouseEnter={(event) => light(profile, event.currentTarget)}
              aria-busy={openingId === profile.id}
            >
              <div className="avatar-tile">
                <ProfileAvatarVisual profile={profile} avatarImages={avatarImages} />
                {manageMode ? <div className="avatar-edit-overlay"><Pencil size={28} /></div>
                  : profile.isLocked && profile.pin && <span className="profile-lock-badge" role="img" aria-label={translateUi("Profile Lock")}><LockKeyhole size={15} /></span>}
              </div>
              <span className="profile-pick-name">{profile.name}</span>
              {profile.isKidsProfile && profile.name.toLowerCase() !== translateUi("Kids").toLowerCase() && <small className="profile-kids-badge">{translateUi("Kids")}</small>}
            </button>
          ))}

          {profiles.length < 5 && (
            <button type="button" className="profile-pick" onClick={addProfile}>
              <div className="avatar-tile add">
                <Plus size={42} />
              </div>
              <span className="profile-pick-name">{translateUi("Add Profile")}</span>
            </button>
          )}
        </div>

        <button type="button" className="profile-pill manage-profiles-btn" onClick={toggleManage}>
          {manageMode ? translateUi("Done") : translateUi("Manage Profiles")}
        </button>

        {process.env.NEXT_PUBLIC_UNRAID_DISTRIBUTION === "true" && (
          <p><a className="secondary text-button" href="/distribution-sources/index.html" target="_blank" rel="noopener noreferrer">Source code & licences</a></p>
        )}

        {!auth && !config.selfHosted && (
          <button
            type="button"
            className="profile-pill cloud-connect-btn"
            onClick={(event) => {
              event.preventDefault();
              event.stopPropagation();
              goToLogin();
            }}
          >
            <Cloud size={18} /> {translateUi(" Connect to Cloud")}</button>
        )}
      </div>

      {request?.step === "enter" && <PinDialog
        key={request.profile.id}
        title={request.title}
        storedPin={request.parent ? request.profile.parentPin : request.profile.pin}
        profile={request.profile}
        avatarImages={avatarImages}
        onClose={() => setRequest(null)}
        onPin={(pin) => { setRequest(null); request.open(request.profile, pin); }}
        onForgot={auth ? () => setRequest({ ...request, step: "password" }) : undefined}
      />}
      {request?.step === "password" && <ForgotPinDialog
        email={auth?.email ?? ""}
        verify={(password) => authClient.verifyAccount(auth?.email ?? "", password)}
        onVerified={() => setRequest({ ...request, step: "new" })}
        onClose={() => setRequest(null)}
      />}
      {request?.step === "new" && <PinDialog
        key="new"
        title={request.parent ? translateUi("Set a parent PIN for this kids profile") : translateUi("Set Profile PIN")}
        profile={request.profile}
        avatarImages={avatarImages}
        onClose={() => setRequest(null)}
        onPin={(pin) => void saveNewPin(request, pin)}
      />}
      {dialog && (
        <ProfileDialog
          key={`${dialog.mode}:${dialog.profile?.id ?? "new"}`}
          mode={dialog.mode}
          initial={dialog.profile}
          avatarImages={avatarImages}
          error={dialog.error}
          onConfirm={async (result) => {
            try {
              if (dialog.mode === "add") {
                await createProfile(result.name, result.avatarColor, result.avatarId, { ...result });
                setDialog(null);
              } else if (dialog.profile) {
                setDialog({ mode: "edit", profile: await updateProfile({ ...dialog.profile, ...result }) });
              }
            } catch (error) {
              // Saved locally but not synced: keep the dialog (now editing the
              // saved profile) so Save retries without creating a duplicate.
              setDialog({ mode: error instanceof ProfileCloudSaveError || dialog.mode === "edit" ? "edit" : "add",
                profile: error instanceof ProfileCloudSaveError ? error.profile : dialog.profile, error: saveError(error) });
            }
          }}
          // The last one stays: the app always keeps its settings on a profile.
          onDelete={dialog.mode === "edit" && dialog.profile && profiles.length > 1 ? async () => {
            try { await deleteProfile(dialog.profile!.id); setDialog(null); }
            catch (error) {
              if (error instanceof ProfileCloudSaveError) { setDialog(null); setToast(translateUi("Deleted on this device, but ARVIO Cloud could not be reached. Try again later from another device.")); return; }
              throw error;
            }
          } : undefined}
          onClose={() => setDialog(null)}
        />
      )}
    </main>
  );
}
