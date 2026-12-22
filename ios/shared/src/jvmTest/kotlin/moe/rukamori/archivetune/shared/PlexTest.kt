/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.platform.NoPlatformServices
import moe.rukamori.archivetune.shared.plex.PlexTrack
import moe.rukamori.archivetune.shared.plex.PlexSync
import moe.rukamori.archivetune.shared.plex.PlexFile
import moe.rukamori.archivetune.shared.plex.PlexIndex
import moe.rukamori.archivetune.shared.plex.PlexLowData
import moe.rukamori.archivetune.shared.plex.PlexApi
import moe.rukamori.archivetune.shared.plex.PlexServerInfo
import moe.rukamori.archivetune.shared.plex.PlexState
import moe.rukamori.archivetune.shared.plex.PlexStore
import moe.rukamori.archivetune.shared.plex.isPlexId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlexTest {
    private val server = PlexServerInfo("Maison", "https://1-2-3-4.abc.plex.direct:32400", "tok en", listOf("1"))

    @Test
    fun parsesTrackWithPart() {
        val item =
            Json
                .parseToJsonElement(
                    """
                    {"ratingKey":"42","title":"Le Bebe","grandparentTitle":"François Pérusse","parentTitle":"L'Album du peuple","parentRatingKey":"40",
                     "parentThumb":"/library/metadata/40/thumb/1","index":"3","duration":185000,
                     "Media":[{"Part":[{"key":"/library/parts/99/file.flac"}]}]}
                    """.trimIndent(),
                ).jsonObject
        val track = PlexApi.parseTrack(item)!!
        assertEquals("François Pérusse", track.artist)
        assertEquals(3, track.index)
        assertEquals(185000L, track.durationMs)
        assertEquals("https://1-2-3-4.abc.plex.direct:32400/library/parts/99/file.flac?X-Plex-Token=tok%20en", PlexApi.streamUrl(server, track.partKey!!))
        assertTrue(PlexApi.thumbUrl(server, track.thumb)!!.contains("url=%2Flibrary%2Fmetadata%2F40%2Fthumb%2F1"))
    }

    @Test
    fun songItemsUsePlexIds() {
        val store = PlexStore(NoPlatformServices, InMemoryStorage(), CoroutineScope(Dispatchers.Default))
        assertEquals(PlexState.SignedOut, store.state.value)
        val track = PlexApi.parseTrack(Json.parseToJsonElement("""{"ratingKey":"7","title":"x"}""").jsonObject)!!
        val song = store.toSongItem(track)
        assertTrue(song.id.isPlexId())
        assertEquals("plex:7", song.id)
    }

    @Test
    fun playlistsAreAudioOnly() {
        fun parse(text: String) = PlexApi.parsePlaylist(Json.parseToJsonElement(text).jsonObject)
        val playlist = parse("""{"ratingKey":"12","title":"Route","playlistType":"audio","composite":"/playlists/12/composite/1","leafCount":"8"}""")!!
        assertEquals("/playlists/12/composite/1", playlist.thumb)
        assertEquals(8, playlist.count)
        assertEquals(null, parse("""{"ratingKey":"13","title":"Films","playlistType":"video"}"""))
    }

    @Test
    fun onlyHeavyFilesAreConverted() {
        assertTrue(PlexLowData.isWorthwhile(PlexFile("/a", 900)))
        assertEquals(false, PlexLowData.isWorthwhile(PlexFile("/a", 128)))
        assertEquals(false, PlexLowData.isWorthwhile(PlexFile("/a", null)))
        val query = PlexLowData.query("client", "tok en", "42", "abc")
        assertTrue("path=%2Flibrary%2Fmetadata%2F42" in query)
        assertTrue("X-Plex-Token=tok%20en" in query)
    }

    @Test
    fun decisionsOutsideTheThousandsAreRefusals() {
        fun refused(text: String) = PlexApi.isRefusal(Json.parseToJsonElement(text))
        assertEquals(false, refused("""{"MediaContainer":{"generalDecisionCode":1001}}"""))
        assertEquals(true, refused("""{"MediaContainer":{"generalDecisionCode":2006}}"""))
        assertEquals(false, refused("""{"MediaContainer":{}}"""))
    }

    @Test
    fun plexIndexIsRefreshedTwiceADay() {
        val server = PlexServerInfo("Maison", "http://192.168.1.2:32400", "jeton", listOf("1"))
        val hour = 3_600_000L
        val index = PlexIndex("Maison", 100 * hour)
        assertEquals(false, PlexSync.isDue(index, server, 111 * hour))
        assertEquals(true, PlexSync.isDue(index, server, 113 * hour))
        assertEquals(true, PlexSync.isDue(index, server.copy(name = "Autre"), 101 * hour))
    }

    @Test
    fun plexSongsAreFilteredWithoutAccents() {
        fun track(
            key: String,
            title: String,
            artist: String,
        ) = PlexTrack(key, title, artist, "L'Album du peuple", "9", null, 1, 1000, null)
        val tracks = listOf(track("1", "Les deux minutes", "François Pérusse"), track("2", "Autre", "Zaz"))
        assertEquals(listOf("1"), PlexSync.filter(tracks, "perusse MINUTES").map { it.ratingKey })
        assertEquals(2, PlexSync.filter(tracks, " ").size)
        assertEquals(0, PlexSync.filter(tracks, "introuvable").size)
    }
}
