// The address the Samsung player opens for a chosen source. Files play as they are; only a
// debrid link behind a redirect is resolved first, and a home server may convert a file.
import { cachedDebridDirectUrl, parseDebridStream, resolveTranscodeStream } from "@/lib/debrid";
import { prepareHomeServerPlayback } from "@/lib/homeServerPlayback";
import type { AppSettings, StreamSource } from "@/lib/types";
import { audioWarning } from "./streamCompatibility";

export type PreparePlaybackOptions = { forceRemux?: boolean; forceTranscode?: boolean; signal?: AbortSignal };

export async function prepareBrowserStream(stream: StreamSource, settings: AppSettings, options: PreparePlaybackOptions = {}): Promise<StreamSource> {
  const check = () => { if (options.signal?.aborted) throw new DOMException("Playback cancelled", "AbortError"); };
  check();
  if (!stream.url) throw new Error("This source has no playback URL");
  if (stream.homeServer) return prepareHomeServerPlayback(stream, settings, { forceTranscode: options.forceTranscode, signal: options.signal });
  if (stream.transcoded) return { ...stream, remux: false };
  const debrid = parseDebridStream(stream.originalUrl ?? stream.url);
  if (debrid && (options.forceTranscode || (audioWarning(stream) && /^(torbox|realdebrid)$/.test(debrid.provider)))) {
    // DTS or TrueHD only: the debrid service can hand out the same file with sound this TV plays.
    const converted = await resolveTranscodeStream(debrid).catch(() => null);
    check();
    if (converted?.url) return { ...stream, url: converted.url, originalUrl: stream.originalUrl ?? stream.url, transcoded: true, transport: "hls", media: undefined, behaviorHints: { ...stream.behaviorHints, proxyHeaders: undefined } };
    if (options.forceTranscode) throw new Error("This source cannot be converted by its provider. Choose another source.");
  }
  // Like Android, the player follows the add-on's redirect itself; a link this session already resolved is used at once.
  const url = debrid ? cachedDebridDirectUrl(stream.originalUrl ?? stream.url) ?? stream.url : stream.url;
  return { ...stream, url, originalUrl: stream.originalUrl ?? (url !== stream.url ? stream.url : undefined), remux: false };
}
