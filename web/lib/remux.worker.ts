import {
  Input, UrlSource, ALL_FORMATS, Output, Mp4OutputFormat, StreamTarget,
  EncodedPacketSink, EncodedVideoPacketSource, EncodedAudioPacketSource,
  AudioSampleSink, AudioSampleSource, AudioSample, canEncodeAudio,
} from "mediabunny";
import { convertedAudioLayout, preferredAudioIndex, type RemuxCommand, type RemuxEvent, type RemuxProbe } from "./remuxProtocol";
import { probeDolbyVision, canExtractHdr10BaseLayer, extractHdr10BaseLayer, type DolbyVisionProbeResult } from "./dolbyVision";
import { RemuxBufferBudget } from "./remuxBufferBudget";
import { dialogueDownmix } from "./dialogueDownmix";
import { MkvSubtitleTap } from "./mkvSubtitles";
import { asResponse, helperFetchOver } from "./helperFetch";
import { createCutUnmarker, cutIntervals } from "./remuxPieces";

const port = self as unknown as { postMessage: (message: RemuxEvent, transfer?: Transferable[]) => void; onmessage: ((event: MessageEvent<RemuxCommand>) => void) | null };
let input: Input;
let probe: RemuxProbe;
let generation = 0;
let clock = 0;
let output: Output | undefined;
let nextId = 0;
let aacEncoderRegistered = false;
let surroundOutput = false;
let dolbyVision: DolbyVisionProbeResult | undefined;
/** Waits (seconds) between attempts to pick a dropped connection up again. */
const RETRY_DELAYS = [0.35, 1, 2, 4, 8];
/** Seconds of sound that may be converted ahead of a picture that waits for it. */
const AUDIO_LEAD = 3;
/** How far ahead of the playhead the film is converted: less for a heavy one, which would not fit in the browser's buffer. */
const AHEAD_SECONDS = 25;
const AHEAD_BYTES = 90 * 1024 * 1024;
const MIN_AHEAD_SECONDS = 5;
const acknowledgements = new Map<number, () => void>();
// Picture, sound and the playhead wait for each other in small steps. The waiting
// side goes on as soon as another one has moved; the timer is only a safety net.
const waiting = new Set<() => void>();
const sleep = () => new Promise<void>((resolve) => {
  const wake = () => { clearTimeout(timer); waiting.delete(wake); resolve(); };
  const timer = setTimeout(wake, 80);
  waiting.add(wake);
});
const moved = () => { for (const wake of [...waiting]) wake(); };

function httpFailureMessage(status: number) {
  if (status >= 500) return `The source's server is unavailable (HTTP ${status})`;
  if (status === 401 || status === 403) return `The host refused this link (HTTP ${status}); it may have expired`;
  if (status === 404 || status === 410) return `The file is no longer on the host (HTTP ${status})`;
  return `The host rejected the request (HTTP ${status})`;
}

let aacEncoder: Promise<unknown> | undefined;
/** The converter for the sound (about 1 MB each): fetched while the file is being read, not after it. */
const loadAacEncoder = () => aacEncoder ??= import("@mediabunny/aac-encoder").then((module) => {
  if (!aacEncoderRegistered) module.registerAacEncoder();
  aacEncoderRegistered = true;
}).catch((error) => { aacEncoder = undefined; throw error; });

