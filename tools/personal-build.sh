#!/usr/bin/env bash
# Run "bash tools/personal-build.sh" from a trusted checkout using JDK 17 and Android SDK 34.
set -eu
umask 077
cd "$(dirname "$0")/.."
export CIVIC_KEYSTORE="${CIVIC_KEYSTORE:-$HOME/.civic-signing/personal.p12}"
export CIVIC_ALIAS="${CIVIC_ALIAS:-civic}"
case "$CIVIC_KEYSTORE" in
    /*) ;;
    *) echo 'Use an absolute path outside the repository.' >&2; exit 1 ;;
esac
mkdir -p "$(dirname "$CIVIC_KEYSTORE")"
dir="$(cd "$(dirname "$CIVIC_KEYSTORE")" && pwd -P)"
case "$dir/" in
    "$(pwd -P)/"*) echo 'Keep your signing key outside the checkout.' >&2; exit 1 ;;
esac
if [[ -z "${CIVIC_STORE_PASSWORD:-}" ]]; then
    read -r -s -p 'Enter your personal signing password (12+ characters for a new key): ' CIVIC_STORE_PASSWORD
    echo
fi
export CIVIC_STORE_PASSWORD
if [[ ! -e "$CIVIC_KEYSTORE" ]]; then
    if [[ "$#" != 1 || "$1" != "--create" ]]; then
        echo 'No signing key found. Restore it or use --create on your first build.' >&2
        exit 1
    fi
    if (( ${#CIVIC_STORE_PASSWORD} < 12 )); then echo 'Password too short.' >&2; exit 1; fi
    keytool -genkeypair -alias "$CIVIC_ALIAS" -keystore "$CIVIC_KEYSTORE" -storetype PKCS12 \
        -storepass:env CIVIC_STORE_PASSWORD -keyalg RSA -keysize 3072 -validity 10950 -dname 'CN=Civic Personal'
    echo 'Back up the new keystore and password separately. Never commit or upload them.'
fi
keytool -list -alias "$CIVIC_ALIAS" -keystore "$CIVIC_KEYSTORE" -storepass:env CIVIC_STORE_PASSWORD
bash ./gradlew --no-daemon :discovery:testDebugUnitTest :app:assembleRelease :phone:assembleRelease
echo 'Install app/build/outputs/apk/release/app-release.apk and phone/build/outputs/apk/release/phone-release.apk.'
