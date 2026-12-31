// Runs in a hidden frame inside the ARVIO page. The page (or its conversion worker)
// asks for a file over a MessagePort and gets the answer back as a stream.
//
// Chromium: this frame asks the extension's service worker, and keeps it awake while a
// stream is open.
// Firefox: there is no such worker; the background page sends the bytes in pieces.
const PAGES = chrome.runtime.getManifest().web_accessible_resources[0].matches.map((match) => match.replace(/\/\*$/, ""));
const fromPage = (origin) => PAGES.includes(origin);

let background;
const waiting = new Map();
let nextRequest = 0;

function askBackground(message) {
  if (!background) {
    background = chrome.runtime.connect({ name: "stream" });
    background.onMessage.addListener((answer) => waiting.get(answer.id)?.(answer));
    background.onDisconnect.addListener(() => {
      background = undefined;
      for (const receive of [...waiting.values()]) receive({ error: "The helper was closed" });
    });
  }
  background.postMessage(message);
}

function openInPieces({ url, headers }, signal) {
  const id = ++nextRequest;
  return new Promise((resolve, reject) => {
    let sink;
    let pulled;
    const close = () => { waiting.delete(id); signal.removeEventListener("abort", stop); pulled?.(); };
    const stop = () => {
      close();
      if (background) background.postMessage({ type: "stop", id });
      const error = new DOMException("Stopped", "AbortError");
      if (sink) { try { sink.error(error); } catch { /* already closed */ } } else reject(error);
    };
    signal.addEventListener("abort", stop, { once: true });
    waiting.set(id, (answer) => {
      if (answer.error) {
        close();
        if (sink) sink.error(new TypeError(answer.error)); else reject(new TypeError(answer.error));
      } else if (answer.status) {
        resolve({ status: answer.status, url: answer.url, headers: answer.headers, body: new ReadableStream({
          start(controller) { sink = controller; },
          pull() { return new Promise((done) => { pulled = done; askBackground({ type: "more", id }); }); },
          cancel() { sink = undefined; stop(); }
        }) });
      } else if (answer.chunk) { sink.enqueue(new Uint8Array(answer.chunk)); pulled?.(); }
      else if (answer.done) { close(); sink.close(); }
    });
    askBackground({ type: "open", id, url, headers });
  });
}

const AWAKE_MS = 20_000;
let streams = 0;
let awake;
let beat;

function keepAwake() {
  if (streams++) return;
  const signal = () => {
    try {
      if (!awake) {
        awake = chrome.runtime.connect({ name: "awake" });
        awake.onDisconnect.addListener(() => { awake = undefined; });
      }
      awake.postMessage(1);
    } catch { awake = undefined; }
  };
  signal();
  beat = setInterval(signal, AWAKE_MS);
}
function letSleep() {
  if (--streams) return;
  clearInterval(beat);
  awake?.disconnect();
  awake = undefined;
}

/** The same bytes; `ended` runs once when they have all arrived or nobody wants them any more. */
function watched(body, ended) {
  const reader = body.getReader();
  let over = false;
  const end = () => { if (!over) { over = true; ended(); } };
  return new ReadableStream({
    async pull(sink) {
      try {
        const { done, value } = await reader.read();
        if (done) { end(); sink.close(); } else sink.enqueue(value);
      } catch (error) { end(); sink.error(error); }
    },
    cancel(reason) { end(); return reader.cancel(reason); }
  });
}

async function openThroughWorker({ url, headers }, signal) {
  const query = new URLSearchParams({ url, headers: JSON.stringify(headers ?? {}) });
  keepAwake();
  try {
    const response = await fetch(`/stream?${query}`, { signal });
    if (response.headers.has("x-arvio-helper-error")) throw new TypeError(response.headers.get("x-arvio-helper-error"));
    const headers = [...response.headers].filter(([name]) => name !== "x-arvio-helper-url");
    if (!response.body) letSleep();
    return { status: response.status, url: response.headers.get("x-arvio-helper-url"), headers, body: response.body && watched(response.body, letSleep) };
  } catch (error) { letSleep(); throw error; }
}

function serve(port) {
  const open = new Map();
  port.onmessage = async ({ data, ports }) => {
    if (data?.type === "stop") { open.get(data.id)?.abort(); open.delete(data.id); return; }
    // A worker passes a line of its own on to a second worker.
    if (data?.type === "connect") { if (ports[0]) serve(ports[0]); return; }
    if (data?.type !== "open") return;
    const { id } = data;
    const controller = new AbortController();
    open.set(id, controller);
    try {
      const answer = await (navigator.serviceWorker?.controller ? openThroughWorker : openInPieces)(data, controller.signal);
      port.postMessage({ id, ...answer }, answer.body ? [answer.body] : []);
    } catch (error) {
      open.delete(id);
      port.postMessage({ id, error: error instanceof Error ? error.message : "Failed to fetch" });
    }
  };
}

addEventListener("message", (event) => {
  if (event.source !== parent || !fromPage(event.origin) || event.data?.arvioHelper !== "connect" || !event.ports[0]) return;
  serve(event.ports[0]);
});
