#!/usr/bin/env python3
"""Writes OhdioTable.kt (Android and iOS): the theme of each OHdio show, and the shows that only exist as a stream.

OHdio only says these on each show's own page, too many pages for a phone to read. Run it again
from time to time, from a machine that reaches ici.radio-canada.ca:
    python3 scripts/ohdio_table.py [folder with pages kept from an earlier run]
A show missing from the table works all the same, without a theme.
"""
import json
import os
import re
import sys
import tempfile
import time
import urllib.request
from concurrent.futures import ThreadPoolExecutor

SITE = "https://ici.radio-canada.ca/ohdio"
LISTS = ["/categories/1003064/balados", "/categories/1008369/grandes-series", "/premiere/emissions", "/musique/emissions"]
VALIDATION = "https://services.radio-canada.ca/media/validation/v2/?appCode=medianet&connectionType=hd&deviceType=ipad&output=json&tech=progressive&idMedia="
STREAM_ONLY = 17
AGENT = {"User-Agent": "OpenMusix (podcasts)"}
THEMES = {
    "actualites": "NEWS", "humour": "COMEDY", "crime-et-justice": "TRUE_CRIME", "societe": "SOCIETY", "recit-de-vie": "SOCIETY",
    "peuples-autochtones": "SOCIETY", "sports": "SPORTS", "science-et-environnement": "SCIENCE", "histoire": "HISTORY",
    "bien-etre": "HEALTH", "culture": "CULTURE", "musique": "MUSIC", "parent": "KIDS", "jeunesse": "KIDS", "fiction": "FICTION",
    "vie-pratique": "LEISURE", "francophonie": "SOCIETY",
}
# Second choice, in the page's own statistics.
SUBJECTS = {
    "faits_divers": "TRUE_CRIME", "arts_et_divertissement": "CULTURE", "sante": "HEALTH", "science": "SCIENCE", "musique": "MUSIC",
    "sports": "SPORTS", "fiction": "FICTION", "technologie": "TECHNOLOGY", "international": "NEWS", "politique": "NEWS",
    "environnement": "SCIENCE", "alimentation": "LEISURE", "plaisirs": "LEISURE", "economie": "BUSINESS", "societe": "SOCIETY",
}
ALWAYS = {"technologie", "economie"}


def read(url):
    for attempt in range(3):
        try:
            return urllib.request.urlopen(urllib.request.Request(url, headers=AGENT), timeout=40).read().decode()
        except OSError:
            time.sleep(2 * attempt + 1)
    return ""


def page(address, folder):
    kept = os.path.join(folder, re.sub(r"\W+", "_", address) + ".json")
    if os.path.exists(kept):
        return json.load(open(kept))
    text = read(SITE + address)
    at = text.find("window._rcState_")
    if at < 0:
        return None
    state = json.JSONDecoder().raw_decode(text[text.index("{", at):])[0]
    found = next(iter(state["pages"]["pages"].values()))
    omniture = ((found.get("metric") or {}).get("metrikContent") or {}).get("omniture") or {}
    slim = {"data": {k: (found["data"] or {}).get(k) for k in ("superLineup", "episodes")}, "omniture": omniture}
    json.dump(slim, open(kept, "w"))
    return slim


def themes(omniture):
    names = [THEMES[t] for t in (omniture.get("thematiqueAffichage") or "").split(",") if t in THEMES]
    subjects = (omniture.get("theme") or "").split(",")
    names += [SUBJECTS[s] for s in subjects if s in SUBJECTS and (not names or s in ALWAYS)]
    return list(dict.fromkeys(names))[:3]


def stream_only(found):
    medias = [m for e in found["data"].get("episodes") or [] for m in e.get("mediaIds") or []]
    step = max(1, len(medias) // 4)
    for media in medias[::step][:4]:
        body = read(VALIDATION + str(media))
        if body and json.loads(body).get("errorCode") == STREAM_ONLY:
            return True
    return False


def main():
    folder = sys.argv[1] if len(sys.argv) > 1 else tempfile.mkdtemp()
    shows = {}
    for address in LISTS:
        for lineup in page(address, folder)["data"]["superLineup"]["lineups"]:
            for card in lineup["items"]:
                number = re.search(r"/(\d+)(?:/|$)", card.get("url") or "")
                if number:
                    shows[int(number.group(1))] = card["url"]
    by_theme, streams = {}, []

    def one(item):
        number, address = item
        found = page(address, folder)
        # The music shows are always streams: the address says it.
        single = found and not address.startswith(("/musique/", "/balados/")) and stream_only(found)
        return number, themes(found["omniture"]) if found else [], single

    with ThreadPoolExecutor(4) as pool:
        for number, names, single in pool.map(one, sorted(shows.items())):
            for place, name in enumerate(names):
                by_theme.setdefault((name, place == 0), []).append(number)
            if single:
                streams.append(number)
    print(len(shows), "shows,", len(streams), "streams")

    def numbers(values):
        lines, line = [], ""
        for value in values:
            if len(line) + len(str(value)) > 110:
                lines.append(line.strip())
                line = ""
            line += f"{value} "
        lines.append(line.strip())
        return " +\n".join(f'                "{text} "' for text in lines)

    def table(main_theme):
        return "\n".join(
            f"            PodcastTheme.{name} to\n{numbers(values)}," for (name, first), values in sorted(by_theme.items()) if first == main_theme
        )

    code = f'''/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * Written by scripts/ohdio_table.py: do not edit by hand.
 */

package PACKAGE

/** What OHdio's lists do not say of its shows, by their number. */
internal object OhdioTable {{
    private val mainThemes =
        mapOf(
{table(True)}
        )

    private val otherThemes =
        mapOf(
{table(False)}
        )

    /** Shows without a file to download: they only play as a stream. */
    private const val STREAMS =
{numbers(streams)}

    private fun read(text: String): List<Int> = text.split(' ').mapNotNull {{ it.toIntOrNull() }}

    val themes: Map<Int, List<String>> by lazy {{
        val found = HashMap<Int, List<String>>()
        listOf(mainThemes, otherThemes).forEach {{ table ->
            table.forEach {{ (theme, shows) -> read(shows).forEach {{ found[it] = found[it].orEmpty() + theme.name }} }}
        }}
        found
    }}

    val streams: Set<Int> by lazy {{ read(STREAMS).toSet() }}
}}
'''
    for path, package in (
        ("app/src/main/kotlin/moe/rukamori/archivetune/podcast", "moe.rukamori.archivetune.podcast"),
        ("ios/shared/src/commonMain/kotlin/moe/rukamori/archivetune/shared/podcast", "moe.rukamori.archivetune.shared.podcast"),
    ):
        open(f"{path}/OhdioTable.kt", "w").write(code.replace("PACKAGE", package, 1))


if __name__ == "__main__":
    main()
