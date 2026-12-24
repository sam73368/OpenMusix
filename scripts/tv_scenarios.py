#!/usr/bin/env python3
import os, re, subprocess, time, json
import xml.etree.ElementTree as ET

PKG = os.environ.get("PROBE_PKG", "moe.rukamori.archivetune.debug")
ACTIVITY = f"{PKG}/moe.rukamori.archivetune.MainActivity"
OUT = os.environ.get("CRAWL_OUT", "crawl-out")
STEPS = int(os.environ.get("CRAWL_STEPS", "14"))
os.makedirs(OUT, exist_ok=True)
report = open(os.path.join(OUT, "report.txt"), "w")
summary = []
SCREEN_W, SCREEN_H = 1920, 1080

def adb(*args, timeout=60):
    try:
        return subprocess.run(["adb", *args], capture_output=True, text=True, timeout=timeout).stdout
    except Exception:
        return ""


def key(code, wait=0.7):
    source = "dpad" if "DPAD" in code else "keyboard"
    adb("shell", "input", source, "keyevent", code)
    time.sleep(wait)


def dump():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    return adb("shell", "cat", "/sdcard/ui.xml")


def parse(xml):
    try:
        return ET.fromstring(xml)
    except Exception:
        return None


def bounds_of(el):
    nums = [int(v) for v in re.findall(r"-?\d+", el.get("bounds") or "")]
    return nums if len(nums) == 4 else None


def label_of(el):
    parts = [el.get("text") or el.get("content-desc") or ""]
    for sub in el.iter("node"):
        t = sub.get("text") or sub.get("content-desc")
        if t:
            parts.append(t)
    joined = " | ".join(p for p in parts if p)
    return joined[:60]


def scan(xml):
    root = parse(xml)
    focused = None
    nodes = []
    if root is None:
        return None, []
    for el in root.iter("node"):
        b = bounds_of(el)
        if not b:
            continue
        w, h = b[2] - b[0], b[3] - b[1]
        on_screen = b[2] > 0 and b[3] > 0 and b[0] < SCREEN_W and b[1] < SCREEN_H and w > 8 and h > 8
        interactive = el.get("focusable") == "true" or el.get("clickable") == "true"
        if el.get("focused") == "true" and on_screen:
            focused = (tuple(b), label_of(el))
        if interactive and on_screen and el.get("enabled") != "false":
            nodes.append((tuple(b), label_of(el)))
    return focused, nodes


def shot(tag):
    png = os.path.join(OUT, tag + ".png")
    subprocess.run(f"adb exec-out screencap -p > {png}", shell=True)
    jpg = os.path.join(OUT, tag + ".jpg")
    try:
        r = subprocess.run(["convert", png, "-resize", "50%", "-quality", "55", jpg], capture_output=True)
        if r.returncode == 0:
            os.remove(png)
    except Exception:
        pass


def say(line):
    print(line, flush=True)
    report.write(line + "\n")
    report.flush()


def center(b):
    return ((b[0] + b[2]) / 2, (b[1] + b[3]) / 2)


def in_direction(src, dst, direction):
    sx, sy = center(src)
    dx, dy = center(dst)
    if direction == "DOWN":
        return dst[1] >= src[3] - 4 and dy > sy
    if direction == "UP":
        return dst[3] <= src[1] + 4 and dy < sy
    if direction == "RIGHT":
        return dst[0] >= src[2] - 4 and dx > sx
    return dst[2] <= src[0] + 4 and dx < sx



DIALOG_BUTTONS = ["Later", "Not now", "Dismiss", "No thanks", "Skip", "Cancel", "Close", "Plus tard", "Pas maintenant"]
ARTIST = "UCedvOgsKFzcK3hA5taf3KoQ"

