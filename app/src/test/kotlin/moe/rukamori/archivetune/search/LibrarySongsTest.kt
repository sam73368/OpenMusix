/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySongsTest {
    @Test
    fun onlyYouTubeSongsCanStandInForResults() {
        assertTrue(LibrarySongs.isYouTubeId("NVbdhwUgwmQ"))
        assertFalse(LibrarySongs.isYouTubeId("plex://track/abc/123"))
        assertFalse(LibrarySongs.isYouTubeId("soundcloud:1234"))
    }

    @Test
    fun typedWildcardsAreOrdinaryCharacters() {
        assertEquals("100\\%", LibrarySongs.escapeLike("100%"))
        assertEquals("a\\_b", LibrarySongs.escapeLike("a_b"))
    }
}
