// The stream of an add-on TV channel, asked from the add-on when the channel is opened. Links
// are signed and expire: an answer is reused until then (as Android's AddonLiveStreamCache).
import { addonChannelMetaId, addonSourceId } from "./addonLiveChannels";
import { addonLiveRequest, isUsableDirectly } from "./addonLiveLoader";
import { parseAddonStreams, sportsAddonUrl, type SportsAddonStream } from "./sportsAddons";
import type { InstalledAddon, IptvChannel } from "./types";

const DEFAULT_VALID_MS = 60 * 60_000;
const MAX_VALID_MS = 6 * 60 * 60_000;
/** Kept clear of the expiry, so a stream does not die right after it starts. */
const EXPIRY_MARGIN_MS = 10 * 60_000;
/** After a failure the next link of the same answer is used only while the answer is this young. */
const ROTATE_WITHIN_MS = 10 * 60_000;
const REQUEST_TIMEOUT_MS = 20_000;
const MAX_ANSWERS = 150;

type Answer = { at: number; until: number; streams: SportsAddonStream[]; index: number };
const answers = new Map<string, Answer>();
const inFlight = new Map<string, Promise<Answer>>();

function epochMs(raw: string): number | null {
  const value = raw.trim();
  return /^\d{10}$/.test(value) ? Number(value) * 1000 : /^\d{13}$/.test(value) ? Number(value) : null;
}

/** When a link stops working, if it says so. */
export function streamExpiry(url: string): number | null {
  let params: [string, string][];
  try { params = [...new URL(url).searchParams].map(([name, value]) => [name.toLowerCase(), value]); } catch { return null; }
  for (const [name, value] of params) if (/^(exp|expires|expiry|expire|e|validto|valid_to|deadline|until)$/.test(name)) return epochMs(value);
  // Signed proxies ("psig=1.<payload>:<sig>") may carry the expiry in the payload.
  for (const [name, value] of params) if (/^(psig|sig|token)$/.test(name)) for (const part of value.split(":")[0].split(".")) {
    const direct = epochMs(part);
    if (direct) return direct;
    try {
      const found = atob(part.replace(/-/g, "+").replace(/_/g, "/")).match(/"exp(?:ires|iry)?"\s*:\s*(\d{10,13})/);
      if (found) return epochMs(found[1]);
    } catch { /* Not base64. */ }
  }
  return null;
}

function validUntil(streams: SportsAddonStream[], at: number) {
  const expiry = streams[0] && streamExpiry(streams[0].url);
  return expiry ? Math.min(expiry - EXPIRY_MARGIN_MS, at + MAX_VALID_MS) : at + DEFAULT_VALID_MS;
}

// Another add-on configuration has other links.
const keyOf = (channel: IptvChannel, addon: InstalledAddon) => `${addon.manifestUrl}\n${channel.id}`;

function addonOf(channel: IptvChannel, addons: InstalledAddon[]) {
  return addons.find((addon) => addon.enabled !== false && addon.id === channel.addonTv?.addonId);
}

function current(key: string, now = Date.now()): Answer | null {
  const answer = answers.get(key);
  if (!answer) return null;
  if (now >= answer.until || now < answer.at) { answers.delete(key); return null; }
  return answer;
}

function ask(channel: IptvChannel, addon: InstalledAddon, avoidUrl?: string): Promise<Answer> {
  const key = keyOf(channel, addon);
  const running = avoidUrl ? undefined : inFlight.get(key);
  if (running) return running;
  const task = (async () => {
    const url = sportsAddonUrl(addon.manifestUrl, "stream", channel.addonTv!.type, addonChannelMetaId(channel.id));
    const payload = await addonLiveRequest<unknown>({ id: addonSourceId(addon.id) }, url, AbortSignal.timeout(REQUEST_TIMEOUT_MS));
    let streams = parseAddonStreams(payload, addon.name).filter((stream) => !stream.external);
    // The link that just failed goes last.
    if (avoidUrl) streams = [...streams.filter((stream) => stream.url !== avoidUrl), ...streams.filter((stream) => stream.url === avoidUrl)];
    const at = Date.now();
    const answer = { at, until: validUntil(streams, at), streams, index: 0 };
    if (streams.length) {
      answers.delete(key);
      answers.set(key, answer);
      if (answers.size > MAX_ANSWERS) answers.delete(answers.keys().next().value!);
    }
    return answer;
  })().finally(() => { if (inFlight.get(key) === task) inFlight.delete(key); });
  inFlight.set(key, task);
  return task;
}

const NO_STREAM = "This channel has no playable stream right now.";

function playable(channel: IptvChannel, answer: Answer): IptvChannel {
  const stream = answer.streams[answer.index];
  if (!stream) throw new Error(NO_STREAM);
  return { ...channel, streamUrl: stream.url, requestHeaders: stream.headers };
}

/**
 * The channel with a link that can be played now. `failedUrl`: that link failed, so the next
 * one of the add-on's answer is used, or the add-on is asked again when the answer is old.
 */
export async function resolveAddonChannel(channel: IptvChannel, addons: InstalledAddon[], { failedUrl }: { failedUrl?: string } = {}): Promise<IptvChannel> {
  const addon = addonOf(channel, addons);
  if (!addon) throw new Error(NO_STREAM);
  const answer = current(keyOf(channel, addon));
  if (answer && !failedUrl) return playable(channel, answer);
  if (answer && failedUrl) {
    if (answer.streams[answer.index]?.url !== failedUrl) return playable(channel, answer);
    if (Date.now() - answer.at < ROTATE_WITHIN_MS && answer.index + 1 < answer.streams.length) {
      answer.index++;
      return playable(channel, answer);
    }
  }
  let asked: Answer;
  try { asked = await ask(channel, addon, failedUrl); }
  catch { throw new Error(NO_STREAM); }
  return playable(channel, asked);
}

/** The channel with a link that is already known, for a tap that cannot wait (opening VLC on iPhone). */
export function knownAddonChannel(channel: IptvChannel, addons: InstalledAddon[]): IptvChannel | null {
  const addon = addonOf(channel, addons);
  const answer = addon && current(keyOf(channel, addon));
  return answer ? playable(channel, answer) : null;
}

/** Looks the stream up ahead of time, so the channel starts at once. Never through the app's server. */
export function prefetchAddonChannel(channel: IptvChannel, addons: InstalledAddon[]) {
  const addon = addonOf(channel, addons);
  if (!addon || !isUsableDirectly({ id: addonSourceId(addon.id) }) || current(keyOf(channel, addon))) return;
  void ask(channel, addon).catch(() => undefined);
}
