// Talking to the ARVIO Browser Helper (browser-extension/) over a MessagePort: the
// page side and the conversion worker use the same code. The helper fetches what a
// web page may not: plain http:// hosts, hosts without CORS, and hosts that want
// their own Referer or User-Agent. The bytes go from the source to this browser.

export type HelperAnswer = {
  status: number;
  /** The address after redirects. */
  url: string;
  headers: Headers;
  body: ReadableStream<Uint8Array> | null;
};
export type HelperRequest = { headers?: Record<string, string>; signal?: AbortSignal | null };
export type HelperFetch = (url: string, request?: HelperRequest) => Promise<HelperAnswer>;

type Reply = { id: number; error?: string; status: number; url: string; headers: [string, string][]; body?: ReadableStream<Uint8Array> | null };

/** The other end stopped answering altogether (the helper was removed or updated): not a slow host. */
const SILENT_MS = 30_000;

export function helperFetchOver(port: MessagePort): HelperFetch {
  const waiting = new Map<number, (reply: Reply) => void>();
  let next = 0;
  port.onmessage = ({ data }: MessageEvent<Reply>) => waiting.get(data.id)?.(data);
  return (url, { headers, signal } = {}) => new Promise((resolve, reject) => {
    if (signal?.aborted) { reject(signal.reason ?? new DOMException("Stopped", "AbortError")); return; }
    const id = ++next;
    const settle = () => { waiting.delete(id); clearTimeout(timer); };
    const stop = () => {
      settle();
      // Also ends a body that is still arriving.
      port.postMessage({ type: "stop", id });
      reject(signal?.reason ?? new DOMException("Stopped", "AbortError"));
    };
    const timer = setTimeout(() => { stop(); reject(new TypeError("Failed to fetch")); }, SILENT_MS);
    signal?.addEventListener("abort", stop, { once: true });
    waiting.set(id, (reply) => {
      settle();
      // The same error fetch gives, so that callers treat it as a connection that failed.
      if (reply.error) { signal?.removeEventListener("abort", stop); reject(new TypeError("Failed to fetch", { cause: reply.error })); return; }
      resolve({ status: reply.status, url: reply.url || url, headers: new Headers(reply.headers), body: reply.body ?? null });
    });
    port.postMessage({ type: "open", id, url, headers });
  });
}

/** As a Response, for code written for fetch. `url` and `redirected` are what fetch would report. */
export function asResponse(answer: HelperAnswer, asked: string): Response {
  const response = new Response([101, 204, 205, 304].includes(answer.status) ? null : answer.body, { status: answer.status, headers: answer.headers });
  Object.defineProperties(response, { url: { value: answer.url }, redirected: { value: answer.url !== asked } });
  return response;
}