PLAYER_KEYS = ['TAP:Play', 'DISMISS', 'EXPAND', 'UP', 'UP', 'UP', 'DOWN', 'DOWN', 'DOWN', 'DOWN', 'DOWN', 'LEFT', 'LEFT', 'LEFT', 'LEFT', 'LEFT', 'RIGHT', 'RIGHT', 'UP', 'UP', 'LEFT', 'LEFT', 'LEFT', 'LEFT', 'LEFT', 'RIGHT', 'DOWN', 'DOWN', 'RIGHT', 'LEFT', 'LEFT', 'LEFT', 'LEFT', 'LEFT', 'DOWN', 'DOWN', 'DOWN', 'RIGHT', 'RIGHT', 'RIGHT']

LYRICS_KEYS = ["TAP:Play", "DISMISS", "EXPAND", "TAP:Lyrics", "DOWN", "DOWN", "LEFT", "RIGHT", "RIGHT", "TAP:Lyrics", "DOWN", "UP", "UP", "LEFT", "LEFT", "RIGHT"]

QUEUE_KEYS = ["TAP:Play", "DISMISS", "EXPAND", "TAP:Queue", "DOWN", "DOWN", "UP", "CENTER", "BACK", "DOWN", "LEFT", "BACK", "BACK"]

SETTINGS_ROUTES = [
    "settings", "settings/account", "settings/appearance", "settings/appearance/extras", "settings/appearance/navigation_bar",
    "settings/appearance/palette_picker", "settings/appearance/icon", "settings/player", "settings/player/audiophile",
    "settings/player/canvas", "settings/lyrics", "settings/lyrics/providers", "settings/content", "settings/privacy",
    "settings/storage", "settings/downloads", "settings/backup_restore", "settings/sources", "settings/integration",
    "settings/internet", "settings/tidal", "settings/qobuz", "settings/deezer", "settings/lastfm", "settings/discord",
    "settings/ai_integration", "settings/android_auto", "settings/language_packs", "settings/hidden_playlists",
    "settings/misc", "settings/update", "settings/about", "settings/po_token", "settings/jiosaavn", "settings/telegram",
]

SETTINGS_KEYS = ["RIGHT", "DOWN", "DOWN", "DOWN", "DOWN", "UP", "UP", "CENTER", "DOWN", "BACK", "UP", "LEFT"]

PAGE_ROUTES = [
    "home", "search", "library", "local_songs", "history", "library_playlists", "library_artists", "stats", "news",
    "account", "new_release", "charts_screen", "mood_and_genres", "smart_playlists", "listen_together", "customize_background",
    f"artist/{ARTIST}/songs", f"artist/{ARTIST}/albums",
]

PAGE_KEYS = ["RIGHT", "DOWN", "DOWN", "DOWN", "UP", "UP", "RIGHT", "LEFT", "LEFT", "CENTER", "BACK", "DOWN"]

TOP_SONGS_KEYS = ["RIGHT", "DOWN", "DOWN", "UP", "UP", "UP", "UP", "UP", "UP", "UP", "UP", "CENTER", "DOWN", "DOWN", "DOWN", "UP", "UP", "UP", "UP", "UP", "UP", "UP", "DOWN", "DOWN", "DOWN", "LEFT"]

MINI_KEYS = ["TAP:Play", "DISMISS", "EXPAND", "LEFT", "LEFT", "LEFT", "LEFT", "LEFT", "DOWN", "DOWN", "DOWN", "DOWN", "RIGHT", "RIGHT", "RIGHT", "RIGHT", "LEFT", "LEFT", "LEFT", "RIGHT"]

TOP_SONGS_ITEMS_KEYS = ["TAP:Top songs", "DISMISS", "DOWN", "DOWN", "UP", "UP", "UP", "UP", "UP", "UP", "UP", "UP", "DOWN", "DOWN", "DOWN", "LEFT"]

SETTINGS_DRILL_KEYS = ["RIGHT", "DOWN", "DOWN", "RIGHT", "DOWN", "DOWN", "DOWN", "LEFT", "DOWN", "DOWN", "RIGHT", "CENTER", "DOWN", "DOWN", "BACK", "BACK", "BACK", "UP"]

