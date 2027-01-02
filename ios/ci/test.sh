#!/bin/bash
# test.sh build | run <steps>: walks through the app on an iPhone and an iPad simulator. The pictures end up in the log (and the artifact).
cd "$(dirname "$0")/.."
if [ "$1" = build ]; then
  xcodebuild -project app/ARVIO.xcodeproj -scheme ARVIOUITests -sdk iphonesimulator -configuration Debug -destination "generic/platform=iOS Simulator" \
    -derivedDataPath build/dd ARCHS=arm64 ONLY_ACTIVE_ARCH=NO CODE_SIGNING_ALLOWED=NO build-for-testing > /tmp/bt.txt 2>&1 || { grep -E "error:" /tmp/bt.txt | sort -u | head -20; tail -20 /tmp/bt.txt | cut -c1-400; exit 1; }
  (cd build/dd/Build/Products && zip -qry ../../../out/walk.zip ./*.xctestrun Debug-iphonesimulator/*.app); ls -lh build/out
  exit 0
fi
# <steps>: one or more files of ci/steps, done one after the other; then phone or pad for one of the two.
OUT="$PWD/build/shots"; mkdir -p "$OUT" build/walk; STEPS="$PWD/build/steps.txt"; : > "$STEPS"
for s in ${2:-start}; do cat "ci/steps/$s.txt" >> "$STEPS" || exit 1; done
grep -q "127.0.0.1" "$STEPS" && bash ci/fixture.sh
unzip -q build/out/walk.zip -d build/walk; find build/walk -name "ARVIO*" -type f -perm +111 -exec codesign -s - -f {} \; 2>/dev/null
for A in build/walk/Debug-iphonesimulator/*.app; do codesign -s - -f --deep "$A" 2>&1 | tail -1; done
RUN=$(ls build/walk/*.xctestrun | head -1)
xcrun simctl list devices available | grep -E "iPhone|iPad" | head -30
PHONE=$(xcrun simctl list devices available | grep -E "iPhone 1[67] \(" | tail -1 | grep -oE "[0-9A-F-]{36}")
PAD=$(xcrun simctl list devices available | grep -E "iPad (Air|Pro) 11" | tail -1 | grep -oE "[0-9A-F-]{36}")
[ -n "$PHONE" ] || PHONE=$(xcrun simctl list devices available | grep iPhone | head -1 | grep -oE "[0-9A-F-]{36}")
[ -n "$PAD" ] || PAD=$(xcrun simctl list devices available | grep iPad | head -1 | grep -oE "[0-9A-F-]{36}")
for K in ${3:-phone pad}; do
  D=$PHONE; [ $K = pad ] && D=$PAD
  xcrun simctl bootstatus "$D" -b > /dev/null 2>&1
  xcrun simctl spawn "$D" log stream --level debug --style compact --predicate 'process == "ARVIO"' > "$OUT/$K.log" 2>/dev/null &
  L=$!
  TEST_RUNNER_ARVIO_OUT="$OUT/$K" TEST_RUNNER_ARVIO_STEPS="$STEPS" xcodebuild -xctestrun "$RUN" -destination "id=$D" test-without-building > "/tmp/$K.txt" 2>&1
  echo "== $K: $?"; grep -E "STEP|error:|[Cc]rash|Terminating|label: |value: " "/tmp/$K.txt" | grep -v "Attributes: " | sed -E 's/^(TREE )? +→?/  /; s/, 0x[0-9a-f]+//; s/\.0([,}])/\1/g' | awk '{ if (/StaticText/ && index(last, $NF) && length($NF) > 2) next; last = $0; print }' | cut -c1-200 | head -1500
  kill $L
  grep -E "ARVIO\[[0-9:a-f]+\] \((Foundation|ARVIO|ARVIO.debug.dylib)\)|fatal|Uncaught" "$OUT/$K.log" | tail -250 | cut -c1-500
  grep -a CAST /tmp/arvio-fixture/cast.txt 2>/dev/null | tail -40
  sleep 5; ls -tr ~/Library/Logs/DiagnosticReports/ARVIO* 2>/dev/null | head -12 | while read c; do echo "== crash $c"; python3 ci/crash.py "$c" | head -45; cp "$c" "$OUT/"; rm "$c"; done
  xcrun simctl shutdown "$D"
done
for f in "$OUT"/*/*.png; do
  sips -Z 1100 -s format jpeg -s formatOptions 60 "$f" --out /tmp/s.jpg > /dev/null 2>&1
  echo "PICTURE $(basename "$(dirname "$f")")-$(basename "$f" .png) $(base64 < /tmp/s.jpg | tr -d '\n')"
done
exit 0
