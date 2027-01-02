import { cachedDebridDirectUrl, parseDebridStream, resolveDebridDirectUrl, resolveTranscodeStream } from "./debrid";
import { playbackPlan, canProviderTranscode, canTryNative, canTryRemux, videoDecodableForDevice, recordBrowserPlaybackFailure, streamTransport, streamContainer } from "./streamCompatibility";
import { PROVIDER_FIRST_MS, providerConvertsFirst, rememberProviderRefusal } from "./providerConversion";
import { prepareHomeServerPlayback } from "./homeServerPlayback";
import { helperInstalled, onlyHelperCanFetch } from "./browserHelper";
import { declaredHeaderRelayUrl } from "./resolver";
import { readableFromPage } from "./directPlayback";
import { isRawNetworkError } from "./playerRecovery";
import { assertTelegramSourceAvailable } from "./config";
import type { AppSettings, StreamSource } from "./types";

export type PreparePlaybackOptions = { forceRemux?: boolean; forceTranscode?: boolean;
  /** Hand the file to <video> as it is: the page could not read it to repackage it. */
  forceDirect?: boolean; signal?: AbortSignal };

/** The film as the debrid service converted it. */
function converted(stream: StreamSource, result: { url: string; audio?: StreamSource["providerAudio"] }): StreamSource {
  return {
    ...stream, url: result.url, originalUrl: stream.originalUrl ?? stream.url,
    remux: false, transcoded: true, transport: "hls", media: undefined,
    convertedFrom: stream.convertedFrom ?? stream, providerAudio: result.audio,
    // The original addon's headers do not belong to the provider's signed
    // HLS URL. They also force iPad playback off the native HLS path.
    behaviorHints: { ...stream.behaviorHints, notWebReady: false, proxyHeaders: undefined }
  };
}

