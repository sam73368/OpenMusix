/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.listentogether

import org.junit.Assert.assertEquals
import org.junit.Test

class RoomQueueTest {
    private fun song(
        id: String,
        title: String,
        duration: Long = 131_000L,
    ) = TrackInfo(id, title, "System Of A Down", "Mezmerize", duration)

    private val album = listOf(song("1", "Revenga"), song("2", "Cigaro"), song("3", "Radio/Video"), song("4", "Question!"))

    @Test
    fun aSongOfTheQueueIsFound() {
        assertEquals(1, RoomQueue.find(album, song("2", "Cigaro"), 0))
        assertEquals(1, RoomQueue.find(album, song("2", "Cigaro"), 3))
        assertEquals(-1, RoomQueue.find(album, song("9", "Sad Statue"), 0))
        assertEquals(-1, RoomQueue.find(emptyList(), song("2", "Cigaro"), 0))
    }

    @Test
    fun theOtherEditionOfASongIsTheSameSong() {
        assertEquals(1, RoomQueue.find(album, song("clean", "Cigaro"), 0))
        assertEquals(-1, RoomQueue.find(album, song("live", "Cigaro (Live)"), 0))
        assertEquals(-1, RoomQueue.find(album, song("long", "Cigaro", 240_000L), 0))
    }

    @Test
    fun theClosestCopyWins() {
        val twice = album + album
        assertEquals(5, RoomQueue.find(twice, song("2", "Cigaro"), 3))
        assertEquals(1, RoomQueue.find(twice, song("2", "Cigaro"), 1))
        assertEquals(5, RoomQueue.find(twice, song("2", "Cigaro"), 7))
    }
}