async function probeInput(command: Extract<RemuxCommand, { type: "probe" }>) {
  surroundOutput = !!command.surround;
  // Text subtitles inside an MKV, read from the same downloaded bytes (mkvSubtitles).
  let tapOff = false;
  const subtitleTap = new MkvSubtitleTap(
    (tracks) => { if (tracks.length) port.postMessage({ type: "subtitle-tracks", tracks }); else tapOff = true; },
    (cues) => port.postMessage({ type: "subtitle-cues", cues }));
  const tapOffset = (response: Response) => {
    if (response.status === 200) return 0;
    const start = response.headers.get("content-range")?.match(/bytes\s+(\d+)-/i)?.[1];
    return start === undefined ? null : Number(start);
  };
  let received = false;
  let recentRetries: number[] = [];
  // IPTV panels count every open request as a connection and register one
  // for every redirect they issue (#849): read one range at a time, and send
  // this playback's later reads to the server the panel redirected to. A
  // target that stops answering is forgotten and the panel asked again.
  let redirected: string | undefined;
  // The ARVIO Browser Helper reads what this page may not. A host that answers the
  // page itself is never sent through it; one that refuses the first read always is.
  const viaHelper = command.helper && helperFetchOver(command.helper);
  let helped = !!viaHelper && !!command.onlyHelper;
  const throughHelper = async (url: string, init: RequestInit) =>
    asResponse(await viaHelper!(url, { headers: Object.fromEntries(new Headers(init.headers)), signal: init.signal }), url);
  const hostFetch = async (url: string | URL | Request, init: RequestInit) => {
    if (helped) return throughHelper(String(url), init);
    try { return await fetch(url, init); } catch (error) {
      if (!viaHelper || received || init.signal?.aborted || !(error instanceof TypeError)) throw error;
      const response = await throughHelper(String(url), init);
      helped = true;
      return response;
    }
  };
  const open = async (url: string | URL | Request, init: RequestInit) => {
    const target = command.iptv && redirected && String(url) === command.url ? redirected : undefined;
    if (target) {
      const reused = await hostFetch(target, init).catch((error) => { if (init.signal?.aborted) throw error; return null; });
      if (reused && reused.status < 400) return reused;
      await reused?.body?.cancel().catch(() => undefined);
      if (redirected === target) redirected = undefined;
    }
    const response = await hostFetch(url, init);
    if (command.iptv && response.redirected && response.url && String(url) === command.url) redirected = response.url;
    return response;
  };
  input = new Input({ formats: ALL_FORMATS, source: new UrlSource(command.url, {
    // The sound is read a few seconds ahead of the picture. What it passed must still be here
    // when the picture gets there, or a heavy film is downloaded twice. WebKit has less room.
    maxCacheSize: (/AppleWebKit(?!.*Chrom)/.test(typeof navigator === "undefined" ? "" : navigator.userAgent) ? 8 : 32) * 1024 * 1024,
    ...(command.iptv ? { parallelism: 1 } : {}),
    getRetryDelay: (attempts, error) => {
      if (!(error instanceof TypeError) || !/fetch|network|load failed/i.test(error.message)) return null;
      // Nothing read yet: most likely the host blocks page requests. One quick
      // retry, so the player can hand the file to <video> without delay.
      // Once the file has been read, wait out a dropped connection: 25 seconds
      // are buffered. UrlSource resumes failed bodies from their last byte but
      // resets its attempt counter there, so also cap the retries per minute.
      const now = Date.now();
      recentRetries = recentRetries.filter((at) => now - at < 60_000);
      const delay = RETRY_DELAYS[attempts - 1];
      if (delay === undefined || recentRetries.length >= (received ? 8 : 1)) return null;
      recentRetries.push(now);
      return delay;
    },
    requestInit: { headers: command.headers },
    fetchFn: async (url, init) => {
      const controller = new AbortController();
      const abort = () => controller.abort();
      // After the file was readable, a silent connection is a lost one: retried like one.
      const expire = () => controller.abort(received ? new TypeError("Network timeout") : undefined);
      init?.signal?.addEventListener("abort", abort, { once: true });
      if (init?.signal?.aborted) controller.abort();
      let timer = setTimeout(expire, 15000);
      const response = await open(url, { ...init, signal: controller.signal }).catch((error) => {
        clearTimeout(timer); init?.signal?.removeEventListener("abort", abort); throw error;
      });
      clearTimeout(timer);
      // Report the host's real answer: a 503 is a server outage, not a
      // missing range feature.
      if (response.status >= 400) {
        await response.body?.cancel();
        init?.signal?.removeEventListener("abort", abort);
        throw new Error(httpFailureMessage(response.status));
      }
      // Range-ignorant hosts otherwise cause UrlSource to cache a whole multi-GB file.
      if (new Headers(init?.headers).has("range") && response.status !== 206) {
        await response.body?.cancel();
        init?.signal?.removeEventListener("abort", abort);
        throw new Error("This source does not support browser range requests");
      }
      if (!response.body) { init?.signal?.removeEventListener("abort", abort); return response; }
      const reader = response.body.getReader();
      const finish = () => { clearTimeout(timer); init?.signal?.removeEventListener("abort", abort); };
      let tapAt = tapOffset(response);
      return new Response(new ReadableStream({
        async pull(sink) {
          timer = setTimeout(expire, 15000);
          try {
            const next = await reader.read();
            clearTimeout(timer);
            if (next.done) { finish(); sink.close(); return; }
            received = true;
            if (tapAt !== null && !tapOff) {
              // Not Matroska (no EBML header at the start): stop looking.
              if (tapAt === 0 && !(next.value[0] === 0x1a && next.value[1] === 0x45 && next.value[2] === 0xdf && next.value[3] === 0xa3)) tapOff = true;
              else try { subtitleTap.feed(tapAt, next.value); } catch { tapOff = true; }
              tapAt += next.value.length;
            }
            sink.enqueue(next.value);
          } catch (error) { finish(); sink.error(error); }
        },
        cancel(reason) { finish(); controller.abort(); return reader.cancel(reason); }
      }), { status: response.status, statusText: response.statusText, headers: response.headers });
    }
  }) });
  const format = await input.getFormat();
  const video = await input.getPrimaryVideoTrack();
  if (!video) throw new Error("No supported video track found");
  let videoReason: string | undefined;
  dolbyVision = undefined;
  // The picture check, the sound's decoder and the length need separate reads
  // or downloads: at the same time, except on IPTV panels (one connection).
  const checkVideo = async () => {
    if (video.codec === "hevc") {
      // The demuxer otherwise discards dvcC/dvvC and incorrectly labels profile 5
      // as ordinary HEVC. Probe only the chosen file, never every source in a list.
      const dolbyVisionUrl = redirected ?? command.url;
      const ownLine = () => {
        if (!helped || !command.helper) return {};
        const { port1, port2 } = new MessageChannel();
        command.helper.postMessage({ type: "connect" }, [port2]);
        return { helper: port1 };
      };
      dolbyVision = await probeDolbyVision(dolbyVisionUrl, { headers: command.headers, trackId: video.id, ...ownLine() });
      if (dolbyVision.status === "unknown" && dolbyVisionUrl !== command.url) dolbyVision = await probeDolbyVision(command.url, { headers: command.headers, trackId: video.id, ...ownLine() });
      if (dolbyVision.status === "present" && !canExtractHdr10BaseLayer(dolbyVision)) {
        videoReason = `Dolby Vision profile ${dolbyVision.config.profile} has no verified browser-safe HDR10 conversion. Choose a non-DV source or an external player.`;
      } else if (dolbyVision.status === "unknown" || (command.expectDolbyVision && dolbyVision.status === "absent")) {
        const reason = dolbyVision.status === "unknown" ? dolbyVision.reason : "missing-dv-configuration";
        videoReason = `The file's Dolby Vision compatibility could not be verified (${reason}). Use provider conversion or an external player to avoid incorrect colours.`;
      }
    } else if (command.expectDolbyVision) {
      videoReason = "This Dolby Vision format cannot be safely repackaged in this browser.";
    }
  };
  const loadDecoders = async () => {
    const tracks = await input.getAudioTracks();
    const has = (pattern: RegExp) => tracks.some((track) => pattern.test(track.codec ?? ""));
    // Ahead of time only; produce() loads it again if this fails.
    if (has(/ac3|eac3|dts/) && !aacEncoderRegistered) void loadAacEncoder().catch(() => undefined);
    await Promise.all([
      has(/ac3|eac3/) ? import("@mediabunny/ac3").then((module) => module.registerAc3Decoder()) : null,
      has(/dts/) ? import("@mediabunny/dts").then((module) => module.registerDtsDecoder()) : null
    ]);
    return tracks;
  };
  // The length written in the file is enough for the time bar; without it the end of the file is read.
  const readDuration = async () => {
    const written = await input.getDurationFromMetadata().catch(() => null);
    return written && Number.isFinite(written) && written > 0 ? written : input.computeDuration();
  };
  let tracks: Awaited<ReturnType<typeof loadDecoders>>;
  let duration: number;
  if (command.iptv) { await checkVideo(); tracks = await loadDecoders(); duration = await readDuration(); }
  else [, tracks, duration] = await Promise.all([checkVideo(), loadDecoders(), readDuration()]);
  // Set inside checkVideo, which the compiler cannot see.
  const picture = dolbyVision as DolbyVisionProbeResult | undefined;
  const audioTracks = [];
  for (const [index, track] of tracks.entries()) {
    const codec = await track.getCodecParameterString().catch(() => null) ?? track.codec ?? "unknown";
    const passthrough = command.audioCodecs.includes(codec);
    const browserPlayable = passthrough || await track.canDecode().catch(() => false);
    const name = await track.getName().catch(() => null);
    audioTracks.push({ index, codec, passthrough, browserPlayable,
      language: track.languageCode ?? undefined, channels: track.numberOfChannels,
      label: [track.languageCode?.toUpperCase(), name, codec.toUpperCase(), `${track.numberOfChannels}ch`, !passthrough && browserPlayable ? "converted" : ""].filter(Boolean).join(" / ") });
  }
  // Mp4OutputFormat writes HEVC as hvc1, even when the input reports hev1.
  // Advertise the output sample entry to MSE, not the source container label.
  const videoCodec = (await video.getCodecParameterString())?.replace(/^hev1\./, "hvc1.");
  probe = { container: format.name, videoCodec: videoCodec ?? undefined,
    videoPlayable: !videoReason, videoReason, hdr10BaseLayer: !!picture && canExtractHdr10BaseLayer(picture),
    videoProbeStatus: picture?.status === "unknown" ? picture.reason : picture?.status,
    audioTracks, chosenAudioIndex: preferredAudioIndex(audioTracks, command.language),
    duration };
  port.postMessage({ type: "probe", probe });
}

