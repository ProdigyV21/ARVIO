// The cloud remote's tickets and messages (see remoteRelay.ts), free of Worker APIs so node can test them.

/** One household; far above what one uses, and a bound on what one account can cost. */
export const MAX_TVS = 10;
export const MAX_REMOTES = 20;
/** A film can have hundreds of subtitles; RemoteHub.kt keeps a TV's state below this. */
export const MAX_MESSAGE_CHARS = 65_536;
export const MAX_COMMAND_CHARS = 4_096;
/** Everything on the TV's Home. Unlike a state it goes to one remote only. */
export const MAX_ANSWER_CHARS = 1_000_000;
/** From the Worker to the relay: until when a remote may send commands. */
export const REMOTE_EXPIRY_HEADER = "x-arvio-remote-expiry";

export type RemoteToken = { account: string; expiry: number; guest: string | null; keyId: string; signature: string; signedText: string };

const OWNER = /^remote1\.(\d{9,12})\.([0-9a-f]{32})\.([\w-]{4,64})\.([\w-]{40,200})$/;
const GUEST = /^guest1\.(\d{9,12})\.([0-9a-f]{32})\.([\w-]{16,64})\.([\w-]{4,64})\.([\w-]{40,200})$/;

/** The ticket that may send commands. The auth site signs one only for an account with Premium. */
export function parseRemoteToken(value: string | null | undefined, nowSeconds = Math.floor(Date.now() / 1000)): RemoteToken | null {
  const text = String(value ?? "").trim();
  const owner = OWNER.exec(text);
  const match = owner ?? GUEST.exec(text);
  if (!match || Number(match[1]) < nowSeconds) return null;
  return {
    expiry: Number(match[1]), account: match[2], guest: owner ? null : match[3],
    keyId: match[match.length - 2], signature: match[match.length - 1],
    signedText: text.slice(0, text.lastIndexOf("."))
  };
}

const record = (text: string, limit: number): Record<string, unknown> | null => {
  if (text.length > limit) return null;
  try {
    const value = JSON.parse(text);
    return value && typeof value === "object" && !Array.isArray(value) ? value : null;
  } catch {
    return null;
  }
};

export const deviceId = (value: unknown) => (typeof value === "string" && /^[\w-]{8,64}$/.test(value) ? value : null);

/** The name a TV shows in the list of devices, without anything that could break a line. */
export const deviceName = (value: unknown) =>
  (typeof value === "string" ? value.replace(/[\p{C}\p{Zl}\p{Zp}]/gu, "").trim().slice(0, 60) : "") || "TV";

/** What a remote sends: a command for one TV, which is told whom to answer. The TV itself decides whether it knows the command. */
export function parseCommand(text: string, from: string): { to: string; command: string } | null {
  const body = record(text, MAX_COMMAND_CHARS);
  const to = deviceId(body?.to);
  const command = body?.command;
  if (!to || !command || typeof command !== "object" || Array.isArray(command)) return null;
  // Only the relay itself tells a TV how many remotes listen.
  if ((command as { type?: unknown }).type === "remotes") return null;
  return { to, command: JSON.stringify({ ...command, from }) };
}

export type State = { type: "state"; typing: boolean; profile: boolean; playback: unknown };
export type Answer = { type: "answer"; to: string; r: unknown; status: unknown; body: unknown };

/** What a TV sends: what it is playing, null when it plays nothing, or its answer to one remote. */
export function parseReport(text: string): State | Answer | null {
  const body = record(text, MAX_ANSWER_CHARS);
  if (body?.type === "answer" && typeof body.to === "string") return { type: "answer", to: body.to, r: body.r, status: body.status, body: body.body };
  if (body?.type !== "state" || typeof body.playback !== "object" || text.length > MAX_MESSAGE_CHARS) return null;
  return { type: "state", typing: body.typing === true, profile: body.profile === true, playback: body.playback };
}

export const stateMessage = (id: string, name: string, { typing, profile, playback }: State) => JSON.stringify({ type: "state", id, name, typing, profile, playback });
export const answerMessage = (id: string, { r, status, body }: Answer) => JSON.stringify({ type: "answer", id, r, status, body });
export const goneMessage = (id: string) => JSON.stringify({ type: "gone", id });
/** Tells a TV how many remotes listen: with none it has nothing to report. */
export const remotesMessage = (count: number) => JSON.stringify({ type: "remotes", count });
