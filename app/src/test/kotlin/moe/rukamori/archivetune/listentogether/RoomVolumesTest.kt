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

class RoomVolumesTest {
    private fun RoomVolumes.request(
        from: String,
        target: String?,
        volume: Float?,
    ) = onRequest(allowed = from == "samy", target, volume, myUserId = "mom")

    @Test
    fun onlyTheHostChangesThisDevice() {
        val volumes = RoomVolumes().apply { onRoom("ABCD") }
        assertFalse(volumes.request("guest", "mom", 0f))
        assertFalse(volumes.request("samy", "guest", 0f))
        assertFalse(volumes.request("samy", "mom", null))
        assertFalse(volumes.request("samy", "mom", Float.NaN))
        assertEquals(1f, volumes.mine.value)
        assertTrue(volumes.request("samy", "mom", 0.4f))
        assertEquals(0.4f, volumes.mine.value)
    }

    @Test
    fun turningOnePersonDownLeavesTheOthers() {
        val volumes = RoomVolumes().apply { onRoom("ABCD") }
        volumes.setOther("mom", 1f)
        volumes.setMine(0f)
        assertEquals(0f, volumes.mine.value)
        assertEquals(1f, volumes.others.value["mom"])
        volumes.onLeft("mom")
        assertTrue(volumes.others.value.isEmpty())
    }

    @Test
    fun reconnectingKeepsTheVolumeAndAnotherRoomStartsFull() {
        val volumes = RoomVolumes().apply { onRoom("ABCD") }
        volumes.setMine(0.2f)
        volumes.onRoom("ABCD")
        assertEquals(0.2f, volumes.mine.value)
        volumes.onRoom("EFGH")
        assertEquals(1f, volumes.mine.value)
    }

    @Test
    fun gainKeepsBothEnds() {
        assertEquals(0f, RoomVolumes.gain(0f))
        assertEquals(1f, RoomVolumes.gain(1f))
        assertEquals(0.25f, RoomVolumes.gain(0.5f))
    }
}
