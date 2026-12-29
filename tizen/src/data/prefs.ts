// Choices the web app does not have, kept on this TV per profile.
import { useSyncExternalStore } from "react";
import { useAppSelector } from "@/lib/store";

const DEFAULTS = {
  /** Show what an add-on wrote about a source in the source list. */
  sourceDetails: false,
  /** Torrent sources, played through the person's own TorrServer. Off until switched on. */
  torrents: false,
  /** Favorite channels play on Home while their card is selected. */
  channelPreviews: true,
  billboardKinds: [] as string[],
  /** Picture size in the player. */
  aspect: "auto" as "auto" | "fit" | "stretch" | "crop",
  /** Thin letters with an outline: a subtitle style only the apps for TV know. */
  subtitleRegular: false,
  subtitleOutline: "Black",
  /** Fine steps from the player's own subtitle panel; null follows Settings. */
  subtitleSizePct: null as number | null,
  subtitleVerticalPct: null as number | null,
  /** A second language above the subtitles. "" is off. */
  secondLine: "",
  nightAudio: false,
  newsSources: null as string[] | null,
  newsTopics: null as string[] | null
};
export type Prefs = typeof DEFAULTS;
const cache = new Map<string, Prefs>();
const listeners = new Set<() => void>();
const keyOf = (profile: string) => `arvio.tv.prefs.v1:${profile}`;
export function readPrefs(profile: string): Prefs {
  let found = cache.get(profile);
  if (!found) {
    try { found = { ...DEFAULTS, ...JSON.parse(localStorage.getItem(keyOf(profile)) ?? "{}") }; } catch { found = DEFAULTS; }
    cache.set(profile, found!);
  }
  return found!;
}
export function writePrefs(profile: string, patch: Partial<Prefs>) {
  const next = { ...readPrefs(profile), ...patch };
  cache.set(profile, next);
  try { localStorage.setItem(keyOf(profile), JSON.stringify(next)); } catch { /* full */ }
  listeners.forEach((listener) => listener());
}
const subscribe = (listener: () => void) => { listeners.add(listener); return () => { listeners.delete(listener); }; };
export const useProfileId = () => useAppSelector((state) => state.activeProfile?.id ?? "none");
export function usePrefs(): Prefs {
  const profile = useProfileId();
  return useSyncExternalStore(subscribe, () => readPrefs(profile));
}
