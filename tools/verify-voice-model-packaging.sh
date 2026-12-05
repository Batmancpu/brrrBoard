#!/usr/bin/env bash
# Fail closed: only the selected ASR pack or no ASR pack is allowed.
set -euo pipefail
if [[ "$#" -ne 2 || ! -s "$1" ]]; then
  echo 'Usage: verify-voice-model-packaging.sh <apk> <unbundled|fluid_pro>' >&2
  exit 2
fi
apk="$1"
mode="$2"
case "$mode" in
  fluid_pro)
    bash "$(dirname "$0")/verify-bundled-fluid-pro-voice-model.sh" "$apk"
    ;;
  unbundled)
    entries="$(unzip -Z1 "$apk")"
    if grep -Eq '^assets/voice-model/' <<< "$entries" ||
       grep -E '^assets/.*\.onnx$' <<< "$entries" |
           grep -Fvx -e 'assets/voice/gtcrn_simple.onnx' -e 'assets/voice/silero_vad_v6_2_3.onnx' -e 'assets/voice/smart-turn-v3.2-cpu.onnx' >/dev/null; then
      echo 'Refusing lightweight APK: speech model weights are embedded.' >&2
      exit 1
    fi
    echo "Verified no English ASR model weights in $(basename "$apk")."
    ;;
  *) echo "Unsupported packaging mode: $mode" >&2; exit 2 ;;
esac

while IFS= read -r entry; do
  [[ "$entry" == assets/voice-model/* || "$entry" == assets/*.onnx ]] || continue
  case "$entry" in
    assets/voice/gtcrn_simple.onnx|assets/voice/silero_vad_v6_2_3.onnx|assets/voice/smart-turn-v3.2-cpu.onnx) ;;
    assets/voice-model/fluid-speech-pro-int8/encoder.onnx|\
    assets/voice-model/fluid-speech-pro-int8/decoder.onnx|\
    assets/voice-model/fluid-speech-pro-int8/joiner.onnx|\
    assets/voice-model/fluid-speech-pro-int8/tokens.txt)
      [[ "$mode" == fluid_pro ]] || exit 1
      ;;
    *) echo "Unapproved model weight/asset in $mode package: $entry" >&2; exit 1 ;;
  esac
done < <(unzip -Z1 "$apk")
