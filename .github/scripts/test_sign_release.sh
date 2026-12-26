#!/usr/bin/env bash
# Runs sign_release.sh on a copy of an APK with a throwaway key: it must rotate the key, and must
# refuse to go on without the key or with another one.
# Usage: test_sign_release.sh <apk>
set -euo pipefail

SCRIPTS="$(cd "$(dirname "$0")" && pwd)"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
mkdir "$TMP/dist"
cp "$1" "$TMP/dist/app.apk"
export RELEASE_KEYSTORE_PASSWORD=throwaway-password
keytool -genkeypair -keystore "$TMP/key.p12" -storetype PKCS12 -storepass:env RELEASE_KEYSTORE_PASSWORD \
  -alias openmusix -keyalg RSA -keysize 4096 -validity 30 -dname "CN=Throwaway" 2>/dev/null
export RELEASE_KEYSTORE_BASE64="$(base64 -w0 "$TMP/key.p12")"
export RELEASE_SIGNING_PIN="$TMP/pin"
keytool -exportcert -keystore "$TMP/key.p12" -storepass:env RELEASE_KEYSTORE_PASSWORD -alias openmusix 2>/dev/null \
  | sha256sum | cut -d' ' -f1 > "$TMP/pin"

bash "$SCRIPTS/sign_release.sh" "$TMP/dist"

if RELEASE_KEYSTORE_BASE64="" bash "$SCRIPTS/sign_release.sh" "$TMP/dist"; then
  echo "A missing key was accepted"; exit 1
fi
printf '%064d\n' 0 > "$TMP/pin"
if bash "$SCRIPTS/sign_release.sh" "$TMP/dist"; then
  echo "Another key was accepted"; exit 1
fi
echo "Release signing works"
