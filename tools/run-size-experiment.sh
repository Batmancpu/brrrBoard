#!/usr/bin/env bash
# Dedicated unsigned experiment. Outputs are never passed to signing or release jobs.
set -euo pipefail
test "$(git rev-parse HEAD)" = "${GITHUB_SHA:?}"
out="${RUNNER_TEMP:?}/brr-size-experiment"
mkdir -p "$out"
for mode in none r8 resources native; do
  ./gradlew --no-daemon --stacktrace :app:assembleObtainium \
    -PdistributionAbi=arm64-v8a -PobtainiumBuild="${GITHUB_RUN_NUMBER:?}" \
    -PsourceRevision="$GITHUB_SHA" -PsizeExperiment="$mode"
  apks=(app/build/outputs/apk/obtainium/*.apk)
  test "${#apks[@]}" = 1
  cp "${apks[0]}" "$out/$mode.apk"
done
python3 tools/measure_apk_size.py --output "$out/size.json" \
  "none=$out/none.apk" "r8=$out/r8.apk" "resources=$out/resources.apk" "native=$out/native.apk"
rm "$out/"*.apk
