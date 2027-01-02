/*
 * The remote for ARVIO on a TV. From anywhere it goes through the account's relay, which is part of
 * Premium (resolver-worker/src/remoteRelay.ts). At home the TV serves the same remote itself, for free
 * and without an account: this page then only leads to the TV's address.
 */
import type { AuthClient } from "./auth";
import { config } from "./config";
import { jsonRequest } from "./http";
import type { LiveChannelAccess } from "./liveSync";
import { loadStored, saveStored } from "./storage";
import type { MediaType } from "./types";

/** What this file reads of it; the TV's page reads the rest. */
export interface RemotePlayback { title: string; playing: boolean; position: number; duration: number; speed: number; sleepLeft?: number | null }
/** `at`: when its position was true, on this device's clock. */
export interface RemoteDevice { id: string; name: string; typing: boolean; profile: boolean; playback: RemotePlayback | null; at: number }
export interface RemoteTitle { type: MediaType; id: number; title: string; season?: number; episode?: number }
export interface RemoteGuest { id: string; name: string; expiresAt: string }

// ── The relay ──

/** The TVs after a message from the relay. */
export function readRemoteMessage(devices: RemoteDevice[], text: string, now = Date.now()): RemoteDevice[] {
  let message: { type?: unknown; id?: unknown; name?: unknown; typing?: unknown; profile?: unknown; playback?: unknown };
  try { message = JSON.parse(text); } catch { return devices; }
  if (typeof message?.id !== "string") return devices;
  const id = message.id;
  if (message.type === "gone") return devices.filter((device) => device.id !== id);
  if (message.type !== "state") return devices;
  const device = { id, name: String(message.name ?? "TV"), typing: message.typing === true, profile: message.profile === true, playback: (message.playback as RemotePlayback | null) ?? null, at: now };
  return devices.some((known) => known.id === id) ? devices.map((known) => (known.id === id ? device : known)) : [...devices, device];
}

/**
 * The TV to show. The one on screen stays there when it drops out, until it returns or another one is
 * picked (`chosen`): no press may land on a TV nobody chose. Undefined when no TV is connected.
 */
export function tvOnScreen(devices: RemoteDevice[], chosen: string, shown?: RemoteDevice): RemoteDevice | undefined {
  if (!devices.length) return undefined;
  return devices.find(({ id }) => id === chosen) ?? devices.find(({ id }) => id === shown?.id) ?? shown ?? devices[0];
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

// ── The TV's own page ──

/** What the page reads of an answer: as much of a Response as it uses. */
interface PageAnswer { ok: boolean; status: number; json: () => Promise<unknown> }
const pageAnswer = (status: number, body: unknown): PageAnswer => ({ ok: status === 200, status, json: async () => body });
/** Only these can fail for a reason worth showing. A press is sent and forgotten, so that quick ones do not wait for each other. */
const ANSWERED = new Set(["open", "channel", "text"]);
const ANSWER_MS = 15_000;

/**
 * The calls the TV's page makes (app/src/main/assets/remote/index.html), for one TV and through the
 * relay instead of the home network: `/state`, `/browse/…` and `/command`, answered as RemoteServer.kt does.
 */
export function remoteCalls(send: (command: Record<string, unknown>) => void) {
  let device: RemoteDevice | null = null;
  let lost = false;
  let opening = true;
  let version = 0;
  let count = 0;
  let waiting: Array<{ resolve: (answer: PageAnswer) => void; reject: () => void }> = [];
  const asked = new Map<number, { command: Record<string, unknown>; resolve: (answer: PageAnswer) => void }>();
  const state = (tv: RemoteDevice) => pageAnswer(200, { v: String(version), device: tv.name, typing: tv.typing, profile: tv.profile, playback: tv.playback && {
    ...tv.playback, position: positionNow(tv), sleepLeft: tv.playback.sleepLeft && Math.max(1, tv.playback.sleepLeft - (Date.now() - tv.at))
  } });
  const ask = (command: Record<string, unknown>, wait = ANSWER_MS) => new Promise<PageAnswer>((resolve, reject) => {
    const r = ++count;
    const timer = setTimeout(() => { asked.delete(r); if (lost) reject(new Error("lost")); else resolve(pageAnswer(504, null)); }, wait);
    asked.set(r, { command: { ...command, r }, resolve: (answer) => { clearTimeout(timer); asked.delete(r); resolve(answer); } });
    send({ ...command, r });
  });
  return {
    async call(path: string, options: { body?: string; wait?: number } = {}): Promise<PageAnswer> {
      const url = new URL(path, "http://tv");
      if (url.pathname === "/state") {
        if (device && !lost && url.searchParams.get("v") !== String(version)) return state(device);
        // A page that opens while the TV is out of reach has to be told so; later it hears that from `update`.
        const first = opening;
        opening = false;
        if (first && lost) throw new Error("lost");
        return new Promise((resolve, reject) => waiting.push({ resolve, reject }));
      }
      if (url.pathname.startsWith("/browse/")) return ask({ ...Object.fromEntries(url.searchParams), t: "browse", what: url.pathname.slice(8) });
      if (lost) throw new Error("lost");
      const command = JSON.parse(options.body ?? "{}") as { t: string };
      if (ANSWERED.has(command.t)) return ask(command, options.wait);
      send(command);
      return pageAnswer(200, { ok: true });
    },
    /** What the relay last said about the TV. `gone`: no connection for longer than a renewal takes. */
    update(next: RemoteDevice, gone: boolean) {
      const settle = gone !== lost || next !== device ? waiting.splice(0) : [];
      const back = lost && !gone;
      if (next !== device) version++;
      device = next;
      lost = gone;
      for (const { resolve, reject } of settle) if (gone) reject(); else resolve(state(next));
      if (back) this.reconnected();
    },
    hear(text: string) {
      let message: { type?: unknown; id?: unknown; r?: unknown; status?: unknown; body?: unknown };
      try { message = JSON.parse(text); } catch { return; }
      if (message?.type === "answer" && message.id === device?.id) asked.get(Number(message.r))?.resolve(pageAnswer(Number(message.status), message.body));
    },
    /** An answer still on its way was lost with the old connection. Only looking something up may be asked twice. */
    reconnected() {
      if (lost) return;
      for (const { command } of asked.values()) if (command.t === "browse") send(command);
    }
  };
}

// ── Titles on their way to a TV ──

/** Behind the `#`, so it reaches no server. The page that opens shows the title: nothing plays before a tap there. */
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
