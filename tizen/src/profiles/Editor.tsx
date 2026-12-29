// Adding a profile (name, picture, who it is for: one question per page) and changing one (a list
// whose rows open the same pages). A change is saved as soon as its page is done.
import { useEffect, useRef, useState } from "react";
import { PICTURE_GROUPS, glowOf, pictureBase } from "@/lib/avatars";
import { KIDS_LEVELS, kidsLevelOf, type KidsAgeLevel } from "@/lib/kids";
import { hashProfilePin } from "@/lib/profilePin";
import { avatarSrc, profileColors } from "@/lib/profiles";
import { ProfileCloudSaveError, useAppPick } from "@/lib/store";
import type { Profile } from "@/lib/types";
import { asset } from "~/platform/net";
import { F, Overlay, focusElement } from "~/ui/focus";
import { Avatar, Icon, useStable, useT, type T } from "~/ui/kit";
import { toast } from "~/ui/Toast";
import { PinPad } from "./PinPad";
import { Glow, Heading, Picture, Pill, RowGroup, useReady, type Row } from "./parts";

type Page = "list" | "name" | "picture" | "kids";
interface Draft { name: string; avatarColor: number; avatarId: number; usePhoto: boolean; kidsLevel: KidsAgeLevel | null }

const draftOf = (profile: Profile | null, count: number): Draft => ({
  name: profile?.name ?? "", avatarColor: profile?.avatarColor ?? profileColors[count % profileColors.length], avatarId: profile?.avatarId ?? 0,
  usePhoto: (profile?.avatarImageVersion ?? 0) > 0, kidsLevel: kidsLevelOf(profile)
});
/** The profile as it would look with what is filled in now. */
const shownOf = (profile: Profile | null, draft: Draft): Profile => ({
  ...(profile ?? { id: "draft", createdAt: 0, lastUsedAt: 0, isKidsProfile: false } as Profile), name: draft.name.trim(), avatarColor: draft.avatarColor,
  avatarId: draft.usePhoto ? 0 : draft.avatarId, avatarImageVersion: draft.usePhoto ? profile?.avatarImageVersion ?? 0 : 0
});
export const levelName = (t: T, level: KidsAgeLevel) => t(level === "LITTLE_KIDS" ? "Up to 7" : level === "OLDER_KIDS" ? "Up to 10" : "Up to 14");

