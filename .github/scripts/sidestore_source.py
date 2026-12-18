#!/usr/bin/env python3
"""Writes the SideStore / AltStore source for the iOS build attached to a release.

Added once in SideStore (Sources > +) with the stable URL
https://github.com/<owner>/<repo>/releases/latest/download/openmusix-sidestore.json,
it always describes the newest release, so SideStore offers each new IPA as an update.
Format: https://faq.altstore.io/distribute-your-apps/make-a-source
"""
import argparse
import datetime
import json
import os

BUNDLE_ID = "moe.rukamori.archivetune.ios"  # PRODUCT_BUNDLE_IDENTIFIER in ios/iosApp/project.yml


def main() -> None:
    p = argparse.ArgumentParser()
    p.add_argument("--repo", required=True)
    p.add_argument("--tag", required=True)
    p.add_argument("--ipa", required=True)
    p.add_argument("--version", required=True)
    p.add_argument("--build", required=True)
    p.add_argument("--notes", default="")
    p.add_argument("--out", required=True)
    a = p.parse_args()

    base = f"https://github.com/{a.repo}"
    icon = f"https://raw.githubusercontent.com/{a.repo}/main/assets/openmusix-icon-512.png"
    source = {
        "name": "OpenMusix",
        "subtitle": "OpenMusix pour iPhone et iPad",
        "description": "Builds iOS d'OpenMusix publiés sur GitHub.",
        "iconURL": icon,
        "website": base,
        "tintColor": "#4FE3FF",
        "apps": [
            {
                "name": "OpenMusix",
                "bundleIdentifier": BUNDLE_ID,
                "developerName": "Samy",
                "subtitle": "Musique en streaming, inspiré d'ArchiveTune",
                "localizedDescription": (
                    "OpenMusix pour iOS (aperçu) : accueil, recherche, albums, artistes, "
                    "playlists et lecture en arrière-plan. Largement inspiré d'ArchiveTune, sous GPL-3.0."
                ),
                "iconURL": icon,
                "tintColor": "#4FE3FF",
                "category": "entertainment",
                "versions": [
                    {
                        "version": a.version,
                        "buildVersion": a.build,
                        "date": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
                        "localizedDescription": a.notes.strip() or f"OpenMusix {a.version}",
                        "downloadURL": f"{base}/releases/download/{a.tag}/{os.path.basename(a.ipa)}",
                        "size": os.path.getsize(a.ipa),
                        "minOSVersion": "15.0",
                    }
                ],
                "appPermissions": {"entitlements": [], "privacy": {}},
            }
        ],
        "news": [],
    }
    with open(a.out, "w", encoding="utf-8") as f:
        json.dump(source, f, ensure_ascii=False, indent=2)


if __name__ == "__main__":
    main()