# Radio tab on TV: rail -> list, move through stations, pin one (heart), play one, open the player.
RADIO_KEYS = ["RIGHT", "DOWN", "DOWN", "DOWN", "RIGHT", "CENTER", "LEFT", "CENTER", "DOWN", "DOWN", "UP", "EXPAND", "DOWN", "BACK", "BACK"]

# Radio country chips (Quebec / Canada / USA) and collapsible region headers, remote only.
RADIO_REGION_KEYS = ["RIGHT", "DOWN", "RIGHT", "CENTER", "RIGHT", "CENTER", "LEFT", "LEFT", "CENTER", "DOWN", "RIGHT", "CENTER", "DOWN", "UP", "LEFT", "CENTER", "DOWN", "CENTER", "DOWN", "DOWN", "UP", "UP", "CENTER", "DOWN", "DOWN", "DOWN"]

# Podcasts tab on TV: the spotlight, a category, a show from it and back, the category's filters, the chart, a publisher, the last updated.
PODCAST_KEYS = ["RIGHT", "DOWN", "DOWN", "RIGHT", "DOWN", "RIGHT", "CENTER", "DOWN", "CENTER", "BACK", "UP", "UP", "RIGHT", "RIGHT", "CENTER", "BACK", "DOWN", "DOWN", "DOWN", "DOWN", "DOWN", "CENTER", "BACK", "DOWN", "RIGHT"]
# Follow the first show, come back on it, then the "For you" page: followed shows, time choices, episodes.
PODCAST_FOLLOW_KEYS = ["RIGHT", "DOWN", "DOWN", "CENTER", "RIGHT", "CENTER", "BACK", "UP", "LEFT", "CENTER", "DOWN", "DOWN", "RIGHT", "DOWN", "DOWN", "CENTER", "UP", "UP", "UP", "CENTER", "BACK"]

# A show with seasons: down to the season cards, keep one season, then its episodes.
PODCAST_SEASON_KEYS = ["DOWN", "DOWN", "DOWN", "DOWN", "RIGHT", "CENTER", "DOWN", "DOWN", "DOWN", "UP", "UP", "UP", "CENTER", "BACK"]
PODCAST_SEASON_SHOW = "podcast/omfeed%253Ahttps%253A%252F%252Ffeeds.acast.com%252Fpublic%252Fshows%252F63a0a446157e1800116bef05"

# An audiobook from OHdio (parts from the first one), then the pill that says where the search looks.
PODCAST_BOOK_KEYS = ["DOWN", "DOWN", "DOWN", "DOWN", "RIGHT", "LEFT", "UP", "UP", "UP", "UP", "CENTER"]
PODCAST_BOOK = "podcast/omfeed%253Ahttps%253A%252F%252Fici.radio-canada.ca%252Fohdio%252Flivres-audio%252F105722%252Fle-libraire"
PODCAST_PLACE_KEYS = ["RIGHT", "RIGHT", "CENTER", "CENTER", "LEFT", "DOWN", "RIGHT", "DOWN", "DOWN"]

# Keep episodes of a show for later by holding OK: the menu opens, its first line keeps it.
PODCAST_LATER_KEYS = ["DOWN", "DOWN", "DOWN", "DOWN", "HOLD_CENTER", "DOWN", "UP", "CENTER", "HOLD_CENTER", "BACK"]

# Play the first episode of a show that has transcripts, then its text on the player: move through it, go back to the controls.
PODCAST_TRANSCRIPT_KEYS = ["CENTER", "EXPAND", "DISMISS", "RIGHT", "DOWN", "DOWN", "CENTER", "LEFT", "UP", "BACK"]
PODCAST_TRANSCRIPT_SHOW = "podcast/omfeed%253Ahttps%253A%252F%252Fici.radio-canada.ca%252Fohdio%252Fbalados%252F8367%252Fconvictions"

