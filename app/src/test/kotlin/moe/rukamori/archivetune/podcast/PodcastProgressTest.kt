/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.podcast

import moe.rukamori.archivetune.models.MediaMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastProgressTest {
    private val hour = 3_600_000L

    @Test
    fun aFewSecondsAreNotRemembered() {
        assertNull(EpisodeProgress.of(8_000, hour, now = 1))
    }

    @Test
    fun anEpisodeResumesWhereItWasLeft() {
        val progress = EpisodeProgress.of(hour / 2, hour, now = 1)!!
        assertFalse(progress.finished)
        assertEquals(hour / 2, progress.resumeMs)
        assertEquals(0.5f, progress.fraction)
    }

    @Test
    fun aFinishedEpisodeStartsOver() {
        val progress = EpisodeProgress.of(hour - 20_000, hour, now = 1)!!
        assertTrue(progress.finished)
        assertEquals(0L, progress.resumeMs)
    }

    @Test
    fun anUnknownLengthIsNeverFinished() {
        assertFalse(EpisodeProgress.of(hour, 0, now = 1)!!.finished)
    }

    @Test
    fun progressSurvivesStorage() {
        val progress = EpisodeProgress(90_000, hour, finished = false, updatedAt = 12)
        assertEquals(progress, EpisodeProgress.decode(progress.encode()))
        assertNull(EpisodeProgress.decode("not a position"))
    }

    @Test
    fun speedsCycle() {
        assertEquals(1.25f, PodcastSpeeds.next(1f))
        assertEquals(PodcastSpeeds.options.first(), PodcastSpeeds.next(2f))
        assertEquals("1×", PodcastSpeeds.label(1f))
        assertEquals("2×", PodcastSpeeds.label(2f))
    }

    @Test
    fun aSongHasNoShow() {
        val episode =
            MediaMetadata(
                id = "a",
                title = "Episode",
                artists = listOf(MediaMetadata.Artist(id = "UC1", name = "Host")),
                duration = 60,
                isPodcast = true,
            )
        assertEquals("UC1", episode.podcastShowKey())
        assertEquals("MPSP1", episode.copy(album = MediaMetadata.Album(id = "MPSP1", title = "Show")).podcastShowKey())
        assertNull(episode.copy(isPodcast = false).podcastShowKey())
    }
}
