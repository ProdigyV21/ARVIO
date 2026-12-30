// One player for the whole app. On a Samsung TV it is AVPlay (the TV's own player, which opens
// MKV, 4K HEVC, AV1 and Dolby Digital Plus); in a desktop browser an HTML video stands in.
// Both look like an HTML video element to the rest of the app, so the web app's progress
// saving and scrobbling work on them unchanged.
import { prefsNow } from "~/data/prefs";
import { device, webapis } from "~/platform/tv";
import { namesFor, readTrackNames, type TrackName } from "./trackNames";

export interface MediaTrack { id: number; language: string; label: string; codec: string; channels: number; forced?: boolean }
export type Fit = "auto" | "fit" | "stretch" | "crop";
export interface OpenOptions { startAt?: number; live?: boolean; headers?: Record<string, string>; userAgent?: string; muted?: boolean; ultraHd?: boolean }
export interface Box { x: number; y: number; width: number; height: number }
const SCREEN: Box = { x: 0, y: 0, width: 1920, height: 1080 };

export abstract class Engine extends EventTarget {
  duration = NaN;
  paused = true;
  ended = false;
  seeking = false;
  buffering = true;
  /** 0 nothing yet, 1 length known, 3 playing. */
  readyState = 0;
  error = "";
  readonly webkitDisplayingFullscreen = false;
  /** The words of the chosen built-in subtitle, as they come up; empty clears them. */
  onText: ((text: string, milliseconds: number) => void) | null = null;
  /** When that subtitle spoke, in seconds of the film; for finding the file that fits (useBestMatch.ts). */
  onSpan: ((start: number, end: number) => void) | null = null;
  protected fit: Fit = "auto";
  protected box: Box = SCREEN;
  protected emit(type: string) { this.dispatchEvent(new Event(type)); }
  abstract get currentTime(): number;
  abstract set currentTime(seconds: number);
  abstract open(url: string, options?: OpenOptions): void;
  abstract play(): Promise<void>;
  abstract pause(): void;
  abstract audioTracks(): MediaTrack[];
  abstract selectAudio(id: number): void;
  abstract audioId(): number;
  abstract textTracks(): MediaTrack[];
  abstract selectText(id: number | null): void;
  abstract videoSize(): { width: number; height: number };
  abstract setMuted(muted: boolean): void;
  setFit(fit: Fit) { this.fit = fit; this.place(); }
  setBox(box: Box | null) { this.box = box ?? SCREEN; this.place(); }
  protected abstract place(): void;
  abstract destroy(): void;
}

// ── AVPlay ──

interface StreamInfo { index: number; type: string; extra_info: string }
interface AvPlay {
  open(url: string): void; close(): void; stop(): void; play(): void; pause(): void; prepareAsync(done: () => void, failed: (error: unknown) => void): void;
  setListener(listener: Record<string, (...values: never[]) => void>): void; getState(): string; getDuration(): number; getCurrentTime(): number;
  seekTo(at: number, done?: () => void, failed?: (error: unknown) => void): void; setDisplayRect(x: number, y: number, width: number, height: number): void; setDisplayMethod(mode: string): void;
  setVideoRoi?(x: number, y: number, width: number, height: number): void; getTotalTrackInfo(): StreamInfo[]; getCurrentStreamInfo(): StreamInfo[]; setSelectTrack(type: string, index: number): void;
  setSilentSubtitle(silent: boolean): void; setStreamingProperty(name: string, value: string): void; setTimeoutForBuffering(seconds: number): void; setBufferingParam(option: string, unit: string, amount: number): void;
  suspend(): void; restore(url?: string, at?: number, prepare?: boolean): void;
}
const avplay = webapis?.avplay as AvPlay | undefined;
const quietly = <V>(run: () => V, fallback: V): V => { try { return run() ?? fallback; } catch { return fallback; } };

function info(track: StreamInfo): Record<string, string> {
  return quietly(() => JSON.parse(track.extra_info) as Record<string, string>, {});
}
const plainLanguage = (value: string | undefined) => { const text = (value ?? "").trim(); return /^(und|unknown|un|null)?$/i.test(text) ? "" : text; };

