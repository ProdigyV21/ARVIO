// What Chromium 76 (Tizen 6.0, 2021 TVs) and the engines after it still miss.
// core-js brings the language features; the web APIs below have no place there.
import "core-js/actual/array/at";
import "core-js/actual/array/flat";
import "core-js/actual/array/flat-map";
import "core-js/actual/array/find-last";
import "core-js/actual/array/find-last-index";
import "core-js/actual/array/to-sorted";
import "core-js/actual/array/to-reversed";
import "core-js/actual/array/to-spliced";
import "core-js/actual/array/with";
import "core-js/actual/typed-array/at";
import "core-js/actual/string/at";
import "core-js/actual/string/match-all";
import "core-js/actual/string/replace-all";
import "core-js/actual/object/from-entries";
import "core-js/actual/object/has-own";
import "core-js/actual/object/group-by";
import "core-js/actual/map/group-by";
import "core-js/actual/set/union";
import "core-js/actual/set/intersection";
import "core-js/actual/set/difference";
import "core-js/actual/promise/all-settled";
import "core-js/actual/promise/any";
import "core-js/actual/promise/with-resolvers";
import "core-js/actual/iterator";
import "core-js/actual/global-this";
import "core-js/actual/queue-microtask";
import "core-js/actual/structured-clone";
import "core-js/actual/dom-exception";
import { Gunzip, Unzlib, Inflate } from "fflate";

const scope = window as unknown as Record<string, any>;

if (!crypto.randomUUID) {
  (crypto as any).randomUUID = () => {
    const bytes = crypto.getRandomValues(new Uint8Array(16));
    bytes[6] = (bytes[6] & 0x0f) | 0x40;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    const hex = Array.from(bytes, (byte) => byte.toString(16).padStart(2, "0")).join("");
    return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
  };
}

// AbortController.abort(reason), signal.reason, throwIfAborted, timeout and any.
const reasons = new WeakMap<AbortSignal, unknown>();
if (!("reason" in AbortSignal.prototype)) {
  const abort = AbortController.prototype.abort;
  AbortController.prototype.abort = function (this: AbortController, reason?: unknown) {
    if (!this.signal.aborted) reasons.set(this.signal, reason ?? new DOMException("The operation was aborted.", "AbortError"));
    abort.call(this);
  };
  Object.defineProperty(AbortSignal.prototype, "reason", {
    configurable: true,
    get(this: AbortSignal) { return this.aborted ? reasons.get(this) ?? new DOMException("The operation was aborted.", "AbortError") : undefined; }
  });
}
if (!AbortSignal.prototype.throwIfAborted) {
  AbortSignal.prototype.throwIfAborted = function () { if (this.aborted) throw this.reason; };
}
if (!(AbortSignal as any).abort) {
  (AbortSignal as any).abort = (reason?: unknown) => { const controller = new AbortController(); controller.abort(reason); return controller.signal; };
}
if (!(AbortSignal as any).timeout) {
  (AbortSignal as any).timeout = (ms: number) => {
    const controller = new AbortController();
    setTimeout(() => controller.abort(new DOMException("The operation timed out.", "TimeoutError")), ms);
    return controller.signal;
  };
}
if (!(AbortSignal as any).any) {
  (AbortSignal as any).any = (signals: AbortSignal[]) => {
    const controller = new AbortController();
    for (const signal of signals) {
      if (signal.aborted) { controller.abort(signal.reason); break; }
      signal.addEventListener("abort", () => controller.abort(signal.reason), { once: true });
    }
    return controller.signal;
  };
}

if (!scope.DecompressionStream) {
  // Zipped guides and playlists (.gz) are unpacked while they download.
  scope.DecompressionStream = class {
    readable: ReadableStream<Uint8Array>;
    writable: { getWriter(): any };
    constructor(format: "gzip" | "deflate" | "deflate-raw") {
      let out!: ReadableStreamDefaultController<Uint8Array>;
      this.readable = new ReadableStream<Uint8Array>({ start(controller) { out = controller; } });
      const inflater = new (format === "gzip" ? Gunzip : format === "deflate" ? Unzlib : Inflate)((chunk) => { if (chunk.length) out.enqueue(chunk); });
      const sink = {
        write(chunk: BufferSource) {
          const bytes = chunk instanceof ArrayBuffer ? new Uint8Array(chunk) : new Uint8Array(chunk.buffer, chunk.byteOffset, chunk.byteLength);
          try { inflater.push(bytes, false); } catch (error) { out.error(error); throw error; }
        },
        close() { try { inflater.push(new Uint8Array(0), true); } catch { /* the last block was already complete */ } out.close(); },
        abort(reason: unknown) { out.error(reason); }
      };
      this.writable = new WritableStream(sink as UnderlyingSink);
    }
  };
}

for (const [prototype, name] of [[Blob.prototype, "text"], [Blob.prototype, "arrayBuffer"]] as const) {
  if (!(prototype as any)[name]) (prototype as any)[name] = function (this: Blob) { return (new Response(this) as any)[name](); };
}
if (!Element.prototype.replaceChildren) {
  Element.prototype.replaceChildren = function (...nodes: Array<Node | string>) {
    while (this.lastChild) this.removeChild(this.lastChild);
    this.append(...nodes);
  };
}
if (!("isConnected" in Node.prototype)) {
  Object.defineProperty(Node.prototype, "isConnected", { get(this: Node) { return document.contains(this); } });
}

const intl = Intl as unknown as Record<string, any>;
if (!intl.DisplayNames) {
  // Names of languages and countries; the code itself where the engine has no list.
  const names: Record<string, string> = { en: "English", nl: "Nederlands", de: "Deutsch", fr: "Français", es: "Español", it: "Italiano", pt: "Português", pl: "Polski", tr: "Türkçe", ru: "Русский", ar: "العربية", ja: "日本語", ko: "한국어", zh: "中文", hi: "हिन्दी", sv: "Svenska", no: "Norsk", nb: "Norsk", da: "Dansk", fi: "Suomi", el: "Ελληνικά", he: "עברית", hu: "Magyar", cs: "Čeština", ro: "Română", uk: "Українська", th: "ไทย", vi: "Tiếng Việt", id: "Bahasa Indonesia" };
  intl.DisplayNames = class {
    constructor(_locales: unknown, private options: { type?: string } = {}) {}
    of(code: string) { return this.options.type === "language" ? names[code.split("-")[0].toLowerCase()] ?? code : code; }
  };
}
if (!intl.ListFormat) {
  intl.ListFormat = class { format(list: string[]) { return list.join(", "); } };
}
if (!intl.RelativeTimeFormat) {
  intl.RelativeTimeFormat = class { format(value: number, unit: string) { return `${Math.abs(value)} ${unit}${Math.abs(value) === 1 ? "" : "s"}${value < 0 ? " ago" : ""}`; } };
}
if (!scope.requestIdleCallback) {
  scope.requestIdleCallback = (run: (deadline: { didTimeout: boolean; timeRemaining(): number }) => void) =>
    window.setTimeout(() => run({ didTimeout: false, timeRemaining: () => 8 }), 60);
  scope.cancelIdleCallback = (id: number) => window.clearTimeout(id);
}
