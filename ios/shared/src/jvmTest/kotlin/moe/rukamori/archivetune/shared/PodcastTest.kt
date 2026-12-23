/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.EpisodeItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.toSaved
import moe.rukamori.archivetune.shared.player.PlayState
import moe.rukamori.archivetune.shared.player.PlaybackProgressTracker
import moe.rukamori.archivetune.shared.podcast.PodcastLibrary
import moe.rukamori.archivetune.shared.podcast.PodcastShow
import moe.rukamori.archivetune.shared.podcast.PodcastStore
import moe.rukamori.archivetune.shared.podcast.podcastShowKey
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

    private fun episode(
        id: String,
        show: String = "MPSPxyz",
    ) = SongItem(id = id, title = id, artists = listOf(Artist("Mon podcast", show)), duration = 1800, thumbnail = "", isPodcast = true)

    @Test
    fun positionsSurviveARestart() {
        val storage = InMemoryStorage()
        val store = PodcastStore(storage) { 1L }
        store.record("a", 600_000L, 1_800_000L, flush = true)
        store.record("b", 1_790_000L, 1_800_000L, flush = true)
        store.record("c", 5_000L, 1_800_000L, flush = true)
        val reloaded = PodcastStore(storage)
        assertEquals(600_000L, reloaded.resumeMs(episode("a")))
        assertEquals(0L, reloaded.resumeMs(episode("b")))
        assertTrue(reloaded.progress.value.getValue("b").finished)
        assertEquals(setOf("a", "b"), reloaded.progress.value.keys)
        store.record("a", 2_000L, 1_800_000L, flush = false)
        assertEquals(setOf("b"), PodcastStore(storage).progress.value.keys)
    }

    @Test
    fun speedBelongsToTheShow() {
        val store = PodcastStore(InMemoryStorage())
        store.onSpeedChosen(episode("a"), 1.5f)
        assertEquals(1.5f, store.speed(episode("b")))
        assertEquals(null, store.speed(episode("c", show = "autre")))
        assertEquals(null, store.speed(episode("a").copy(isPodcast = false)))
    }

    @Test
    fun podcastFlagSurvivesTheSavedQueue() {
        assertTrue(episode("a").toSaved().toSongItem().isPodcast)
    }

    @Test
    fun trackerReportsPlayingPausedAndStopped() {
        val states = mutableListOf<Pair<PlayState, Long>>()
        val tracker = PlaybackProgressTracker(follows = { it.isPodcast }) { _, state, position, _ -> states += state to position }
        val song = episode("a")
        (0L..13L).forEach { second -> tracker.tick(song, "1", true, false, second * 1000, 1_800_000L, second * 1000) }
        tracker.tick(song, "1", false, true, 13_000L, 1_800_000L, 14_000L)
        tracker.tick(song, "1", false, false, 13_500L, 1_800_000L, 15_000L)
        tracker.tick(null, null, false, false, 0L, 0L, 16_000L)
        assertEquals(
            listOf(PlayState.PLAYING to 3_000L, PlayState.PLAYING to 13_000L, PlayState.PAUSED to 13_500L, PlayState.STOPPED to 13_500L),
            states,
        )
    }

    @Test
    fun followsAndRecentsSurviveARestart() {
        val storage = InMemoryStorage()
        val library = PodcastLibrary(storage)
        library.toggle(PodcastShow("omfeed:https://a.example/1", "Un"))
        library.toggle(PodcastShow("omfeed:https://a.example/2", "Deux"))
        library.toggle(PodcastShow("omfeed:https://a.example/1", "Un"))
        library.recordPlay(episode("ompod:https://a.example/1.mp3", show = "omfeed:https://a.example/1"))
        library.recordPlay(episode("chanson").copy(isPodcast = false))
        val reloaded = PodcastLibrary(storage)
        assertEquals(listOf("Deux"), reloaded.followed.value.map { it.title })
        val recent = reloaded.recents.value.single().toSongItem()
        assertEquals("ompod:https://a.example/1.mp3", recent.id)
        assertEquals("omfeed:https://a.example/1", recent.podcastShowKey())
    }
}
