/**
 * The player page of play.arvio.tv: one <video> on a page without https.
 *
 * A secure page may not load http:// video, whatever the page does. This page is not
 * secure on purpose, so a channel or film on an http:// host plays in it with the
 * browser's own player (Safari, Chrome, Edge), straight from its host. The address is
 * in the part after "#", which a browser never sends: this Worker does not see it.
 * No sign-in, no cookies, nothing else on this host.
 */
const STYLE = `
  *{box-sizing:border-box}
  body{margin:0;height:100vh;height:100dvh;background:#000;color:#ececf1;font-family:system-ui,-apple-system,"Segoe UI",sans-serif;display:flex;flex-direction:column}
  h1{margin:0;padding:12px 16px;font-size:16px;font-weight:600;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
  video{flex:1;min-height:0;width:100%;background:#000}
  p{position:fixed;inset:0;margin:auto;width:min(420px,86vw);height:fit-content;padding:20px;border-radius:12px;background:#17171d;text-align:center;font-size:15px;line-height:1.5}
  [hidden]{display:none}`;

const SCRIPT = `
(function () {
  var video = document.getElementById("v"), title = document.getElementById("t"), note = document.getElementById("n");
  var asked = location.hash.slice(1);
  try {
    // Out of the address bar and the history; still there after a reload.
    if (asked) { sessionStorage.setItem("play", asked); history.replaceState(null, "", location.pathname); }
    else asked = sessionStorage.getItem("play") || "";
  } catch (error) { /* storage off: this visit works, a reload does not */ }
  var item = {};
  try { item = JSON.parse(decodeURIComponent(asked)); } catch (error) { /* opened without anything to play */ }
  var urls = (Array.isArray(item.urls) ? item.urls : []).filter(function (url) { return typeof url === "string" && /^https?:\\/\\//i.test(url); }).slice(0, 4);
  title.textContent = document.title = String(item.title || "ARVIO").slice(0, 200);
  // Chrome refuses a playlist whose pieces come from another host, unless the page asks with CORS.
  // A host without CORS only answers the plain way. So each address is opened both ways.
  var tries = [];
  urls.forEach(function (url) {
    var secure = /^https:/i.test(url);
    tries.push({ url: url, cors: secure }, { url: url, cors: !secure });
  });
  var next = 0, played = false;
  function say(text) { note.textContent = text; note.hidden = false; }
  function open() {
    if (next >= tries.length) { say(String(item.failed || "This could not be played here.").slice(0, 400)); return; }
    var attempt = tries[next++];
    if (attempt.cors) video.crossOrigin = "anonymous"; else video.removeAttribute("crossorigin");
    video.src = attempt.url;
    var start = video.play();
    if (start && start.catch) start.catch(function () { /* waits for a tap on Play */ });
  }
  video.addEventListener("playing", function () { played = true; note.hidden = true; });
  video.addEventListener("error", function () { if (played) { played = false; next = Math.max(0, next - 1); setTimeout(open, 3000); } else open(); });
  open();
})();`;

const PAGE = `<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<meta name="referrer" content="no-referrer"><meta name="robots" content="noindex"><title>ARVIO</title><style>${STYLE}</style></head>
<body><h1 id="t">ARVIO</h1><video id="v" controls autoplay playsinline></video><p id="n" role="alert" hidden></p><script>${SCRIPT}</script></body></html>`;

const digest = async (text: string) => {
  const hash = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return `'sha256-${btoa(String.fromCharCode(...new Uint8Array(hash)))}'`;
};

export const PLAY_HOST = "play.arvio.tv";

export async function playPage(url: URL): Promise<Response> {
  if (url.pathname !== "/") return new Response("Not found", { status: 404 });
  // Browsers try https first. There this page would have the very problem it solves.
  if (url.protocol === "https:") return new Response(null, { status: 302, headers: { location: `http://${url.host}/`, "cache-control": "no-store" } });
  return new Response(PAGE, { headers: {
    "content-type": "text/html; charset=utf-8", "cache-control": "public, max-age=300", "x-content-type-options": "nosniff", "referrer-policy": "no-referrer",
    "content-security-policy": `default-src 'none'; media-src http: https: blob:; style-src ${await digest(STYLE)}; script-src ${await digest(SCRIPT)}; base-uri 'none'; form-action 'none'; frame-ancestors 'none'`
  } });
}
