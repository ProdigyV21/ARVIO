#!/usr/bin/env python3
"""Playlists, guides and a Stalker portal that can be broken on command, to see what the app does.

    python fault_server.py            (port 8770; the emulator reaches it as http://10.0.2.2:8770)
Lists   /a.m3u (many formats in 60 channels), /b.m3u (12 channels, its own broken guide), /big.m3u (12,000 channels)
Portal  http://10.0.2.2:8770/portal1 and /portal2, any MAC (40 channels each)
Switch  /set?a=ok|down|html|short   /set?b=...   /set?big=ok|short   /set?portal1=ok|down   and /state
"""
import gzip, json, time
from datetime import datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

PORT = 8770
STREAM = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"
state = {"a": "ok", "b": "ok", "big": "ok", "portal1": "ok", "portal2": "ok"}
hits = {}


def list_a(base, short):
    out = [f'#EXTM3U url-tvg="{base}/guide-a.xml"']
    for i in range(1, (20 if short else 50) + 1):
        group = "News;Everyday" if i == 1 else ["News", "Sport", "Films", "Kids"][i % 4]
        out += [f'#EXTINF:-1 tvg-id="a{i}" group-title="{group}",Alpha {i}', f"{STREAM}?a={i}"]
    out += ["#EXTINF:-1,Group on its own line", "#EXTGRP:Own line", f"{STREAM}?grp=1",
            '#EXTINF:-1 group-title="Headers",Header after the link', f"{STREAM}?hdr=1|User-Agent=Fixture&Referer=https://example.invalid/"]
    return "\n".join(out) + "\n"


def list_b(base):
    out = [f'#EXTM3U x-tvg-url="{base}/guide-b.xml"']
    for i in range(1, 13):
        out += [f'#EXTINF:-1 tvg-id="b{i}" group-title="Bravo",Bravo {i}', f"{STREAM}?b={i}"]
    return "\n".join(out) + "\n"


def list_big(short):
    out = ["#EXTM3U"]
    for i in range(1, (10500 if short else 12000) + 1):
        out += [f'#EXTINF:-1 tvg-id="big{i}" group-title="Big {i % 40}",Big {i}', f"{STREAM}?big={i}"]
    return "\n".join(out) + "\n"


def guide(prefix, count, broken):
    now = datetime.now(timezone.utc).replace(minute=0, second=0, microsecond=0)
    stamp = lambda x: x.strftime("%Y%m%d%H%M%S +0000")
    out = ['<?xml version="1.0" encoding="UTF-8"?><tv>']
    for i in range(1, count + 1):
        out.append(f'<channel id="{prefix}{i}"><display-name>{prefix} {i}</display-name></channel>')
    for i in range(1, count + 1):
        for h in range(-3, 24):
            at = now + timedelta(hours=h)
            # Every third channel has no end times; the broken guide has a stray & and stops halfway.
            stop = "" if i % 3 == 0 else f' stop="{stamp(at + timedelta(hours=1))}"'
            title = f"Tom & Jerry {h}" if broken else f"Show {h}"
            out.append(f'<programme start="{stamp(at)}"{stop} channel="{prefix}{i}"><title>{title}</title><desc>About the show.</desc>'
                       f'<episode-num system="xmltv_ns">1.{h + 3}.</episode-num></programme>')
    text = "\n".join(out)
    return text[: int(len(text) * 0.9)] if broken else text + "</tv>"


class Handler(BaseHTTPRequestHandler):
    def send(self, body, kind="text/plain", code=200):
        data = body if isinstance(body, bytes) else body.encode()
        self.send_response(code); self.send_header("Content-Type", kind); self.send_header("Content-Length", str(len(data)))
        self.end_headers(); self.wfile.write(data)

    def portal(self, name, query):
        if state[name] == "down":
            return self.send("down", code=500)
        action = query.get("action", [""])[0]
        page = int(query.get("p", ["1"])[0])
        js = True
        if action == "handshake": js = {"token": f"{name}-token"}
        elif action == "get_profile": js = {"id": "1", "name": name}
        elif action == "get_genres": js = [{"id": "1", "title": f"{name} News"}, {"id": "2", "title": f"{name} Sport"}]
        elif action in ("get_all_channels", "get_ordered_list"):
            rows = [{"id": str(i), "name": f"{name} channel {i}", "number": str(i), "cmd": f"ffmpeg {STREAM}?{name}={i}", "tv_genre_id": str(1 + i % 2), "logo": ""}
                    for i in range(1, 41)]
            js = {"data": rows if page <= 1 else [], "total_items": 40, "max_page_items": 40}
        elif action == "create_link": js = {"cmd": query.get("cmd", [""])[0]}
        self.send(json.dumps({"js": js}), "application/json")

    def do_GET(self):
        url = urlparse(self.path); query = parse_qs(url.query); path = url.path
        hits[path] = hits.get(path, 0) + 1
        base = f"http://{self.headers.get('Host')}"
        for name in ("portal1", "portal2"):
            if path.startswith(f"/{name}/server/load.php"):
                return self.portal(name, query)
        if path == "/set":
            state.update({key: value[0] for key, value in query.items() if key in state})
        if path in ("/set", "/state"):
            return self.send(json.dumps({"state": state, "hits": hits}, indent=1), "application/json")
        lists = {"/a.m3u": "a", "/b.m3u": "b", "/big.m3u": "big"}
        if path in lists:
            mode = state[lists[path]]
            if mode == "down": return self.send("down", code=503)
            if mode == "html": return self.send("<!DOCTYPE html>\n<html>\n<body>\n<h1>Subscription expired</h1>\n<p>Please renew</p>\n</body>\n</html>", "text/html")
            text = {"a": lambda: list_a(base, mode == "short"), "b": lambda: list_b(base), "big": lambda: list_big(mode == "short")}[lists[path]]()
            return self.send(text, "audio/x-mpegurl")
        if path == "/a.m3u.gz": return self.send(gzip.compress(list_a(base, False).encode()), "application/gzip")
        if path == "/guide-a.xml": return self.send(guide("a", 50, False), "application/xml")
        if path == "/guide-b.xml": return self.send(guide("b", 12, True), "application/xml")
        self.send("not here", code=404)

    def log_message(self, form, *args):
        print(time.strftime("%H:%M:%S"), form % args, flush=True)


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
