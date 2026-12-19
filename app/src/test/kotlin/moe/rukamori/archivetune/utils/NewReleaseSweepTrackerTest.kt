/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewReleaseSweepTrackerTest {
    private val empty = NewReleaseSweepTracker.State(emptyMap(), emptySet())

    @Test
    fun firstSweepOfAnArtistIsABaselineAndShowsNothing() {
        val outcome = NewReleaseSweepTracker.update(empty, mapOf("artist" to listOf("old1", "old2")), today = 20000)
        assertTrue(outcome.freshAlbumIds.isEmpty())
        assertEquals(NewReleaseSweepTracker.BASELINE_DAY, outcome.state.seen["old1"])
    }

    @Test
    fun releaseAppearingAfterTheBaselineIsFreshForThirtyDays() {
        val baseline = NewReleaseSweepTracker.update(empty, mapOf("artist" to listOf("old")), today = 20000).state
        val later = NewReleaseSweepTracker.update(baseline, mapOf("artist" to listOf("new", "old")), today = 20005)
        assertEquals(setOf("new"), later.freshAlbumIds)
        val stillFresh = NewReleaseSweepTracker.update(later.state, mapOf("artist" to listOf("new", "old")), today = 20035)
        assertEquals(setOf("new"), stillFresh.freshAlbumIds)
        val expired = NewReleaseSweepTracker.update(later.state, mapOf("artist" to listOf("new", "old")), today = 20036)
        assertTrue(expired.freshAlbumIds.isEmpty())
    }

    @Test
    fun seenMapRoundTrips() {
        val seen = mapOf("MPREb_a:b" to 0L, "MPREb_c" to 20001L)
        assertEquals(seen, NewReleaseSweepTracker.decodeSeen(NewReleaseSweepTracker.encodeSeen(seen)))
    }
}
