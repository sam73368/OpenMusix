#!/usr/bin/env bash
#
# OpenMusix (2026)
# GPL-3.0 License | Contributors: see git history
#
# Puts ONNX Runtime for iOS in ios/build/onnxruntime. It comes from Microsoft's NuGet package, which
# has the same iOS build as its Swift package did (that repository is gone). Same version as Android.

set -euo pipefail

VERSION=1.22.0
SHA256=d571e63a2329baacb713f441e65ad75284de354db6e1ac435fe4bebbb417986a
URL="https://api.nuget.org/v3-flatcontainer/microsoft.ml.onnxruntime/$VERSION/microsoft.ml.onnxruntime.$VERSION.nupkg"
TARGET="$(cd "$(dirname "$0")/.." && pwd)/build/onnxruntime"

if [ -d "$TARGET/onnxruntime.xcframework" ]; then exit 0; fi

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
curl -fsSL --retry 4 --retry-delay 5 -o "$WORK/package.zip" "$URL"
echo "$SHA256  $WORK/package.zip" | shasum -a 256 -c -
unzip -q "$WORK/package.zip" runtimes/ios/native/onnxruntime.xcframework.zip -d "$WORK"
mkdir -p "$TARGET"
unzip -q "$WORK/runtimes/ios/native/onnxruntime.xcframework.zip" -d "$TARGET"
