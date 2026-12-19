#!/usr/bin/env bash
set -euo pipefail

suite="${1:?functional or performance}"
[[ "$suite" == functional || "$suite" == performance ]]

# The hosted runner owns this fresh AVD. Do not use an existing emulator or phone.
: "${RUNNER_TEMP:?Requires a fresh GitHub Actions runner}"
: "${ANDROID_HOME:?Android SDK not installed on runner}"
out="$RUNNER_TEMP/gesture-evidence"
mkdir -p "$out"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
packages=()
[[ -x "$ANDROID_HOME/platform-tools/adb" ]] || packages+=('platform-tools')
[[ -x "$ANDROID_HOME/emulator/emulator" ]] || packages+=('emulator')
[[ -f "$ANDROID_HOME/platforms/android-35/android.jar" ]] || packages+=('platforms;android-35')
[[ -f "$ANDROID_HOME/system-images/android-35/default/x86_64/system.img" ]] ||
  packages+=('system-images;android-35;default;x86_64')
if (( ${#packages[@]} )); then sdkmanager --install "${packages[@]}"; fi
[[ -r /dev/kvm && -w /dev/kvm ]] || { echo 'KVM unavailable' >&2; exit 1; }
export ANDROID_SERIAL=emulator-5554
if adb devices | grep -Eq '^emulator-5554[[:space:]]'; then
    echo "Refusing to reuse an existing emulator-5554" >&2
    exit 1
fi
export ANDROID_AVD_HOME="$RUNNER_TEMP/brrboard-gesture-avd"
mkdir -p "$ANDROID_AVD_HOME"
name=brrboard_gesture_api35
printf 'no\n' | avdmanager create avd --name "$name" --package 'system-images;android-35;default;x86_64' --device pixel_6
emulator -avd "$name" -port 5554 -no-window -gpu swiftshader_indirect -no-snapshot -noaudio \
    >"$out/emulator-boot.txt" 2>&1 &
emulator_pid=$!
cleanup() {
    kill "$emulator_pid" 2>/dev/null || true
    wait "$emulator_pid" 2>/dev/null || true
}
trap cleanup EXIT

# Let HOME finish drawing before injecting any input. Never send KEYCODE_MENU at boot.
python3 tools/wait_for_gesture_ui.py
adb shell dumpsys webviewupdate > "$out/emulator-webview.txt"

if [[ "$suite" == functional ]]; then
    gestures=0
    brain=0
    bash tools/run-gesture-emulator.sh || gestures=$?
    bash tools/run-brain-emulator.sh || brain=$?
    printf 'gesture status=%s; brain status=%s\n' "$gestures" "$brain"
    test "$brain" = 0
    test "$gestures" = 0
else
    # This guest is reserved for the paired measurements. No screen recording
    # or concurrent functional instrumentation may run on it.
    bash tools/run-gesture-performance-pair.sh
fi
