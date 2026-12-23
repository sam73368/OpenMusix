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


def focus(tag):
    f = [n for n in nodes() if n.get("focused") == "true"]
    for n in f:
        print("FOCUS", tag, n.get("bounds"), [s.get("text") or s.get("content-desc") for s in n.iter("node") if s.get("text") or s.get("content-desc")][:4], flush=True)
    if not f:
        print("FOCUS", tag, None, flush=True)


def seed():
    adb("shell", "am", "force-stop", PKG)
    for s in ("", "-wal", "-shm"):
        data = subprocess.run(["adb", "exec-out", "run-as", PKG, "cat", "databases/song.db" + s], capture_output=True).stdout
        print("pulled", s, len(data), data[:60])
        if data and b"No such file" not in data[:200]:
            open("song.db" + s, "wb").write(data)
    con = sqlite3.connect("song.db")
    now = int(time.time() * 1000)
    songs, n = [], 0
    for q in ["Stromae racine carree", "Bigflo Oli", "Orelsan civilisation", "Coeur de pirate", "Daft Punk Random Access", "Les Cowboys Fringants", "Indila mini world", "Angele brol"]:
        u = "https://itunes.apple.com/search?" + urllib.parse.urlencode({"term": q, "entity": "song", "limit": 6, "country": "CA"})
        try:
            res = json.load(urllib.request.urlopen(u, timeout=20))["results"]
        except Exception as e:
            print("itunes", q, e)
            continue
        for r in res:
            n += 1
            art = r["artworkUrl100"].replace("100x100", "600x600")
            songs.append((f"seedsong{n:03d}", r["trackName"], r["artistName"], f"UCseed{r['artistId']}", r["collectionName"], f"MPREseed{r['collectionId']}", art))
    x = lambda sql, *p: con.execute("INSERT OR REPLACE INTO " + sql, p)
    order = [songs[i] for k in range(6) for i in range(k, len(songs), 6)]
    for i, (sid, title, artist, aid, album, alid, art) in enumerate(order):
        x("song(id,title,duration,thumbnailUrl,albumId,albumName,liked,likedDate,totalPlayTime,inLibrary) VALUES(?,?,?,?,?,?,1,?,?,?)", sid, title, 200, art, alid, album, now - i * 60000, 600000, now - i * 60000)
        x("artist(id,name,thumbnailUrl,lastUpdateTime,bookmarkedAt) VALUES(?,?,?,?,?)", aid, artist, art, now, now)
        x("album(id,title,thumbnailUrl,songCount,duration,lastUpdateTime,bookmarkedAt) VALUES(?,?,?,10,2000,?,?)", alid, album, art, now, now)
        x("song_artist_map VALUES(?,?,0)", sid, aid)
        x("song_album_map VALUES(?,?,0)", sid, alid)
        x("album_artist_map VALUES(?,?,0)", alid, aid)
        x("event(songId,timestamp,playTime) VALUES(?,?,?)", sid, now - i * 100000, 200000)
    for i in range(1500):
        x("event(songId,timestamp,playTime) VALUES(?,?,?)", order[i % 9][0], now - 9000000 - i * 100000, 200000)
    for i in range(1234):
        x("song(id,title,duration,liked,likedDate,totalPlayTime,isLocal,inLibrary) VALUES(?,?,200,1,?,0,1,?)", f"content://seed/{i}", f"Fichier {i}", now - 10**9 - i, now)
    for i, name in enumerate(["Route de nuit", "Souper tranquille", "Entraînement", "Classiques", "Québec"]):
        x("playlist(id,name,createdAt,lastUpdateTime,bookmarkedAt,isEditable,isLocal) VALUES(?,?,?,?,?,1,1)", f"LPseed{i}", name, now, now - i, now)
        for p, s in enumerate(order[i * 5:i * 5 + 4 + i]):
            x("playlist_song_map(playlistId,songId,position) VALUES(?,?,?)", f"LPseed{i}", s[0], p)
    try:
        cols = [(c[1], c[2]) for c in con.execute("PRAGMA table_info(format)")]
        for i in range(1234):
            v = [f"content://seed/{i}" if c == "id" else "audio/mpeg" if c == "mimeType" else ("" if "TEXT" in t else 1) for c, t in cols]
            con.execute(f"INSERT OR REPLACE INTO format VALUES({','.join('?' * len(v))})", v)
    except Exception as e:
        print("FORMAT", repr(e))
    con.commit()
    con.execute("PRAGMA wal_checkpoint(TRUNCATE)")
    con.close()
    print("seeded", len(order))
    try:
        for s in ("", "-wal", "-shm"):
            data = subprocess.run(["adb", "exec-out", "run-as", PKG, "cat", "databases/exoplayer_internal.db" + s], capture_output=True).stdout
            if data and b"No such file" not in data[:200]:
                open("exo.db" + s, "wb").write(data)
        exo = sqlite3.connect("exo.db")
        print("exo", [r[0] for r in exo.execute("SELECT name FROM sqlite_master")])
        table = [r[0] for r in exo.execute("SELECT name FROM sqlite_master WHERE name LIKE 'ExoPlayerDownloads%'")][0]
        cols = [(c[1], c[2]) for c in exo.execute(f"PRAGMA table_info({table})")]
        for s in order[:14]:
            v = {"id": s[0], "mime_type": "", "uri": s[0], "stream_keys": "", "custom_cache_key": s[0], "data": s[1].encode(), "state": 3, "start_time_ms": now, "update_time_ms": now, "content_length": 3000000, "stop_reason": 0, "failure_reason": 0, "percent_downloaded": 100.0, "bytes_downloaded": 3000000, "key_set_id": b""}
            exo.execute(f"INSERT OR REPLACE INTO {table} VALUES({','.join('?' * len(cols))})", [v.get(c, 0) for c, _ in cols])
        exo.commit()
        exo.execute("PRAGMA wal_checkpoint(TRUNCATE)")
        exo.close()
        adb("push", "exo.db", "/data/local/tmp/exo.db")
        adb("shell", "chmod", "644", "/data/local/tmp/exo.db")
        print(adb("shell", f"run-as {PKG} sh -c 'rm -f databases/exoplayer_internal.db-wal databases/exoplayer_internal.db-shm; cp /data/local/tmp/exo.db databases/exoplayer_internal.db'"))
    except Exception as e:
        print("EXO", repr(e))
    print(adb("push", "song.db", "/data/local/tmp/song.db"))
    adb("shell", "chmod", "644", "/data/local/tmp/song.db")
    print(adb("shell", f"run-as {PKG} sh -c 'rm -f databases/song.db-wal databases/song.db-shm; cp /data/local/tmp/song.db databases/song.db; ls -la databases'"))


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


