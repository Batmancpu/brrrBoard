#!/usr/bin/env bash
# Synthetic private data only, on the dedicated functional emulator.
set -euo pipefail
test "${ANDROID_SERIAL:?}" = emulator-5554
previous="${RUNNER_TEMP:?}/brr-upgrade/previous.apk"
candidate=$(find app/build/outputs/apk/debug -name '*.apk' -print -quit)
test_apk=$(find app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)
runner=com.mangoloads.board.debug.test/androidx.test.runner.AndroidJUnitRunner
suite=helium314.keyboard.latin.database.UpgradeDeviceTest
test -f "$previous" && test -f "$candidate" && test -f "$test_apk"
# The preceding functional tests ran version 2. Remove only the test app from
# this owned guest so the upgrade begins with version 1.
adb uninstall com.mangoloads.board.debug
adb install "$previous"
adb install -r "$test_apk"
run_probe() {
  local result
  result=$(adb shell am instrument -w -r -e class "$suite#$1" "$runner" | tr -d '\r')
  if ! grep -Eq '^OK [(]1 test[)]' <<< "$result" || grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|shortMsg=' <<< "$result"; then
    echo "Synthetic upgrade probe failed: $1" >&2
    printf "%s\n" "$result" >&2
    adb logcat -d -s FutoStageSmoke:W >&2 || true
    exit 1
  fi
}
version() {
  adb shell dumpsys package com.mangoloads.board.debug | tr -d '\r' | sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' | head -1
}
test "$(version)" = 1
run_probe seed
adb shell am force-stop com.mangoloads.board.debug
adb install -r "$candidate"
test "$(version)" = 2
run_probe verify
# Same-version repair must also preserve the encrypted row and preferences.
adb shell am force-stop com.mangoloads.board.debug
adb install -r "$candidate"
run_probe verify
run_probe modelSmoke
echo "Synthetic signed-debug upgrade and same-version repair preserved data"