/** AVPlay is one player per app: a new one closes the last. */
let owner: AvPlayEngine | null = null;

class AvPlayEngine extends Engine {
  private url = "";
  private options: OpenOptions = {};
  private at = 0;
  private sampled = 0;
  private wanted = true;
  private target: number | null = null;
  private busySeeking = false;
  private audio = -1;
  private audioWanted = -1;
  private names: TrackName[] | null = null;
  private text: number | null = null;
  private clear = 0;
  private closed = false;
  private hiddenAt = 0;
  /** Where a live channel's clock stood when it was first heard again after an error. */
  private heard = -1;

  constructor() {
    super();
    owner?.destroy();
    owner = this;
    document.addEventListener("visibilitychange", this.visibility);
  }
  /** Samsung takes the picture away when the app goes to the background; it has to be asked back. */
  private visibility = () => {
    if (this.closed || !this.url) return;
    if (document.hidden) { this.hiddenAt = this.currentTime; quietly(() => avplay!.suspend(), undefined); this.paused = true; this.emit("pause"); }
    else quietly(() => { avplay!.restore(); }, undefined);
    if (!document.hidden) window.setTimeout(() => {
      if (this.closed) return;
      const state = quietly(() => avplay!.getState(), "NONE");
      if (state === "NONE" || state === "IDLE") this.open(this.url, { ...this.options, startAt: this.options.live ? 0 : this.hiddenAt });
      else if (state === "PLAYING") { this.paused = false; this.emit("playing"); }
    }, 300);
  };

  get currentTime() {
    if (this.target !== null) return this.target;
    if (!this.paused && !this.buffering && this.sampled) return this.at + (performance.now() - this.sampled) / 1000;
    return this.at;
  }
  set currentTime(seconds: number) {
    const to = Math.max(0, Number.isFinite(this.duration) ? Math.min(seconds, this.duration - 1) : seconds);
    this.target = to;
    this.seeking = true;
    this.ended = false;
    this.emit("seeking");
    this.seek();
  }
  // Seeks one at a time: AVPlay refuses a second one while the first runs, so only the newest waits.
  private seek() {
    if (this.busySeeking || this.target === null || this.readyState < 1) return;
    const to = this.target;
    this.busySeeking = true;
    const done = () => {
      this.busySeeking = false;
      if (this.closed) return;
      if (this.target !== null && this.target !== to) return this.seek();
      this.at = to; this.sampled = performance.now(); this.target = null; this.seeking = false;
      if (this.wanted) this.begin(); else quietly(() => avplay!.pause(), undefined);
      this.emit("seeked"); this.emit("timeupdate");
    };
    try { avplay!.seekTo(Math.round(to * 1000), done, done); } catch { done(); }
  }