if MODE == "phone":
    adb("shell", "am", "force-stop", PKG)
    skip_onboarding()
    start("library")
onboard()
start("library")
shot("00")
print(adb("shell", f"run-as {PKG} ls -la databases"))
try:
    seed()
except Exception as e:
    print("SEED FAILED", repr(e))
if MODE == "phone":
    if int(adb("shell", "getprop", "ro.build.version.sdk").strip() or 0) < 33:
        adb("root")
        time.sleep(5)
        adb("shell", "setprop persist.sys.locale fr-CA; stop; sleep 3; start")
        time.sleep(60)
        adb("shell", "input", "keyevent", "82")
    print(adb("shell", "cmd", "locale", "set-app-locales", PKG, "--user", "0", "--locales", "fr-CA"))
start("library")
onboard()
time.sleep(12)
shot("01")
if MODE == "phone":
    def swipe(up=True):
        a, b = ("1700", "900") if up else ("700", "1900")
        adb("shell", "input", "swipe", "540", a, "540", b, "600")
        time.sleep(2)


    adb("shell", "input", "tap", "449", "311")
    time.sleep(6)
    shot("02-titres")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(3)
    adb("shell", "input", "tap", "660", "311")
    time.sleep(6)
    shot("03-albums")
    for name, route, scroll in [
        ("04-playlists", "library_playlists", 0), ("05-artistes", "library_artists", 0), ("06-spotify", "library_spotify_playlists", 0),
        ("07-favoris", "auto_playlist/liked", 1), ("08-horsligne", "auto_playlist/downloaded", 1), ("09-cache", "cache_playlist/cached", 0),
        ("10-locaux", "local_songs", 1), ("11-top", "top_playlist/50", 1), ("12-historique", "history", 1),
        ("13-smart", "smart_playlists", 0), ("14-smartdetail", "smart_playlist/preset_recently_added", 0),
    ]:
        start(route)
        shot(name)
        if scroll:
            swipe()
            shot(name + "-b")
        if name == "11-top":
            swipe(False)
            adb("shell", "input", "tap", "980", "881")
            time.sleep(4)
            shot("11-top-c")
else:
    for name, route in [
        ("04-playlists", "library_playlists"), ("05-artistes", "library_artists"), ("06-spotify", "library_spotify_playlists"),
        ("07-favoris", "auto_playlist/liked"), ("08-horsligne", "auto_playlist/downloaded"), ("09-cache", "cache_playlist/cached"),
        ("10-locaux", "local_songs"), ("11-top", "top_playlist/50"), ("12-historique", "history"),
        ("13-smart", "smart_playlists"), ("14-smartdetail", "smart_playlist/preset_recently_added"),
    ]:
        start(route)
        focus(name + " start")
        shot(name)
        for k in "DOWN RIGHT DOWN DOWN DOWN".split():
            adb("shell", "input", "dpad", "keyevent", f"KEYCODE_DPAD_{k}")
            time.sleep(1)
            focus(f"{name} {k}")
        shot(name + "-b")
        for k in "UP UP UP UP UP UP RIGHT".split():
            adb("shell", "input", "dpad", "keyevent", f"KEYCODE_DPAD_{k}")
            time.sleep(1)
        focus(f"{name} back up")
        for k in "DOWN LEFT".split():
            adb("shell", "input", "dpad", "keyevent", f"KEYCODE_DPAD_{k}")
            time.sleep(1)
        focus(f"{name} hero")
        shot(name + "-c")
print(adb("logcat", "-d", "-s", "AndroidRuntime:E")[-4000:])
