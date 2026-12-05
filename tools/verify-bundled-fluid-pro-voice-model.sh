#!/usr/bin/env bash
# Verify the exactly pinned optional Fluid Pro pack and its attribution inside an APK.
set -euo pipefail
if [[ "$#" -ne 1 || ! -s "$1" ]]; then
  echo "Usage: bash tools/verify-bundled-fluid-pro-voice-model.sh <apk>" >&2
  exit 2
fi
apk="$1"
lock="$(cd "$(dirname "$0")" && pwd)/offline-fluid-pro-voice-model.lock"
entries="$(unzip -Z1 "$apk")"
count=0
while IFS='|' read -r origin name size digest; do
  [[ -z "$origin" || "$origin" == \#* ]] && continue
  case "$name" in encoder.onnx|decoder.onnx|joiner.onnx|tokens.txt) ;; *) exit 1 ;; esac
  asset="assets/voice-model/fluid-speech-pro-int8/$name"
  grep -Fxq "$asset" <<< "$entries" || { echo "Missing Fluid Pro model asset: $asset" >&2; exit 1; }
  [[ "$(unzip -p "$apk" "$asset" | sha256sum | cut -d' ' -f1)" == "$digest" ]] || {
    echo "Fluid Pro model checksum mismatch: $asset" >&2; exit 1;
  }
  count=$((count + 1))
done < "$lock"
embedded_count="$(unzip -Z1 "$apk" | grep -Ec '^assets/voice-model/fluid-speech-pro-int8/[^/]+$' || true)"
[[ "$count" -eq 4 && "$embedded_count" -eq 4 ]] || {
  echo "Expected exactly four pinned Fluid Pro assets (lock=$count APK=$embedded_count)." >&2; exit 1;
}
grep -Fxq 'assets/voice-model-attribution.txt' <<< "$entries" || {
  echo 'Fluid Pro attribution is missing.' >&2; exit 1;
}
echo "Verified four pinned Fluid Pro files and attribution inside $(basename "$apk")."
