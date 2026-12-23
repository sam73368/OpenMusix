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


start("podcasts"); time.sleep(20)
shot("01-discover")
adb("shell", "input", "swipe", "850", "1000", "250", "1000", "250"); time.sleep(4)
shot("02-discover-next")
tap("Suivre")
swipe(); shot("03-discover-tiles")
swipe(); shot("04-discover-chart")
swipe(); shot("05-discover-shelves")
swipe(500, 1700); swipe(500, 1700)
tap("Humour"); time.sleep(4); shot("06-theme")
adb("shell", "input", "tap", "250", "1300"); time.sleep(10); shot("07-show")
swipe(); shot("08-show-list")
swipe(500, 2000); swipe(500, 2000)
tap("Suivre"); tap("Écouter le plus récent"); time.sleep(20)
adb("shell", "input", "keyevent", "BACK"); time.sleep(3)
adb("shell", "input", "keyevent", "BACK"); time.sleep(3)
swipe(400, 2000, 200); swipe(400, 2000, 200); swipe(400, 2000, 200)
tap("Pour toi"); time.sleep(12); shot("09-foryou")
swipe(); shot("10-foryou-list")
adb("shell", "wm", "density", "480"); adb("shell", "settings", "put", "system", "font_scale", "1.3"); time.sleep(4)
start("podcasts"); time.sleep(5); shot("11-foryou-small-big-text")
tap("Découvrir"); time.sleep(4); shot("12-discover-small-big-text")
print(adb("logcat", "-d", "-s", "AndroidRuntime:E")[-4000:])

