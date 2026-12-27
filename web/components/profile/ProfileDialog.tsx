"use client";
import { useTranslation } from "@/lib/i18n";
import "./profiles.css";

import { ArrowLeft, Check, Trash2 } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { PICTURE_GROUPS, glowOf, pictureBase } from "@/lib/avatars";
import { avatarSrc, colorToCss, customAvatarSrc, profileColors } from "@/lib/profiles";
import type { Profile } from "@/lib/types";
import { KIDS_LEVELS, kidsLevelOf, type KidsAgeLevel } from "@/lib/kids";
import { hashProfilePin } from "@/lib/profilePin";
import { PinDialog } from "./PinDialog";
import { ProfileAvatarVisual } from "./ProfileAvatar";

/** Kids settings saved with the profile; same fields Android writes (Profile.kt). */
export interface KidsProfileFields {
  isKidsProfile: boolean;
  kidsAgeLevel: KidsAgeLevel | null;
  parentPin: string | null;
}

/** Everything the dialog saves. `pin`/`isLocked` follow Android's profile lock (hashed PIN, isLocked). */
export interface ProfileDialogResult extends KidsProfileFields {
  name: string;
  avatarColor: number;
  avatarId: number;
  pin: string | null;
  isLocked: boolean;
  avatarImageVersion?: number;
  avatarImageStoragePath?: string | null;
}

const COLOR_NAMES = ["Red", "Green", "Blue", "Orange", "Purple", "Pink", "Teal", "Indigo"];

type PinEdit = "keep" | "set" | "remove";

/** Resolve the PIN fields to save, hashing new PINs like Android PinUtil. */
export async function resolveProfilePins(initial: Pick<Profile, "pin" | "isLocked" | "parentPin"> | undefined, choices: {
  lock: PinEdit; lockPin: string; kidsOn: boolean; parentEdit: boolean; parentPin: string;
}, hash: (pin: string) => Promise<string> = hashProfilePin): Promise<{ pin: string | null; isLocked: boolean; parentPin: string | null }> {
  const pin = choices.lock === "set" ? await hash(choices.lockPin) : choices.lock === "remove" ? null : initial?.pin ?? null;
  const parentPin = !choices.kidsOn ? null
    : choices.parentEdit || !initial?.parentPin ? await hash(choices.parentPin) : initial.parentPin;
  return { pin, isLocked: Boolean(pin) && (choices.lock === "set" || Boolean(initial?.isLocked)), parentPin };
}

type Page = "list" | "name" | "picture" | "kids";
type PictureTab = (typeof PICTURE_GROUPS)[number]["id"] | "photo" | "letter";

/** What is filled in; a page of an existing profile starts from what was saved last. */
interface Draft {
  name: string;
  avatarColor: number;
  avatarId: number;
  usePhoto: boolean;
  kidsLevel: KidsAgeLevel | null;
}

function draftOf(profile: Profile | undefined, photo: string | null): Draft {
  return {
    name: profile?.name ?? "",
    avatarColor: profile?.avatarColor ?? profileColors[0],
    avatarId: profile?.avatarId ?? 0,
    usePhoto: Boolean(photo),
    kidsLevel: kidsLevelOf(profile)
  };
}

const NO_PIN_CHANGE = { lock: "keep" as PinEdit, lockPin: "", parentEdit: false, parentPin: "" };

/**
 * Adding a profile (name, picture, who it is for: one question per page) and changing one (a list
 * whose rows open the same pages). A change is saved as soon as its page is done.
 */
