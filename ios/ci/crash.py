"""Prints the useful part of an .ips crash report."""
import json, sys
t = open(sys.argv[1], errors="replace").read().split("\n", 1)[1]
d = json.loads(t)
print(d.get("exception"), d.get("termination"), json.dumps(d.get("asi"))[:3000])
im = d.get("usedImages", [])
for th in d.get("threads", []):
    if th.get("triggered"):
        print("thread", th.get("name") or th.get("queue"))
        for f in th["frames"][:45]:
            print("  ", im[f["imageIndex"]].get("name"), f.get("symbol", hex(f["imageOffset"])), f.get("symbolLocation", ""), f.get("sourceFile", ""), f.get("sourceLine", ""))
for f in (d.get("lastExceptionBacktrace") or [])[:30]:
    print("  ex", im[f["imageIndex"]].get("name"), f.get("symbol", hex(f["imageOffset"])))
