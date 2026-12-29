// Reminders for calendar titles, per profile and on this TV only. A TV has no place for
// notifications: ARVIO shows them itself while it is open (Android's CalendarReminderRepository.kt
// and CalendarReminderHost.kt).
import { useEffect, useState, useSyncExternalStore } from "react";
import { useAppPick } from "@/lib/store";
import type { MediaItem } from "@/lib/types";
import { Icon, useT, type T } from "~/ui/kit";
import { refreshed, toggled, type Release, type Reminder, type Reminders } from "./agenda";

const NONE: Reminders = { follows: [], scheduled: [] };
const MAX_LATE_MS = 2 * 86_400_000, SHOWN_MS = 12_000;
const keyOf = (profile: string) => `arvio.tv.calendarReminders.v1:${profile}`;
const known = new Map<string, Reminders>(), listeners = new Set<() => void>();

function read(profile: string): Reminders {
  const have = known.get(profile);
  if (have) return have;
  let value = NONE;
  try {
    const stored = JSON.parse(localStorage.getItem(keyOf(profile)) ?? "null") as Partial<Reminders> | null;
    if (stored) value = { follows: stored.follows ?? [], scheduled: stored.scheduled ?? [] };
  } catch { /* A damaged list starts afresh. */ }
  known.set(profile, value);
  return value;
}
function change(profile: string, transform: (reminders: Reminders) => Reminders) {
  const old = read(profile), next = transform(old);
  if (next === old) return;
  known.set(profile, next);
  try { localStorage.setItem(keyOf(profile), JSON.stringify(next)); } catch { /* Full: kept until the app closes. */ }
  listeners.forEach((listener) => listener());
}
const subscribe = (listener: () => void) => { listeners.add(listener); return () => { listeners.delete(listener); }; };
export const useReminders = (profile: string) => useSyncExternalStore(subscribe, () => read(profile));
export const toggleReminder = (profile: string, item: MediaItem, entries: Release[]) => change(profile, (old) => toggled(old, item, entries, Date.now()));
export const refreshReminders = (profile: string, entries: Release[]) => change(profile, (old) => refreshed(old, entries, Date.now()));
const finish = (profile: string, reminder: Reminder) => change(profile, (old) => ({ ...old, scheduled: old.scheduled.filter((entry) => entry.key !== reminder.key) }));

export const episodeMark = (season?: number, episode?: number) => season === undefined || episode === undefined ? null : `S${String(season).padStart(2, "0")} E${String(episode).padStart(2, "0")}`;
/** "New episode · S03 E04 · Title", "8 new episodes" or "Out now". */
function textOf(reminder: Reminder, t: T): string {
  if (reminder.mediaType === "movie") return t(reminder.kind === "cinema" ? "Now in cinemas" : "Out now");
  return reminder.episodeCount > 1 ? t("%1$d new episodes", reminder.episodeCount) : [t("New episode"), episodeMark(reminder.season, reminder.episode), reminder.episodeTitle?.trim()].filter(Boolean).join(" · ");
}

/** Shows due reminders one after the other. The card never takes the focus. */
export function ReminderHost({ enabled }: { enabled: boolean }) {
  const t = useT();
  const { activeProfile } = useAppPick("activeProfile");
  const profile = activeProfile?.id ?? "local";
  const { scheduled } = useReminders(profile);
  const next = scheduled[0], on = enabled && !activeProfile?.isKidsProfile;
  // Kept through the fade-out, so the card does not empty while it leaves.
  const [shown, setShown] = useState<{ reminder: Reminder; leaving: boolean } | null>(null);
  useEffect(() => {
    if (!on || !next) return undefined;
    let timer = 0;
    const done = () => { setShown(null); finish(profile, next); };
    const leave = () => { setShown({ reminder: next, leaving: true }); timer = window.setTimeout(done, 400); };
    // Checked by the clock: a TV in standby does not count a long wait.
    const wait = () => {
      const left = next.at - Date.now();
      if (left > 0) { timer = window.setTimeout(wait, Math.min(left, 60_000)); return; }
      if (-left > MAX_LATE_MS) { done(); return; }
      setShown({ reminder: next, leaving: false });
      timer = window.setTimeout(leave, SHOWN_MS);
    };
    wait();
    return () => { window.clearTimeout(timer); setShown(null); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [on, profile, next?.key, next?.at]);
  return shown && <div className={`cal-reminder ${shown.leaving ? "is-leaving" : ""}`}><Icon name="notifications" size={20} /><div><b>{shown.reminder.title}</b><span>{textOf(shown.reminder, t)}</span></div></div>;
}
