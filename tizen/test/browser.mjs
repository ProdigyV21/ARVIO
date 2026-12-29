// Drives the built app in a real Chromium over the DevTools protocol, also in version 76, the
// engine of 2021 Samsung TVs, which test libraries no longer support.
import fs from "node:fs";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import { spawn } from "node:child_process";
import { fileURLToPath } from "node:url";
import { answer } from "./mocks.mjs";

const here = path.dirname(fileURLToPath(import.meta.url));
const KEYS = { up: [38, "ArrowUp"], down: [40, "ArrowDown"], left: [37, "ArrowLeft"], right: [39, "ArrowRight"], ok: [13, "Enter"], back: [10009, "XF86Back"], menu: [18, "ContextMenu"], play: [415, "MediaPlay"], playpause: [10252, "MediaPlayPause"], ff: [417, "MediaFastForward"], rw: [412, "MediaRewind"], stop: [413, "MediaStop"], chup: [427, "ChannelUp"], chdown: [428, "ChannelDown"], info: [457, "Info"], guide: [458, "Guide"], blue: [406, "ColorF3Blue"], red: [403, "ColorF0Red"], green: [404, "ColorF1Green"], yellow: [405, "ColorF2Yellow"] };

export async function open({ chrome = process.env.CHROME ?? "/home/claude/chr/m76/chrome-linux/chrome", storage = {}, before = "", state = {} } = {}) {
  // Any film an add-on offers is this one file (set FILM), served with ranges so seeking works.
  const film = process.env.FILM ?? "/tmp/film.webm";
  const server = http.createServer((request, response) => {
    const size = fs.statSync(film).size;
    const [, from = "0", to = ""] = request.headers.range?.match(/bytes=(\d*)-(\d*)/) ?? [];
    const end = to ? Number(to) : size - 1;
    response.writeHead(request.headers.range ? 206 : 200, { "content-type": "video/webm", "accept-ranges": "bytes", "access-control-allow-origin": "*", "content-length": end - Number(from) + 1, ...(request.headers.range ? { "content-range": `bytes ${from}-${end}/${size}` } : {}) });
    fs.createReadStream(film, { start: Number(from), end }).on("error", () => response.end()).pipe(response);
  }).listen(0);
  const profile = fs.mkdtempSync(path.join(os.tmpdir(), "arvio-tv-"));
  const child = spawn(chrome, ["--headless", "--no-sandbox", "--disable-gpu", "--remote-debugging-port=0", `--user-data-dir=${profile}`, "--window-size=1920,1080", "--hide-scrollbars", "--font-render-hinting=none", "--enable-font-subpixel-positioning", "--allow-file-access-from-files", "--disable-web-security", "--no-first-run", "--autoplay-policy=no-user-gesture-required", "--force-device-scale-factor=1", "about:blank"], { stdio: ["ignore", "ignore", "pipe"] });
  const endpoint = await new Promise((resolve, reject) => {
    let text = "";
    child.stderr.on("data", (data) => { text += data; const found = text.match(/ws:\/\/[^\s]+/); if (found) resolve(found[0]); });
    child.on("exit", () => reject(new Error(`Chromium stopped: ${text}`)));
  });
  const port = new URL(endpoint).port;
  let page;
  for (let tries = 0; !page && tries < 50; tries++) { page = (await (await fetch(`http://127.0.0.1:${port}/json`)).json()).find((target) => target.type === "page"); if (!page) await new Promise((resolve) => setTimeout(resolve, 100)); }
  const socket = new WebSocket(page.webSocketDebuggerUrl);
  await new Promise((resolve) => { socket.onopen = resolve; });
  let id = 0;
  const hears = [], waiting = new Map(), errors = [], missed = new Set(), logs = [], requests = [];
  const send = (method, params = {}) => new Promise((resolve, reject) => { waiting.set(++id, { resolve, reject }); socket.send(JSON.stringify({ id, method, params })); });
  socket.onmessage = async ({ data }) => {
    const message = JSON.parse(data);
    if (message.id) { const wait = waiting.get(message.id); waiting.delete(message.id); if (message.error) wait.reject(new Error(message.error.message)); else wait.resolve(message.result); return; }
    hears.forEach((hear) => hear(message));
    if (message.method === "Runtime.exceptionThrown") errors.push(message.params.exceptionDetails.exception?.description ?? message.params.exceptionDetails.text);
    if (message.method === "Runtime.consoleAPICalled") { const text = message.params.args.map((arg) => arg.value ?? arg.description).join(" "); logs.push(text); if (message.params.type === "error") errors.push(`console: ${text}`); }
    if (message.method === "Fetch.requestPaused") {
      const { requestId, request } = message.params;
      if (/^(file|data|blob):|^http:\/\/127\.0\.0\.1/.test(request.url)) return void send("Fetch.continueRequest", { requestId }).catch(() => {});
      if (request.method === "GET" && /files\.test\/.*\.(mkv|mp4|webm)(\?|$)/.test(request.url)) return void send("Fetch.fulfillRequest", { requestId, responseCode: (state.broken ?? []).some((index) => request.url.includes(`files.test/${index}/`)) ? 500 : 302, responseHeaders: [{ name: "location", value: `http://127.0.0.1:${server.address().port}/film` }, { name: "access-control-allow-origin", value: "*" }] }).catch(() => {});
      const cors = [{ name: "access-control-allow-origin", value: "*" }, { name: "access-control-allow-headers", value: "*" }, { name: "access-control-allow-methods", value: "*" }];
      const reply = request.method === "OPTIONS" ? { status: 200, body: "" } : await answer(request, state).catch((error) => { errors.push(`mock: ${error.stack}`); return null; });
      requests.push(`${reply?.status ?? (reply ? 200 : 404)} ${request.method} ${request.url.slice(0, 200)}`); if (!reply) missed.add(request.url.slice(0, 160));
      const body = reply?.body ?? "";
      void send("Fetch.fulfillRequest", { requestId, responseCode: reply ? reply.status ?? 200 : 404, responseHeaders: [...cors, { name: "content-type", value: reply?.type ?? "application/json" }, ...(reply?.headers ?? [])], body: Buffer.isBuffer(body) ? body.toString("base64") : Buffer.from(typeof body === "string" ? body : JSON.stringify(body)).toString("base64") }).catch(() => {});
    }
  };
  await send("Runtime.enable");
  await send("Page.enable");
  await send("Fetch.enable", { patterns: [{ urlPattern: "*" }] });
  await send("Emulation.setDeviceMetricsOverride", { width: 1920, height: 1080, deviceScaleFactor: 1, mobile: false });
  await send("Page.addScriptToEvaluateOnNewDocument", { source: `if (!sessionStorage.getItem("seeded")) { sessionStorage.setItem("seeded", "1"); ${Object.entries(storage).map(([key, value]) => `localStorage.setItem(${JSON.stringify(key)}, ${JSON.stringify(JSON.stringify(value))});`).join("")} } ${before}` });
  await send("Page.navigate", { url: `file://${path.resolve(here, "../dist/index.html")}` });
  const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
  const tv = {
    errors, missed, logs, requests, wait, send, hears,
    async eval(code) { const result = await send("Runtime.evaluate", { expression: code, returnByValue: true, awaitPromise: true }); if (result.exceptionDetails) throw new Error(result.exceptionDetails.exception?.description ?? result.exceptionDetails.text); return result.result.value; },
    async press(...names) {
      for (const name of names) {
        const [keyCode, key] = /^\d$/.test(name) ? [48 + Number(name), name] : KEYS[name];
        const event = (type) => `window.dispatchEvent.call(document.activeElement || document.body, Object.defineProperty(new KeyboardEvent("${type}", { key: ${JSON.stringify(key)}, bubbles: true, cancelable: true }), "keyCode", { value: ${keyCode} }))`;
        await tv.eval(event("keydown"));
        await tv.eval(event("keyup"));
        await wait(90);
      }
    },
    async hold(name, ms = 700) {
      const [keyCode, key] = KEYS[name];
      const event = (type) => `(document.activeElement || document.body).dispatchEvent(Object.defineProperty(new KeyboardEvent("${type}", { key: ${JSON.stringify(key)}, bubbles: true, cancelable: true }), "keyCode", { value: ${keyCode} }))`;
      await tv.eval(event("keydown")); await wait(ms); await tv.eval(event("keyup")); await wait(90);
    },
    async type(text) { await send("Input.insertText", { text }).catch(async () => { for (const char of text) await send("Input.dispatchKeyEvent", { type: "char", text: char }); }); },
    async shot(file) { fs.mkdirSync(path.dirname(file), { recursive: true }); fs.writeFileSync(file, Buffer.from((await send("Page.captureScreenshot", { format: "png" })).data, "base64")); },
    async until(code, ms = 10_000) { const end = Date.now() + ms; while (Date.now() < end) { if (await tv.eval(code)) return true; await wait(100); } throw new Error(`Never true: ${code}`); },
    async focus() { return tv.eval(`(() => { const e = document.activeElement; return e ? e.className + " | " + (e.textContent || "").trim().slice(0, 80) : "" })()`); },
    async close() { child.kill(); server.close(); server.closeAllConnections(); await wait(200); fs.rmSync(profile, { recursive: true, force: true }); }
  };
  return tv;
}
