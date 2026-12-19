#!/usr/bin/env bash
# Install missing emulator components once, before any guest is started.
set -euo pipefail
: "${ANDROID_HOME:?}"
packages=()
[[ -x "$ANDROID_HOME/platform-tools/adb" ]] || packages+=('platform-tools')
[[ -x "$ANDROID_HOME/emulator/emulator" ]] || packages+=('emulator')
[[ -f "$ANDROID_HOME/platforms/android-35/android.jar" ]] || packages+=('platforms;android-35')
[[ -f "$ANDROID_HOME/system-images/android-35/default/x86_64/system.img" ]] ||
  packages+=('system-images;android-35;default;x86_64')
if (( ${#packages[@]} )); then
  "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --install "${packages[@]}"
fi
