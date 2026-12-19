#!/usr/bin/env bash
# Run locally on a trusted machine with an authenticated GitHub CLI and JDK 17.
set -euo pipefail
umask 077
repo=Flexingg/Honda-Headunit
key="${CIVIC_KEYSTORE:-$HOME/.civic-signing/personal.p12}"
gh auth status --hostname github.com >/dev/null
secrets=$(gh secret list -R "$repo" --json name --jq '.[].name')
if grep -Eq '^CIVIC_(KEYSTORE_BASE64|STORE_PASSWORD)$' <<<"$secrets"; then
  echo "Signing secrets already exist. Refusing to replace them." >&2
  exit 1
fi
[[ "$key" = /* ]] || { echo "Use an absolute path." >&2; exit 1; }
mkdir -p "$(dirname "$key")"
root=$(cd "$(dirname "$0")/.." && pwd -P)
case "$(cd "$(dirname "$key")" && pwd -P)/" in "$root/"*) echo "Keep your key outside the checkout." >&2; exit 1 ;; esac
if [[ "${1:-}" == --auto ]]; then
  password_file="$key.password"
  if [[ -e "$key" || -e "$password_file" ]]; then
    echo "Existing signing material found. Refusing to replace it." >&2
    exit 1
  fi
  set -C
  head -c 36 /dev/urandom | base64 | tr -d '\r\n' > "$password_file"
  set +C
  CIVIC_STORE_PASSWORD=$(cat "$password_file")
  echo "Generated a private password in $password_file. Move it to a password manager."
elif [[ ! -f "$key" && "${1:-}" != --create ]]; then
  echo "Restore your original personal.p12 or use --create for the first release." >&2
  exit 1
else
  read -rsp 'Private keystore password (12+ characters for a new key): ' CIVIC_STORE_PASSWORD
  echo
fi
export CIVIC_STORE_PASSWORD
if [[ ! -f "$key" ]]; then
  (( ${#CIVIC_STORE_PASSWORD} >= 12 )) || exit 1
  keytool -genkeypair -alias civic -keystore "$key" -storetype PKCS12 -storepass:env CIVIC_STORE_PASSWORD \
    -keyalg RSA -keysize 3072 -validity 10950 -dname 'CN=Civic Personal'
fi
keytool -list -alias civic -keystore "$key" -storepass:env CIVIC_STORE_PASSWORD
echo "Back up $key and its password separately. Keep both private."
if [[ "${1:-}" != --auto ]]; then
  read -rp "Store this signing identity as encrypted Actions secrets in $repo? Type YES to proceed: " ok
  [[ "$ok" == YES ]] || exit 1
fi
base64 < "$key" | tr -d '\r\n' | gh secret set CIVIC_KEYSTORE_BASE64 -R "$repo"
printf '%s' "$CIVIC_STORE_PASSWORD" | gh secret set CIVIC_STORE_PASSWORD -R "$repo"
echo "Signing configured. Run Signed Civic release on main after the workflow is merged."
