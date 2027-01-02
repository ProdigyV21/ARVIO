#!/bin/bash
# app.sh <sdk> <framework folder> <configuration>: the Xcode part. Result in ios/build/out.
set -e
SDK=$1; BIN=$2; CONF=$3
cd "$(dirname "$0")/.."
mkdir -p build/out "shell/build/arvio/$SDK"
ditto "shell/build/bin/$BIN/ArvioApp.framework" "shell/build/arvio/$SDK/ArvioApp.framework"
grep -nE "@(protocol|interface) ArvioApp(Shell|Compat(Mpv|Tele|Onnx|Speech|Text|Voice|Sound|Heard|Frame|Film))" "shell/build/arvio/$SDK/ArvioApp.framework/Headers/ArvioApp.h" || true
# Speech recognition and ONNX Runtime, the same version as in the Android app.
V=$(sed -nE 's/^val sherpaOnnxVersion = "([^"]+)".*/\1/p' ../app/build.gradle.kts)
if [ ! -d app/Libs/sherpa-onnx.xcframework ]; then
  mkdir -p app/Libs build/sherpa
  curl -fsSL -o build/sherpa/s.zip "https://github.com/k2-fsa/sherpa-onnx/releases/download/xcframework/sherpa-onnx-v$V-ios-static.xcframework.zip"
  # Its own Package.swift says which ONNX Runtime belongs to it.
  O=$(curl -fsSL "https://raw.githubusercontent.com/k2-fsa/sherpa-onnx/v$V/Package.swift" | sed -nE 's/.*onnxruntime-libs", exact: "([^"]+)".*/\1/p')
  curl -fsSL -o build/sherpa/o.zip "https://github.com/csukuangfj/onnxruntime-libs/releases/download/v$O/onnxruntime-ios-static-xcframework-$O.xcframework.zip"
  (cd app/Libs && unzip -qo ../../build/sherpa/s.zip && unzip -qo ../../build/sherpa/o.zip)
fi
find app/Libs -name "*.h" | head -20
[ -f "app/Libs/polyg2p/$SDK/libpolyg2p_ios.a" ] || bash ci/words.sh
# The GPL build of the player is not used; its names would only be in the way.
python3 - app/Libs/MPVKit/Package.swift <<'P'
import re, sys
s = open(sys.argv[1]).read()
def cut(s, kind, name):
    for m in re.finditer(r"[ \t]*\.%s\(" % kind, s):
        d, i = 1, m.end()
        while d:
            d += {"(": 1, ")": -1}.get(s[i], 0); i += 1
        if re.search(r'^\s*name: "%s"' % re.escape(name), s[m.end():i]):
            return s[:m.start()] + s[i:].lstrip(",").lstrip("\n")
    return None
for kind in ("library", "target", "binaryTarget"):
    for name in re.findall(r'name: "([^"]*-GPL)"', s) + ["Libsmbclient", "Libluajit"]:
        s = cut(s, kind, name) or s
s = re.sub(r'\s*\.target\(name: "Libluajit"[^\n]*', "", s)
open(sys.argv[1], "w").write(s)
P
command -v xcodegen > /dev/null || brew install -q xcodegen
export ARVIO_VERSION=$(sed -nE 's/^ *versionName = "([^"]+)".*/\1/p' ../app/build.gradle.kts | head -1)
export ARVIO_BUILD=$(sed -nE 's/^ *versionCode = ([0-9]+).*/\1/p' ../app/build.gradle.kts | head -1)
cd app && xcodegen -q && cd ..
set +e
xcodebuild -project app/ARVIO.xcodeproj -scheme ARVIO -sdk "$SDK" -configuration "$CONF" -destination "generic/platform=$([ "$SDK" = iphoneos ] && echo iOS || echo 'iOS Simulator')" \
  -derivedDataPath build/dd ARCHS=arm64 ONLY_ACTIVE_ARCH=NO CODE_SIGNING_ALLOWED=NO build > /tmp/xc.txt 2>&1
R=$?
grep -E "error:|warning: .*(MPV|Arvio)|Undefined|ld: |BUILD|Resolved|@ [0-9]" /tmp/xc.txt | sort -u | cut -c1-500 | head -150
grep -A25 "Undefined symbols" /tmp/xc.txt | cut -c1-300 | head -60
[ $R = 0 ] || { tail -40 /tmp/xc.txt | cut -c1-600; find build/dd/SourcePackages -name "module.modulemap" | head -20 | while read f; do echo "== $f"; head -8 "$f"; done; exit $R; }
APP="build/dd/Build/Products/$CONF-$SDK/ARVIO.app"
du -sh "$APP"
if [ "$SDK" = iphoneos ]; then
  rm -rf build/ipa && mkdir -p build/ipa/Payload && ditto "$APP" build/ipa/Payload/ARVIO.app
  (cd build/ipa && zip -qry ../out/ARVIO.ipa Payload); ls -l build/out
else
  true
fi
