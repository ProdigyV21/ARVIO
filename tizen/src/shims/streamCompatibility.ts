// The Samsung player opens files as they are (MKV, MP4, TS, HLS, DASH; H.264, HEVC, AV1, VP9;
// AAC, AC-3, E-AC-3), so unlike in a browser nothing is repackaged or sent to a phone player.
import { parseDebridStream } from "@/lib/debrid";
import type { StreamSource } from "@/lib/types";
import * as web from "@/lib/streamCompatibility";

type Compat = Pick<StreamSource, "url" | "originalUrl" | "source" | "description" | "behaviorHints" | "media" | "transport" | "homeServer" | "transcoded">;
export type PlaybackMode = web.PlaybackMode;
export type StreamPlayability = web.StreamPlayability;
export type PlaybackPlan = web.PlaybackPlan;
export { mediaPath, streamContainer, streamTransport, hasDolbyVision, subscribePlaybackCompatibility, playbackCompatibilityRevision, recordBrowserPlaybackFailure, clearBrowserPlaybackFailure } from "@/lib/streamCompatibility";

const text = (stream: Compat) => `${stream.behaviorHints?.filename ?? ""} ${stream.source ?? ""} ${stream.description ?? ""}`.toLowerCase();

/** Audio these TVs cannot play: DTS and Dolby TrueHD (without a Dolby Digital track beside it). */
export function audioWarning(stream: Compat): string {
  const audio = stream.media?.audioCodec?.toLowerCase() || text(stream);
  if (/e-?ac-?3|\bac-?3\b|ddp|dd\+|\baac/.test(audio)) return "";
  if (/\bdts|\bdca\b/.test(audio)) return "DTS sound does not play on Samsung TVs";
  if (/true[ -]?hd|\bmlp\b/.test(audio)) return "Dolby TrueHD sound does not play on Samsung TVs";
  return "";
}
export const browserPlaysDolbyAudio = () => true;
export function canProviderTranscode(stream: Compat) {
  const provider = parseDebridStream(stream.originalUrl ?? stream.url)?.provider;
  return !!stream.homeServer || provider === "torbox" || provider === "realdebrid";
}
export const videoDecodableForDevice = () => true;
export const audioDecodableForDevice = (stream: Compat) => !audioWarning(stream);
export const canDirectPlayMkvStream = () => true;
export const canTryRemux = () => false;
export function streamPlayability(stream: Compat): StreamPlayability {
  if (!stream.url) return { mode: "locked", reason: "Needs a resolved playback URL" };
  if (/^(zip|rar|7z|tar|gz|iso|exe|nfo|torrent)$/.test(web.streamContainer(stream))) return { mode: "locked", reason: "Not a playable media file" };
  return { mode: "direct", reason: "" };
}
export function playbackPlan(stream: Compat): PlaybackPlan {
  const { mode, reason } = streamPlayability(stream);
  return { route: mode === "locked" ? "dead" : "here", method: "direct", label: mode === "locked" ? "Not playable" : "Play", detail: reason || audioWarning(stream) };
}
export const isBrowserPlayableStream = (stream: Compat) => playbackPlan(stream).route === "here";
export const isDirectPlayableStream = isBrowserPlayableStream;
export const isIosPlayableStream = isBrowserPlayableStream;
export const playbackWarning = (stream: Compat) => playbackPlan(stream).detail;
