// The choices only TV and phone apps know (prefs.ts) follow the account like on Android: every field
// has its own time, and a change made here that is not sent yet wins over what the account says.
import { useEffect } from "react";
import { mutateCloudPayload, pullRawPayload, readAfterOwnWrites } from "@/lib/cloud";
import { onAccountDocument } from "@/lib/liveSync";
import { authClient, useAppSelector } from "@/lib/store";
import { CLOUD_FIELDS, readPrefs, written, writePrefs, type Prefs } from "./prefs";

type Unsent = Partial<Record<keyof Prefs, number>>;
const keyOf = (profile: string) => `arvio.tv.prefs.unsent.v1:${profile}`;
const unsentOf = (profile: string): Unsent => { try { return JSON.parse(localStorage.getItem(keyOf(profile)) ?? "{}"); } catch { return {}; } };
const keep = (profile: string, unsent: Unsent) => { try { if (Object.keys(unsent).length) localStorage.setItem(keyOf(profile), JSON.stringify(unsent)); else localStorage.removeItem(keyOf(profile)); } catch { /* full */ } };
const record = (value: unknown): Record<string, unknown> => {
  let found = value;
  if (typeof found === "string") try { found = JSON.parse(found); } catch { found = null; }
  return found && typeof found === "object" && !Array.isArray(found) ? found as Record<string, unknown> : {};
};

const timers = new Map<string, number>();
const plan = (profile: string, ms: number) => { window.clearTimeout(timers.get(profile)); timers.set(profile, window.setTimeout(() => { void send(profile); }, ms)); };
async function send(profile: string) {
  const unsent = unsentOf(profile), keys = Object.keys(unsent) as Array<keyof Prefs>;
  if (!authClient.session || !keys.length) return;
  try {
    await mutateCloudPayload(authClient, (root) => {
      const values = readPrefs(profile), all = record(root.profileSettingsById), own = { ...record(all[profile]) }, times = { ...record(root.fieldUpdatedAt) };
      for (const key of keys) { const field = CLOUD_FIELDS[key]!; own[field] = values[key]; times[`p:${profile}:${field}`] = unsent[key]; }
      root.profileSettingsById = { ...all, [profile]: own };
      root.fieldUpdatedAt = times;
    });
    const left = unsentOf(profile);
    for (const key of keys) if (left[key] === unsent[key]) delete left[key];
    keep(profile, left);
  } catch { plan(profile, 60_000); }
}
written.tell = (profile, keys) => {
  const shared = keys.filter((key) => CLOUD_FIELDS[key]);
  if (!shared.length) return;
  const unsent = unsentOf(profile);
  for (const key of shared) unsent[key] = Date.now();
  keep(profile, unsent);
  plan(profile, 1200);
};

async function receive(profile: string) {
  if (!authClient.session) return;
  const root = await readAfterOwnWrites(authClient, () => pullRawPayload(authClient));
  const own = record(record(root.profileSettingsById)[profile]), unsent = unsentOf(profile), now = readPrefs(profile), patch: Record<string, unknown> = {};
  for (const [key, field] of Object.entries(CLOUD_FIELDS) as Array<[keyof Prefs, string]>) {
    const value = own[field];
    // Older apps leave a field out; that is no choice.
    if (value === undefined || value === null || unsent[key] !== undefined || (key === "homeBillboard" && value === "") || (now[key] !== null && typeof now[key] !== typeof value)) continue;
    if (value !== now[key]) patch[key] = value;
  }
  if (Object.keys(patch).length) writePrefs(profile, patch as Partial<Prefs>, true);
}

/** Keeps the open profile's choices equal to the account's. */
export function usePrefsSync() {
  const profile = useAppSelector((state) => state.activeProfile?.id ?? null), signedIn = useAppSelector((state) => Boolean(state.auth));
  useEffect(() => {
    if (!profile || !signedIn) return undefined;
    const read = () => { void receive(profile).catch(() => undefined); };
    void send(profile).then(read);
    return onAccountDocument(read);
  }, [profile, signedIn]);
}
