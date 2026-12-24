import json, os, re, sqlite3, subprocess, sys, time, urllib.parse, urllib.request
import xml.etree.ElementTree as ET

MODE = sys.argv[1]
PKG = "moe.rukamori.archivetune.debug"
ACT = f"{PKG}/moe.rukamori.archivetune.MainActivity"
OUT = "shots"
DB = f"/data/data/{PKG}/databases/song.db"
os.makedirs(OUT, exist_ok=True)


def adb(*a, t=90):
    try:
        return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=t).stdout
    except Exception as e:
        print("adb", a, e)
        return ""


def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    try:
        return list(ET.fromstring(adb("shell", "cat", "/sdcard/ui.xml")).iter("node"))
    except Exception:
        return []


def tap(*labels):
    for n in nodes():
        if (n.get("text") or n.get("content-desc")) in labels:
            b = [int(v) for v in re.findall(r"-?\d+", n.get("bounds"))]
            adb("shell", "input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
            time.sleep(2)
            return True
    print("no", labels, [n.get("text") for n in nodes() if n.get("text")][:30])
    return False


def shot(name):
    png = f"{OUT}/{name}.png"
    subprocess.run(f"adb exec-out screencap -p > {png}", shell=True)
    print("shot", name, os.path.getsize(png), flush=True)


def skip_onboarding():
    path = "files/datastore/settings.preferences_pb"
    old = subprocess.run(["adb", "exec-out", "run-as", PKG, "cat", path], capture_output=True).stdout
    if b"No such file" in old[:200]:
        old = b""
    name = b"onboarding_completed"
    entry = b"\x0a" + bytes([len(name)]) + name + b"\x12\x02\x08\x01"
    open("prefs.pb", "wb").write(old + b"\x0a" + bytes([len(entry)]) + entry)
    adb("push", "prefs.pb", "/data/local/tmp/prefs.pb")
    adb("shell", "chmod", "644", "/data/local/tmp/prefs.pb")
    print("prefs", len(old), adb("shell", f"run-as {PKG} sh -c 'mkdir -p files/datastore; cp /data/local/tmp/prefs.pb {path}; ls -la files/datastore'"))


def start(route):
    adb("shell", "am", "start", "-n", ACT, "--es", "navigate_to", route)
    time.sleep(12)


adb("shell", "cmd", "uimode", "night", "yes")
adb("shell", "monkey", "-p", PKG, "1")
time.sleep(30)
STEPS = ("Next", "Suivant", "Continue", "Continuer", "Skip for now", "Passer pour l'instant", "Start listening", "Commencez à écouter", "Later", "Plus tard", "Not now", "Pas maintenant", "Close", "Fermer", "Dismiss")


def onboard():
    clear = 0
    for _ in range(40):
        labels = [n.get("text") or n.get("content-desc") for n in nodes()]
        if any(x in labels for x in STEPS):
            clear = 0
            if MODE == "tv" and any(w in labels for w in ("Next", "Skip for now", "Start listening")):
                adb("shell", "input", "dpad", "keyevent", "KEYCODE_DPAD_CENTER")
                time.sleep(3)
            else:
                tap(*STEPS)
        else:
            clear += 1
            if clear == 3:
                print("onboarded", labels[:12])
                return
            time.sleep(4)



adb("shell", "am", "force-stop", PKG)
skip_onboarding()
adb("root"); time.sleep(5)
adb("shell", "setprop persist.sys.locale fr-CA; stop; sleep 3; start"); time.sleep(60)
adb("shell", "input", "keyevent", "82")
start("library")
onboard()


def swipe(a=1700, b=500, ms=500):
    adb("shell", "input", "swipe", "540", str(a), "540", str(b), str(ms)); time.sleep(3)


def at(x, y, wait=3):
    # The page's texts are not in the phone's UI dump.
    adb("shell", "input", "tap", str(x), str(y)); time.sleep(wait)


def back():
    adb("shell", "input", "keyevent", "BACK"); time.sleep(4)


SHOW = "podcast/omfeed%253Ahttps%253A%252F%252Fici.radio-canada.ca%252Fohdio%252Fbalados%252F8367%252Fconvictions"
start(SHOW); time.sleep(15); shot("01-show")
print([n.get("text") or n.get("content-desc") for n in nodes()][:60])
if not tap("Commencer", "Écouter le premier épisode", "Lire", "Écouter", "Play"):
    at(400, 1010, 3)
time.sleep(15); shot("02-playing")
adb("shell", "am", "start", "-n", ACT, "--ez", "expand_player", "true"); time.sleep(6); shot("03-player")
print([(n.get("text") or n.get("content-desc"), n.get("bounds")) for n in nodes() if n.get("text") or n.get("content-desc")][:60])
tap("Paroles", "Lyrics"); time.sleep(8); shot("04-transcript")
time.sleep(12); shot("05-later")
swipe(1500, 700); shot("06-scrolled")
at(400, 1000, 5); shot("07-tapped")
print(adb("logcat", "-d", "-s", "AndroidRuntime:E")[-4000:])
print(adb("shell", "run-as " + PKG + " true"), adb("shell", f"sqlite3 {DB} \"select id,length(lyrics),providerName from lyrics\""))