export function ProfileDialog({ mode, initial, avatarImages = {}, error: externalError, onConfirm, onDelete, onClose }: {
  mode: "add" | "edit";
  initial?: Profile;
  avatarImages?: Record<string, string>;
  /** An error from the last save (e.g. ARVIO Cloud could not be reached). */
  error?: string | null;
  /** Saves; the dialog stays open on an existing profile, with the saved one as [initial]. */
  onConfirm: (result: ProfileDialogResult) => Promise<void>;
  onDelete?: () => Promise<void>;
  onClose: () => void;
}) {
  const translateUi = useTranslation();
  const editing = mode === "edit";
  const photo = initial ? customAvatarSrc(initial, avatarImages) : null;
  const [page, setPage] = useState<Page>(editing ? "list" : "name");
  const [draft, setDraft] = useState<Draft>(() => draftOf(initial, photo));
  // The row to come back to after one of its pages.
  const lastRow = useRef("name");
  const [pinSetup, setPinSetup] = useState<"lock" | "parent" | "new-kids" | null>(null);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const shownError = error ?? externalError ?? null;
  const panel = useRef<HTMLDivElement>(null);

  const change = (part: Partial<Draft>) => setDraft((current) => ({ ...current, ...part }));
  const openPage = (next: Page) => { setDraft(draftOf(initial, photo)); setPage(next); };

  const save = async (next: Draft, pins: Partial<typeof NO_PIN_CHANGE> = {}) => {
    if (saving || !next.name.trim()) return;
    const kidsOn = next.kidsLevel !== null;
    // A kids profile always has a parent PIN: without one yet, it is asked for first.
    if (kidsOn && !initial?.parentPin && !pins.parentPin) { setDraft(next); setPinSetup("new-kids"); return; }
    setSaving(true);
    setError(null);
    try {
      const resolved = await resolveProfilePins(initial, { ...NO_PIN_CHANGE, ...pins, kidsOn });
      const droppedPhoto = Boolean(initial?.avatarImageVersion) && !next.usePhoto && Boolean(photo);
      await onConfirm({
        name: next.name.trim(), avatarColor: next.avatarColor, avatarId: next.usePhoto ? 0 : next.avatarId,
        isKidsProfile: kidsOn, kidsAgeLevel: next.kidsLevel, ...resolved,
        ...(droppedPhoto ? { avatarImageVersion: 0, avatarImageStoragePath: null } : {})
      });
      if (editing) setPage("list");
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Could not save this profile.");
    } finally {
      setSaving(false);
    }
  };

  /** This page is done: the next step of a new profile, or save the change to an existing one. */
  const done = (part: Partial<Draft> = {}) => {
    const next = { ...draft, ...part };
    if (!next.name.trim()) return;
    setDraft(next);
    if (!editing && page === "name") setPage("picture");
    else if (!editing && page === "picture") setPage("kids");
    else void save(next);
  };
  const back = () => {
    if (saving) return;
    if (confirmDelete) setConfirmDelete(false);
    else if (editing && page !== "list") openPage("list");
    else if (page === "kids") setPage("picture");
    else if (page === "picture") setPage("name");
    else onClose();
  };

  // Escape / remote Back / gamepad B goes one page back. When the event targets an input, tvNav
  // already turned that press into a blur, and the next one goes back.
  const latestBack = useRef(back);
  latestBack.current = back;
  const padOpen = pinSetup !== null;
  useEffect(() => {
    if (padOpen) return undefined;
    const onKey = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      const target = event.target;
      if (target instanceof HTMLElement && (target.tagName === "INPUT" || target.tagName === "TEXTAREA")) return;
      event.preventDefault();
      latestBack.current();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [padOpen]);

  // Every page starts on its own control: the row that was left, the name field, the chosen picture.
  useEffect(() => {
    const target = panel.current?.querySelector<HTMLElement>(page === "list" ? `[data-row="${lastRow.current}"]` : "[data-start]")
      ?? panel.current?.querySelector<HTMLElement>("[data-row]") ?? panel.current?.querySelector<HTMLElement>("[data-start-fallback]");
    target?.focus({ preventScroll: page !== "picture" });
  }, [page, confirmDelete]);

  const shown: Profile = {
    ...(initial ?? { id: "draft", createdAt: 0, lastUsedAt: 0, isKidsProfile: false }),
    name: draft.name.trim(), avatarColor: draft.avatarColor,
    avatarId: draft.usePhoto ? 0 : draft.avatarId, avatarImageVersion: draft.usePhoto ? initial?.avatarImageVersion ?? 0 : 0
  } as Profile;
  const doneLabel = saving ? translateUi("Saving…") : editing ? translateUi("Save") : translateUi("Next");
  const levelLabel = (level: KidsAgeLevel) => level === "LITTLE_KIDS" ? translateUi("Up to 7") : level === "OLDER_KIDS" ? translateUi("Up to 10") : translateUi("Up to 14");
  const title = page === "list" ? translateUi("Edit Profile") : page === "picture" ? translateUi("Choose a picture")
    : page === "kids" ? translateUi("Who is it for?") : editing ? translateUi("Profile name") : translateUi("Add Profile");

  const row = (id: string, label: string, onClick: () => void, value?: string, hint?: string) => (
    <button type="button" className="profile-option" data-row={id} disabled={saving} onClick={() => { lastRow.current = id; onClick(); }}>
      <span><b>{label}</b>{hint && <small>{hint}</small>}</span>{value && <em>{value}</em>}
    </button>
  );

  return (
    <div className="profile-editor" role="dialog" aria-modal="true" aria-labelledby="profile-dialog-title" style={{ ["--glow" as string]: glowOf(shown) }}>
      <div className="profile-editor-glow" aria-hidden="true" />
      <div className={`profile-editor-page is-${page}`} ref={panel} key={page}>
        <header>
          <button type="button" className="profile-back" onClick={back} aria-label={translateUi("Back")} data-start-fallback><ArrowLeft size={22} /></button>
          <h2 id="profile-dialog-title">{title}</h2>
        </header>
        {shownError && <p className="profile-dialog-error" role="alert">{translateUi(shownError)}
          {editing && <button type="button" className="profile-pill" disabled={saving} onClick={() => void save(draft)}>{translateUi("Retry")}</button>}</p>}

        {page === "list" && initial && <div className="profile-editor-split">
          <div className="profile-editor-side">
            <div className="profile-editor-picture"><ProfileAvatarVisual profile={initial} avatarImages={avatarImages} /></div>
            <strong>{initial.name}</strong>
          </div>
          {confirmDelete ? <div className="profile-delete" role="group" aria-label={translateUi("Delete profile")}>
            <p>{translateUi("Delete {value0}? It is removed from every device signed in to this account, with its watch history and settings.", { value0: initial.name })}</p>
            <div>
              <button type="button" className="profile-pill" data-row="cancel" autoFocus onClick={() => setConfirmDelete(false)}>{translateUi("Cancel")}</button>
              <button type="button" className="profile-pill is-danger" disabled={saving} onClick={async () => {
                if (!onDelete) return;
                setSaving(true); setError(null);
                try { await onDelete(); } catch (cause) { setError(cause instanceof Error ? cause.message : "Could not delete this profile."); setConfirmDelete(false); }
                finally { setSaving(false); }
              }}><Trash2 size={18} /> {translateUi("Delete")}</button>
            </div>
          </div> : <div className="profile-options">
            <div>
              {row("name", translateUi("Profile name"), () => openPage("name"), initial.name)}
              {row("picture", translateUi("Picture"), () => openPage("picture"))}
              {row("kids", translateUi("Kids Profile"), () => openPage("kids"), initial.isKidsProfile ? levelLabel(kidsLevelOf(initial)!) : translateUi("Off"))}
            </div>
            <div>
              {row("pin", initial.pin ? translateUi("Change PIN") : translateUi("Profile Lock"), () => setPinSetup("lock"), initial.pin ? translateUi("On") : translateUi("Off"), translateUi("Require a PIN to access this profile"))}
              {initial.pin && row("remove-pin", translateUi("Remove PIN"), () => { lastRow.current = "pin"; void save(draftOf(initial, photo), { lock: "remove" }); })}
              {initial.isKidsProfile && row("parent-pin", translateUi("Change parent PIN"), () => setPinSetup("parent"), undefined, translateUi("Protects Settings, the other profiles and changes to this one. Watching never asks for it."))}
            </div>
            {onDelete && <div className="is-danger">{row("delete", translateUi("Delete profile"), () => setConfirmDelete(true))}</div>}
          </div>}
        </div>}

        {page === "name" && <form className="profile-editor-name" onSubmit={(event) => { event.preventDefault(); done(); }}>
          <div className="profile-editor-picture"><ProfileAvatarVisual profile={shown} avatarImages={avatarImages} /></div>
          <input data-start id="profile-name" className="profile-name-input" value={draft.name} onChange={(event) => change({ name: event.target.value })}
            placeholder={translateUi("Profile name")} aria-label={translateUi("Profile name")} maxLength={30} autoComplete="off" />
          <button type="submit" className="profile-pill is-primary" disabled={!draft.name.trim() || saving}>{doneLabel}</button>
        </form>}

        {page === "picture" && <PicturePage draft={draft} shown={shown} photo={photo} avatarImages={avatarImages} doneLabel={doneLabel} saving={saving} adding={!editing} onChange={change} onDone={() => done()} />}

        {page === "kids" && <div className="profile-editor-kids">
          <div className="profile-levels" role="radiogroup" aria-label={title}>
            {([null, ...KIDS_LEVELS] as Array<KidsAgeLevel | null>).map((level) => {
              const active = draft.kidsLevel === level;
              return <button type="button" role="radio" aria-checked={active} key={level ?? "everyone"} data-start={active ? "" : undefined}
                className="profile-level" disabled={saving} onClick={() => done({ kidsLevel: level })}>
                <b>{level ? levelLabel(level) : translateUi("Everyone")}{active && editing && <Check size={20} aria-hidden="true" />}</b>
                <small>{level === null ? translateUi("All films, series and Live TV") : level === "LITTLE_KIDS" ? translateUi("Cartoons and films for young children")
                  : level === "OLDER_KIDS" ? translateUi("Adds family films and series") : translateUi("Adds films and series for teenagers")}</small>
              </button>;
            })}
          </div>
          <p>{translateUi("A kids profile only shows titles rated for the age you pick. Live TV and titles without a rating are hidden. You choose a parent PIN that protects the settings and the other profiles.")}</p>
        </div>}
      </div>

      {pinSetup && <PinDialog
        title={pinSetup === "lock" ? translateUi("Set Profile PIN") : translateUi("Set a parent PIN for this kids profile")}
        hint={pinSetup === "lock" ? undefined : translateUi("Protects Settings, the other profiles and changes to this one. Watching never asks for it.")}
        profile={shown} avatarImages={avatarImages}
        onClose={() => setPinSetup(null)}
        onPin={(pin) => {
          setPinSetup(null);
          if (pinSetup === "lock") void save(draftOf(initial, photo), { lock: "set", lockPin: pin });
          else void save(pinSetup === "parent" ? draftOf(initial, photo) : draft, { parentEdit: true, parentPin: pin });
        }} />}
    </div>
  );
}

function PicturePage({ draft, shown, photo, avatarImages, doneLabel, saving, adding, onChange, onDone }: {
  draft: Draft; shown: Profile; photo: string | null; avatarImages: Record<string, string>; doneLabel: string; saving: boolean; adding: boolean;
  onChange: (part: Partial<Draft>) => void; onDone: () => void;
}) {
  const translateUi = useTranslation();
  const [tab, setTab] = useState<PictureTab>(() => draft.usePhoto ? "photo"
    : PICTURE_GROUPS.find((group) => (group.ids as readonly number[]).includes(draft.avatarId))?.id
    // A new profile starts with a letter only because nothing was chosen yet.
    ?? (draft.avatarId > 0 || adding ? "heroes" : "letter"));
  const tabs: Array<{ id: PictureTab; name: string }> = [
    ...PICTURE_GROUPS.map((group) => ({ id: group.id as PictureTab, name: translateUi(group.label) })),
    { id: "photo", name: translateUi("Photo") },
    { id: "letter", name: translateUi("Letter") }
  ];
  const group = PICTURE_GROUPS.find((entry) => entry.id === tab);
  const startId = group && (group.ids as readonly number[]).includes(draft.avatarId) ? draft.avatarId : group?.ids[0];
  return (
    <div className="profile-editor-split">
      <div className="profile-editor-side">
        <div className="profile-editor-picture"><ProfileAvatarVisual profile={shown} avatarImages={avatarImages} /></div>
        <strong>{draft.name}</strong>
        <button type="button" className="profile-pill is-primary" disabled={saving} onClick={onDone}>{doneLabel}</button>
      </div>
      <div className="profile-pictures">
        <div className="profile-tabs" role="tablist">
          {tabs.map((entry) => <button type="button" role="tab" key={entry.id} aria-selected={tab === entry.id} onClick={() => setTab(entry.id)}>{entry.name}</button>)}
        </div>
        {group && <div className="profile-picture-grid" role="radiogroup" aria-label={translateUi(group.label)}>
          {group.ids.map((id, index) => <button type="button" role="radio" key={id} aria-checked={!draft.usePhoto && draft.avatarId === id} data-start={id === startId ? "" : undefined}
            aria-label={translateUi("{value0} avatar {value1}", { value0: translateUi(group.label), value1: index + 1 })} style={{ background: pictureBase(id) ?? undefined }}
            onClick={() => onChange({ avatarId: id, usePhoto: false })} onDoubleClick={onDone}><img src={avatarSrc(id)} alt="" decoding="async" /></button>)}
        </div>}
        {tab === "letter" && <div className="profile-picture-grid" role="radiogroup" aria-label={translateUi("Color (letter avatar)")}>
          {profileColors.map((color, index) => {
            const active = !draft.usePhoto && draft.avatarId === 0 && draft.avatarColor === color;
            return <button type="button" role="radio" key={color} aria-checked={active} data-start={active ? "" : undefined} aria-label={translateUi(COLOR_NAMES[index] ?? "Color")}
              style={{ background: colorToCss(color) }} onClick={() => onChange({ avatarColor: color, avatarId: 0, usePhoto: false })}><span>{draft.name.trim().charAt(0).toUpperCase() || "?"}</span></button>;
          })}
        </div>}
        {tab === "photo" && <div className="profile-photo">
          <p>{translateUi("Easiest on your phone: open this profile in the ARVIO app there and add the photo. It then shows here too.")}</p>
          {photo && (draft.usePhoto
            ? <button type="button" className="profile-pill" data-start onClick={() => onChange({ usePhoto: false })}>{translateUi("Remove Photo")}</button>
            : <button type="button" className="profile-pill" onClick={() => onChange({ usePhoto: true })}>{translateUi("Use synced photo")}</button>)}
        </div>}
      </div>
    </div>
  );
}
