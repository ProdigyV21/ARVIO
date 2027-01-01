#!/bin/bash
# app.sh <sdk> <framework folder> <configuration>: the Xcode part. Result in ios/build/out.
set -e
SDK=$1; BIN=$2; CONF=$3
cd "$(dirname "$0")/.."
mkdir -p build/out "shell/build/arvio/$SDK"
ditto "shell/build/bin/$BIN/ArvioApp.framework" "shell/build/arvio/$SDK/ArvioApp.framework"
grep -nE "@(protocol|interface) ArvioApp(Shell|Compat(Mpv|Tele|Onnx|Speech|Text|Voice|Sound|Heard|Frame|Film))" "shell/build/arvio/$SDK/ArvioApp.framework/Headers/ArvioApp.h" || true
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
  ditto "$APP" build/out/ARVIO.app
fi
