#!/usr/bin/env bash
set -euo pipefail
out="${RUNNER_TEMP:-/tmp}/gesture-evidence"
mkdir -p "$out"
app=$(find app/build/outputs/apk/debug -name '*.apk' -print -quit)
test_apk=$(find app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)
test -f "$app" && test -f "$test_apk"
adb install -r "$app"
adb install -r "$test_apk"
fixture="com.mangoloads.board.debug.test/helium314.keyboard.gesture.GestureFixtureActivity"
resolved=$(adb shell cmd package resolve-activity --brief -n "$fixture" | tr -d '\r')
if ! grep -Fxq "$fixture" <<<"$resolved"; then
    echo "The test-only synthetic editor Activity did not resolve: $resolved" >&2
    exit 1
fi
# Newly installed IMEs are not enabled yet. Query the installed catalogue,
# require exactly one debug component, then verify the selected service.
mapfile -t installed < <(adb shell ime list -a -s | tr -d '\r')
board_imes=()
for component in "${installed[@]}"; do
    [[ "$component" == com.mangoloads.board.debug/* ]] && board_imes+=("$component")
done
if (( ${#board_imes[@]} != 1 )); then
    echo "Expected one installed brrBoard debug IME; found ${#board_imes[@]}" >&2
    exit 1
fi
ime="${board_imes[0]}"
adb shell ime enable "$ime"
adb shell ime set "$ime"
test "$(adb shell settings get secure default_input_method | tr -d '\r')" = "$ime"
adb shell settings put secure show_ime_with_hard_keyboard 1
runner=com.mangoloads.board.debug.test/androidx.test.runner.AndroidJUnitRunner
suite=helium314.keyboard.gesture.GestureDeviceTest
glide="$suite#ordinaryLetterGlideStillUsesDecoderAndTrailRouting"
adb shell screenrecord --time-limit 180 /sdcard/gesture-motion.mp4 >/dev/null 2>&1 &
rec=$!
adb logcat -c
set +e
adb shell am instrument -w -r -e notAnnotation androidx.test.filters.LargeTest -e notClass "$glide" -e class "$suite" "$runner" | tee "$out/instrumentation.txt"
result=${PIPESTATUS[0]}
adb logcat -d -s 'GestureFixture:I' '*:S' >"$out/synthetic-editor-trace.txt"
cat "$out/synthetic-editor-trace.txt"
adb logcat -b crash -d >"$out/functional-android-crash.txt"
adb shell pkill -INT screenrecord >/dev/null 2>&1
wait "$rec"
adb pull /sdcard/gesture-motion.mp4 "$out/gesture-motion.mp4"

# A real app crash in the glide probe must still fail the mandatory suite, but it must
# not prevent the other assertions from running or hide the Android crash receipt.
adb shell am force-stop com.mangoloads.board.debug.test
adb logcat -b main -b crash -c
adb shell screenrecord --time-limit 60 /sdcard/gesture-glide-motion.mp4 >/dev/null 2>&1 &
glide_rec=$!
adb shell am instrument -w -r -e class "$glide" "$runner" | tee "$out/glide-instrumentation.txt"
glide_result=${PIPESTATUS[0]}
adb logcat -d -s 'GestureFixture:I' '*:S' >"$out/glide-trace.txt"
adb logcat -b crash -d >"$out/glide-android-crash.txt"
cat "$out/glide-trace.txt"
adb logcat -d -s 'FutoSwipeRuntime:E' '*:S' | grep -Eo '[A-Za-z0-9.]+(Exception|Error)|FutoSwipeRuntime.kt:[0-9]+' | head -20 >"$out/decoder-errors.txt"
cat "$out/decoder-errors.txt"
adb shell pkill -INT screenrecord >/dev/null 2>&1
wait "$glide_rec"
adb pull /sdcard/gesture-glide-motion.mp4 "$out/gesture-glide-motion.mp4"
adb pull /sdcard/Android/data/com.mangoloads.board.debug/files/gesture-evidence "$out/"
set -e
test "$result" = 0 && test "$glide_result" = 0
# adb instrument can return 0 even when tests fail. Require every actual case.
grep -Eq 'OK \(20 tests\)' "$out/instrumentation.txt"
grep -Eq 'OK \(1 test\)' "$out/glide-instrumentation.txt"
! grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|shortMsg=' "$out/instrumentation.txt" "$out/glide-instrumentation.txt"
for f in landscape-cancel shift-cancel symbol-cancel alphabet-cancel delete-progress delete-restored modifier-single-commit stationary-numpad delete-unicode-restored top-row-preview-visible popup-highlight-before-cancel popup-after-cancel popup-fresh-tap-before-release popup-fresh-tap-after-release browser-contenteditable browser-shift-cancel rapid-taps-and-functional-drag ordinary-word-glide ordinary-word-glide-hidden; do test -s "$out/gesture-evidence/$f.png"; done
test -s "$out/gesture-motion.mp4"
test -s "$out/gesture-glide-motion.mp4"