  open(url: string, options: OpenOptions = {}) {
    if (!avplay) return;
    this.url = url;
    this.options = options;
    this.readyState = 0; this.ended = false; this.error = ""; this.duration = NaN; this.buffering = true; this.wanted = true; this.audio = -1; this.text = null; this.names = null;
    this.at = options.startAt ?? 0; this.sampled = 0; this.target = null; this.busySeeking = false;
    quietly(() => { avplay.stop(); }, undefined);
    quietly(() => { avplay.close(); }, undefined);
    try {
      avplay.open(url);
      const headers = options.headers ?? {};
      const header = (name: string) => headers[Object.keys(headers).find((key) => key.toLowerCase() === name) ?? ""];
      const agent = header("user-agent") || options.userAgent;
      if (agent) quietly(() => avplay.setStreamingProperty("USER_AGENT", agent), undefined);
      const cookie = header("cookie");
      if (cookie) quietly(() => avplay.setStreamingProperty("COOKIE", cookie), undefined);
      if (device.ultraHd && options.ultraHd) quietly(() => avplay.setStreamingProperty("SET_MODE_4K", "TRUE"), undefined);
      quietly(() => { avplay.setTimeoutForBuffering(options.live ? 6 : 10); avplay.setBufferingParam("PLAYER_BUFFER_FOR_PLAY", "PLAYER_BUFFER_SIZE_IN_SECOND", 4); }, undefined);
      // Settings > Playback: after a stall a larger reserve comes in before the picture moves on.
      const reserve = options.live ? { Auto: 0, Large: 8 }[prefsNow().liveBuffer] : { Auto: 0, Large: 10, Maximum: 20 }[prefsNow().vodBuffer];
      if (reserve) quietly(() => { avplay.setTimeoutForBuffering(reserve + 10); avplay.setBufferingParam("PLAYER_BUFFER_FOR_RESUME", "PLAYER_BUFFER_SIZE_IN_SECOND", reserve); }, undefined);
      avplay.setListener({
        onbufferingstart: () => { if (this.closed || this.error) return; this.hold(); this.buffering = true; this.emit("waiting"); },
        onbufferingcomplete: () => { if (this.closed || this.error) return; this.buffering = false; this.sampled = performance.now(); if (this.readyState && !this.paused) { this.readyState = 3; this.emit("playing"); } },
        oncurrentplaytime: ((ms: number) => {
          if (this.closed || this.target !== null) return;
          if (this.error && this.options.live) {
            // The TV's player can report a lost connection and still pick the channel up by itself.
            if (this.heard < 0 || ms < this.heard) this.heard = ms;
            if (ms - this.heard < 1000) return;
            this.error = ""; this.paused = false; this.buffering = true;
          }
          this.at = ms / 1000; this.sampled = performance.now();
          if (this.buffering) { this.buffering = false; this.readyState = 3; this.emit("playing"); }
          this.emit("timeupdate");
        }) as never,
        onstreamcompleted: () => { if (this.closed) return; this.hold(); this.paused = true; this.ended = true; this.emit("ended"); },
        onerror: ((kind: string) => this.fail(String(kind))) as never,
        onerrormsg: ((kind: string) => this.fail(String(kind))) as never,
        onresourceconflicted: () => this.fail("PLAYER_ERROR_RESOURCE"),
        onsubtitlechange: ((duration: string, text: string, kind: string) => {
          if (this.closed || this.text === null) return;
          window.clearTimeout(this.clear);
          const length = Number(duration) || 0;
          this.onText?.(String(kind) === "1" ? "" : String(text ?? ""), length);
          if (length) { const now = this.currentTime; this.onSpan?.(now, now + length / 1000); }
          if (length) this.clear = window.setTimeout(() => this.onText?.("", 0), length);
        }) as never
      });
      this.place();
      avplay.prepareAsync(() => this.prepared(), (error) => this.fail(String((error as { name?: string })?.name ?? error)));
    } catch (error) { this.fail(String((error as { name?: string })?.name ?? error)); }
  }
  private hold() { this.at = this.currentTime; this.sampled = 0; }
  private prepared() {
    if (this.closed) return;
    const length = quietly(() => avplay!.getDuration(), 0);
    this.duration = length > 0 ? length / 1000 : this.options.live ? Infinity : NaN;
    this.readyState = 1;
    this.place();
    this.emit("loadedmetadata");
    if (!this.options.live && (this.tracks("TEXT").length || this.tracks("AUDIO").length > 1)) {
      const url = this.url;
      void readTrackNames(url).then((names) => { if (names && !this.closed && this.url === url) { this.names = names; this.emit("tracks"); } });
    }
    const start = this.options.startAt ?? 0;
    if (start > 1 && !this.options.live) this.currentTime = start;
    else this.begin();
  }
  private begin() {
    try {
      avplay!.play();
      quietly(() => avplay!.setSilentSubtitle(this.text === null), undefined);
      const was = this.paused;
      this.paused = false; this.wanted = true; this.sampled = this.buffering ? 0 : performance.now();
      if (was) this.emit("play");
      if (!this.buffering) { this.readyState = 3; this.emit("playing"); }
      if (this.audioWanted >= 0) { const wanted = this.audioWanted; this.audioWanted = -1; window.setTimeout(() => this.selectAudio(wanted), 200); }
      this.emit("tracks");
    } catch (error) { this.fail(String((error as { name?: string })?.name ?? error)); }
  }
  private fail(kind: string) {
    if (this.closed || this.error) return;
    this.error = kind; this.heard = -1; this.buffering = false; this.hold(); this.paused = true;
    this.emit("error");
  }
  play() { this.wanted = true; if (this.readyState && !this.busySeeking) this.begin(); return Promise.resolve(); }
  pause() {
    this.wanted = false;
    if (this.readyState < 1 || this.paused) return;
    this.hold();
    quietly(() => avplay!.pause(), undefined);
    this.paused = true;
    this.emit("pause");
  }
  private tracks(type: string) { return this.readyState < 1 ? [] : quietly(() => avplay!.getTotalTrackInfo(), []).filter((track) => track.type === type); }
  audioTracks(): MediaTrack[] {
    const found = this.tracks("AUDIO"), names = namesFor(this.names, "audio", found.length);
    return found.map((track, at) => { const extra = info(track); return { id: track.index, language: plainLanguage(extra.language ?? extra.track_lang) || names?.[at].language || "", label: names?.[at].name ?? "", codec: extra.fourCC ?? extra.codec ?? "", channels: Number(extra.channels) || 0 }; });
  }
  textTracks(): MediaTrack[] {
    const found = this.tracks("TEXT"), names = namesFor(this.names, "text", found.length);
    return found.map((track, at) => { const extra = info(track); return { id: track.index, language: plainLanguage(extra.track_lang ?? extra.language) || names?.[at].language || "", label: names?.[at].name ?? "", forced: names?.[at].forced, codec: extra.fourCC ?? extra.subtitle_type ?? "", channels: 0 }; });
  }
  audioId() {
    if (this.audio >= 0) return this.audio;
    return quietly(() => avplay!.getCurrentStreamInfo().find((track) => track.type === "AUDIO")?.index, -1) ?? -1;
  }
  selectAudio(id: number) {
    // Only while playing; a choice made on pause follows when it plays on.
    if (this.paused || this.readyState < 1) { this.audioWanted = id; this.audio = id; return; }
    try { avplay!.setSelectTrack("AUDIO", id); this.audio = id; } catch { this.audioWanted = id; }
  }
  selectText(id: number | null) {
    this.text = id;
    window.clearTimeout(this.clear);
    this.onText?.("", 0);
    quietly(() => { if (id !== null) avplay!.setSelectTrack("TEXT", id); avplay!.setSilentSubtitle(id === null); }, undefined);
  }
  videoSize() {
    const video = this.readyState < 1 ? undefined : quietly(() => avplay!.getCurrentStreamInfo(), []).find((track) => track.type === "VIDEO");
    const extra = video ? info(video) : {};
    return { width: Number(extra.Width ?? extra.width) || 0, height: Number(extra.Height ?? extra.height) || 0 };
  }
  // AVPlay has no switch for silence; without a sound track change the TV's own mute is used.
  setMuted(muted: boolean) { quietly(() => (window as unknown as { tizen: { tvaudiocontrol: { setMute(on: boolean): void } } }).tizen.tvaudiocontrol.setMute(muted), undefined); }
  protected place() {
    if (this.closed || !avplay || !this.url) return;
    const { x, y, width, height } = this.box;
    quietly(() => avplay.setDisplayRect(Math.round(x), Math.round(y), Math.round(width), Math.round(height)), undefined);
    quietly(() => avplay.setDisplayMethod(this.fit === "auto" || this.fit === "fit" ? "PLAYER_DISPLAY_MODE_LETTER_BOX" : "PLAYER_DISPLAY_MODE_FULL_SCREEN"), undefined);
    if (this.readyState < 1) return;
    const size = this.videoSize();
    const picture = size.width && size.height ? size.width / size.height : 16 / 9;
    const screen = width / height;
    const wide = this.fit === "crop" && picture > screen ? screen / picture : 1;
    const tall = this.fit === "crop" && picture < screen ? picture / screen : 1;
    quietly(() => avplay.setVideoRoi?.((1 - wide) / 2, (1 - tall) / 2, wide, tall), undefined);
  }
  destroy() {
    if (this.closed) return;
    this.closed = true;
    window.clearTimeout(this.clear);
    document.removeEventListener("visibilitychange", this.visibility);
    quietly(() => avplay!.stop(), undefined);
    quietly(() => avplay!.close(), undefined);
    if (owner === this) owner = null;
  }
}

