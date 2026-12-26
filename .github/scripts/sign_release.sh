#!/usr/bin/env bash
# Re-signs the release APKs with the private release key, as an APK key rotation.
#
# The builds come out signed with app/persistent-debug.keystore, which is public: anyone can sign an
# APK that Android accepts as an update of OpenMusix. The rotation keeps updates installing in place
# (the lineage proves the old key handed over to the new one), and from then on Android 9+ refuses
# an update signed with the old key alone. Android 8 does not know rotation and keeps the old key.
#
# .github/release-signing.sha256 holds the SHA-256 of the release certificate and turns this on.
# Once a rotated build is published there is no way back: a build without the release key would no
# longer install as an update. So when that file exists, a missing or different key stops the release.
#
# Usage: sign_release.sh <folder with the APKs>
set -euo pipefail

DIR="$1"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
PIN_FILE="${RELEASE_SIGNING_PIN:-$ROOT/.github/release-signing.sha256}"
OLD_KEYSTORE="$ROOT/app/persistent-debug.keystore"
OLD_ALIAS="androiddebugkey"
NEW_ALIAS="openmusix"

if [ ! -f "$PIN_FILE" ]; then
  echo "No $(basename "$PIN_FILE"): the APKs keep the public key."
  exit 0
fi
PIN="$(tr -d ':[:space:]' < "$PIN_FILE" | tr 'A-F' 'a-f')"
[[ "$PIN" =~ ^[0-9a-f]{64}$ ]] || { echo "::error::$PIN_FILE is not a SHA-256"; exit 1; }
if [ -z "${RELEASE_KEYSTORE_BASE64:-}" ] || [ -z "${RELEASE_KEYSTORE_PASSWORD:-}" ]; then
  echo "::error::RELEASE_KEYSTORE_BASE64 or RELEASE_KEYSTORE_PASSWORD is missing"
  exit 1
fi

APKSIGNER="${APKSIGNER:-$(find "${ANDROID_HOME:-/nonexistent}/build-tools" -name apksigner -type f 2>/dev/null | sort -V | tail -n 1)}"
[ -n "$APKSIGNER" ] || { echo "::error::apksigner not found"; exit 1; }

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
umask 077
base64 -d <<< "$RELEASE_KEYSTORE_BASE64" > "$WORK/release.p12"
export OLD_PASSWORD=android

FOUND="$(keytool -exportcert -keystore "$WORK/release.p12" -storepass:env RELEASE_KEYSTORE_PASSWORD \
  -alias "$NEW_ALIAS" 2>/dev/null | sha256sum | cut -d' ' -f1)"
[ "$FOUND" = "$PIN" ] || { echo "::error::The release key is not the one in $PIN_FILE"; exit 1; }

"$APKSIGNER" rotate --out "$WORK/lineage" \
  --old-signer --ks "$OLD_KEYSTORE" --ks-key-alias "$OLD_ALIAS" --ks-pass env:OLD_PASSWORD \
  --new-signer --ks "$WORK/release.p12" --ks-key-alias "$NEW_ALIAS" --ks-pass env:RELEASE_KEYSTORE_PASSWORD

# Without this option newer apksigner versions only rotate for Android 13+; older ones lack it and
# already rotate from Android 9.
ROTATION=()
if "$APKSIGNER" sign --help 2>&1 | grep -q -- --rotation-min-sdk-version; then
  ROTATION=(--rotation-min-sdk-version 28)
fi

shopt -s nullglob
APKS=("$DIR"/*.apk)
[ "${#APKS[@]}" -gt 0 ] || { echo "::error::No APK in $DIR"; exit 1; }
for apk in "${APKS[@]}"; do
  "$APKSIGNER" sign --lineage "$WORK/lineage" "${ROTATION[@]}" \
    --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false \
    --ks "$OLD_KEYSTORE" --ks-key-alias "$OLD_ALIAS" --ks-pass env:OLD_PASSWORD \
    --next-signer --ks "$WORK/release.p12" --ks-key-alias "$NEW_ALIAS" --ks-pass env:RELEASE_KEYSTORE_PASSWORD \
    "$apk"
  "$APKSIGNER" verify --min-sdk-version 28 --max-sdk-version 28 --print-certs "$apk" > "$WORK/certs" 2>&1 \
    || { cat "$WORK/certs"; exit 1; }
  grep -qi "certificate SHA-256 digest: $PIN" "$WORK/certs" \
    || { echo "::error::$(basename "$apk") does not carry the release key on Android 9"; cat "$WORK/certs"; exit 1; }
  "$APKSIGNER" verify "$apk" > /dev/null 2>&1 || { echo "::error::$(basename "$apk") does not verify"; exit 1; }
  echo "Signed with the release key: $(basename "$apk")"
done