export function Editor({ initial, onClose, onCreated }: { initial: Profile | null; onClose: () => void; onCreated: (id: string) => void }) {
  const t = useT();
  const { profiles, createProfile, updateProfile, deleteProfile } = useAppPick("profiles", "createProfile", "updateProfile", "deleteProfile");
  const [profile, setProfile] = useState(initial);
  const [page, setPage] = useState<Page>(initial ? "list" : "name");
  const [draft, setDraft] = useState(() => draftOf(initial, profiles.length));
  const [pin, setPin] = useState<"lock" | "parent" | "new-kids" | null>(null);
  const [asking, setAsking] = useState(false);
  const saving = useRef(false);
  // The row to come back to after one of its pages.
  const lastRow = useRef("name");
  const ready = useReady(page, 120);

  /** Saves on this TV and in the account; a failed upload only gets a message, like on Android. */
  const store = async (next: Profile): Promise<Profile | null> => {
    saving.current = true;
    try { return await updateProfile(next); } catch (error) {
      if (error instanceof ProfileCloudSaveError) { toast(t(error.message), "error", true); return error.profile; }
      toast(t("Could not save this profile."), "error", true);
      return null;
    } finally { saving.current = false; }
  };
  const save = async (next: Draft, parentPin?: string) => {
    if (saving.current || !next.name.trim()) return;
    const kids = next.kidsLevel !== null;
    // A kids profile always has a parent PIN: without one yet, it is asked for first.
    if (kids && !profile?.parentPin && !parentPin) { setDraft(next); setPin("new-kids"); return; }
    const fields = {
      name: next.name.trim(), avatarColor: next.avatarColor, avatarId: next.usePhoto ? 0 : next.avatarId, isKidsProfile: kids, kidsAgeLevel: next.kidsLevel,
      parentPin: kids ? parentPin ? await hashProfilePin(parentPin) : profile!.parentPin : null
    };
    if (profile) {
      const saved = await store({ ...profile, ...fields, ...(next.usePhoto ? {} : { avatarImageVersion: 0, avatarImageStoragePath: null }) });
      if (saved) { setProfile(saved); setDraft(draftOf(saved, 0)); setPage("list"); }
      return;
    }
    saving.current = true;
    let created: Profile | null = null;
    try { created = await createProfile(fields.name, fields.avatarColor, fields.avatarId, fields); toast(t("Profile created successfully"), "success", true); } catch (error) {
      if (error instanceof ProfileCloudSaveError) created = error.profile;
      toast(t(error instanceof Error ? error.message : "Could not save this profile."), "error", true);
    } finally { saving.current = false; }
    if (created) { onCreated(created.id); onClose(); }
  };
  const savePin = async (value: string) => {
    const mode = pin;
    setPin(null);
    if (mode !== "lock") return save(mode === "parent" ? draftOf(profile, 0) : draft, value);
    const saved = await store({ ...profile!, pin: await hashProfilePin(value), isLocked: true });
    if (saved) setProfile(saved);
  };
  /** This page is done: the next step of a new profile, or save the change to an existing one. */
  const done = useStable((part: Partial<Draft> = {}) => {
    const next = { ...draft, ...part };
    if (!next.name.trim() || saving.current) return;
    setDraft(next);
    if (!profile && page === "name") setPage("picture");
    else if (!profile && page === "picture") setPage("kids");
    else void save(next);
  });
  const back = () => {
    if (saving.current) return;
    if (profile && page !== "list") { setDraft(draftOf(profile, 0)); setPage("list"); }
    else if (page === "kids") setPage("picture");
    else if (page === "picture") setPage("name");
    else onClose();
  };
  const shown = shownOf(profile, draft);
  const row = (id: string, title: string, onOk: () => void, value?: string, hint?: string, danger?: boolean): Row => ({ id, title, value, hint, danger, onOk: () => { if (!ready()) return; lastRow.current = id; onOk(); } });
  const groups = !profile ? [] : [
    [
      row("name", t("Profile name"), () => setPage("name"), profile.name),
      row("picture", t("Picture"), () => setPage("picture")),
      row("kids", t("Kids Profile"), () => setPage("kids"), profile.isKidsProfile ? levelName(t, kidsLevelOf(profile)!) : t("Off"))
    ],
    [
      row("pin", t(profile.pin ? "Change PIN" : "Profile Lock"), () => setPin("lock"), t(profile.pin ? "On" : "Off"), t("Require a PIN to access this profile")),
      ...(profile.pin ? [row("remove-pin", t("Remove PIN"), () => void store({ ...profile, pin: null, isLocked: false }).then((saved) => { if (saved) setProfile(saved); }))] : []),
      ...(profile.isKidsProfile ? [row("parent-pin", t("Change parent PIN"), () => setPin("parent"), undefined, t("Protects Settings, the other profiles and changes to this one. Watching never asks for it."))] : [])
    ],
    // The last one stays: the app always keeps its settings on a profile.
    ...(profiles.length > 1 ? [[row("delete", t("Delete profile"), () => setAsking(true), undefined, undefined, true)]] : [])
  ];
  const ids = groups.flat().map((entry) => entry.id).join(" ");
  // Also when the row itself is gone, like Remove PIN after it did its work.
  useEffect(() => {
    if (page !== "list" || ids.split(" ").includes(document.activeElement?.getAttribute("data-row-id") ?? "") || pin || asking) return;
    focusElement(document.querySelector(`[data-row-id="${ids.split(" ").includes(lastRow.current) ? lastRow.current : "pin"}"]`));
  }, [ids, page, pin, asking]);

  return <Overlay onClose={back} className="profile-page">
    {page === "list" && profile && <div className="profile-enter" key="list">
      <Glow color={glowOf(shown)} x={0.24} y={0.45} strength={0.45} />
      <div className="editor-list">
        <div className="editor-who"><Picture profile={shown} size={190} /><Heading>{profile.name}</Heading></div>
        <div className="editor-rows" data-scroll="y" data-edge="56">{groups.map((rows) => <RowGroup key={rows[0].id} rows={rows} focused={lastRow.current} />)}</div>
      </div>
    </div>}
    {page === "name" && <div className="profile-enter" key="name"><NamePage draft={draft} shown={shown} adding={!profile} onName={(name) => setDraft((current) => ({ ...current, name }))} onDone={() => done()} onBack={back} /></div>}
    {page === "picture" && <div className="profile-enter" key="picture"><PicturePage profile={profile} draft={draft} adding={!profile} onDone={done} /></div>}
    {page === "kids" && <div className="profile-enter" key="kids">
      <Glow color={glowOf(shown)} x={0.5} y={0.2} strength={0.45} />
      <div className="editor-kids">
        <Picture profile={shown} size={96} />
        <Heading>{t("Who is it for?")}</Heading>
        <div className="kids-levels">
          {([null, ...KIDS_LEVELS] as Array<KidsAgeLevel | null>).map((level) => {
            const chosen = draft.kidsLevel === level;
            return <F key={level ?? "all"} className="kids-level" auto={chosen} start={chosen} onOk={() => { if (ready()) done({ kidsLevel: level }); }}>
              <b><span className="grow">{level ? levelName(t, level) : t("Everyone")}</span>{chosen && profile && <Icon name="check" size={20} />}</b>
              <p>{t(level === null ? "All films, series and Live TV" : level === "LITTLE_KIDS" ? "Cartoons and films for young children" : level === "OLDER_KIDS" ? "Adds family films and series" : "Adds films and series for teenagers")}</p>
            </F>;
          })}
        </div>
        <p className="kids-explain">{t("A kids profile only shows titles rated for the age you pick. Live TV and titles without a rating are hidden. You choose a parent PIN that protects the settings and the other profiles.")}</p>
      </div>
    </div>}
    {pin && <PinPad title={pin === "lock" ? t("Set Profile PIN") : t("Set a parent PIN for this kids profile")} hint={pin === "lock" ? undefined : t("Protects Settings, the other profiles and changes to this one. Watching never asks for it.")}
      profile={profile ?? undefined} onClose={() => setPin(null)} onPin={(value) => void savePin(value)} />}
    {asking && profile && <Overlay onClose={() => setAsking(false)} className="scrim">
      <div className="delete-question">
        <Picture profile={profile} size={84} />
        <h2>{t("Delete %1$s?", profile.name)}</h2>
        <p>{t("Its watchlist, history and settings are removed on all your devices. This cannot be undone.")}</p>
        <div><Pill label={t("Cancel")} auto start onOk={() => setAsking(false)} /><Pill label={t("Delete")} danger onOk={() => {
          onClose();
          void deleteProfile(profile.id).then(() => toast(t("Profile deleted"), "success", true)).catch((error: Error) => toast(t(error instanceof ProfileCloudSaveError ? error.message : "Could not delete this profile."), "error", true));
        }} /></div>
      </div>
    </Overlay>}
  </Overlay>;
}

