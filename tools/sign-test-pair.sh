#!/usr/bin/env bash
# Intentionally public test fixture. Never replace this with a private keystore.
set -euo pipefail
keyfile="$(mktemp)"
trap 'rm -f "$keyfile"' EXIT
export PASSWORD=civic-public-test
base64 -d tools/public-test.p12.b64 > "$keyfile"
fingerprint=$(keytool -exportcert -keystore "$keyfile" -alias civic -storepass:env PASSWORD | sha256sum | cut -d' ' -f1)
[[ "$fingerprint" == "$(cat tools/public-test.sha256)" ]] || exit 1
bash tools/sign-pair.sh "$keyfile"
tools="$ANDROID_HOME/build-tools/34.0.0"
if [[ ! -x "$tools/apksigner" ]]; then tools=$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1); fi
for apk in civic-companion.apk civic-launcher.apk; do
  "$tools/apksigner" verify --print-certs "$apk" > "$RUNNER_TEMP/identity.txt"
  grep -Fx "Signer #1 certificate SHA-256 digest: $fingerprint" "$RUNNER_TEMP/identity.txt"
done
