#!/usr/bin/env bash
set -euo pipefail
keyfile="${1:?Private keystore path required}"
: "${PASSWORD:?}" "${CIVIC_BUILD_NUMBER:?}"
tools="$ANDROID_HOME/build-tools/34.0.0"
if [[ ! -x "$tools/apksigner" ]]; then
    tools=$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)
fi
for module in app phone; do
  name=launcher
  if [[ "$module" == phone ]]; then name=companion; fi
  unsigned="$module/build/outputs/apk/release/$module-release-unsigned.apk"
  apk="civic-$name.apk"
  "$tools/apksigner" sign --ks "$keyfile" --ks-key-alias civic --ks-pass env:PASSWORD --key-pass env:PASSWORD --v1-signing-enabled true --v2-signing-enabled true --out "$apk" "$unsigned"
  "$tools/apksigner" verify --verbose --print-certs "$apk"
  "$tools/aapt" dump badging "$apk" > "$RUNNER_TEMP/$name.txt"
  grep -F "package: name='com.civic.$name' versionCode='$CIVIC_BUILD_NUMBER'" "$RUNNER_TEMP/$name.txt"
done