/** At the top: the keyboard of a TV covers the lower half. */
function NamePage({ draft, shown, adding, onName, onDone, onBack }: { draft: Draft; shown: Profile; adding: boolean; onName: (name: string) => void; onDone: () => void; onBack: () => void }) {
  const t = useT();
  const input = useRef<HTMLInputElement>(null);
  const button = () => focusElement(document.querySelector(".editor-name .profile-pill"));
  const left = useStable((key: string) => {
    if (key === "imeCancel" || key === "back" || key === "up" || key === "down") return;
    if (input.current?.value.trim()) onDone(); else window.setTimeout(button, 0);
  });
  useEffect(() => {
    const field = input.current!;
    const leave = (event: Event) => left((event as CustomEvent<string>).detail);
    field.addEventListener("tv-leave", leave);
    // The keyboard is there when the page opens.
    const timer = window.setTimeout(() => { field.focus(); field.setSelectionRange(field.value.length, field.value.length); }, 120);
    return () => { window.clearTimeout(timer); field.removeEventListener("tv-leave", leave); };
  }, [left]);
  return <>
    <Glow color={glowOf(shown)} x={0.5} y={0.2} strength={0.45} />
    <div className="editor-name">
      <Heading>{t(adding ? "Add Profile" : "Profile name")}</Heading>
      <Picture profile={shown} size={72} />
      <F className="name-field" auto start onOk={() => input.current?.focus()} onKey={(press) => press.key === "down" && button()}>
        <input ref={input} value={draft.name} placeholder={t("Profile name")} maxLength={Math.max(30, draft.name.length)} spellCheck={false} autoComplete="off" tabIndex={-1} onChange={(event) => onName(event.target.value)} />
      </F>
      <div><Pill label={t(adding ? "Next" : "Save")} primary off={!draft.name.trim()} onOk={onDone} /><Pill label={t("Cancel")} onOk={onBack} /></div>
    </div>
  </>;
}