SCENARIOS = [
    ("settings_drill", "settings", SETTINGS_DRILL_KEYS, "all"),
    ("top_songs_page", f"artist/{ARTIST}", TOP_SONGS_KEYS, "all"),
    ("top_songs_items", f"artist/{ARTIST}", TOP_SONGS_ITEMS_KEYS, "all"),
    ("artist_main_full", f"artist/{ARTIST}", ["RIGHT"] + ["DOWN"] * 8 + ["UP"] * 9 + ["LEFT"], "sparse"),
] + [(r.replace("/", "_"), r, SETTINGS_KEYS, "sparse") for r in SETTINGS_ROUTES] + [(r.replace("/", "_"), r, PAGE_KEYS, "sparse") for r in PAGE_ROUTES] + [
    ("mini_player_rail", f"artist/{ARTIST}", MINI_KEYS, "all"),
    ("player_nav", f"artist/{ARTIST}", PLAYER_KEYS, "all"),
    ("player_lyrics", f"artist/{ARTIST}", LYRICS_KEYS, "all"),
    ("player_queue", f"artist/{ARTIST}", QUEUE_KEYS, "all"),
    ("radio_tab", "radio", RADIO_KEYS, "all"),
    ("podcasts_tab", "podcasts", PODCAST_KEYS, "all"),
    ("podcasts_follow", "podcasts", PODCAST_FOLLOW_KEYS, "all"),
    ("podcast_seasons", PODCAST_SEASON_SHOW, PODCAST_SEASON_KEYS, "all"),
    ("podcast_book", PODCAST_BOOK, PODCAST_BOOK_KEYS, "all"),
    ("podcast_later", PODCAST_BOOK, PODCAST_LATER_KEYS, "all"),
    ("podcast_place", "podcasts", PODCAST_PLACE_KEYS, "all"),
    ("podcast_transcript", PODCAST_TRANSCRIPT_SHOW, PODCAST_TRANSCRIPT_KEYS, "all"),
    ("radio_regions", "radio", RADIO_REGION_KEYS, "all"),
    # Settings search on TV: rail -> list, up to the search pill, open the TV keyboard, close it.
    # The pill sits above the first category: UP from Account, OK opens the TV keyboard, type "CACHE".
    ("settings_search", "settings", ["UP", "CENTER", "TAP:c", "TAP:a", "TAP:c", "TAP:h", "TAP:e", "TAP:Done", "DOWN", "DOWN", "CENTER", "BACK", "UP", "UP", "CENTER", "BACK"], "all"),
]

# CRAWL_ONLY="radio_tab,player_nav" runs just those scenarios (quick checks of one screen).
_only = [n.strip() for n in os.environ.get("CRAWL_ONLY", "").split(",") if n.strip()]
if _only:
    SCENARIOS = [sc for sc in SCENARIOS if sc[0] in _only]


def tap_text_nodes(labels):
    xml = dump()
    root = parse(xml)
    if root is None:
        return False
    for el in root.iter("node"):
        text = (el.get("text") or el.get("content-desc") or "").strip()
        if text in labels:
            b = bounds_of(el)
            if b:
                cx, cy = center(b)
                adb("shell", "input", "tap", str(int(cx)), str(int(cy)))
                time.sleep(1.2)
                return True
    return False


def dismiss_dialogs():
    for _ in range(4):
        if not tap_text_nodes(DIALOG_BUTTONS):
            break


def describe_focus():
    xml = dump()
    prefix = ""
    if "Login PO Token" in xml or "Playback confirmation" in xml:
        dismiss_dialogs()
        xml = dump()
        prefix = "[dialog closed] "
    focused, nodes = scan(xml)
    if focused is None:
        return prefix + "focus=None interactive=%d" % len(nodes)
    return prefix + "focus='%s' bounds=%s interactive=%d" % (focused[1], list(focused[0]), len(nodes))


