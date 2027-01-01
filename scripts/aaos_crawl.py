#!/usr/bin/env python3
"""Drives the Android Automotive build on a car emulator and saves screenshots and a report."""
import os, re, struct, subprocess, time
import xml.etree.ElementTree as ET

PKG = os.environ.get("CRAWL_PKG", "moe.rukamori.archivetune.debug")
OUT = os.environ.get("CRAWL_OUT", "crawl-out")
SERVICE = f"{PKG}/moe.rukamori.archivetune.playback.MusicService"
os.makedirs(OUT, exist_ok=True)
report = open(os.path.join(OUT, "report.txt"), "w")
count = 0


def log(line):
    print(line, flush=True)
    report.write(line + "\n")
    report.flush()


def adb(*args, timeout=40):
    """A stuck emulator must end the crawl with what it already has, not hang the job."""
    try:
        return subprocess.run(["adb", *args], capture_output=True, timeout=timeout).stdout
    except subprocess.TimeoutExpired:
        log(f"  TIMEOUT adb {' '.join(args)[:80]}")
        return b""


def sh(*args):
    return adb("shell", *args, "2>&1").decode(errors="replace").strip()


def nodes():
    sh("uiautomator", "dump", "/sdcard/ui.xml")
    try:
        return list(ET.fromstring(sh("cat", "/sdcard/ui.xml")).iter("node"))
    except ET.ParseError:
        return []


def label(node):
    return node.get("text") or node.get("content-desc") or ""


def snap(name):
    global count
    count += 1
    raw = adb("exec-out", "screencap", "-p")
    # A car has several displays: Android 14 then prints a warning in front of the picture.
    start = raw.find(b"\x89PNG")
    if start >= 0:
        with open(os.path.join(OUT, f"{count:02d}_{name}.png"), "wb") as f:
            f.write(raw[start:])
        size = "x".join(map(str, struct.unpack(">II", raw[start + 16:start + 24])))
    else:
        size = f"none ({raw[:120]!r})"
    top = re.search(r"topResumedActivity=.*?u\d+ (\S+)", sh("dumpsys", "activity", "activities"))
    log(f"[{count:02d}_{name}] picture={size} top={top and top.group(1)} texts={[label(n) for n in nodes() if label(n)][:30]}")


def tap(*words, wait=5):
    for n in nodes():
        haystack = f"{label(n)} {n.get('resource-id')}".lower()
        if any(w.lower() in haystack for w in words):
            x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", n.get("bounds")))
            sh("input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
            time.sleep(wait)
            return True
    log(f"  not found: {words}")
    return False


def media_center():
    out = sh("am", "start", "-a", "android.car.intent.action.MEDIA_TEMPLATE",
             "--es", "android.car.intent.extra.MEDIA_COMPONENT", SERVICE)
    log("  " + out.replace("\n", " | "))
    time.sleep(12)


log("android=" + sh("getprop", "ro.build.version.release") + " size=" + sh("wm", "size") + " " + sh("wm", "density"))
sh("settings", "put", "global", "captive_portal_mode", "0")
sh("svc", "wifi", "disable")
time.sleep(3)
sh("svc", "wifi", "enable")
time.sleep(12)
media_center()
snap("media_center")
for tab in ("Library", "Downloaded", "History", "For You"):
    if tap(tab):
        snap("tab_" + tab.replace(" ", "_").lower())
if tap("Suggested songs", wait=15):
    snap("suggested")
    first = [n for n in nodes() if (n.get("resource-id") or "").endswith("/title")]
    if first:
        x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", first[0].get("bounds")))
        log("  playing: " + label(first[0]))
        sh("input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
        time.sleep(30)
        snap("playing")
        log("  session: " + " | ".join(l.strip() for l in sh("dumpsys", "media_session").splitlines()
                                         if "state=PlaybackState" in l or "metadata:" in l)[:900])
media_center()
if tap("settings", "Settings"):
    snap("car_settings")
    if tap("Open the full app", wait=20):
        snap("full_app")
        for skip in ("Skip", "Continue", "Get started", "Next", "Not now", "Done", "Finish"):
            if tap(skip, wait=4):
                snap("onboarding_" + skip.replace(" ", "_").lower())
        sh("wm", "size", "2400x1000")
        time.sleep(6)
        snap("full_app_wide")
        sh("wm", "size", "reset")
        log("  drive: " + sh("cmd", "car_service", "emulate-driving-state", "drive"))
        time.sleep(8)
        snap("full_app_driving")
        media_center()
        snap("media_center_driving")
        sh("cmd", "car_service", "emulate-driving-state", "park")

crash = adb("logcat", "-d", "-b", "crash").decode(errors="replace")
open(os.path.join(OUT, "crash.txt"), "w").write(crash)
log("crashes of the app: " + str(crash.count("Process: " + PKG)))
logcat = adb("logcat", "-d").decode(errors="replace")
pid_lines = [l for l in logcat.splitlines() if "archivetune" in l.lower() or "SessionLife" in l or "AndroidRuntime" in l]
open(os.path.join(OUT, "logcat.txt"), "w").write("\n".join(pid_lines[-1500:]))
