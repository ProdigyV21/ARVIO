/*
 * The remote for ARVIO on a TV. From anywhere it goes through the account's relay, which is part of
 * Premium (resolver-worker/src/remoteRelay.ts). At home the TV serves its own remote, for free and
 * without an account: this page then only leads to the TV's address.
 */
import type { AuthClient } from "./auth";
import { config } from "./config";
import { jsonRequest } from "./http";
import type { LiveChannelAccess } from "./liveSync";
import { loadStored, saveStored } from "./storage";
import type { MediaType } from "./types";

export interface RemoteTrack { label: string; selected: boolean }
export interface RemotePlayback {
  title: string; subtitle: string; artwork?: string; type?: string; id?: number; season?: number; episode?: number; live: boolean; playing: boolean;
  position: number; duration: number; speed: number;
  audio: RemoteTrack[]; subtitles: RemoteTrack[]; subtitleDelay: number;
  next: boolean; previous: boolean; sleepLeft?: number;
}
/** `at`: when its position was true, on this device's clock. */
export interface RemoteDevice { id: string; name: string; playback: RemotePlayback | null; at: number }
export interface RemoteTitle { type: MediaType; id: number; title: string; season?: number; episode?: number }
export interface RemoteGuest { id: string; name: string; expiresAt: string }

// ── The relay ──

/** The TVs after a message from the relay. */
export function readRemoteMessage(devices: RemoteDevice[], text: string, now = Date.now()): RemoteDevice[] {
  let message: { type?: unknown; id?: unknown; name?: unknown; playback?: unknown };
  try { message = JSON.parse(text); } catch { return devices; }
  if (typeof message?.id !== "string") return devices;
  const id = message.id;
  if (message.type === "gone") return devices.filter((device) => device.id !== id);
  if (message.type !== "state") return devices;
  const device = { id, name: String(message.name ?? "TV"), playback: (message.playback as RemotePlayback | null) ?? null, at: now };
  return devices.some((known) => known.id === id) ? devices.map((known) => (known.id === id ? device : known)) : [...devices, device];
}

export function positionNow({ playback, at }: RemoteDevice, now = Date.now()): number {
  if (!playback) return 0;
  const position = playback.position + (playback.playing ? (now - at) * playback.speed : 0);
  return Math.max(0, playback.duration > 0 ? Math.min(playback.duration, position) : position);
}

const remoteRequest = <T>(body: Record<string, unknown>, token?: string) =>
  jsonRequest<T>(`${config.netlifyBackendUrl.replace(/\/+$/, "")}/remote-control`, {
    method: "POST", body: JSON.stringify(body), ...(token ? { headers: { Authorization: `Bearer ${token}` } } : {})
  });

/** Opens the relay for a few minutes: for the guest a link was made for, else for the account's owner. */
export async function remoteAccess(auth: AuthClient, guestLink: string | null): Promise<LiveChannelAccess> {
  return guestLink ? remoteRequest({ action: "guest", link: guestLink }) : remoteRequest({ action: "ticket" }, await auth.accessToken());
}
export const remoteGuests = async (auth: AuthClient) =>
  (await remoteRequest<{ guests: RemoteGuest[] }>({ action: "guests" }, await auth.accessToken())).guests;
export const inviteRemoteGuest = async (auth: AuthClient, name: string, hours: number) =>
  remoteRequest<RemoteGuest & { link: string }>({ action: "invite", name, hours }, await auth.accessToken());
export const revokeRemoteGuest = async (auth: AuthClient, id: string) =>
  remoteRequest<{ ok: boolean }>({ action: "revoke", id }, await auth.accessToken());

/** Subtitle sites give only a number ("English - 4167735"), so those are counted: "English 1". */
export function trackNames(tracks: RemoteTrack[]): string[] {
  const count = new Map<string, number>();
  return tracks.map(({ label }) => {
    const language = /^(.+) [-·] \d{4,}$/.exec(label)?.[1];
    if (!language) return label;
    count.set(language, (count.get(language) ?? 0) + 1);
    return `${language} ${count.get(language)}`;
  });
}

// ── Titles on their way to a TV ──

/** Behind the `#`, so it reaches no server. The page that opens asks before anything plays. */
export const titleHash = (title: RemoteTitle) => `#open=${encodeURIComponent(JSON.stringify(title))}`;

export function readTitleHash(hash: string): RemoteTitle | null {
  if (!hash.startsWith("#open=")) return null;
  try {
    const { type, id, title, season, episode } = JSON.parse(decodeURIComponent(hash.slice(6))) as RemoteTitle;
    if ((type !== "movie" && type !== "tv") || !Number.isSafeInteger(id) || id <= 0) return null;
    const known = { type, id, title: String(title ?? "").slice(0, 200) };
    return type === "tv" && Number.isSafeInteger(season) && Number.isSafeInteger(episode) ? { ...known, season, episode } : known;
  } catch { return null; }
}

export const openCommand = ({ type, id, season, episode }: RemoteTitle) =>
  ({ t: "open", play: true, type, id, ...(season !== undefined && episode !== undefined ? { season, episode } : {}) });

/** Whether the TV plays what it was asked to; without an episode the TV picks one itself. */
export const isPlaying = (playback: RemotePlayback | null | undefined, { type, id, season, episode }: RemoteTitle) =>
  playback?.type === type && playback.id === id && (episode === undefined || (playback.season === season && playback.episode === episode));

// ── TVs at home ──

const HOME_TVS = "arvio.web.remote.tvs";
const USED = "arvio.web.remote.used";

/** `host:port` of what the TV shows, or null when it is no address. */
export function tvAddress(typed: string): string | null {
  const match = /^(?:http:\/\/)?([a-z0-9.-]+)(?::(\d{1,5}))?(?:\/.*)?$/i.exec(typed.trim());
  const port = Number(match?.[2] ?? 8120);
  return match && port >= 1 && port <= 65_535 ? `${match[1]}:${port}` : null;
}

export const homeTvs = () => loadStored<string[]>(HOME_TVS, []);
export function saveHomeTvs(addresses: string[]) {
  saveStored(HOME_TVS, addresses);
  if (addresses.length) markRemoteUsed();
}

/** Titles offer "Play on TV" once this browser has had a TV to play on. */
export const markRemoteUsed = () => saveStored(USED, true);
export const isRemoteUsed = () => loadStored(USED, false);
