#!/usr/bin/env bash
# OpenMusix: no Gradle build here. Downloads the newest phone APK the fork-update workflow
# published (universal = arm64 + x86_64, so it runs on the x86_64 emulator).
set -euo pipefail
REPO=${OPENMUSIX_REPO:-sam73368/OpenMusix}
URL=$(curl -fsSL "https://api.github.com/repos/$REPO/releases?per_page=10" | python3 -c '
import json,sys
for r in json.load(sys.stdin):
    for a in r.get("assets", []):
        if a["name"] == "app-gms-mobile-universal-nightly.apk":
            print(a["browser_download_url"]); raise SystemExit
raise SystemExit("no app-gms-mobile-universal-nightly.apk in the last releases")')
echo "Downloading $URL"
curl -fsSL -o openmusix.apk "$URL"
ls -l openmusix.apk
