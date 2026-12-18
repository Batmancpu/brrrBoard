#!/usr/bin/env bash
set -euo pipefail
runner=com.mangoloads.board.debug.test/androidx.test.runner.AndroidJUnitRunner
suite=helium314.keyboard.latin.inputlogic.BrainEditorDeviceTest
out="${RUNNER_TEMP:?}/brain-editor-result.txt"
trap 'rm -f "$out"' EXIT
app=$(find app/build/outputs/apk/debug -name '*.apk' -print -quit)
test_apk=$(find app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)
test -f "$app" && test -f "$test_apk"
adb install -r "$app"
adb install -r "$test_apk"
mapfile -t board_imes < <(adb shell ime list -a -s | tr -d '\r' | grep '^com.mangoloads.board.debug/' || true)
test "${#board_imes[@]}" = 1
adb shell ime enable "${board_imes[0]}"
adb shell ime set "${board_imes[0]}"
test "$(adb shell settings get secure default_input_method | tr -d '\r')" = "${board_imes[0]}"
adb shell am force-stop com.mangoloads.board.debug.test
adb shell am instrument -w -r -e class "$suite" "$runner" > "$out"
if ! grep -Eq '^OK [(]3 tests[)]' "$out" || grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|shortMsg=|Process crashed' "$out"; then
    echo "Synthetic Brain editor suite failed" >&2
    grep -E '^(INSTRUMENTATION_STATUS_CODE: -[12]|FAILURES!!!|Tests run:|INSTRUMENTATION_FAILED)' "$out" || true
    exit 1
fi
echo "Synthetic Brain editor suite passed 3 tests"
