#!/usr/bin/env bash
# Test-only APKs stay on this runner. No debug artifacts are uploaded.
set -euo pipefail
suite="${1:?functional or performance}"
baseline=245048fbe42aafd8e3fc71b74e9f6fd80bf20521
[[ "$suite" == functional || "$suite" == performance ]]
chmod +x gradlew
bash tools/fetch-board-sherpa-onnx.sh
bash tools/fetch-board-gtcrn.sh
bash tools/fetch-board-brrclean.sh
bash tools/fetch-board-voice-endpoints.sh
if [[ "$suite" == functional ]]; then
  ./gradlew --no-daemon --stacktrace :app:assembleDebug :app:assembleDebugAndroidTest -PdistributionAbi=universal -PdebugUpgradeVersion=1
  mkdir -p "${RUNNER_TEMP:?}/brr-upgrade"
  cp "$(find app/build/outputs/apk/debug -name '*.apk' -print -quit)" "$RUNNER_TEMP/brr-upgrade/previous.apk"
  ./gradlew --no-daemon --stacktrace :app:assembleDebug -PdistributionAbi=universal -PdebugUpgradeVersion=2
else
  cached_baseline="${RUNNER_TEMP:?}/gesture-baseline-cache/baseline.apk"
  cached_sha="${RUNNER_TEMP:?}/gesture-baseline-cache/baseline.sha256"
  if [[ -f "$cached_baseline" && -f "$cached_sha" ]]; then
    echo "Using cached immutable baseline APK ($baseline)"
    (cd "$RUNNER_TEMP/gesture-baseline-cache" && sha256sum -c baseline.sha256)
    mkdir -p "$HOME/.android"
    if [[ ! -f "$HOME/.android/debug.keystore" ]]; then
      keytool -genkeypair -keystore "$HOME/.android/debug.keystore" -storepass android \
        -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 \
        -dname 'CN=Android Debug,O=Android,C=US'
    fi
    ./gradlew --no-daemon --stacktrace :app:assembleDebug :app:assembleDebugAndroidTest -PdistributionAbi=universal
  else
  test "$(git -C gesture-baseline rev-parse HEAD)" = "$baseline"
  # Reuse only outputs of identical pinned fetch scripts on this same runner.
  # A changed script must independently fetch and verify its own inputs.
  scripts=(tools/fetch-board-sherpa-onnx.sh tools/fetch-board-gtcrn.sh tools/fetch-board-brrclean.sh tools/fetch-board-voice-endpoints.sh)
  same=true
  for script in "${scripts[@]}"; do
    if cmp -s "$script" "gesture-baseline/$script"; then continue; fi
    # The cache-aware fetchers retain the historical pins and extraction rules.
    # Accept only these reviewed script pairs. Any edit falls back to independent
    # fetching and verification by the historical script.
    case "$script" in
      tools/fetch-board-sherpa-onnx.sh)
        old=87a4d46f828b01b55e1f49775f340c06a5f41380937f0e14ba1027af605deaca
        new=0c58d906a436177d218f167c8c88b9b61ab1a151a5483095c7101fbde5ef4538 ;;
      tools/fetch-board-voice-endpoints.sh)
        old=5b02ee9866b7f36a39fcfbbdb5a7d988be552141e1bc450a0a264bba89186d1e
        new=80a9a12c0151623b0bbd419e73a2140ab64571b63f89e44f06a4b665126946e6 ;;
      *) same=false; continue ;;
    esac
    [[ "$(sha256sum "gesture-baseline/$script" | cut -d' ' -f1)" == "$old" &&
       "$(sha256sum "$script" | cut -d' ' -f1)" == "$new" ]] || same=false
  done
  if [[ "$same" == true ]]; then
    files=(app/libs/sherpa-onnx-2.0.2.jar
      app/src/main/jniLibs/arm64-v8a/libsherpa-onnx-jni.so
      app/src/main/jniLibs/arm64-v8a/libonnxruntime.so
      app/src/main/assets/voice/gtcrn_simple.onnx
      app/src/main/assets/voice/brrclean_gtcrn.weights
      app/src/main/assets/voice/silero_vad_v6_2_3.onnx
      app/src/main/assets/voice/smart-turn-v3.2-cpu.onnx)
    while IFS= read -r -d '' file; do files+=("$file"); done < <(
      find app/src/main/jni/voiceendpoint/ort_headers -type f -print0)
    receipt="$(mktemp)"
    trap 'rm -f "$receipt"' EXIT
    sha256sum "${files[@]}" > "$receipt"
    for file in "${files[@]}"; do
      mkdir -p "gesture-baseline/$(dirname "$file")"
      cp "$file" "gesture-baseline/$file"
    done
    (cd gesture-baseline && sha256sum -c "$receipt")
  else
    (cd gesture-baseline
      for script in "${scripts[@]}"; do bash "$script"; done)
  fi
  # Gradle otherwise races two SDK Manager NDK installations in the same
  # SDK .temp directory. Install once before launching either build.
  ndk="${ANDROID_HOME:?}/ndk/28.0.13004108"
  if [[ ! -f "$ndk/source.properties" ]]; then
    "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" 'ndk;28.0.13004108'
  fi
  grep -Eq '^Pkg.Revision *= *28\.0\.13004108' "$ndk/source.properties"
  # Both packages must share the ephemeral test signer for instrumentation.
  # Create it once before either Gradle process can race its creation.
  mkdir -p "$HOME/.android"
  if [[ ! -f "$HOME/.android/debug.keystore" ]]; then
    keytool -genkeypair -keystore "$HOME/.android/debug.keystore" -storepass android \
      -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 \
      -dname 'CN=Android Debug,O=Android,C=US'
  fi
  # Historical Gradle generated this seed by downloading PHINC. Generate it
  # once from the verified corpus and the historical rules before its build.
  python3 tools/prepare_emulator_baseline_seed.py
  logdir="${RUNNER_TEMP:?}/emulator-build-logs"
  mkdir -p "$logdir"
  # Install guest components while compilation runs. No emulator is booted
  # until both builds and this SDK preparation have completed.
  test -f "$ANDROID_HOME/platforms/android-36/android.jar" || {
    "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" 'platforms;android-36'
  }
  bash tools/prepare-emulator-sdk.sh >"$logdir/sdk.txt" 2>&1 &
  sdk=$!
  printf 'CPU count: '; nproc
  free -m
  ./gradlew --no-daemon --max-workers=1 -Dorg.gradle.jvmargs="-Xmx1800m -XX:MaxMetaspaceSize=384m -XX:+UseG1GC" \
    -Pkotlin.compiler.execution.strategy=in-process --stacktrace :app:assembleDebug :app:assembleDebugAndroidTest -PdistributionAbi=universal >"$logdir/candidate.txt" 2>&1 &
  candidate=$!
  # --no-daemon still launches a single-use daemon. Separate registries
  # prevent concurrent builds from shutting down each other's daemon.
  baseline_home="$RUNNER_TEMP/gradle-baseline-home"
  primary_home="${GRADLE_USER_HOME:-$HOME/.gradle}"
  # Versioned Gradle caches include the configuration-cache keystore.
  # Keep those private to each build while sharing downloaded dependencies.
  mkdir -p "$baseline_home/caches" "$primary_home/caches/modules-2" "$primary_home/wrapper"
  ln -s "$primary_home/caches/modules-2" "$baseline_home/caches/modules-2"
  ln -s "$primary_home/wrapper" "$baseline_home/wrapper"
  if [[ -d "$primary_home/init.d" ]]; then
    ln -s "$primary_home/init.d" "$baseline_home/init.d"
  fi
  (cd gesture-baseline && chmod +x gradlew &&
    GRADLE_USER_HOME="$baseline_home" ./gradlew --no-daemon --max-workers=1 -Dorg.gradle.jvmargs="-Xmx1800m -XX:MaxMetaspaceSize=384m -XX:+UseG1GC" \
      -Pkotlin.compiler.execution.strategy=in-process --stacktrace :app:assembleDebug -x :app:prepareBrrPersonalDictionary -PdistributionAbi=universal) >"$logdir/baseline.txt" 2>&1 &
  reference=$!
  candidate_result=0; baseline_result=0
  wait "$candidate" || candidate_result=$?
  wait "$reference" || baseline_result=$?
  sdk_result=0
  wait "$sdk" || sdk_result=$?
  if [[ "$candidate_result" != 0 || "$baseline_result" != 0 || "$sdk_result" != 0 ]]; then
    cat "$logdir/candidate.txt" "$logdir/baseline.txt" "$logdir/sdk.txt"
    exit 1
  fi
  # Native compiler warnings can span megabytes. Preserve full causal logs on
  # failure while keeping successful workflow logs readable and inexpensive.
  for log in candidate baseline sdk; do
    echo "=== $log ==="
    grep -E 'BUILD SUCCESSFUL|actionable tasks|already installed|SDK preparation' "$logdir/$log.txt" | tail -n 8 || true
  done
  # The historical APK predates the current manifest. Verify its model bytes
  # against its own checked-out LFS files instead of imposing the new schema.
  python3 - "$(find gesture-baseline/app/build/outputs/apk/debug -name '*.apk' -print -quit)" <<'PYVERIFY'
import hashlib, json
from pathlib import Path
from zipfile import ZipFile
manifest = json.loads(Path("app/src/main/assets/offline-futo-manifest.json").read_text())
with ZipFile(__import__("sys").argv[1]) as apk:
    for entry in manifest["files"]:
        path = entry["path"]
        source = Path("gesture-baseline/app/src/main/assets/futo-swipe") / path
        if hashlib.sha256(apk.read("assets/futo-swipe/" + path)).digest() != hashlib.sha256(source.read_bytes()).digest():
            raise SystemExit("Baseline swipe asset mismatch: " + path)
    for abi in ("armeabi-v7a", "arm64-v8a", "x86", "x86_64"):
        with apk.open(f"lib/{abi}/libswipe_jni.so") as lib:
            if lib.read(4) != b"\x7fELF":
                raise SystemExit("Invalid baseline JNI: " + abi)
PYVERIFY
  fi
fi
python3 tools/verify_futo_swipe_packaging.py "$(find app/build/outputs/apk/debug -name '*.apk' -print -quit)" universal
