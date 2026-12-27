// The live sync channel's messages and tokens (see accountLive.ts), free of Worker APIs so node can test them.

/** A household's TVs, phones and browser tabs, with plenty to spare. */
export const MAX_DEVICES = 40;
export const PING = "ping";
export const PONG = "pong";

export type Change = { revision: string | null; origin: string | null; kind: string };

export const changeMessage = (change: Change) => JSON.stringify({ type: "changed", ...change });
export const peersMessage = (peers: number) => JSON.stringify({ type: "peers", peers: Math.max(0, peers) });

const TOKEN = /^(live1|ping1)\.(\d{9,12})\.([0-9a-f]{32})\.([\w-]{4,64})\.([\w-]{40,200})$/;

export type LiveToken = { word: "live1" | "ping1"; expiry: number; account: string; keyId: string; signature: string; signedText: string };

/** `<word>.<expiry>.<account tag>.<key id>.<signature>`; null when it is not one or has expired. */
export function parseLiveToken(value: string | null | undefined, word: LiveToken["word"], nowSeconds = Math.floor(Date.now() / 1000)): LiveToken | null {
  const match = TOKEN.exec(String(value ?? "").trim());
  if (!match || match[1] !== word || Number(match[2]) < nowSeconds) return null;
  return {
    word, expiry: Number(match[2]), account: match[3], keyId: match[4], signature: match[5],
    signedText: match.slice(1, 5).join(".")
  };
}

/** The ticket a device sends as its second WebSocket subprotocol: browsers can set no other header. */
export function ticketFromProtocols(header: string | null): string | null {
  const protocols = (header ?? "").split(",").map((value) => value.trim());
  return protocols[0] === "arvio-live" && protocols[1] ? protocols[1] : null;
}

const text = (value: unknown, pattern: RegExp) => (typeof value === "string" && pattern.test(value) ? value : null);

export function parseChange(body: unknown): Change {
  const value = (body && typeof body === "object" ? body : {}) as Record<string, unknown>;
  return {
    revision: text(value.revision, /^[\x20-\x7e]{1,200}$/),
    origin: text(value.origin, /^[\w-]{1,64}$/),
    kind: value.kind === "progress" ? "progress" : "account"
  };
}
