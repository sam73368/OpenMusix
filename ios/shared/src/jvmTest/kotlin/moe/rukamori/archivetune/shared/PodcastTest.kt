/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.EpisodeItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.shared.podcast.toSongItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PodcastTest {
    @Test
    fun episodeBecomesPlayableSong() {
        val episode =
            EpisodeItem(
                id = "abc123",
                browseId = "MPEDabc",
                title = "Épisode 1",
                podcast = Artist(name = "Mon podcast", id = "MPSPxyz"),
                description = "Description",
                dateText = "12 déc.",
                durationText = "45 min",
                duration = 2700,
                thumbnail = "https://img/ep.jpg",
                endpoint = WatchEndpoint(videoId = "abc123"),
            )
        val song = episode.toSongItem()
        assertEquals("abc123", song.id)
        assertEquals("Épisode 1", song.title)
        assertEquals(listOf("Mon podcast"), song.artists.map { it.name })
        assertEquals(2700, song.duration)
        assertTrue(song.isPodcast)
    }
}
