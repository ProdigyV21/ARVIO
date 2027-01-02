"""Add-on that offers every .mkv/.mp4 next to this script as a source for any film.

    python addon.py [port]      (default 8850)

Add-on for the emulator: http://127.0.0.1:8850/manifest.json. requests.log shows every request.
"""
import http.server, json, os, re, sys, time
from urllib.parse import quote, unquote, urlparse

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8850
HERE = os.path.dirname(os.path.abspath(__file__))
LOG = open(os.path.join(HERE, "requests.log"), "a", buffering=1, encoding="utf-8")


def films():
    return sorted(f for f in os.listdir(HERE) if f.lower().endswith((".mkv", ".mp4")))


class H(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *_): pass

    def answer(self, code, headers, body=b""):
        self.send_response(code)
        for k, v in headers.items(): self.send_header(k, v)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        if self.command != "HEAD": self.wfile.write(body)

    def js(self, obj):
        self.answer(200, {"Content-Type": "application/json", "Access-Control-Allow-Origin": "*"}, json.dumps(obj).encode())

    def do_HEAD(self): self.do_GET()

    def do_GET(self):
        path = unquote(urlparse(self.path).path)
        LOG.write(f"{time.strftime('%H:%M:%S')} {self.command} {path} {self.headers.get('Range') or ''}\n")
        host = f"{os.environ['LAN']}:{PORT}" if os.environ.get("LAN") else self.headers.get("Host", f"127.0.0.1:{PORT}")
        if path == "/manifest.json":
            return self.js({"id": "test.films", "version": "1.0.0", "name": "Test films", "description": "Test",
                            "resources": ["stream"], "types": ["movie", "series"], "catalogs": [], "idPrefixes": ["tt", "tmdb"]})
        if path.startswith("/stream/"):
            return self.js({"streams": [{"name": f, "title": f"{f}\n720p", "url": f"http://{host}/file/{quote(f)}"} for f in films()]})
        name = path[6:] if path.startswith("/file/") else ""
        if name not in films(): return self.answer(404, {})
        file = os.path.join(HERE, name)
        size = os.path.getsize(file)
        asked = re.match(r"bytes=(\d+)-(\d*)", self.headers.get("Range") or "")
        start = int(asked[1]) if asked else 0
        end = min(int(asked[2]), size - 1) if asked and asked[2] else size - 1
        if start >= size: return self.answer(416, {"Content-Range": f"bytes */{size}"})
        self.send_response(206 if asked else 200)
        if asked: self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
        self.send_header("Content-Type", "video/mp4" if name.lower().endswith(".mp4") else "video/x-matroska")
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(end - start + 1))
        self.end_headers()
        if self.command == "HEAD": return
        try:
            with open(file, "rb") as source:
                source.seek(start)
                left = end - start + 1
                while left > 0:
                    data = source.read(min(262144, left))
                    if not data: break
                    self.wfile.write(data)
                    left -= len(data)
        except OSError:
            self.close_connection = True


http.server.ThreadingHTTPServer(("0.0.0.0", PORT), H).serve_forever()
