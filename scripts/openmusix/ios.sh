#!/usr/bin/env bash
# OpenMusix: builds the iOS port (main branch, ios/ folder, Kotlin Multiplatform + SwiftUI shell made with
# XcodeGen) for the iOS Simulator, arm64, unsigned. Output: build-ios/OpenMusix.app
set -euxo pipefail
REPO=${OPENMUSIX_REPO:-sam73368/OpenMusix}
REF=${OPENMUSIX_IOS_REF:-main}
OUTDIR="$PWD/build-ios"
SRC="$RUNNER_TEMP/openmusix-ios"
rm -rf "$SRC" && git clone -q --depth 1 --branch "$REF" "https://github.com/$REPO.git" "$SRC"
cd "$SRC" && echo "iOS source: $REF at $(git rev-parse HEAD)" && git submodule update --init --depth 1 core
# Same Xcode as the project's own iOS workflow (Kotlin 2.4 / Compose MP 1.12 need Xcode 26)
ls -d /Applications/Xcode*.app || true
XC="$(ls -d /Applications/Xcode_26.4*.app 2>/dev/null | sort -V | tail -1 || true)"
[ -n "$XC" ] || XC="$(ls -d /Applications/Xcode_26*.app 2>/dev/null | grep -v -i beta | sort -V | tail -1 || true)"
if [ -n "$XC" ]; then sudo xcode-select -s "$XC"; fi
xcodebuild -version
export JAVA_HOME="${JAVA_HOME_21_arm64:-${JAVA_HOME_21_X64:-$JAVA_HOME}}"
cd ios && ./gradlew --no-daemon --stacktrace :shared:linkReleaseFrameworkIosSimulatorArm64
cd iosApp
sed -i '' 's#shared/build/bin/iosArm64/releaseFramework#shared/build/bin/iosSimulatorArm64/releaseFramework#' project.yml
command -v xcodegen >/dev/null || brew install xcodegen
xcodegen generate
xcodebuild -project iosApp.xcodeproj -scheme iosApp -configuration Release \
  -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' \
  -derivedDataPath "$RUNNER_TEMP/dd-om" EXCLUDED_ARCHS=x86_64 ONLY_ACTIVE_ARCH=YES \
  CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY="" build
APP=$(find "$RUNNER_TEMP/dd-om/Build/Products" -maxdepth 2 -path '*iphonesimulator/*.app' | head -1)
mkdir -p "$OUTDIR" && cp -R "$APP" "$OUTDIR/OpenMusix.app"
ls "$OUTDIR"
