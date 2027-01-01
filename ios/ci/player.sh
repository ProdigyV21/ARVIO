#!/bin/bash
# player.sh: builds mpv and FFmpeg (LGPL) with the sound filters ARVIO needs, into ios/app/Libs/MPVKit.
# The ready-made build of MPVKit leaves out the filters for night mode, louder sound and dubbing.
set -e
cd "$(dirname "$0")/.."
VERSION=1.1.1
OUT="$PWD/app/Libs/MPVKit"
W=build/player; rm -rf "$W" "$OUT"; mkdir -p build app/Libs
git clone -q --depth 1 --branch "$VERSION" https://github.com/mpvkit/MPVKit.git "$W"
brew install -q autoconf automake libtool ninja nasm pkg-config > /dev/null 2>&1 || true
command -v meson > /dev/null || brew install -q meson > /dev/null
cd "$W"
F=Sources/BuildScripts/XCFrameworkBuild/main.swift
ADD=""; for f in asplit split acompressor alimiter dynaudnorm loudnorm stereotools channelsplit join bass treble lowshelf highshelf highpass lowpass afade concat; do ADD="$ADD\"--enable-filter=$f\", "; done
grep -q '"--enable-filter=aformat", ' $F
sed -i '' "s/\"--enable-filter=aformat\", /\"--enable-filter=aformat\", $ADD/" $F
make build platform=ios,isimulator > /tmp/player.txt 2>&1 || { tail -60 /tmp/player.txt | cut -c1-400; find dist -name "*.log" -maxdepth 2 | while read l; do echo "== $l"; tail -15 "$l" | cut -c1-300; done; exit 1; }
ls dist/release dist/release/xcframework
mkdir -p "$OUT/Libs"; cp -R Sources "$OUT/"; rm -rf "$OUT/Sources/BuildScripts"; cp LICENSE "$OUT/" 2>/dev/null || true
for n in Libmpv Libavcodec Libavdevice Libavfilter Libavformat Libavutil Libswresample Libswscale; do ditto "dist/release/xcframework/$n.xcframework" "$OUT/Libs/$n.xcframework"; done
python3 - "$OUT/Package.swift" <<'P'
import re, sys
s = open("Package.swift").read()
for n in "Libmpv Libavcodec Libavdevice Libavfilter Libavformat Libavutil Libswresample Libswscale".split():
    s, k = re.subn(r'\.binaryTarget\(\s*name: "%s",\s*url: "[^"]*",\s*checksum: "[^"]*"\s*\)' % n, '.binaryTarget(name: "%s", path: "Libs/%s.xcframework")' % (n, n), s)
    assert k == 1, n
open(sys.argv[1], "w").write(s)
P
du -sh "$OUT"; cd ../..; rm -rf "$W"