def run_scenario(name, route, keys, shots="all"):
    adb("logcat", "-c")
    adb("shell", "am", "start", "-n", ACTIVITY, "--es", "navigate_to", route)
    time.sleep(7)
    dismiss_dialogs()
    shot(f"{name}_00_start")
    lines = [f"## {name} ({route})", "   start: " + describe_focus()]
    for i, k in enumerate(keys, start=1):
        if k == "EXPAND":
            adb("shell", "am", "start", "-n", ACTIVITY, "--ez", "expand_player", "true")
            time.sleep(5)
            shot(f"{name}_{i:02d}_EXPAND")
            lines.append(f"   {i:02d} EXPAND: " + describe_focus())
            continue
        if k == "BACK":
            key("KEYCODE_BACK", 1.2)
            if shots == "all" or i % 3 == 0:
                shot(f"{name}_{i:02d}_BACK")
            lines.append(f"   {i:02d} BACK: " + describe_focus())
            continue
        if k == "HOLD_CENTER":
            adb("shell", "input", "keyevent", "--longpress", "KEYCODE_DPAD_CENTER")
            time.sleep(1.5)
            shot(f"{name}_{i:02d}_HOLD_CENTER")
            lines.append(f"   {i:02d} HOLD_CENTER: " + describe_focus())
            continue
        if k == "DISMISS":
            dismiss_dialogs()
            shot(f"{name}_{i:02d}_DISMISS")
            lines.append(f"   {i:02d} DISMISS: " + describe_focus())
            continue
        if k.startswith("TAP:"):
            tapped = tap_text_nodes([k[4:]])
            time.sleep(5)
            shot(f"{name}_{i:02d}_TAP")
            lines.append(f"   {i:02d} {k} tapped={tapped}: " + describe_focus())
            continue
        code = "KEYCODE_DPAD_CENTER" if k == "CENTER" else f"KEYCODE_DPAD_{k}"
        key(code, 1.2)
        if shots == "all" or i % 3 == 0 or k == "CENTER":
            shot(f"{name}_{i:02d}_{k}")
        lines.append(f"   {i:02d} {k}: " + describe_focus())
    for line in lines:
        say(line)
    logs = adb("logcat", "-d", "-s", "TvFocus:D")
    for entry in logs.splitlines():
        if "TvFocus" in entry:
            say("   LOG " + entry.split("TvFocus", 1)[-1].strip(": ")[:200])
    fatal = adb("logcat", "-d", "-s", "AndroidRuntime:E")
    for entry in fatal.splitlines()[:14]:
        say("   FATAL " + entry[-200:])
    adb("logcat", "-c")
    for _ in range(3):
        key("KEYCODE_BACK", 0.8)


adb("shell", "settings", "put", "global", "window_animation_scale", "0")
adb("shell", "monkey", "-p", PKG, "1")
time.sleep(25)
for _ in range(8):
    xml = dump()
    root = parse(xml)
    labels = [e.get("text") for e in root.iter("node") if e.get("text")] if root is not None else []
    if any(w in labels for w in ["Next", "Skip for now", "Start listening"]):
        key("KEYCODE_DPAD_CENTER", 3)
        continue
    break
time.sleep(6)
dismiss_dialogs()

for name, route, keys, shots in SCENARIOS:
    try:
        run_scenario(name, route, keys, shots)
    except Exception as error:
        say(f"## {name} SCENARIO_ERROR {error}")
    subprocess.run(["bash", "scripts/tv_crawl_publish.sh", OUT])

subprocess.run(f"adb logcat -d -t 6000 | grep -E 'FATAL EXCEPTION|ANR in|AndroidRuntime' > {OUT}/crashes.txt", shell=True)
report.close()
subprocess.run(["bash", "scripts/tv_crawl_publish.sh", OUT])
