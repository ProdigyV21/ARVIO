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
  /** A channel that several TV lists carry shows once in All Channels. */
  mergeSources: true,
  /** OK on a film in the TV guide also offers to stream it. */
  guideFilms: true,
  /** Films and series of the TV lists count as sources. */
  listFilms: true,
  /** A picture from elsewhere when a channel has none. */
  spareLogos: false,
  /** Slides of the Home banner in their order, "-" before one that is off. */
  homeBillboard: "",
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
  /** Set on a phone and followed here, as Android TV does: past intros and recaps, and past the credits. */
  autoSkipIntro: false,
  autoSkipOutro: false,
  /** Outlets, feeds and topics of the News page, as Android writes them; null is the choice for this country. */
  newsSourcesJson: null as string | null,
  /** Marks of the stories that were opened, newest last. */
  newsRead: "",
  /** Tries the next source when one does not start or stops. */
  autoSourceFailover: true,
  /** Soft light behind the rows of Home in the colour of the title. */
  titleColors: true,
  /** For slower TVs: no automatic trailers, zoom between pages or coloured light. */
  liteMode: false,
  vodBuffer: "Auto" as "Auto" | "Large" | "Maximum",
  liveBuffer: "Auto" as "Auto" | "Large",
  /** Address of the person's own poster service. */
  customPosterTemplate: ""
};
export type Prefs = typeof DEFAULTS;
/** Shared with the other devices of the account, under the name Android gives it. */
export const CLOUD_FIELDS: Partial<Record<keyof Prefs, string>> = {
  sourceDetails: "showAddonStreamDetails", channelPreviews: "channelPreviewsOnHome", mergeSources: "iptvMergeSourceChannels", homeBillboard: "homeBillboard", subtitleOutline: "subtitleOutlineColor",
  autoSkipIntro: "autoSkipIntro", autoSkipOutro: "autoSkipOutro",
  subtitleSizePct: "subtitleSizePct", subtitleVerticalPct: "subtitleVerticalPct", newsSourcesJson: "newsSourcesJson",
  autoSourceFailover: "autoSourceFailover", customPosterTemplate: "customPosterTemplate"
};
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
/** Told about every choice made here, so that it goes to the account (prefsSync.ts). */
export const written: { tell: ((profile: string, keys: Array<keyof Prefs>) => void) | null } = { tell: null };
export function writePrefs(profile: string, patch: Partial<Prefs>, fromAccount = false) {
  const before = readPrefs(profile), next = { ...before, ...patch };
  cache.set(profile, next);
  try { localStorage.setItem(keyOf(profile), JSON.stringify(next)); } catch { /* full */ }
  listeners.forEach((listener) => listener());
  if (!fromAccount) written.tell?.(profile, (Object.keys(patch) as Array<keyof Prefs>).filter((key) => patch[key] !== before[key]));
}
const subscribe = (listener: () => void) => { listeners.add(listener); return () => { listeners.delete(listener); }; };
export const useProfileId = () => useAppSelector((state) => state.activeProfile?.id ?? "none");
export function usePrefs(): Prefs {
  const profile = useProfileId();
  return useSyncExternalStore(subscribe, () => readPrefs(profile));
}
/** For code outside the page: the choices of the profile that is open. */
export const prefsNow = (): Prefs => readPrefs((globalThis as { arvioStore?: { activeProfileIdRef: { current: string | null } } }).arvioStore?.activeProfileIdRef.current ?? "none");
(globalThis as Record<string, unknown>).arvioListFilms = () => prefsNow().listFilms;
