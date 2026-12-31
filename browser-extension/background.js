// Fetches streams for the ARVIO page: plain http:// addresses, hosts that do not allow
// web pages to read them, and hosts that want their own Referer or User-Agent.
// Nothing is stored and nothing is sent anywhere else.
const OWN_HOST = new URL(chrome.runtime.getURL("")).host;
/** Headers a script may not set itself: a network rule for that one host adds them. */
const RULE_HEADERS = ["cookie", "origin", "referer", "user-agent"];
const MAX_RULES = 200;

/** host -> { id, key } of the rule in force. */
const rules = new Map();
let nextRule = 0;
let changing = clearRules();

/** Rules of an earlier start are still there, but what they were for is forgotten. */
async function clearRules() {
  const old = await chrome.declarativeNetRequest.getSessionRules();
  if (old.length) await chrome.declarativeNetRequest.updateSessionRules({ removeRuleIds: old.map((rule) => rule.id) });
}

function split(headers) {
  const byRule = {};
  const plain = {};
  for (const [name, value] of Object.entries(headers ?? {})) {
    if (typeof value !== "string" || /[\r\n]/.test(value)) continue;
    const key = name.toLowerCase();
    if (RULE_HEADERS.includes(key)) byRule[key] = value;
    else if (key !== "host") plain[key] = value;
  }
  return { byRule, plain };
}

/** From now on requests of this extension to `host` carry these headers (and never its own origin). */
function useHeaders(host, byRule) {
  changing = changing.catch(() => undefined).then(async () => {
    const key = JSON.stringify(RULE_HEADERS.map((name) => byRule[name] ?? null));
    const current = rules.get(host);
    if (current?.key === key) return;
    const removeRuleIds = current ? [current.id] : [];
    rules.delete(host);
    if (rules.size >= MAX_RULES) {
      const [oldest, { id }] = rules.entries().next().value;
      rules.delete(oldest);
      removeRuleIds.push(id);
    }
    const id = ++nextRule;
    const requestHeaders = RULE_HEADERS.flatMap((header) => header in byRule ? [{ header, operation: "set", value: byRule[header] }]
      : header === "origin" || header === "referer" ? [{ header, operation: "remove" }] : []);
    await chrome.declarativeNetRequest.updateSessionRules({ removeRuleIds, addRules: [{ id, priority: 1,
      condition: { initiatorDomains: [OWN_HOST], requestDomains: [host] }, action: { type: "modifyHeaders", requestHeaders } }] });
    rules.set(host, { id, key });
  });
  return changing;
}

async function open(address, headers, signal) {
  const target = new URL(address);
  if (target.protocol !== "http:" && target.protocol !== "https:") throw new TypeError("Not a web address");
  const { byRule, plain } = split(headers);
  await useHeaders(target.hostname, byRule);
  const get = (url) => fetch(url, { headers: plain, credentials: "omit", cache: "no-store", referrerPolicy: "no-referrer", signal });
  const response = await get(target.href);
  // Sent on to another host, which may want the same headers.
  const host = new URL(response.url || target.href).hostname;
  if ((response.status !== 401 && response.status !== 403) || host === target.hostname || !Object.keys(byRule).length) return response;
  await response.body?.cancel();
  await useHeaders(host, byRule);
  return get(response.url);
}

// Chromium: the bridge frame fetches /stream. The answer is wrapped in one of this
// worker's own, because the browser blocks an http:// answer in a frame on a secure page.
self.addEventListener("fetch", (event) => {
  const request = new URL(event.request.url);
  if (request.host !== OWN_HOST || request.pathname !== "/stream") return;
  event.respondWith((async () => {
    try {
      const response = await open(request.searchParams.get("url"), JSON.parse(request.searchParams.get("headers") || "{}"), event.request.signal);
      const headers = new Headers(response.headers);
      headers.set("x-arvio-helper-url", response.url);
      return new Response([204, 205, 304].includes(response.status) ? null : response.body, { status: response.status, headers });
    } catch (error) {
      return new Response(null, { status: 502, headers: { "x-arvio-helper-error": String(error?.message ?? "Failed to fetch").replace(/[^\x20-\x7e]/g, " ") } });
    }
  })());
});

// Firefox: the same over a connection, one piece at a time so that a paused film stops loading.
chrome.runtime.onConnect.addListener((port) => {
  // Chromium puts a quiet worker to sleep, also halfway through a stream. The bridge
  // frame sends a sign of life for as long as one is open.
  if (port.name === "awake") { port.onMessage.addListener(() => undefined); return; }
  if (port.name !== "stream" || port.sender?.id !== chrome.runtime.id) return;
  const running = new Map();
  port.onDisconnect.addListener(() => { for (const { controller } of running.values()) controller.abort(); });
  port.onMessage.addListener(async ({ type, id, url, headers }) => {
    if (type === "stop") { running.get(id)?.controller.abort(); running.delete(id); return; }
    try {
      if (type === "open") {
        const controller = new AbortController();
        running.set(id, { controller });
        const response = await open(url, headers, controller.signal);
        if (!running.has(id)) return;
        running.get(id).reader = response.body?.getReader();
        port.postMessage({ id, status: response.status, url: response.url, headers: [...response.headers] });
      } else if (type === "more") {
        const reader = running.get(id)?.reader;
        const next = reader ? await reader.read() : { done: true };
        if (next.done) { running.delete(id); port.postMessage({ id, done: true }); return; }
        const { buffer, byteOffset, byteLength } = next.value;
        port.postMessage({ id, chunk: byteLength === buffer.byteLength ? buffer : buffer.slice(byteOffset, byteOffset + byteLength) });
      }
    } catch (error) {
      if (running.delete(id)) port.postMessage({ id, error: error instanceof Error ? error.message : "Failed to fetch" });
    }
  });
});

// Someone who installs the helper was on their way to a film or channel: load the page again with it.
chrome.runtime.onInstalled.addListener(async ({ reason }) => {
  if (reason !== "install") return;
  const matches = chrome.runtime.getManifest().content_scripts[0].matches;
  for (const tab of await chrome.tabs.query({ url: matches })) if (tab.id) void chrome.tabs.reload(tab.id);
});
