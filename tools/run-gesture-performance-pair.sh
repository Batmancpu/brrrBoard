#!/usr/bin/env bash
set -euo pipefail

# This runs only on the fully synthetic Android 15 CI emulator after the real
# gesture matrix passed. It never uses or uninstalls the production package.
target=com.mangoloads.board.debug
runner="${target}.test/androidx.test.runner.AndroidJUnitRunner"
probe='helium314.keyboard.gesture.GestureDeviceTest#measureLiteralTapReadbackAndLayoutReady'
output="${RUNNER_TEMP:?}/gesture-evidence/performance-pair"
mkdir -p "$output"
if [[ -n "${BRR_PERF_INPUTS_DIR:-}" ]]; then
    candidate_apk="$BRR_PERF_INPUTS_DIR/candidate.apk"
    baseline_apk="$BRR_PERF_INPUTS_DIR/baseline.apk"
    test_apk="$BRR_PERF_INPUTS_DIR/test.apk"
    test -f "$candidate_apk" && test -f "$baseline_apk" && test -f "$test_apk"
    test "$(cat "$BRR_PERF_INPUTS_DIR/baseline.rev")" = 245048fbe42aafd8e3fc71b74e9f6fd80bf20521
else
    candidate_apk=$(find app/build/outputs/apk/debug -name '*.apk' -print -quit)
    baseline_apk=$(find gesture-baseline/app/build/outputs/apk/debug -name '*.apk' -print -quit)
    test_apk=$(find app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)
    test -f "$candidate_apk" && test -f "$baseline_apk" && test -f "$test_apk"
    test "$(git -C gesture-baseline rev-parse HEAD)" = 245048fbe42aafd8e3fc71b74e9f6fd80bf20521
fi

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

# Alternate order across five pairs. Every run includes 400 warm letters,
# matching deletes, and real editor readback. Keep all runs and tails.
pair="${1:?pair number}"
[[ "$pair" =~ ^[1-5]$ ]]

    if (( pair % 2 == 1 )); then
        probe_app baseline "$baseline_apk" "$output/pair-$pair"
        probe_app candidate "$candidate_apk" "$output/pair-$pair"
    else
        probe_app candidate "$candidate_apk" "$output/pair-$pair"
        probe_app baseline "$baseline_apk" "$output/pair-$pair"
    fi

printf '%s\n' 'Baseline: 245048fbe42aafd8e3fc71b74e9f6fd80bf20521' "Candidate: ${GITHUB_SHA:?}" >"$output/source.txt"
