/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.listentogether

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomCoHostsTest {
    private val coHosts = RoomCoHosts().apply { onRoom("ABCD") }

    @Test
    fun onlyTheHostNamesAndRemovesCoHosts() {
        coHosts.onList("mom", "samy", listOf("mom"))
        assertFalse("mom" in coHosts)
        coHosts.onList("samy", "samy", listOf("mom", "samy"))
        assertEquals(setOf("mom"), coHosts.members.value)
        coHosts.onList("samy", "samy", null)
        assertFalse("mom" in coHosts)
    }

    @Test
    fun aCoHostRemovesGuestsOnly() {
        coHosts.set("mom", true)
        coHosts.set("dad", true)
        assertTrue(coHosts.canRemove("mom", "guest", "samy"))
        assertFalse(coHosts.canRemove("mom", "samy", "samy"))
        assertFalse(coHosts.canRemove("mom", "dad", "samy"))
        assertFalse(coHosts.canRemove("guest", "mom", "samy"))
        assertTrue(coHosts.canRemove("samy", "mom", "samy"))
    }

    @Test
    fun anotherRoomStartsWithoutCoHosts() {
        coHosts.set("mom", true)
        coHosts.onRoom("ABCD")
        assertTrue("mom" in coHosts)
        coHosts.onRoom("EFGH")
        assertFalse("mom" in coHosts)
    }

    @Test
    fun aSkipInTheSameQueueIsRecognised() {
        val queue = (1..200).map { "s$it" }
        val part = RoomCoHosts.window(queue, 100)
        assertEquals(60, part.size)
        assertEquals("s91", part.first())
        assertEquals(90, RoomCoHosts.locate(queue, part))
        assertEquals(-1, RoomCoHosts.locate(queue, listOf("s1", "s3")))
        assertEquals(-1, RoomCoHosts.locate(listOf("s1"), part))
        assertEquals(-1, RoomCoHosts.locate(queue, emptyList()))
    }
}