type Tab = (typeof PICTURE_GROUPS)[number]["id"] | "photo" | "letter";
/** The picture on the left follows the focus; OK takes it. A tab opens when the remote reaches it. */
function PicturePage({ profile, draft, adding, onDone }: { profile: Profile | null; draft: Draft; adding: boolean; onDone: (part?: Partial<Draft>) => void }) {
  const t = useT();
  const [tab, setTab] = useState<Tab>(() => draft.usePhoto ? "photo" : PICTURE_GROUPS.find((group) => (group.ids as readonly number[]).includes(draft.avatarId))?.id
    // A new profile starts with a letter only because nothing was chosen yet.
    ?? (draft.avatarId > 0 || adding ? "heroes" : "letter"));
  const [seen, setSeen] = useState<Partial<Draft> | null>(null);
  const shown = shownOf(profile, { ...draft, ...seen });
  const ready = useReady(null, 120);
  const group = PICTURE_GROUPS.find((entry) => entry.id === tab);
  const open = (next: Tab) => { if (next !== tab) { setTab(next); setSeen(null); } };
  const take = (part?: Partial<Draft>) => { if (ready()) onDone(part); };
  const tabs: Array<[Tab, string]> = [...PICTURE_GROUPS.map((entry): [Tab, string] => [entry.id, t(entry.label)]), ["photo", t("Photo")], ["letter", t("Letter")]];
  const first = useRef(true);
  useEffect(() => { first.current = false; }, []);
  const chosenId = draft.usePhoto ? -1 : draft.avatarId;
  const startId = group && ((group.ids as readonly number[]).includes(chosenId) ? chosenId : group.ids[0]);
  return <>
    <Glow color={glowOf(shown)} x={0.2} y={0.5} strength={0.5} />
    <div className="editor-picture">
      <div className="editor-preview"><Heading>{t("Choose a picture")}</Heading><Picture profile={shown} size={210} /><Heading>{draft.name.trim()}</Heading></div>
      <div className="editor-choices">
        <div className="picture-tabs" data-group="" data-keep="" data-lock="x">{tabs.map(([id, label]) => <F key={id} className={`picture-tab ${id === tab ? "is-chosen" : ""}`} start={id === tab} onFocus={() => open(id)} onOk={() => open(id)}>{label}</F>)}</div>
        <div className="picture-scroll" data-scroll="y" data-edge="40" key={tab}>
          {group && <div className="picture-grid">{group.ids.map((id) => <F key={id} className="picture-choice" auto={first.current && id === startId} onFocus={() => setSeen({ avatarId: id, usePhoto: false })} onOk={() => take({ avatarId: id, usePhoto: false })}>
            <img src={asset(avatarSrc(id))} alt="" style={{ background: pictureBase(id) ?? undefined }} />{id === chosenId && <span className="picture-check"><Icon name="check" size={15} /></span>}
          </F>)}</div>}
          {tab === "letter" && <div className="picture-grid">{profileColors.map((color, index) => {
            const chosen = !draft.usePhoto && draft.avatarId === 0 && draft.avatarColor === color;
            const part = { avatarColor: color, avatarId: 0, usePhoto: false };
            return <F key={color} className="picture-choice" auto={first.current && (chosen || (index === 0 && !profileColors.includes(draft.avatarColor)))} onFocus={() => setSeen(part)} onOk={() => take(part)}>
              <div className="avatar-visual"><Avatar profile={shownOf(profile, { ...draft, ...part })} letter={32} /></div>{chosen && <span className="picture-check"><Icon name="check" size={15} /></span>}
            </F>;
          })}</div>}
          {tab === "photo" && <div className="picture-photo">
            <p>{t("Easiest on your phone: open this profile in the ARVIO app there and add the photo. It then shows here too.")}</p>
            <Pill label={t(draft.usePhoto ? "Change Photo" : "Upload Photo")} icon="upload" auto={first.current} onOk={() => toast(t("No accessible image picker on this device. Choose a built-in avatar instead."), "info", true)} />
            {draft.usePhoto && <Pill label={t("Remove Photo")} onOk={() => take({ usePhoto: false, avatarId: 0 })} />}
          </div>}
        </div>
      </div>
    </div>
  </>;
}
