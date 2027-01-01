import { mediaSourceConstructor } from "./capabilities";
import { helperPort, onlyHelperCanFetch } from "./browserHelper";
import type { RemuxCommand, RemuxEvent, RemuxProbe } from "./remuxProtocol";
import type { MkvSubtitleCue, MkvSubtitleTrack } from "./mkvSubtitles";
export type { RemuxAudioTrack, RemuxProbe } from "./remuxProtocol";

export type RemuxHandle = {
  probe: RemuxProbe;
  start: (video: HTMLVideoElement, audioIndex?: number, startTime?: number) => Promise<void>;
  destroy: () => void;
};

type RemuxOptions = { signal?: AbortSignal; onError?: (message: string) => void; expectDolbyVision?: boolean; fallbackUrl?: string;
  /** An IPTV panel file: one range read at a time, and the panel's redirect reused (see remux.worker.ts). */
  iptv?: boolean };

const MAX_QUEUED_CUES = 5000;
/** What stays behind the playhead when the browser's buffer is full. */
const QUOTA_BACK_SECONDS = 5;

/**
 * The MKV's own text subtitles (read by the worker from the downloaded bytes)
 * as <track> elements on the video, so the subtitle menu lists them like any
 * embedded track. Cues arrive while the file downloads; a re-read after a seek
 * does not add duplicates. Removed again when this conversion closes.
 */
function mkvSubtitleTracks() {
  let video: HTMLVideoElement | undefined;
  let tracks: MkvSubtitleTrack[] = [];
  let queued: MkvSubtitleCue[] = [];
  const elements = new Map<number, HTMLTrackElement>();
  const seen = new Set<string>();
  const label = (track: MkvSubtitleTrack, index: number) =>
    [track.name, track.language?.toUpperCase(), track.forced ? "Forced" : ""].filter(Boolean).join(" · ") || `Subtitles ${index + 1}`;
  const add = (cue: MkvSubtitleCue) => {
    const key = `${cue.track}|${cue.start.toFixed(3)}|${cue.text}`;
    const target = elements.get(cue.track)?.track;
    if (!target || seen.has(key) || typeof VTTCue === "undefined") return;
    seen.add(key);
    try { target.addCue(new VTTCue(cue.start, cue.end, cue.text)); } catch { /* malformed cue */ }
  };
  const attach = () => {
    if (!video || !tracks.length || elements.size) return;
    tracks.forEach((track, index) => {
      const element = document.createElement("track");
      element.kind = "subtitles";
      element.label = label(track, index);
      if (track.language) element.srclang = track.language;
      element.dataset.arvioMkv = "1";
      video!.appendChild(element);
      element.track.mode = "disabled";
      elements.set(track.number, element);
    });
    const pending = queued;
    queued = [];
    pending.forEach(add);
  };
  return {
    handle(data: Extract<RemuxEvent, { type: "subtitle-tracks" | "subtitle-cues" }>) {
      if (data.type === "subtitle-tracks") { tracks = data.tracks; attach(); return; }
      if (elements.size) data.cues.forEach(add);
      else queued = [...queued, ...data.cues].slice(-MAX_QUEUED_CUES);
    },
    attachTo(element: HTMLVideoElement) { video = element; attach(); },
    remove() { elements.forEach((element) => element.remove()); elements.clear(); seen.clear(); queued = []; video = undefined; }
  };
}

let surroundCache: boolean | undefined;
/** True when the audio output reports 6+ channels (HDMI to a receiver, surround speakers). */
function surroundOutput() {
  if (surroundCache !== undefined) return surroundCache;
  surroundCache = false;
  try {
    const scope = globalThis as { AudioContext?: typeof AudioContext; webkitAudioContext?: typeof AudioContext };
    const Context = scope.AudioContext ?? scope.webkitAudioContext;
    if (!Context) return false;
    const context = new Context();
    surroundCache = context.destination.maxChannelCount >= 6;
    void context.close().catch(() => undefined);
  } catch { /* no Web Audio: stereo */ }
  return surroundCache;
}

