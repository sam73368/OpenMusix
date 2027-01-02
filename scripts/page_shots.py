import json, os, re, sqlite3, subprocess, sys, time, urllib.parse, urllib.request
import xml.etree.ElementTree as ET

MODE = "phone"
SHARD = int(sys.argv[1])
SHARDS = int(sys.argv[2])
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


def local_files():
    adb("shell", "mkdir", "-p", "/sdcard/Music")
    for f in sorted(x for x in os.listdir(".") if x.startswith("local") and x.endswith(".mp3")):
        adb("push", f, "/sdcard/Music/" + f)
        adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file:///sdcard/Music/" + f)
    time.sleep(15)
    rows = adb("shell", "content", "query", "--uri", "content://media/external/audio/media", "--projection", "_id:title:duration:_display_name")
    print("LOCAL", rows)
    found = re.findall(r"_id=(\d+), title=(.*?), duration=(\w+), _display_name=(local\d+)", rows)
    real = {"local1": ("Papaoutai", 232), "local2": ("Formidable", 214), "local3": ("Tous les mêmes", 213), "local4": ("Ta fête", 176)}
    return sorted(((f"content://media/external/audio/media/{i}", *real[f], f) for i, t, d, f in found), key=lambda r: r[3])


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
    art = next((o[6] for o in order if o[2] == "Stromae"), order[0][6])
    for p, (sid, title, seconds, _) in enumerate(local_files()):
        x("song(id,title,duration,thumbnailUrl,albumName,liked,likedDate,totalPlayTime,isLocal,inLibrary) VALUES(?,?,?,?,?,1,?,0,1,?)", sid, title, seconds, art, "Racine carrée", now + 60000 - p * 1000, now)
        x("artist(id,name,thumbnailUrl,lastUpdateTime) VALUES(?,?,?,?)", "LAstromae", "Stromae", art, now)
        x("song_artist_map VALUES(?,?,0)", sid, "LAstromae")
        x("playlist(id,name,createdAt,lastUpdateTime,bookmarkedAt,isEditable,isLocal) VALUES('LPlocal','Sur le téléphone',?,?,?,1,1)", now, now, now)
        x("playlist_song_map(playlistId,songId,position) VALUES('LPlocal',?,?)", sid, p)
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
    time.sleep(5 if route.startswith("settings") else 11)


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

ALBUM = "album/MPREb_9nqEki4ZDpp"
ARTIST = "artist/UCedvOgsKFzcK3hA5taf3KoQ"
SHOW = "podcast/omfeed%253Ahttps%253A%252F%252Fici.radio-canada.ca%252Fohdio%252Fbalados%252F8367%252Fconvictions"
# name, route, extra screens below
PAGES = [
    ("accueil", "home", 4), ("recherche", "search", 2), ("resultats", "search/Stromae", 3), ("bibliotheque", "library", 2),
    ("balados", "podcasts", 3), ("balado", SHOW, 1), ("radio", "radio", 1),
    ("album", ALBUM, 2), ("artiste", ARTIST, 4), ("artiste-titres", ARTIST + "/songs", 1), ("artiste-albums", ARTIST + "/albums", 1),
    ("playlist", "online_playlist/PL4fGSI1pDJn6puJdseH2Rt9sMvt9E2M4i", 1), ("playlist-locale", "local_playlist/LPseed4", 1),
    ("bib-playlists", "library_playlists", 1), ("bib-artistes", "library_artists", 1), ("bib-favoris", "auto_playlist/liked", 1),
    ("bib-horsligne", "auto_playlist/downloaded", 1), ("bib-cache", "cache_playlist/cached", 0), ("bib-locaux", "local_songs", 0),
    ("bib-top", "top_playlist/50", 1), ("bib-historique", "history", 1), ("bib-spotify", "library_spotify_playlists", 0),
    ("intelligentes", "smart_playlists", 1), ("intelligente", "smart_playlist/preset_recently_added", 0),
    ("statistiques", "stats", 3), ("annee", "year_in_music", 2), ("compte", "account", 1), ("nouveautes", "new_release", 1),
    ("humeurs", "mood_and_genres", 1), ("reconnaissance", "music_recognition", 0), ("reveils", "alarms", 0), ("reveil-nouveau", "alarms?edit=-1", 2),
    ("ecoute-partagee", "listen_together_from_topbar", 2), ("ecoute-reglages", "settings/integrations/listen_together", 3),
    ("voiture", "car_mode", 0), ("lastfm-tableau", "lastfm_dashboard", 0), ("connexion", "login", 0),
    ("reglages", "settings", 3), ("r-compte", "settings/account", 2), ("r-masquees", "settings/hidden_playlists", 0),
    ("r-apparence", "settings/appearance", 4), ("r-apparence-theme", "settings/appearance?section=theme", 3),
    ("r-apparence-lecteur", "settings/appearance?section=player", 4), ("r-extras", "settings/appearance/extras", 5),
    ("r-barre", "settings/appearance/navigation_bar", 3), ("r-icone", "settings/appearance/icon", 0), ("r-aod", "settings/appearance/aod_customized", 2),
    ("r-palette", "settings/appearance/palette_picker", 1), ("r-createur-theme", "settings/appearance/theme_creator", 1),
    ("r-verre", "settings/appearance/liquid_glass", 2), ("r-fond", "customize_background", 1),
    ("r-lecteur", "settings/player", 2), ("r-video", "settings/player?section=video", 2), ("r-lecture", "settings/player?section=playback", 5),
    ("r-pochettes", "settings/player?section=artwork", 2), ("r-file", "settings/player?section=queue", 3), ("r-divers", "settings/player?section=misc", 3),
    ("r-canvas", "settings/player/canvas", 2), ("r-audiophile", "settings/player/audiophile", 4), ("r-sources", "settings/sources", 3),
    ("r-contenu", "settings/content", 4), ("r-paroles", "settings/lyrics", 5), ("r-paroles-sources", "settings/lyrics/providers", 3),
    ("r-romanisation", "settings/lyrics/romanisation", 2), ("r-langues", "settings/language_packs", 0), ("r-internet", "settings/internet", 2),
    ("r-stockage", "settings/storage", 3), ("r-export", "settings/storage/export_songs", 0), ("r-auto", "settings/android_auto", 2),
    ("r-telechargements", "settings/downloads", 2), ("r-confidentialite", "settings/privacy", 3), ("r-sauvegarde", "settings/backup_restore", 3),
    ("r-discord", "settings/discord", 5), ("r-integration", "settings/integration", 2), ("r-plex", "settings/plex", 2),
    ("r-lastfm", "settings/lastfm", 3), ("r-ia", "settings/ai_integration", 3), ("r-maj", "settings/update", 2), ("r-apropos", "settings/about", 2),
    ("r-dev", "settings/misc", 1),
]


