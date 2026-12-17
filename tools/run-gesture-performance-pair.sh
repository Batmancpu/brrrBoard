#!/usr/bin/env bash
set -euo pipefail

# This runs only on the fully synthetic Android 15 CI emulator after the real
# gesture matrix passed. It never uses or uninstalls the production package.
target=com.mangoloads.board.debug
runner="${target}.test/androidx.test.runner.AndroidJUnitRunner"
probe='helium314.keyboard.gesture.GestureDeviceTest#measureLiteralTapReadbackAndLayoutReady'
output="${RUNNER_TEMP:?}/gesture-evidence/performance-pair"
mkdir -p "$output"
candidate_apk=$(find app/build/outputs/apk/debug -name '*.apk' -print -quit)
baseline_apk=$(find gesture-baseline/app/build/outputs/apk/debug -name '*.apk' -print -quit)
test_apk=$(find app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)
test -f "$candidate_apk" && test -f "$baseline_apk" && test -f "$test_apk"
test "$(git -C gesture-baseline rev-parse HEAD)" = eb7ad33d7c8eaef14d2adcf20ff13f0899673acb

probe_app() {
    local kind="$1" apk="$2" output="$3" ime
    mkdir -p "$output"
    adb uninstall "$target" >/dev/null || true
    adb uninstall "$target.test" >/dev/null || true
    adb install -r "$apk"
    adb install -r "$test_apk"
    ime=$(adb shell ime list -a -s | tr -d '\r' | awk -v pkg="$target/" 'index($0,pkg)==1 { print }')
    [[ "$ime" == "$target/"* && "$ime" != *$'\n'* ]]
    adb shell ime enable "$ime"
    adb shell ime set "$ime"
    test "$(adb shell settings get secure default_input_method | tr -d '\r')" = "$ime"
    adb shell input keyevent KEYCODE_WAKEUP
    adb shell settings put secure show_ime_with_hard_keyboard 1
    adb shell am instrument -w -r -e class "$probe" "$runner" | tee "$output/$kind-instrumentation.txt"
    grep -Eq 'OK \(1 test\)' "$output/$kind-instrumentation.txt"
    ! grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|shortMsg=' "$output/$kind-instrumentation.txt"
    adb pull "/sdcard/Android/data/$target/files/gesture-evidence/gesture-performance.tsv" "$output/$kind.tsv"
    adb pull "/sdcard/Android/data/$target/files/gesture-evidence/gesture-framestats.txt" "$output/$kind-framestats.txt"
    adb pull "/sdcard/Android/data/$target/files/gesture-evidence/gesture-meminfo.txt" "$output/$kind-meminfo.txt"
    adb pull "/sdcard/Android/data/$target/files/gesture-evidence/gesture-runtime-budget.tsv" "$output/$kind-runtime-budget.tsv"
    grep -q 'warm_touch_up_to_ime_dispatch' "$output/$kind.tsv"
    grep -q 'warm_ime_dispatch_to_test_editor_event' "$output/$kind.tsv"
    grep -q 'warm_tap_process_art_allocated_bytes' "$output/$kind-runtime-budget.tsv"
    grep -q 'PROFILEDATA' "$output/$kind-framestats.txt"
    grep -q 'TOTAL PSS' "$output/$kind-meminfo.txt"
    test -s "$output/$kind.tsv"
}

# No screen recording overlaps these paired measurements.
probe_app baseline "$baseline_apk" "$output"
probe_app candidate "$candidate_apk" "$output"
# Reverse install order for a second pair on the same guest. The gesture video
# is already stopped. Keep each pair separate rather than hiding noisy tails.
probe_app candidate "$candidate_apk" "$output/reverse-order"
probe_app baseline "$baseline_apk" "$output/reverse-order"
printf '%s\n' 'Baseline: eb7ad33d7c8eaef14d2adcf20ff13f0899673acb' "Candidate: ${GITHUB_SHA:?}" >"$output/source.txt"