async function produce(command: Extract<RemuxCommand, { type: "start" }>) {
  if (!probe?.videoPlayable) throw new Error(probe?.videoReason ?? "Video compatibility has not been verified");
  const run = command.generation;
  generation = run;
  clock = command.time;
  for (const resolve of acknowledgements.values()) resolve();
  acknowledgements.clear();
  const previous = output;
  output = undefined;
  await previous?.cancel().catch(() => undefined);
  if (run !== generation) return;
  let failed = false;
  const active = () => run === generation && !failed;
  // The last ten seconds tell how heavy this part of the film is.
  const recent: { timestamp: number; bytes: number }[] = [];
  const aheadSeconds = () => {
    const span = recent.length > 1 ? recent[recent.length - 1].timestamp - recent[0].timestamp : 0;
    if (span < 1) return AHEAD_SECONDS;
    const perSecond = recent.reduce((total, piece) => total + piece.bytes, 0) / span;
    return Math.min(AHEAD_SECONDS, Math.max(MIN_AHEAD_SECONDS, AHEAD_BYTES / perSecond));
  };
  const throttle = async (timestamp: number) => {
    const seconds = aheadSeconds();
    while (active() && timestamp > clock + seconds) await sleep();
    if (!active()) throw new Error("Cancelled");
  };
  let videoFinished = false;
  let audioFinished = false;
  const budget = new RemuxBufferBudget();
  // The sound runs further ahead while the picture waits for it, so the two never wait for each other.
  const audioLead = () => budget.full ? AUDIO_LEAD + 0.5 : 0.5;
  const video = await input.getPrimaryVideoTrack();
  if (!video?.codec) throw new Error("Unsupported video codec");
  const videoSink = new EncodedPacketSink(video);
  const first = await videoSink.getKeyPacket(command.time) ?? await videoSink.getFirstPacket();
  if (!first) throw new Error("No video keyframe found");
  // From the keyframe, not from the requested time: that can be many seconds later, and
  // until then picture and sound would not wait for each other.
  let videoTimestamp = first.timestamp;
  let audioTimestamp = first.timestamp;
  const audio = (await input.getAudioTracks())[command.audioIndex];
  const transcode = !!audio && !probe.audioTracks[command.audioIndex].passthrough;
  if (transcode && !aacEncoderRegistered) await loadAacEncoder();
  if (!active()) return;
  const cuts = new Set<number>();
  let keyframes: number[] = [];
  const unmarkCuts = createCutUnmarker(cuts);
  const target = new StreamTarget(new WritableStream({
    async write(chunk: { data: Uint8Array }) {
      // A stopped run (a jump) drops what it still had. An error here would break
      // the stream, and with it the cancel() that the next run waits for.
      if (!active()) return;
      const piece = chunk.data.slice();
      unmarkCuts(piece);
      const data = piece.buffer;
      const id = ++nextId;
      await new Promise<void>((resolve) => {
        acknowledgements.set(id, resolve);
        port.postMessage({ type: "chunk", generation: run, id, data, keyframes }, [data]);
        keyframes = [];
      });
    }
  }));
  const current = new Output({ format: new Mp4OutputFormat({ fastStart: "fragmented", minimumFragmentDuration: 1,
    onMoof: (data) => budget.releaseFragment(data)
  }), target });
  output = current;
  const videoSource = new EncodedVideoPacketSource(video.codec);
  current.addVideoTrack(videoSource, { rotation: video.rotation });
  // Converted audio stays 5.1 on surround output when the AAC encoder can do it;
  // stereo otherwise (laptop speakers, headphones, unknown output).
  const layout = transcode ? convertedAudioLayout(audio?.numberOfChannels, surroundOutput,
    surroundOutput && (audio?.numberOfChannels ?? 0) >= 6
      ? await canEncodeAudio("aac", { numberOfChannels: 6, sampleRate: 48000, bitrate: 384000 }).catch(() => false) : false)
    : null;
  if (!active()) return;
  const audioSource = audio?.codec ? transcode && layout
    ? new AudioSampleSource({ codec: "aac", bitrate: layout.bitrate, transform: { numberOfChannels: layout.numberOfChannels, sampleRate: 48000 },
      onEncodedPacket: (packet) => budget.add(packet.data.byteLength) })
    : new EncodedAudioPacketSource(audio.codec) : undefined;
  audioFinished = !audioSource;
  if (audioSource) current.addAudioTrack(audioSource);
  await current.start();
  const videoConfig = await video.getDecoderConfig();
  // Both tracks retain their original timestamps. Seeking reads at the preceding
  // keyframe without re-encoding video or converting the earlier part of the file.
  const videoTask = async () => {
    let frame = 0;
    for await (const { packet, cut } of cutIntervals(videoSink.packets(first))) {
      if (!active()) throw new Error("Cancelled");
      // Stored after the first keyframe but shown before it: these frames build on the
      // part that was skipped, and some decoders stop on them.
      if (packet.timestamp < first.timestamp) continue;
      videoTimestamp = Math.max(videoTimestamp, packet.timestamp);
      moved();
      const data = probe.hdr10BaseLayer && dolbyVision ? extractHdr10BaseLayer(packet.data, dolbyVision) : null;
      if (!data || data.length) {
        const bytes = (data ?? packet.data).byteLength;
        budget.addVideo(bytes, cut || packet.type === "key");
        if (packet.type === "key") keyframes.push(packet.timestamp);
        if (cut || packet.type === "key" || !recent.length) {
          recent.push({ timestamp: packet.timestamp, bytes: 0 });
          while (recent.length > 2 && packet.timestamp - recent[0].timestamp > 10) recent.shift();
        }
        recent[recent.length - 1].bytes += bytes;
        if (cut) cuts.add(frame);
        frame++;
        await videoSource.add(data || cut ? packet.clone({ ...(data ? { data } : {}), ...(cut ? { type: "key" as const } : {}) }) : packet, videoConfig ? { decoderConfig: videoConfig } : undefined);
      }
      // The muxer cannot flush video until audio catches up. Without backpressure,
      // fast packet copying queues many GOPs behind the slower audio decoder.
      // The sound counts once it is converted: the encoder holds some back, and the
      // picture that waits for it is over 10 MB a second in a heavy film.
      while (active() && !audioFinished && (packet.timestamp > audioTimestamp + 0.5
        || (budget.full && audioTimestamp < packet.timestamp + AUDIO_LEAD))) await sleep();
      // Only pause after a new piece has flushed the preceding fragment. Pausing
      // halfway through one would wait for a playhead that cannot advance.
      if (cut || packet.type === "key") await throttle(packet.timestamp);
    }
    videoFinished = true;
    moved();
    videoSource.close();
  };
  const audioTask = async () => {
    if (!audio || !audioSource) return;
    if (audioSource instanceof AudioSampleSource) {
      // 5.1 converted to stereo uses the speech-friendly downmix (dialogueDownmix).
      const speechMix = layout?.numberOfChannels === 2 && audio.numberOfChannels === 6;
      for await (const sample of new AudioSampleSink(audio).samples(first.timestamp)) {
        try {
          if (!active()) throw new Error("Cancelled");
          if (speechMix && sample.numberOfChannels === 6) {
            const planes = Array.from({ length: 6 }, (_, planeIndex) => {
              const plane = new Float32Array(sample.numberOfFrames);
              sample.copyTo(plane, { planeIndex, format: "f32-planar" });
              return plane;
            });
            const [left, right] = dialogueDownmix(planes);
            const data = new Float32Array(left.length * 2);
            data.set(left, 0);
            data.set(right, left.length);
            const stereo = new AudioSample({ data, format: "f32-planar", numberOfChannels: 2, sampleRate: sample.sampleRate, timestamp: sample.timestamp });
            try { await audioSource.add(stereo); } finally { stereo.close(); }
          } else await audioSource.add(sample);
          audioTimestamp = Math.max(audioTimestamp, sample.timestamp);
          moved();
          // Queue the next packet before waiting: its timestamp lets the muxer
          // flush across a delayed start or a gap in the audio track.
          while (active() && !videoFinished && sample.timestamp > videoTimestamp + audioLead()) await sleep();
          if (videoFinished) await throttle(sample.timestamp);
        }
        finally { sample.close(); }
      }
    } else {
      const sink = new EncodedPacketSink(audio);
      const start = await sink.getPacket(first.timestamp) ?? await sink.getFirstPacket();
      const config = await audio.getDecoderConfig();
      if (start) for await (const packet of sink.packets(start)) {
        if (!active()) throw new Error("Cancelled");
        budget.add(packet.data.byteLength);
        await audioSource.add(packet, config ? { decoderConfig: config } : undefined);
        audioTimestamp = Math.max(audioTimestamp, packet.timestamp);
        moved();
        while (active() && !videoFinished && packet.timestamp > videoTimestamp + audioLead()) await sleep();
        if (videoFinished) await throttle(packet.timestamp);
      }
    }
    audioSource.close();
    audioFinished = true;
    moved();
  };
  try {
    await Promise.all([videoTask(), audioTask()]);
    if (!active()) return;
    await current.finalize();
    port.postMessage({ type: "end", generation: run });
  } catch (error) {
    failed = true;
    moved();
    await current.cancel().catch(() => {});
    throw error;
  }
}

port.onmessage = ({ data }) => {
  if (data.type === "clock") { clock = data.time; moved(); return; }
  if (data.type === "ack") { acknowledgements.get(data.id)?.(); acknowledgements.delete(data.id); return; }
  const run = data.type === "start" ? data.generation : 0;
  void (data.type === "probe" ? probeInput(data) : produce(data)).catch((error: unknown) => {
    if (run !== generation) return;
    port.postMessage({ type: "error", generation: run, message: error instanceof Error ? error.message : "Browser conversion failed" });
  });
};
