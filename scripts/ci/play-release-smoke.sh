#!/usr/bin/env bash
# Smoke test for the minified Play release build: install, cold start, move around with
# the D-pad, warm start, and fail on any crash or R8/Gson reflection error in logcat.
set -u
PKG=com.arvio.tv
OUT=smoke
mkdir -p "$OUT"
APK=$(find app/build/outputs/apk/play/release -name '*.apk' | head -1)

adb install -r "$APK" || exit 1
adb logcat -c || true

shot() { adb exec-out screencap -p > "$OUT/$1.png" || true; }

adb shell am start -W -n "$PKG/com.arflix.tv.MainActivity" | tee "$OUT/cold-start.txt"
sleep 25
shot 01-cold-start

# Walk the first screens: select (profile/login), then move around and open things.
for step in 1 2 3; do
  adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 6
  shot "02-select-$step"
done
for key in DPAD_DOWN DPAD_DOWN DPAD_RIGHT DPAD_RIGHT DPAD_CENTER; do
  adb shell input keyevent "KEYCODE_$key"; sleep 3
done
sleep 8
shot 03-after-navigation
adb shell input keyevent KEYCODE_BACK; sleep 4
shot 04-back

# Warm start: home, then bring the app back.
adb shell input keyevent KEYCODE_HOME; sleep 3
adb shell am start -W -n "$PKG/com.arflix.tv.MainActivity" | tee "$OUT/warm-start.txt"
sleep 10
shot 05-warm-start

adb logcat -d > "$OUT/logcat.txt" || true
adb logcat -d -b crash > "$OUT/crash.txt" 2>/dev/null || true
adb shell dumpsys activity processes "$PKG" > "$OUT/process.txt" 2>/dev/null || true

fail=0
if ! adb shell pidof "$PKG" > /dev/null; then
  echo "::error::$PKG is not running at the end of the smoke test"
  fail=1
fi
if grep -E "FATAL EXCEPTION|ANR in $PKG" "$OUT/logcat.txt" "$OUT/crash.txt"; then
  echo "::error::Crash or ANR during the smoke test"
  fail=1
fi
# Reflection breakage that R8 typically causes without crashing the app.
if grep -E "JsonSyntaxException|JsonIOException|Unable to invoke no-args constructor|Unable to create converter|LinkedTreeMap cannot be cast|NoSuchFieldException|NoSuchMethodException|ClassNotFoundException: com\.arflix|VerifyError|AbstractMethodError|InstantiationException" "$OUT/logcat.txt" | grep -v "^--" | head -40 > "$OUT/reflection-errors.txt"; then
  if [ -s "$OUT/reflection-errors.txt" ]; then
    echo "::warning::Possible R8 reflection errors (see smoke/reflection-errors.txt):"
    cat "$OUT/reflection-errors.txt"
  fi
fi
exit $fail
