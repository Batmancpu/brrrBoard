#!/usr/bin/env bash
set -euo pipefail
out="${RUNNER_TEMP:-/tmp}/gesture-evidence"
mkdir -p "$out"
app=$(find app/build/outputs/apk/debug -name '*.apk' -print -quit)
test_apk=$(find app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)
test -f "$app" && test -f "$test_apk"
adb install -r "$app"
adb install -r "$test_apk"
ime=$(adb shell ime list -s | tr -d '\r' | grep '^com.mangoloads.board.debug/' | head -1)
test -n "$ime"
adb shell ime enable "$ime"
adb shell ime set "$ime"
adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell screenrecord --time-limit 120 /sdcard/gesture-motion.mp4 >/dev/null 2>&1 &
rec=$!
set +e
adb shell am instrument -w -r -e class helium314.keyboard.gesture.GestureDeviceTest com.mangoloads.board.debug.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/instrumentation.txt"
result=${PIPESTATUS[0]}
adb shell pkill -INT screenrecord >/dev/null 2>&1
wait "$rec"
adb pull /sdcard/gesture-motion.mp4 "$out/gesture-motion.mp4"
adb pull /sdcard/Android/data/com.mangoloads.board.debug/files/gesture-evidence "$out/"
set -e
test "$result" = 0
# adb instrument can return 0 even if tests fail. Require both actual passing methods.
grep -Eq 'OK \(2 tests\)' "$out/instrumentation.txt"
! grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|shortMsg=' "$out/instrumentation.txt"
for f in shift-cancel symbol-cancel alphabet-cancel delete-progress delete-restored; do test -s "$out/gesture-evidence/$f.png"; done
test -s "$out/gesture-motion.mp4"
