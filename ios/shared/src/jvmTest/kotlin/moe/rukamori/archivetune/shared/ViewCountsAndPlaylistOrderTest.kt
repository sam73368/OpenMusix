/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import moe.rukamori.archivetune.innertube.countWrittenIn
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.catalog.SongVersions
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.PlaylistOrder
import moe.rukamori.archivetune.shared.views.ViewCounts
import moe.rukamori.archivetune.shared.views.compactCount
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ViewCountsAndPlaylistOrderTest {
    private val realSend = PlaylistOrder.send

    @AfterTest
    fun restore() {
        PlaylistOrder.send = realSend
    }

    private fun song(
        id: String,
        views: Long? = null,
    ) = SongItem(id = id, title = "Dommage", artists = listOf(Artist("Bigflo & Oli", null)), thumbnail = "", setVideoId = "set-$id", viewCount = views)

    @Test
    fun countsReadLikeAndroid() {
        assertEquals(
            listOf("999", "1K", "1.3K", "9.9K", "45K", "1.3M", "87M", "2B", "8.9B"),
            listOf(999L, 1_000L, 1_390L, 9_999L, 45_600L, 1_390_000L, 87_900_000L, 2_000_000_000L, 8_950_000_000L).map(::compactCount),
        )
    }

    @Test
    fun frenchCountsAreRead() {
        assertEquals(326_000_000L, countWrittenIn("326\u00A0M de lectures"))
        assertEquals(1_200_000_000L, countWrittenIn("1,2\u00A0Md d'écoutes"))
        assertEquals(45_600L, countWrittenIn("45,6 k vues"))
        assertEquals(12_345L, countWrittenIn("12\u202F345 vues"))
        assertEquals(415L, countWrittenIn("415 vues"))
        assertEquals(364_000_000L, countWrittenIn("364M plays"))
        assertNull(countWrittenIn("vues"))
    }

    @Test
    fun aCountIsFetchedOnceAndKept() =
        runBlocking {
            var asked = 0
            val storage = InMemoryStorage()
            val counts = ViewCounts(storage, songCount = { asked++; 1_300_000L }, searchSongs = { emptyList() })
            listOf(async { counts.load("aaaaaaaaaaa") }, async { counts.load("aaaaaaaaaaa") }).forEach { it.await() }
            counts.load("aaaaaaaaaaa")
            assertEquals(1, asked)
            withTimeout(ViewCounts.SAVE_DELAY_MS * 4) { while (storage.get(ViewCounts.KEY) == null) kotlinx.coroutines.delay(50) }
            assertEquals(1_300_000L, ViewCounts(storage).ofSong("aaaaaaaaaaa"))
        }

    @Test
    fun aFailedCountIsNotAskedAgainRightAway() =
        runBlocking {
            var asked = 0
            val counts = ViewCounts(InMemoryStorage(), songCount = { asked++; null })
            repeat(3) { counts.load("aaaaaaaaaaa") }
            assertEquals(1, asked)
            assertNull(counts.ofSong("aaaaaaaaaaa"))
        }

    @Test
    fun theBestVersionOfASongGivesTheCount() =
        runBlocking {
            val group = SongVersions.viewGroupOf("Dommage", "Bigflo & Oli")!!
            val found = listOf(song("a", 10), song("b", 250_000_000), song("c", 9_000_000_000).copy(title = "Autre chanson"))
            val saving = ViewCounts(InMemoryStorage(), lowDataActive = { true }, searchSongs = { found })
            saving.loadGroup(group)
            assertNull(saving.ofGroup(group.key))
            val counts = ViewCounts(InMemoryStorage(), searchSongs = { found })
            counts.loadGroup(group)
            assertEquals(250_000_000L, counts.ofGroup(group.key))
        }

    @Test
    fun aMoveNamesTheSongThatFollows() =
        runBlocking {
            val sent = Channel<String>(Channel.UNLIMITED)
            PlaylistOrder.send = { id, entry, before ->
                sent.send("$id $entry $before")
                Result.success(Unit)
            }
            val songs = listOf(song("a"), song("b"), song("c"))
            assertTrue(PlaylistOrder.canMove(songs))
            assertFalse(PlaylistOrder.canMove(songs + song("d").copy(setVideoId = null)))
            val first = PlaylistOrder.move("PL1", songs, 2, 0) {}
            assertEquals(listOf("c", "a", "b"), first.map { it.id })
            assertEquals("PL1 set-c set-a", withTimeout(5_000) { sent.receive() })
            val second = PlaylistOrder.move("PL1", first, 0, 2) {}
            assertEquals(listOf("a", "b", "c"), second.map { it.id })
            assertEquals("PL1 set-c null", withTimeout(5_000) { sent.receive() })
        }

    @Test
    fun aRefusedMoveIsReported() =
        runBlocking {
            PlaylistOrder.send = { _, _, _ -> Result.failure(IllegalStateException("no")) }
            val refused = CompletableDeferred<Unit>()
            PlaylistOrder.move("PL1", listOf(song("a"), song("b")), 0, 1) { refused.complete(Unit) }
            withTimeout(5_000) { refused.await() }
        }
}
