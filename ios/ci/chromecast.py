# chromecast.py [port]: answers like a Chromecast on the network, and says what it was asked to play.
import json, os, socket, ssl, struct, subprocess, sys, threading, time
PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8009
D = "/tmp/arvio-fixture"; os.makedirs(D, exist_ok=True)
if not os.path.exists(f"{D}/cast.pem"):
    subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-keyout", f"{D}/cast.key", "-out", f"{D}/cast.crt", "-days", "2", "-subj", "/CN=cast"], check=True, capture_output=True)
    open(f"{D}/cast.pem", "w").write(open(f"{D}/cast.key").read() + open(f"{D}/cast.crt").read())
try: subprocess.Popen(["dns-sd", "-R", "Living Room", "_googlecast._tcp", "local", str(PORT), "id=0123456789abcdef", "fn=Living Room TV", "md=Chromecast", "ca=4101", "ve=05"])
except FileNotFoundError: print("no dns-sd here")
NS = "urn:x-cast:com.google.cast."
def varint(n):
    b = b""
    while n > 127: b += bytes([n & 127 | 128]); n >>= 7
    return b + bytes([n])
def text(f, s): s = s.encode(); return varint(f << 3 | 2) + varint(len(s)) + s
def parse(b):
    i = 0; o = {}
    def v():
        nonlocal i; r = s = 0
        while True:
            x = b[i]; i += 1; r |= (x & 127) << s; s += 7
            if x < 128: return r
    while i < len(b):
        k = v()
        if k & 7 == 2: n = v(); o[k >> 3] = b[i:i + n].decode(); i += n
        else: o[k >> 3] = v()
    return o
def serve(c):
    app = None; media = None; at = 0.0; since = time.time(); state = "IDLE"
    def send(src, dst, ns, m):
        b = b"\x08\x00" + text(2, src) + text(3, dst) + text(4, ns) + b"\x28\x00" + text(6, json.dumps(m)); c.sendall(struct.pack(">I", len(b)) + b)
    def need(n):
        b = b""
        while len(b) < n:
            x = c.recv(n - len(b))
            if not x: raise EOFError
            b += x
        return b
    now = lambda: at + (time.time() - since if state == "PLAYING" else 0)
    try:
        while True:
            m = parse(need(struct.unpack(">I", need(4))[0])); ns = m[4]; j = json.loads(m[6]); t = j.get("type"); r = j.get("requestId", 0)
            if t not in ("PING", "GET_STATUS"): print("CAST", t, json.dumps(j)[:400], flush=True)
            if t == "PING": send("receiver-0", m[2], ns, {"type": "PONG"}); continue
            if ns == NS + "receiver":
                if t == "LAUNCH": app = [{"appId": j["appId"], "displayName": "Default Media Receiver", "sessionId": "s1", "transportId": "web-1", "namespaces": [{"name": NS + "media"}]}]
                if t == "STOP": app = None
                send("receiver-0", m[2], ns, {"type": "RECEIVER_STATUS", "requestId": r, "status": {"applications": app or [], "volume": {"level": 1, "muted": False}}})
            elif ns == NS + "media":
                if t == "LOAD": media = dict(j["media"], duration=600.0); at = j.get("currentTime", 0); state = "PLAYING"
                elif t == "PAUSE": at = now(); state = "PAUSED"
                elif t == "PLAY": state = "PLAYING"
                elif t == "SEEK": at = j["currentTime"]
                elif t == "STOP": state = "IDLE"
                if t != "GET_STATUS": since = time.time()
                send("web-1", m[2], ns, {"type": "MEDIA_STATUS", "requestId": r, "status": [{"mediaSessionId": 1, "playerState": state, "currentTime": now(), "playbackRate": 1, "supportedMediaCommands": 15, "media": media}] if media else []})
    except (EOFError, OSError): print("CAST closed", flush=True)
x = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); x.load_cert_chain(f"{D}/cast.pem")
s = socket.create_server(("0.0.0.0", PORT)); print("CAST ready", flush=True)
while True:
    c, _ = s.accept()
    try: c = x.wrap_socket(c, server_side=True)
    except (ssl.SSLError, OSError) as e: print("CAST tls", e, flush=True); continue
    threading.Thread(target=serve, args=(c,), daemon=True).start()