export async function prepareBrowserStream(stream: StreamSource, settings: AppSettings, options: PreparePlaybackOptions = {}): Promise<StreamSource> {
  assertTelegramSourceAvailable(stream);
  const check = () => { if (options.signal?.aborted) throw new DOMException("Playback cancelled", "AbortError"); };
  check();
  if (!stream.url) throw new Error("This source has no playback URL");
  if (stream.homeServer) {
    return prepareHomeServerPlayback(stream, settings, { forceTranscode: options.forceTranscode || options.forceRemux, signal: options.signal });
  }
  // The converted HLS URL is already the provider's browser output. Reopening
  // it must not reclassify the original filename (DV/TrueHD/MKV) or start another
  // conversion. Explicitly reselecting the original source permits a new try.
  if (stream.transcoded) {
    if (options.forceRemux || options.forceTranscode) throw new Error("Provider conversion was already attempted. Choose another source or use an external player.");
    return { ...stream, remux: false };
  }
  const plan = playbackPlan(stream);
  const debrid = parseDebridStream(stream.originalUrl ?? stream.url);
  const providerAudio = { index: stream.providerAudioIndex,
    language: settings.secondaryAudioLanguage ? `${settings.audioLanguage || ""},${settings.secondaryAudioLanguage}` : settings.audioLanguage };
  if (options.forceTranscode || plan.method === "transcode") {
    if (!debrid || !canProviderTranscode(stream)) throw new Error("This source cannot be converted by its provider. Use an external player.");
    const result = await resolveTranscodeStream(debrid, providerAudio);
    check();
    if (!result.url) {
      const reason = result.error ?? "Server conversion is unavailable";
      if (/not supported|unsupported|permission|forbidden|subscription|premium|pro plan|not available|unavailable/i.test(reason)) {
        recordBrowserPlaybackFailure(stream, `Provider conversion is unavailable: ${reason}`, true);
      }
      throw new Error(reason);
    }
    return converted(stream, result);
  }
  // `convertAudio` says what the file needs, not that the browser must be the one doing it.
  if (debrid && (!options.forceRemux || stream.convertAudio) && !options.forceDirect && providerConvertsFirst(stream)) {
    let timer: ReturnType<typeof setTimeout> | undefined;
    const late = new Promise<null>((resolve) => { timer = setTimeout(() => resolve(null), PROVIDER_FIRST_MS); });
    const result = await Promise.race([resolveTranscodeStream(debrid, providerAudio), late]).finally(() => clearTimeout(timer));
    check();
    if (result?.url) return converted(stream, result);
    // No conversion there: the browser does it, as on a computer.
    if (result?.error) rememberProviderRefusal(stream, result.error);
  }
  // Remux can extract a verified HDR10 base, but cannot convert profile 5 colours.
  if (plan.route !== "here" && (!options.forceRemux || !videoDecodableForDevice(stream))) throw new Error(plan.detail || "This format requires an external player");
  const iptvVod = stream.addonId === "iptv_xtream_vod";
  let remux = !options.forceDirect && (!!options.forceRemux || plan.method === "remux"
    || (!iptvVod && Object.keys(stream.behaviorHints?.proxyHeaders?.request ?? {}).length > 0 && canTryRemux(stream)));
  const cached = cachedDebridDirectUrl(stream.originalUrl ?? stream.url);
  // Repackaging IPTV may have settled on the relay; <video> starts from the subscriber's own link.
  let url = cached ?? (options.forceDirect && iptvVod && stream.originalUrl ? stream.originalUrl : stream.url);
  if (debrid && remux && !cached) {
    const result = await resolveDebridDirectUrl(debrid);
    check();
    if (!result.url) {
      // The provider's API is unreachable from this page, which says nothing about the file:
      // <video> can still follow the addon's own link to it.
      if (!options.forceRemux && !stream.directFailed && isRawNetworkError(result.error) && canTryNative(stream)) {
        return { ...stream, url: stream.originalUrl ?? stream.url, remux: false, conversionBlocked: true };
      }
      throw new Error(result.error ?? "The provider could not resolve this source");
    }
    url = result.url;
  }
  const selected = { ...stream, url };
  // The resolver rewrites HLS playlists, not MPD BaseURL/segment references.
  // Wrapping a DASH manifest would redirect its relative requests to /media's
  // origin and can also lose the source headers on its segments.
  const dash = streamTransport(selected) === "dash" || /^(dash|mpd|mpeg-dash|application\/dash\+xml)$/i.test(streamContainer(selected));
  // IPTV panels may accept the subscriber's IP while rejecting relay egress.
  // Native playback tries their URL first; PlayerOverlay retains the relay as
  // a fallback. Browser repackaging still needs a fetch-compatible endpoint.
  const relay = dash || (iptvVod && !remux) ? null : declaredHeaderRelayUrl(url, stream.behaviorHints?.proxyHeaders?.request);
  if (relay) {
    // The selected addon's declared headers are forwarded by the configured
    // resolver, not by browser fetch/XHR. Headerless native MP4/HLS can now play
    // normally; sources requiring repackaging still use the remux worker.
    remux = !options.forceDirect && (!!options.forceRemux || plan.method === "remux");
    // Many hosts answer without those headers. The film then comes straight from its
    // host, and the relay is only the way out when that stops working. An IPTV panel is
    // left alone: every extra request there counts as a connection.
    const direct = !iptvVod && await readableFromPage(url, { hls: streamTransport(selected) === "hls", signal: options.signal });
    check();
    return {
      ...stream, url: direct ? url : relay, relayUrl: direct ? relay : undefined, originalUrl: stream.originalUrl ?? stream.url, remux,
      behaviorHints: { ...stream.behaviorHints, proxyHeaders: { ...stream.behaviorHints?.proxyHeaders, request: undefined } }
    };
  }
  const headers = stream.behaviorHints?.proxyHeaders?.request;
  let behaviorHints = stream.behaviorHints;
  let helperWanted: boolean | undefined;
  if (onlyHelperCanFetch(url, headers, typeof location === "undefined" ? "https:" : location.protocol)) {
    if (helperInstalled()) {
      // <video> cannot be fed by the helper, the conversion worker can. Playlists
      // stay playlists: the player loads those through the helper itself.
      if (!options.forceDirect && streamTransport(selected) === "file" && canTryRemux(selected)) remux = true;
    } else helperWanted = true;
    if (helperWanted && headers && (dash || !declaredHeaderRelayUrl(url, headers))) {
      // No page can send these, and asking permission for "Icy-MetaData" is refused by most
      // panels. Many hosts answer without them: ask for the file as any other instead of
      // not at all.
      const sendable = Object.entries(headers).filter(([name]) => !/^(referer|origin|user-agent|cookie|host|accept|icy-metadata)$/i.test(name));
      behaviorHints = { ...behaviorHints, proxyHeaders: { ...behaviorHints?.proxyHeaders, request: sendable.length ? Object.fromEntries(sendable) : undefined } };
      if (!sendable.length) remux = !options.forceDirect && (!!options.forceRemux || plan.method === "remux");
    }
  }
  return { ...stream, url, behaviorHints, helperWanted, originalUrl: stream.originalUrl ?? (url !== stream.url ? stream.url : undefined), remux };
}
