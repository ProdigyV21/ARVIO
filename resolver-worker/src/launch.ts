/**
 * The page that opens a player app. A PWA cannot navigate to an app scheme itself, so it opens
 * this page, which does, and offers a button in case nothing happens. Null for any other target.
 */
export function launchHtml(to: string): string | null {
  if (!/^(vlc-x-callback|infuse|outplayer):\/\//i.test(to)) return null;
  const app = /^infuse:/i.test(to) ? "Infuse" : /^outplayer:/i.test(to) ? "Outplayer" : "VLC";
  const href = to.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/"/g, "&quot;");
  return `<!doctype html>
<html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Opening ${app}…</title>
<style>
  body{background:#0b0b0f;color:#ececf1;font-family:system-ui,-apple-system,sans-serif;display:grid;place-items:center;min-height:100vh;margin:0;text-align:center}
  a.btn{display:inline-block;margin-top:18px;padding:14px 30px;border-radius:12px;background:#fff;color:#000;font-weight:700;font-size:17px;text-decoration:none}
  p{opacity:.7;font-size:14px;max-width:340px;line-height:1.5}
</style></head>
<body><div>
  <h2 style="font-weight:600">Opening ${app}…</h2>
  <p>If nothing happens, tap the button below. Make sure ${app} is installed.</p>
  <a class="btn" href="${href}">Open in ${app}</a>
</div>
<script>setTimeout(function(){ window.location.href = ${JSON.stringify(to).replace(/</g, "\\u003c")}; }, 80);</script>
</body></html>`;
}
