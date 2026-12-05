#!/usr/bin/env bash
# CI-only fetch of the optional large offline voice model.
# The release workflow calls this for the one-time bootstrap or explicit opt-in. Never invoke
# on end-user devices. Every byte is pinned and checked.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TARGET="$ROOT/app/src/main/assets/voice-model/fluid-speech-pro-int8"
BASE="https://github.com/DevEmperor/DictateKeyboard/releases/download/whisper-models-v1"
LOCK="$ROOT/tools/offline-fluid-pro-voice-model.lock"

mkdir -p "$TARGET"
while IFS='|' read -r origin destination bytes checksum; do
  [[ -z "$origin" || "$origin" == \#* ]] && continue
  [[ "$destination" =~ ^(encoder\.onnx|decoder\.onnx|joiner\.onnx|tokens\.txt)$ ]] || exit 1
  [[ "$bytes" =~ ^[0-9]+$ && "$checksum" =~ ^[a-f0-9]{64}$ ]] || exit 1
  file="$TARGET/$destination"
  if [[ -f "$file" && "$(stat -c '%s' "$file")" == "$bytes" ]] &&
      echo "$checksum  $file" | sha256sum -c --status; then
    continue
  fi
  curl -fSL --retry 3 --connect-timeout 30 --output "$file.part" "$BASE/$origin"
  test "$(stat -c '%s' "$file.part")" = "$bytes"
  echo "$checksum  $file.part" | sha256sum -c -
  mv "$file.part" "$file"
done < "$LOCK"

echo 'Pinned Fluid Pro INT8 compute weights staged; Android devices never fetch model files.'
