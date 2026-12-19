#!/usr/bin/env bash
# Reproducible arm64 voice runtime for the privately hosted brrBoard offline ASR engine.
# Native libraries are not checked into Git; the GitHub Actions build verifies their hashes.
set -euo pipefail

VERSION="2.0.2"
ARCHIVE_SHA256="6420cfb86c2ef8462dadd77b2202b7430487bdfb2bc715e9ce2864871209a80e"
URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/v${VERSION}/sherpa-onnx-${VERSION}.aar"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAR="$ROOT/app/libs/sherpa-onnx-${VERSION}.jar"
NATIVE="$ROOT/app/src/main/jniLibs/arm64-v8a"

ARCHIVE="$(python3 "$ROOT/tools/fetch_pinned_archive.py" "$URL" "$ARCHIVE_SHA256" 0)"
mkdir -p "$ROOT/app/libs" "$NATIVE"
unzip -p "$ARCHIVE" classes.jar > "$JAR"
unzip -p "$ARCHIVE" jni/arm64-v8a/libsherpa-onnx-jni.so > "$NATIVE/libsherpa-onnx-jni.so"
unzip -p "$ARCHIVE" jni/arm64-v8a/libonnxruntime.so > "$NATIVE/libonnxruntime.so"
test -s "$JAR"
test -s "$NATIVE/libsherpa-onnx-jni.so"
test -s "$NATIVE/libonnxruntime.so"
echo "Offline speech runtime ready for arm64-v8a (sherpa-onnx $VERSION)"