// ── HTML video (desktop preview) ──

class VideoEngine extends Engine {
  private video = document.createElement("video");
  private startAt = 0;
  private track: TextTrack | null = null;
  constructor() {
    super();
    const { video } = this;
    video.className = "stand-in";
    document.body.insertBefore(video, document.body.firstChild);
    const pass = (type: string, before?: () => void) => video.addEventListener(type, () => { before?.(); this.paused = video.paused; this.seeking = video.seeking; this.emit(type); });
    pass("loadedmetadata", () => { this.readyState = 1; this.duration = video.duration; if (this.startAt > 1) video.currentTime = this.startAt; });
    pass("durationchange", () => { this.duration = video.duration; });
    pass("playing", () => { this.readyState = 3; this.buffering = false; });
    pass("waiting", () => { this.buffering = true; });
    pass("play"); pass("pause"); pass("timeupdate"); pass("seeking", () => { this.ended = false; }); pass("seeked");
    pass("ended", () => { this.ended = true; });
    pass("error", () => { this.error = String(video.error?.message || video.error?.code || "error"); });
  }
  get currentTime() { return this.video.currentTime; }
  set currentTime(seconds: number) { this.video.currentTime = seconds; }
  open(url: string, options: OpenOptions = {}) {
    this.startAt = options.startAt ?? 0; this.readyState = 0; this.buffering = true; this.ended = false; this.error = ""; this.duration = NaN;
    this.video.muted = options.muted === true;
    this.video.src = url;
    this.place();
    void this.video.play().catch(() => undefined);
  }
  play() { return this.video.play().catch(() => undefined); }
  pause() { this.video.pause(); }
  audioTracks(): MediaTrack[] { return this.readyState ? [{ id: 0, language: "en", label: "", codec: "", channels: 2 }] : []; }
  audioId() { return 0; }
  selectAudio() { /* one track */ }
  textTracks(): MediaTrack[] { return Array.from(this.video.textTracks as unknown as ArrayLike<TextTrack>).map((track, id) => ({ id, language: track.language, label: track.label, codec: "", channels: 0 })); }
  selectText(id: number | null) {
    if (this.track) { this.track.mode = "disabled"; this.track.oncuechange = null; }
    this.track = id === null ? null : (this.video.textTracks as unknown as TextTrack[])[id] ?? null;
    this.onText?.("", 0);
    if (this.track) { const track = this.track; track.mode = "hidden"; track.oncuechange = () => {
      const cues = Array.from((track.activeCues ?? []) as unknown as VTTCue[]);
      this.onText?.(cues.map((cue) => cue.text).join("\n"), 0);
      cues.forEach((cue) => this.onSpan?.(cue.startTime, cue.endTime));
    }; }
  }
  videoSize() { return { width: this.video.videoWidth, height: this.video.videoHeight }; }
  setMuted(muted: boolean) { this.video.muted = muted; }
  protected place() {
    const { x, y, width, height } = this.box;
    Object.assign(this.video.style, { left: `${x}px`, top: `${y}px`, width: `${width}px`, height: `${height}px`, objectFit: this.fit === "stretch" ? "fill" : this.fit === "crop" ? "cover" : "contain" });
  }
  destroy() { this.video.pause(); this.video.removeAttribute("src"); this.video.load(); this.video.remove(); }
}

export const createEngine = (): Engine => avplay ? new AvPlayEngine() : new VideoEngine();
