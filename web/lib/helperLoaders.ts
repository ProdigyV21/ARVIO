// hls.js and mpegts.js on top of the ARVIO Browser Helper. Everything they load
// (playlists, keys, pieces of video, one endless channel) goes through it, so
// playlists keep the provider's own addresses and need no rewriting.
import type { FragmentLoaderContext, Loader, LoaderCallbacks, LoaderConfiguration, LoaderContext, LoaderStats } from "hls.js";
import type Mpegts from "mpegts.js";
import { helperFetch } from "./browserHelper";

const newStats = (): LoaderStats => ({ aborted: false, loaded: 0, retry: 0, total: 0, chunkCount: 0, bwEstimate: 0,
  loading: { start: 0, first: 0, end: 0 }, parsing: { start: 0, end: 0 }, buffering: { start: 0, first: 0, end: 0 } });

/** The `loader` for hls.js. */
export function hlsHelperLoader(headers: Record<string, string>) {
  return class HelperLoader implements Loader<LoaderContext> {
    context: LoaderContext | null = null;
    stats = newStats();
    private controller = new AbortController();
    private timer: ReturnType<typeof setTimeout> | undefined;
    private callbacks: LoaderCallbacks<LoaderContext> | null = null;
    private answer: Headers | null = null;

    destroy() { this.callbacks = null; this.stop(); this.context = null; }
    abort() {
      const { callbacks } = this;
      this.stop();
      if (this.context) callbacks?.onAbort?.(this.stats, this.context, null);
    }
    getCacheAge() { const age = this.answer?.get("age"); return age ? parseFloat(age) : null; }
    getResponseHeader(name: string) { return this.answer?.get(name) ?? null; }
    private stop() {
      clearTimeout(this.timer);
      if (this.stats.loading.end) return;
      this.stats.aborted = true;
      this.controller.abort();
    }

    load(context: LoaderContext, config: LoaderConfiguration, callbacks: LoaderCallbacks<LoaderContext>) {
      this.context = context;
      this.callbacks = callbacks;
      void this.run(context, config);
    }
    private async run(context: LoaderContext, { loadPolicy }: LoaderConfiguration) {
      const { stats, controller } = this;
      const live = () => !stats.aborted && this.callbacks !== null;
      const expire = () => {
        const { callbacks } = this;
        this.stop();
        callbacks?.onTimeout(stats, context, null);
      };
      stats.loading.start = performance.now();
      this.timer = setTimeout(expire, loadPolicy.maxTimeToFirstByteMs || loadPolicy.maxLoadTimeMs);
      try {
        const range: Record<string, string> = context.rangeEnd ? { range: `bytes=${context.rangeStart ?? 0}-${context.rangeEnd - 1}` } : {};
        const answer = await helperFetch(context.url, { headers: { ...headers, ...context.headers, ...range }, signal: controller.signal });
        if (!live()) return;
        this.answer = answer.headers;
        stats.loading.first = performance.now();
        clearTimeout(this.timer);
        this.timer = setTimeout(expire, Math.max(0, loadPolicy.maxLoadTimeMs - (stats.loading.first - stats.loading.start)));
        if (answer.status < 200 || answer.status >= 300) {
          void answer.body?.cancel().catch(() => undefined);
          clearTimeout(this.timer);
          stats.loading.end = performance.now();
          this.callbacks?.onError({ code: answer.status, text: `HTTP ${answer.status}` }, context, answer, stats);
          return;
        }
        stats.total = Number(answer.headers.get("content-encoding") ? 0 : answer.headers.get("content-length") ?? 0);
        const pieces: Uint8Array[] = [];
        const reader = answer.body?.getReader();
        for (;;) {
          const { done, value } = await reader?.read() ?? { done: true, value: undefined };
          if (!live()) { void reader?.cancel().catch(() => undefined); return; }
          if (done || !value) break;
          pieces.push(value);
          stats.loaded += value.length;
          stats.chunkCount += 1;
          const progress = this.callbacks?.onProgress;
          if (progress && context.progressData && (context as FragmentLoaderContext).frag) progress(stats, context, value.slice().buffer, answer);
        }
        const bytes = await new Blob(pieces as BlobPart[]).arrayBuffer();
        if (!live()) return;
        clearTimeout(this.timer);
        stats.loading.end = Math.max(stats.loading.first, performance.now());
        stats.total = stats.loaded;
        stats.bwEstimate = stats.loaded * 8000 / Math.max(1, stats.loading.end - stats.loading.first);
        const data = context.responseType === "arraybuffer" ? bytes : context.responseType === "json" ? JSON.parse(new TextDecoder().decode(bytes)) : new TextDecoder().decode(bytes);
        this.callbacks?.onSuccess({ url: answer.url, data, code: answer.status }, stats, context, answer);
      } catch (error) {
        clearTimeout(this.timer);
        if (live()) this.callbacks?.onError({ code: 0, text: error instanceof Error ? error.message : "Failed to fetch" }, context, null, stats);
      }
    }
  };
}

