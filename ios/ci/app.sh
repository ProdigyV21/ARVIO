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
  curl -fsSL "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$V/sherpa-onnx-v$V-ios.tar.bz2" | tar xj -C build/sherpa
  find build/sherpa -maxdepth 4 | head -40
  ditto "$(find build/sherpa -name sherpa-onnx.xcframework | head -1)" app/Libs/sherpa-onnx.xcframework
  ditto "$(find build/sherpa -name onnxruntime.xcframework | head -1)" app/Libs/onnxruntime.xcframework
fi
find app/Libs -name "*.h" | head -20
[ -f "app/Libs/polyg2p/$SDK/libpolyg2p_ios.a" ] || bash ci/words.sh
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
