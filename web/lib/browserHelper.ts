// The ARVIO Browser Helper in this browser: whether it is installed, and a way to
// fetch through it. See browser-extension/README.md.
import { helperFetchOver, type HelperFetch } from "./helperFetch";

let frame: Promise<{ window: Window; origin: string } | null> | undefined;
let shared: HelperFetch | undefined;

function frameUrl() {
  const value = typeof document === "undefined" ? undefined : document.documentElement?.dataset?.arvioHelper;
  return value && /^(chrome|moz|safari-web)-extension:\/\//.test(value) ? value : null;
}

export function helperInstalled() {
  return frameUrl() !== null;
}

function openFrame() {
  return frame ??= new Promise((resolve) => {
    const src = frameUrl();
    if (!src) { resolve(null); return; }
    const element = document.createElement("iframe");
    element.hidden = true;
    element.title = "";
    element.setAttribute("aria-hidden", "true");
    element.addEventListener("load", () => {
      const target = element.contentWindow;
      resolve(target ? { window: target, origin: new URL(src).origin } : null);
    }, { once: true });
    element.src = src;
    document.body.append(element);
  });
}

/**
 * A line to the helper: hand the port to a worker, or use helperFetch here.
 * Null without the helper. Requests sent before its frame has loaded wait for it.
 */
export function helperPort(): MessagePort | null {
  if (!helperInstalled()) return null;
  const { port1, port2 } = new MessageChannel();
  // origin "chrome-extension://…" compares as a plain string; postMessage accepts it as a target.
  void openFrame().then((ready) => ready?.window.postMessage({ arvioHelper: "connect" }, ready.origin, [port2]));
  return port1;
}

export const helperFetch: HelperFetch = (url, request) => {
  if (!shared) {
    const port = helperPort();
    if (!port) return Promise.reject(new TypeError("Failed to fetch"));
    shared = helperFetchOver(port);
  }
  return shared(url, request);
};

const HOST_ONLY_HEADERS = /^(referer|origin|user-agent|cookie|host)$/i;

/** Where the helper can be installed today: Chromium on a computer. Phones and TVs take no extensions. */
export function helperSupported(userAgent = typeof navigator === "undefined" ? "" : navigator.userAgent) {
  return /Chrome\/|Chromium\//.test(userAgent) && !/Android|Mobile|iPhone|iPad|Tizen|Web0S|SMART-TV|SmartTV|CrKey|PlayStation|Xbox/i.test(userAgent);
}

/** The page that explains it and has the download. */
export const HELPER_PAGE = "/browser-helper";

/** This request cannot be made by the page itself, so there is no point in asking directly first. */
export function onlyHelperCanFetch(url: string, headers: Record<string, string> | undefined, pageProtocol: string) {
  return (pageProtocol === "https:" && /^http:\/\/(?!localhost[:/]|127\.|\[::1\])/i.test(url))
    || Object.keys(headers ?? {}).some((name) => HOST_ONLY_HEADERS.test(name));
}

/** Tests only. */
export function resetBrowserHelper() { frame = undefined; shared = undefined; }
