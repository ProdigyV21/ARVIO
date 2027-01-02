#!/usr/bin/env python3
"""source.py <ARVIO.ipa> <tag> <file name in the release>: writes ios/source.json, the address SideStore and AltStore
install ARVIO from and look for updates at. Run it once the IPA is in the GitHub release, and commit the result."""
import json, plistlib, sys, time, zipfile
from pathlib import Path

ipa, tag, name = Path(sys.argv[1]), sys.argv[2], sys.argv[3]
REPO = "ProdigyV21/ARVIO"
with zipfile.ZipFile(ipa) as z:
    info = plistlib.loads(z.read(next(n for n in z.namelist() if n.count("/") == 2 and n.endswith(".app/Info.plist"))))
icon = f"https://raw.githubusercontent.com/{REPO}/main/ios/app/Resources/Assets.xcassets/AppIcon.appiconset/icon.png"
version = {"version": info["CFBundleShortVersionString"], "buildVersion": info["CFBundleVersion"], "date": time.strftime("%Y-%m-%d"),
           "localizedDescription": f"See https://github.com/{REPO}/releases/tag/{tag}",
           "downloadURL": f"https://github.com/{REPO}/releases/download/{tag}/{name}", "size": ipa.stat().st_size, "minOSVersion": info["MinimumOSVersion"]}
out = Path(__file__).resolve().parent.parent / "source.json"
old = json.loads(out.read_text())["apps"][0]["versions"] if out.exists() else []
app = {"name": "ARVIO", "bundleIdentifier": info["CFBundleIdentifier"], "developerName": "ARVIO", "subtitle": "Films, series, live TV and music from your own sources",
       "localizedDescription": "A player for your own sources: add-ons, playlists and home servers. ARVIO comes without channels, films or series.",
       "iconURL": icon, "tintColor": "#08090A", "versions": [version] + [v for v in old if v["version"] != version["version"]][:9],
       "appPermissions": {"entitlements": [], "privacy": {k: v for k, v in sorted(info.items()) if k.startswith("NS") and k.endswith("UsageDescription")}}}
out.write_text(json.dumps({"name": "ARVIO", "identifier": "com.arvio.source", "website": "https://arvio.tv", "iconURL": icon, "apps": [app], "news": []}, indent=2, ensure_ascii=False) + "\n")
print(out)
