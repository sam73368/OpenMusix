/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import moe.rukamori.archivetune.innertube.models.Album
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.backup.AutoBackup
import moe.rukamori.archivetune.shared.backup.AutoBackupSettings
import moe.rukamori.archivetune.shared.canvas.CanvasSource
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.LibraryData
import moe.rukamori.archivetune.shared.library.LibraryStore
import moe.rukamori.archivetune.shared.library.PlaylistCsv
import moe.rukamori.archivetune.shared.library.SavedPlaylist
import moe.rukamori.archivetune.shared.library.visiblePlaylists
import moe.rukamori.archivetune.shared.scrobble.LastFmApi
import moe.rukamori.archivetune.shared.scrobble.LastFmDashboard
import moe.rukamori.archivetune.shared.sponsorblock.SponsorBlock
import moe.rukamori.archivetune.shared.sponsorblock.SponsorBlockSegment
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaylistToolsTest {
    private fun hex(
        algorithm: String,
        text: String,
    ) = MessageDigest.getInstance(algorithm).digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    @Test
    fun sponsorSegmentsAreFilteredAndMerged() {
        val body =
            """[{"videoID":"other","segments":[{"segment":[0,99],"category":"intro","actionType":"skip"}]},
            {"videoID":"abcdefghijk","segments":[
            {"segment":[10.0,20.0],"category":"intro","actionType":"skip"},
            {"segment":[15.5,30.25],"category":"sponsor","actionType":"skip"},
            {"segment":[50,60],"category":"filler","actionType":"skip"},
            {"segment":[70,80],"category":"intro","actionType":"mute"},
            {"segment":[90,90.05],"category":"intro","actionType":"skip"}]}]"""
        val segments = SponsorBlock.parse(body, "abcdefghijk", setOf("intro", "sponsor"))
        assertEquals(listOf(SponsorBlockSegment(10_000, 30_250)), segments)
        assertEquals(30_250L, SponsorBlock.skipTarget(12_000, 200_000, segments))
        assertEquals(25_000L, SponsorBlock.skipTarget(12_000, 25_000, segments))
        assertNull(SponsorBlock.skipTarget(9_999, 200_000, segments))
        assertNull(SponsorBlock.skipTarget(30_240, 200_000, segments))
    }

    @Test
    fun sponsorRequestDetails() {
        assertEquals(hex("SHA-256", "dQw4w9WgXcQ").take(4), SponsorBlock.hashPrefix("dQw4w9WgXcQ"))
        assertEquals("https://sponsor.ajay.app", SponsorBlock.normalizeApiUrl(""))
        assertEquals("https://sb.exemple.ca", SponsorBlock.normalizeApiUrl(" https://sb.exemple.ca/ "))
        assertNull(SponsorBlock.normalizeApiUrl("http://sb.exemple.ca"))
        assertNull(SponsorBlock.normalizeApiUrl("https://moi@sb.exemple.ca"))
    }

    @Test
    fun csvMatchesAndroid() {
        val song = SongItem(id = "id1", title = "=SOMME(\"a\")", artists = listOf(Artist("A", null), Artist("B", null)), album = Album("Disque", "M"), thumbnail = "")
        assertEquals("\uFEFF\"Title\",\"Artist\",\"Album\",\"Media ID\"\r\n\"'=SOMME(\"\"a\"\")\",\"A; B\",\"Disque\",\"id1\"\r\n", PlaylistCsv.content(listOf(song)))
        assertEquals("Été _ 2026.csv", PlaylistCsv.fileName(" Été / 2026. "))
        assertEquals("playlist.csv", PlaylistCsv.fileName("  "))
    }

    @Test
    fun hiddenAndTaggedPlaylists() {
        val storage = InMemoryStorage()
        val store = LibraryStore(storage)
        assertTrue(store.createTag("Route"))
        assertFalse(store.createTag(" route "))
        val tag = store.data.value.playlistTags.single()
        store.toggleTag(tag.id, "p1")
        store.setPlaylistHidden("p2", true)
        val saved = LibraryStore(storage).data.value
        val data: LibraryData = saved.copy(playlists = listOf(SavedPlaylist("p1", "Un"), SavedPlaylist("p2", "Deux"), SavedPlaylist("p3", "Trois")))
        assertEquals(listOf("p1", "p3"), visiblePlaylists(data, null, false).map { it.id })
        assertEquals(listOf("p2"), visiblePlaylists(data, null, true).map { it.id })
        assertEquals(listOf("p1"), visiblePlaylists(data, tag.id, false).map { it.id })
    }

    @Test
    fun lastFmDashboardLists() {
        val recent =
            """{"recenttracks":{"track":[
            {"name":"B","artist":{"#text":"X"},"@attr":{"nowplaying":"true"},"image":[{"size":"small","#text":"s"},{"size":"large","#text":"l"}]},
            {"name":"A","artist":{"#text":"X"}},{"name":"a","artist":{"#text":"x"}},{"name":"B","artist":{"#text":"X"}},{"name":"A","artist":{"#text":"X"}}],
            "@attr":{"total":"1234"}}}"""
        val list = LastFmDashboard.list(Json.parseToJsonElement(recent).jsonObject, "recenttracks", "track")
        assertEquals(1234L, list.total)
        assertEquals("l", list.entries.first().image)
        val merged = LastFmDashboard.mergeRepeats(list.entries)
        assertEquals(listOf("B" to 1, "A" to 3), merged.map { it.name to it.playCount })
        assertTrue(merged.first().nowPlaying)
        val single = """{"topartists":{"artist":{"name":"Seul","playcount":"42","image":[{"#text":"https://x/2a96cbd8b46e442fc41c2b86b821562f.png"}]}}}"""
        val artist = LastFmDashboard.list(Json.parseToJsonElement(single).jsonObject, "topartists", "artist").entries.single()
        assertEquals(42, artist.playCount)
        assertNull(artist.image)
        val profile = LastFmDashboard.profile(Json.parseToJsonElement("""{"user":{"name":"n","playcount":"99"}}""").jsonObject)
        assertEquals(99L, profile?.scrobbles)
    }

    @Test
    fun automaticBackupDueDates() {
        val day = 86_400_000L
        val weekly = AutoBackupSettings(folderName = "iCloud")
        assertFalse(AutoBackup.isDue(AutoBackupSettings(), day))
        assertTrue(AutoBackup.isDue(weekly, day))
        assertFalse(AutoBackup.isDue(weekly.copy(lastSuccessMs = day), 7 * day))
        assertTrue(AutoBackup.isDue(weekly.copy(lastSuccessMs = day), 8 * day))
        val failed = weekly.copy(lastSuccessMs = day, lastAttemptMs = 9 * day, lastError = "x")
        assertFalse(AutoBackup.isDue(failed, 9 * day + 60_000))
        assertTrue(AutoBackup.isDue(failed, 9 * day + 3_600_000))
    }

    @Test
    fun canvasOnlyForThePlayingSong() {
        fun item(
            name: String,
            artist: String,
            album: String,
            video: String?,
        ) = """{"attributes":{"name":"$name","artistName":"$artist","albumName":"$album"${video?.let { ""","editorialVideo":{"motionDetailSquare":{"video":"$it"}}""" }.orEmpty()}},
            "relationships":{"albums":{"data":[{"id":"$album-id"}]}}}"""
        val body =
            """{"results":{"songs":{"data":[
            ${item("Autre titre", "Zaz", "Un", "https://v/autre")},
            ${item("Mon titre", "Quelqu'un d'autre", "Un", "https://v/artiste")},
            ${item("Mon titre", "Zaz", "Zaz Essentials", "https://v/compil")},
            ${item("Mon titre", "Zaz", "Deux", "https://v/deux")},
            ${item("Mon titre", "Zaz", "Un", null)}]}}}"""
        val found = CanvasSource.candidates(Json.parseToJsonElement(body).jsonObject, "Mon titre", "Zaz", "Un")
        assertEquals(listOf("Un-id" to null, "Deux-id" to "https://v/deux"), found.map { it.albumId to it.video })
        val album = """{"data":[{"attributes":{"name":"Un","editorialVideo":{"motionDetailTall":{"video":"https://v/tall"},"motionDetailSquare":{"video":"https://v/sq"}}}}]}"""
        assertEquals("https://v/tall", CanvasSource.albumVideo(Json.parseToJsonElement(album).jsonObject))
    }

    @Test
    fun canvasTokenIsTheUnexpiredWebOne() {
        fun jwt(payload: String): String {
            val encoder = java.util.Base64.getUrlEncoder().withoutPadding()
            return listOf("""{"alg":"ES256","typ":"JWT"}""", payload, "signature-de-test").joinToString(".") { encoder.encodeToString(it.toByteArray()) }
        }
        val expired = jwt("""{"iss":"AMPWebPlay","exp":100}""")
        val other = jwt("""{"iss":"Autre","exp":5000}""")
        val web = jwt("""{"iss":"AMPWebPlay","exp":5000}""")
        assertEquals(web, CanvasSource.pickToken("a=\"$expired\",b=\"$other\",c=\"$web\"", 1_000))
        assertNull(CanvasSource.pickToken(expired, 1_000))
        val html = """<script src="/assets/index~abc.js"></script><script src="/assets/autre.js"></script>"""
        assertEquals(listOf("https://music.apple.com/assets/index~abc.js", "https://music.apple.com/assets/autre.js"), CanvasSource.bundles(html))
    }

    @Test
    fun libreFmToken() {
        assertEquals(hex("MD5", "samy" + hex("MD5", "secret")), LastFmApi().authToken("samy", "secret"))
    }
}