export async function probeAndPrepareRemux(
  url: string, requestHeaders?: Record<string, string>, preferredAudioLang?: string,
  options: RemuxOptions = {}
): Promise<RemuxHandle | null> {
  // Try the subscriber connection before a relay for IPTV. Only a failed
  // probe advances; an unsupported codec cannot be repaired by another URL.
  let probing = true;
  let probeError: string | undefined;
  const prepared = await prepareRemux(url, requestHeaders, preferredAudioLang, {
    ...options, onError: (message) => {
      if (probing) probeError = message;
      else options.onError?.(message);
    }
  });
  probing = false;
  if (prepared || options.signal?.aborted) return prepared;
  if (options.fallbackUrl && options.fallbackUrl !== url) {
    // The relay already supplies the upstream headers; do not send them to
    // its public endpoint or trigger an unnecessary browser preflight.
    return prepareRemux(options.fallbackUrl, undefined, preferredAudioLang, options);
  }
  if (probeError) options.onError?.(probeError);
  return null;
}

async function prepareRemux(
  url: string, requestHeaders?: Record<string, string>, preferredAudioLang?: string,
  options: RemuxOptions = {}
): Promise<RemuxHandle | null> {
  const Mse = mediaSourceConstructor();
  if (!Mse || options.signal?.aborted) return null;
  const worker = new Worker(new URL("./remux.worker.ts", import.meta.url), { type: "module" });
  const send = (message: RemuxCommand) => { if (!destroyed) worker.postMessage(message); };
  let destroyed = false;
  let objectUrl: string | undefined;
  let element: HTMLVideoElement | undefined;
  let previousRemotePlayback = false;
  let source: MediaSource | undefined;
  let buffer: SourceBuffer | undefined;
  let generation = 0;
  let clockTimer: ReturnType<typeof setInterval> | undefined;
  const cleanups = new Set<() => void>();
  const subtitles = mkvSubtitleTracks();
  cleanups.add(() => subtitles.remove());
  const destroy = () => {
    if (destroyed) return;
    destroyed = true;
    clearInterval(clockTimer);
    for (const cleanup of [...cleanups]) cleanup();
    cleanups.clear();
    worker.terminate(); // Cancels range reads, decoder work and all outstanding packet queues.
    options.signal?.removeEventListener("abort", destroy);
    if (element && element.getAttribute("src") === objectUrl) {
      element.disableRemotePlayback = previousRemotePlayback;
      element.removeAttribute("src"); element.load();
    }
    if (objectUrl) URL.revokeObjectURL(objectUrl);
  };
  options.signal?.addEventListener("abort", destroy, { once: true });

  function event(target: EventTarget, name: string, timeout = 12000): Promise<void> {
    return new Promise((resolve, reject) => {
      const done = (error?: Error) => {
        clearTimeout(timer); target.removeEventListener(name, ready); target.removeEventListener("error", failed);
        cleanups.delete(cancel); error ? reject(error) : resolve();
      };
      const ready = () => done();
      const failed = () => done(new Error("Media buffer could not be decoded"));
      const cancel = () => done(new Error("Playback cancelled"));
      const timer = setTimeout(() => done(new Error(`Timed out waiting for ${name}`)), timeout);
      target.addEventListener(name, ready, { once: true });
      target.addEventListener("error", failed, { once: true });
      cleanups.add(cancel);
    });
  }
  const audioCodecs = ["mp4a.40.2", "ac-3", "ec-3", "opus", "flac", "mp3"]
    .filter((codec) => Mse.isTypeSupported(`audio/mp4; codecs="${codec}"`));
  let probe: RemuxProbe;
  try {
    probe = await new Promise<RemuxProbe>((resolve, reject) => {
      const finish = (value?: RemuxProbe, error?: string) => {
        clearTimeout(timer); cleanups.delete(cancel);
        value ? resolve(value) : reject(new Error(error ?? "Probe cancelled"));
      };
      const cancel = () => finish();
      const timer = setTimeout(() => finish(undefined, "Source probe timed out"), 15000);
      cleanups.add(cancel);
      worker.onerror = () => finish(undefined, "Browser conversion worker failed to load");
      worker.onmessage = ({ data }: MessageEvent<RemuxEvent>) => {
        if (data.type === "subtitle-tracks" || data.type === "subtitle-cues") { subtitles.handle(data); return; }
        if (data.type === "probe") finish(data.probe);
        if (data.type === "error") finish(undefined, data.message);
      };
      const helper = helperPort() ?? undefined;
      const command: RemuxCommand = { type: "probe", url, headers: requestHeaders, audioCodecs, language: preferredAudioLang, expectDolbyVision: options.expectDolbyVision, iptv: options.iptv, surround: surroundOutput(),
        ...(helper ? { helper, onlyHelper: onlyHelperCanFetch(url, requestHeaders, window.location.protocol) } : {}) };
      if (!destroyed) worker.postMessage(command, helper ? [helper] : []);
    });
    probe.videoPlayable = probe.videoPlayable && !!probe.videoCodec && Mse.isTypeSupported(`video/mp4; codecs="${probe.videoCodec}"`);
    if (!probe.videoPlayable && !probe.videoReason) probe.videoReason = `This browser cannot decode the selected video track (${probe.videoCodec ?? "unknown codec"}).`;
  } catch (error) {
    destroy();
    if (!options.signal?.aborted) options.onError?.(error instanceof Error ? error.message : "Source probe failed");
    return null;
  }

  const start = async (video: HTMLVideoElement, audioIndex = probe.chosenAudioIndex, startTime = 0) => {
    if (destroyed || element) throw new Error("Conversion is closed or already started");
    if (!probe.videoPlayable) throw new Error(probe.videoReason ?? "The browser cannot decode this video codec");
    if (probe.audioTracks.length && (audioIndex < 0 || !probe.audioTracks[audioIndex]?.browserPlayable)) {
      throw new Error("No compatible audio track; use server conversion or an external player");
    }
    element = video;
    previousRemotePlayback = video.disableRemotePlayback;
    const audio = probe.audioTracks[audioIndex];
    const codecs = [probe.videoCodec, audio ? audio.passthrough ? audio.codec : "mp4a.40.2" : undefined].filter(Boolean);
    const mime = `video/mp4; codecs="${codecs.join(",")}"`;
    if (!Mse.isTypeSupported(mime)) throw new Error("The browser cannot combine these video/audio codecs");
    source = new Mse();
    const opened = event(source, "sourceopen");
    objectUrl = URL.createObjectURL(source);
    video.disableRemotePlayback = true; // Required when Safari uses ManagedMediaSource.
    video.src = objectUrl;
    await opened;
    if (destroyed) return;
    buffer = source.addSourceBuffer(mime);
    if (Number.isFinite(probe.duration) && probe.duration > 0) source.duration = probe.duration;
    let pending = Promise.resolve();
    let target = Math.max(0, Math.min(startTime, Math.max(0, probe.duration - 0.1)));
    let positionPending = true;
    let failed = false;
    const fail = (error: unknown) => {
      if (destroyed || failed) return;
      failed = true;
      options.onError?.(error instanceof Error ? error.message : "Browser conversion failed");
      destroy();
    };
    const update = async (action: () => void) => {
      if (destroyed || !buffer) throw new Error("Playback cancelled");
      const completed = event(buffer, "updateend");
      try { action(); } catch (error) {
        // Abort the waiter too; never leave rejected promises or a stuck append queue.
        buffer.dispatchEvent(new Event("error"));
        await completed.catch(() => undefined);
        throw error;
      }
      await completed;
    };
    const bufferedAt = (time: number) => {
      for (let i = 0; i < video.buffered.length; i++) {
        if (time >= video.buffered.start(i) && time + 0.25 < video.buffered.end(i)) return true;
      }
      return false;
    };
    // Removing ends at a keyframe, never further: the browser also drops every frame up
    // to the next one, which in a film with few keyframes lies ahead of the playhead.
    let keyframes: number[] = [];
    const forget = async (seconds: number, least: number) => {
      const until = keyframes.filter((time) => time <= video.currentTime - seconds).pop();
      if (until === undefined || !buffer!.buffered.length || buffer!.buffered.start(0) >= until - least) return false;
      await update(() => buffer!.remove(0, until));
      keyframes = keyframes.filter((time) => time >= until);
      return true;
    };
    const begin = () => send({ type: "start", generation, time: target, audioIndex });
    const onSeek = () => {
      if (destroyed || (positionPending && Math.abs(video.currentTime - target) < 0.05) || bufferedAt(video.currentTime)) return;
      target = video.currentTime;
      const run = ++generation;
      positionPending = true;
      // Cancel the producer first, then serialize removal after any active append.
      send({ type: "start", generation: run, time: target, audioIndex });
      pending = pending.then(async () => {
        if (destroyed || run !== generation || !buffer) return;
        if (buffer.buffered.length) await update(() => buffer!.remove(0, Infinity));
        keyframes = [];
        if (destroyed || run !== generation) return;
        positionPending = false;
      }).catch(fail);
    };
    video.addEventListener("seeking", onSeek);
    cleanups.add(() => video.removeEventListener("seeking", onSeek));
    worker.onerror = () => fail(new Error("Browser conversion worker stopped"));
    subtitles.attachTo(video);
    worker.onmessage = ({ data }: MessageEvent<RemuxEvent>) => {
      if (data.type === "subtitle-tracks" || data.type === "subtitle-cues") { subtitles.handle(data); return; }
      if (data.type === "probe") return;
      if (data.generation !== generation || destroyed) {
        if (data.type === "chunk") send({ type: "ack", id: data.id });
        return;
      }
      if (data.type === "error") { fail(new Error(data.message)); return; }
      if (data.type === "end") {
        pending = pending.then(() => { if (!destroyed && data.generation === generation && source?.readyState === "open") source.endOfStream(); }).catch(fail);
        return;
      }
      pending = pending.then(async () => {
        if (destroyed || data.generation !== generation) return;
        // Keep a short backward buffer. The producer only reads 25 seconds ahead.
        keyframes.push(...data.keyframes ?? []);
        await forget(15, 5);
        if (destroyed || data.generation !== generation) return;
        // A browser keeps about 150 MB of picture, in a heavy film less than 15 seconds.
        // Full is not broken: this piece fits once what has been watched is removed.
        for (let room = QUOTA_BACK_SECONDS; ; room = 1) {
          try { await update(() => buffer!.appendBuffer(data.data)); break; }
          catch (error) {
            if (!(error instanceof DOMException) || error.name !== "QuotaExceededError") throw error;
          }
          if (await forget(room, 0.5)) continue;
          // Nothing to remove and nothing to play: this one piece is more than fits.
          if (!bufferedAt(positionPending ? target : video.currentTime)) throw new Error("This film is too heavy for this browser's memory. Use provider conversion or an external player.");
          await new Promise<void>((resolve) => setTimeout(resolve, 250));
          if (destroyed || data.generation !== generation) return;
        }
        if (destroyed || data.generation !== generation) return;
        if (positionPending && video.readyState >= 1) {
          positionPending = false;
          if (target > 0) video.currentTime = target;
        }
      }).then(() => send({ type: "ack", id: data.id })).catch(fail);
    };
    clockTimer = setInterval(() => send({ type: "clock", time: positionPending ? target : video.currentTime }), 250);
    // iOS can withhold the first decoded frame until play() is requested.
    // Return once metadata is ready so the caller can request playback (or
    // show a user-gesture Play button), rather than waiting in a circular dependency.
    const ready = event(video, "loadedmetadata", 20000);
    begin();
    try { await ready; } catch (error) { fail(error); throw error; }
  };
  return { probe, start, destroy };
}

export function remuxWorthTrying(url: string, text: string) {
  return /^https?:\/\//i.test(url) && /\.mkv(?:[?#/\s]|$)|\bmatroska\b|\bremux\b/i.test(`${url} ${text}`);
}
