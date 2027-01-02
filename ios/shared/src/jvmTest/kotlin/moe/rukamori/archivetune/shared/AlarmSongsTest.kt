/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import kotlinx.coroutines.runBlocking
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.alarm.AlarmSource
import moe.rukamori.archivetune.shared.alarm.AlarmStore
import moe.rukamori.archivetune.shared.alarm.MusicAlarm
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.OwnPlaylist
import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.settings.AiContentFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AlarmSongsTest {
    private val liked = listOf("a", "b", "c").map { SavedSong(id = it, title = it) }
    private val downloaded = listOf("c", "d").map { SavedSong(id = it, title = it) }
    private val playlists = listOf(OwnPlaylist("p", "Matin", listOf(SavedSong(id = "x", title = "x"))))

    private fun MusicAlarm.ids(online: Boolean = true) = wakeSongs(liked, downloaded, playlists, online).map { it.id }

    @Test
    fun theChosenMusicWakes() {
        val alarm = MusicAlarm("1", shuffle = false)
        assertEquals(listOf("a", "b", "c"), alarm.ids())
        assertEquals(setOf("a", "b", "c"), alarm.copy(shuffle = true).ids().toSet())
        assertEquals(listOf("c", "d"), alarm.copy(source = AlarmSource.DOWNLOADS).ids())
        assertEquals(listOf("x"), alarm.copy(source = AlarmSource.PLAYLIST, playlistId = "p").ids())
        assertEquals(listOf("a", "b", "c"), alarm.copy(source = AlarmSource.PLAYLIST, playlistId = "gone").ids())
    }

    @Test
    fun withoutInternetTheDownloadsTakeOver() {
        val alarm = MusicAlarm("1", shuffle = false)
        assertEquals(listOf("c"), alarm.ids(online = false))
        assertEquals(listOf("c", "d"), alarm.copy(source = AlarmSource.PLAYLIST, playlistId = "p").ids(online = false))
        assertEquals(listOf("a", "b", "c"), alarm.copy(offlineFallback = false).ids(online = false))
    }

    @Test
    fun anAlarmSavedBeforeKeepsItsSong() {
        val storage = InMemoryStorage()
        storage.set(AlarmStore.KEY, """[{"id":"1","song":{"id":"a","title":"a"}},{"id":"2","hour":8}]""")
        val store = AlarmStore(storage)
        assertEquals(AlarmSource.SONG, store.alarm("1")?.source)
        assertEquals(AlarmSource.LIKED, store.alarm("2")?.source)
    }

    @Test
    fun channelsOfTheAiListAreHidden() =
        runBlocking {
            val filter = AiContentFilter(InMemoryStorage()) { url -> if ("blocklist" in url) "! note\n@Robot-Songs\n" else "Maybe AI\n" }
            val robot = SongItem(id = "1", title = "t", artists = listOf(Artist("Robot Songs", null)), thumbnail = "")
            val doubtful = ArtistItem(id = "2", title = "Maybe AI", thumbnail = "", shuffleEndpoint = null, radioEndpoint = null)
            assertFalse(filter.hides(robot, moderate = false))
            assertTrue(filter.refresh(nowMs = 1_000L))
            assertTrue(filter.hides(robot, moderate = false))
            assertFalse(filter.hides(doubtful, moderate = false))
            assertTrue(filter.hides(doubtful, moderate = true))
        }
}