def same(a, b):
    r = subprocess.run(["compare", "-metric", "AE", "-fuzz", "6%", "-extract", "1080x1500+0+300", f"{OUT}/{a}.png", f"{OUT}/{b}.png", "null:"], capture_output=True, text=True)
    try:
        return float(r.stderr.split()[0]) < 4000
    except Exception:
        return False


def texts(tag):
    found = []
    for n in nodes():
        t = (n.get("text") or n.get("content-desc") or "").replace("\n", " / ")
        if t and t not in found:
            found.append(t)
    print("TEXT", tag, json.dumps(found, ensure_ascii=False), flush=True)


def page(name, route, more):
    start(route)
    last = f"{name}-0"
    shot(last)
    texts(last)
    for i in range(1, more + 1):
        adb("shell", "input", "swipe", "540", "1750", "540", "650", "700")
        time.sleep(2.5)
        now = f"{name}-{i}"
        shot(now)
        if same(last, now):
            os.remove(f"{OUT}/{now}.png")
            break
        texts(now)
        last = now


def back(wait=2):
    adb("shell", "input", "keyevent", "BACK")
    time.sleep(wait)


MORE = ("Menu", "Plus d'options", "Plus", "More options", "Autres options")


def player():
    adb("shell", "am", "start", "-n", ACT, "--ez", "expand_player", "true")
    time.sleep(5)


def look(name, more=0):
    shot(f"{name}-0")
    texts(f"{name}-0")
    for i in range(1, more + 1):
        adb("shell", "input", "swipe", "540", "1900", "540", "900", "500")
        time.sleep(2)
        shot(f"{name}-{i}")
        texts(f"{name}-{i}")


def menus():
    """Player, lyrics, queue, car mode and the three-dot menus, with songs kept on the phone."""
    start("local_playlist/LPlocal")
    look("liste-locale")
    tap("Papaoutai")
    time.sleep(8)
    look("apres-lecture")
    player()
    look("lecteur")
    print("PLAYER", [(n.get("text") or n.get("content-desc"), n.get("bounds"), n.get("clickable")) for n in nodes()])
    if tap(*MORE):
        look("lecteur-menu", 2)
        back()
    player()
    if tap("Paroles", "Lyrics"):
        time.sleep(15)
        look("lecteur-paroles")
        print("LYRICS", [(n.get("text") or n.get("content-desc"), n.get("bounds"), n.get("clickable")) for n in nodes()])
        if tap(*MORE):
            look("paroles-menu", 1)
            back()
        back()
    player()
    if tap("File d'attente", "Queue", "File d’attente", "À suivre"):
        look("lecteur-file", 1)
        print("QUEUE", [(n.get("text") or n.get("content-desc"), n.get("bounds"), n.get("clickable")) for n in nodes()])
        back()
    back()
    start("car_mode")
    look("voiture")
    back()


menus()
print(adb("logcat", "-d", "-s", "AndroidRuntime:E")[-4000:])