/** The `customLoader` for mpegts.js. */
export function mpegtsHelperLoader(mpegts: typeof Mpegts, headers: Record<string, string>): Mpegts.CustomLoaderConstructor {
  const { LoaderStatus, LoaderErrors } = mpegts;
  return class HelperStreamLoader extends mpegts.BaseLoader {
    private controller: AbortController | undefined;
    constructor() { super("arvio-helper"); this._needStash = true; }
    destroy() { this.abort(); super.destroy(); }
    abort() { this.controller?.abort(); this.controller = undefined; this._status = LoaderStatus.kComplete; }
    open(source: Mpegts.MediaSegment, range: Mpegts.Range) {
      const controller = new AbortController();
      this.controller = controller;
      this._status = LoaderStatus.kConnecting;
      void this.run(source.url ?? "", range, controller.signal);
    }
    private async run(url: string, range: Mpegts.Range, signal: AbortSignal) {
      let received = 0;
      const fail = (type: Mpegts.LoaderErrors[keyof Mpegts.LoaderErrors], code: number, msg: string) => {
        this._status = LoaderStatus.kError;
        this.onError?.(type as unknown as Mpegts.LoaderErrors, { code, msg });
      };
      try {
        const wanted: Record<string, string> = range.from > 0 || range.to >= 0 ? { range: `bytes=${range.from}-${range.to >= 0 ? range.to : ""}` } : {};
        const answer = await helperFetch(url, { headers: { ...headers, ...wanted }, signal });
        const drop = () => void answer.body?.cancel().catch(() => undefined);
        if (signal.aborted) { drop(); return; }
        if (answer.status < 200 || answer.status >= 300) { drop(); fail(LoaderErrors.HTTP_STATUS_CODE_INVALID, answer.status, `HTTP ${answer.status}`); return; }
        const length = Number(answer.headers.get("content-length") ?? 0);
        if (length > 0) this.onContentLengthKnown?.(length);
        const reader = answer.body?.getReader();
        for (;;) {
          const { done, value } = await reader?.read() ?? { done: true, value: undefined };
          if (signal.aborted) { void reader?.cancel().catch(() => undefined); return; }
          if (done || !value) break;
          this._status = LoaderStatus.kBuffering;
          const from = range.from + received;
          received += value.byteLength;
          this.onDataArrival?.(value.byteLength === value.buffer.byteLength ? value.buffer as ArrayBuffer : value.slice().buffer, from, received);
        }
        this._status = LoaderStatus.kComplete;
        this.onComplete?.(range.from, range.from + received - 1);
      } catch (error) {
        if (!signal.aborted) fail(LoaderErrors.EXCEPTION, -1, error instanceof Error ? error.message : "Failed to fetch");
      }
    }
  };
}
