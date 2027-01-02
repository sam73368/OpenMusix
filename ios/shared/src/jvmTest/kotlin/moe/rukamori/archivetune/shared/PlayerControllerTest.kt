/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.player.AbLoop
import moe.rukamori.archivetune.innertube.models.Album
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.automix.AutoMixPlan
import moe.rukamori.archivetune.shared.player.AudioEngine
import moe.rukamori.archivetune.shared.player.AudioEngineListener
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.player.PlayerOptions
import moe.rukamori.archivetune.shared.player.PlayerTrack
import moe.rukamori.archivetune.shared.player.QueueStore
import moe.rukamori.archivetune.shared.player.RepeatMode
import moe.rukamori.archivetune.shared.podcast.PodcastStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlayerControllerTest {
    private class FakeEngine : AudioEngine {
        val calls = mutableListOf<String>()

        override fun setListener(listener: AudioEngineListener) = Unit

        override fun load(
            track: PlayerTrack,
            autoplay: Boolean,
        ) {
            calls += "load ${track.id}"
        }

        override fun play() {
            calls += "play"
        }

        override fun pause() {
            calls += "pause"
        }

        override fun seekTo(positionMs: Long) {
            calls += "seek $positionMs"
        }

        override fun stop() = Unit

        override fun setPlaybackRate(rate: Float) = Unit

        override fun preload(track: PlayerTrack) {
            calls += "preload ${track.id}"
        }

        override fun armMix(
            track: PlayerTrack,
            plan: AutoMixPlan,
        ): Boolean {
            calls += "arm ${track.id}"
            return true
        }

        override fun disarmMix() {
            calls += "disarm"
        }

        override fun fadeIntoNextLoad(seconds: Float) {
            calls += "fade $seconds"
        }

        override fun setEqualizer(
            enabled: Boolean,
            gainsDb: FloatArray,
            preampDb: Float,
            bassBoostDb: Float,
            balance: Float,
        ) = Unit

        override fun setQueueNavigation(
            hasNext: Boolean,
            hasPrevious: Boolean,
        ) = Unit
    }

    private val engine = FakeEngine()
    private var options = PlayerOptions()
    private val player = PlayerController(engine, CoroutineScope(Dispatchers.Unconfined), radioWhenQueueEnds = { false }, options = { options })

    private fun songs(vararg ids: String) = ids.map { SongItem(id = it, title = it, artists = listOf(Artist("A", null)), duration = 200, thumbnail = "") }

    private fun progress(
        positionMs: Long,
        durationMs: Long = 200_000,
    ) {
        player.onPlaybackStateChanged(isPlaying = true, isBuffering = false)
        player.onProgress(positionMs, durationMs)
    }

    @Test
    fun nextSongIsPreparedOnceThenFaded() {
        options = PlayerOptions(crossfadeSeconds = 6)
        player.playQueue(songs("a", "b"))
        progress(100_000)
        assertEquals(listOf("load a"), engine.calls)
        progress(160_000)
        progress(160_500)
        assertEquals(listOf("load a", "preload b"), engine.calls)
        progress(194_000)
        assertEquals(listOf("load a", "preload b", "fade 6.0", "load b"), engine.calls)
        progress(195_000)
        assertEquals("load b", engine.calls.last())
    }

    @Test
    fun songsOfOneAlbumAreNotFaded() {
        options = PlayerOptions(crossfadeSeconds = 6, noFadeInAlbums = true)
        val album = Album("Album", "MPRE1")
        player.playQueue(songs("a", "b").map { it.copy(album = album) })
        progress(194_000)
        assertTrue(engine.calls.none { it.startsWith("fade") })
    }

    @Test
    fun theLoopGoesBackToItsStart() {
        player.playQueue(songs("a", "b"))
        progress(30_000)
        player.cycleAbLoop()
        progress(45_000)
        player.cycleAbLoop()
        assertEquals(AbLoop(30_000, 45_000), player.abLoop.value)
        progress(45_200)
        assertEquals(30_000, player.positionMs.value)
        player.next()
        assertEquals(null, player.abLoop.value)
    }

    @Test
    fun anAlbumIsPlayedNextInItsOwnOrder() {
        player.playQueue(songs("a", "z"))
        player.playAllNext(songs("b", "c", "d"))
        assertEquals(listOf("a", "b", "c", "d", "z"), player.queue.value.map { it.id })
    }

    @Test
    fun doubledDurationUsesTheAnnouncedOne() {
        options = PlayerOptions(crossfadeSeconds = 5)
        player.playQueue(songs("a", "b"))
        progress(196_000, 400_000)
        assertTrue("fade 4.0" in engine.calls)
    }

    @Test
    fun repeatModes() {
        player.playQueue(songs("a", "b"), 1)
        player.onTrackEnded()
        assertEquals(1, player.currentIndex.value)
        assertEquals(listOf("load b"), engine.calls)
        player.cycleRepeatMode()
        assertEquals(RepeatMode.ALL, player.repeatMode.value)
        player.onTrackEnded()
        assertEquals("load a", engine.calls.last())
        player.cycleRepeatMode()
        player.onTrackEnded()
        assertEquals(0, player.currentIndex.value)
        assertEquals(listOf("load b", "load a", "load a"), engine.calls)
    }

    @Test
    fun permanentShuffleStartsWithTheChosenSong() {
        options = PlayerOptions(permanentShuffle = true)
        val all = songs("a", "b", "c", "d", "e")
        player.playQueue(all, 2)
        assertEquals("c", player.currentSong?.id)
        assertEquals(all.map { it.id }.toSet(), player.queue.value.map { it.id }.toSet())
        assertEquals(5, player.queue.value.size)
        player.playQueue(all, 2, autoplay = false)
        assertEquals(all, player.queue.value)
    }

    @Test
    fun queueComesBackWhereItWas() {
        val storage = InMemoryStorage()
        player.playQueue(songs("a", "b", "c"), 1, title = "Disque")
        progress(47_000)
        QueueStore(storage).save(player)
        val saved = QueueStore(storage).load()!!
        val otherEngine = FakeEngine()
        val other = PlayerController(otherEngine, CoroutineScope(Dispatchers.Unconfined), radioWhenQueueEnds = { false })
        other.restore(saved.songs.map { it.toSongItem() }, saved.index, saved.positionMs, saved.title)
        assertEquals("b", other.currentSong?.id)
        assertEquals("Disque", other.queueTitle.value)
        assertTrue(otherEngine.calls.isEmpty())
        other.togglePlayPause()
        assertEquals(listOf("load b", "seek 40000"), otherEngine.calls)
    }

    @Test
    fun soundCloudSongsResumeOnceTheirAddressIsKnown() {
        val other = PlayerController(engine, CoroutineScope(Dispatchers.Unconfined), radioWhenQueueEnds = { false }, outsideStreamUrl = { "https://example.org/a.mp3" })
        other.restore(songs("soundcloud:1"), 0, 30_000, null)
        other.play()
        assertEquals(listOf("load soundcloud:1", "seek 30000"), engine.calls)
    }

    @Test
    fun errorsStopWhenSkippingIsOff() {
        options = PlayerOptions(skipOnError = false)
        player.playQueue(songs("a", "b"))
        player.onError("illisible")
        assertEquals(0, player.currentIndex.value)
        assertEquals("illisible", player.error.value)
    }

    private fun mixer(similar: List<SongItem> = emptyList()) =
        PlayerController(
            engine,
            CoroutineScope(Dispatchers.Unconfined),
            radioWhenQueueEnds = { false },
            options = { options },
            mixPlan = { _, _, _ -> AutoMixPlan.fallback(fadeMs = 6_000, anchorMs = 190_000, reason = "test") },
            similarSongs = { similar },
        )

    @Test
    fun autoMixArmsThenStartsAtThePlannedPoint() {
        options = PlayerOptions(autoMix = true, crossfadeSeconds = 3)
        val other = mixer()
        other.playQueue(songs("a", "b", "c"))
        other.onPlaybackStateChanged(isPlaying = true, isBuffering = false)
        other.onProgress(100_000, 200_000)
        assertEquals(listOf("load a"), engine.calls)
        other.onProgress(175_000, 200_000)
        assertEquals(listOf("load a", "preload b", "arm b"), engine.calls)
        other.playNext(songs("d").single())
        other.onProgress(176_000, 200_000)
        assertEquals(listOf("preload d", "disarm", "arm d"), engine.calls.takeLast(3))
        other.onMixPoint()
        assertEquals(listOf("fade 6.0", "load d"), engine.calls.takeLast(2))
        other.onMixPoint()
        assertEquals("load d", engine.calls.last())
    }

    @Test
    fun smartShuffleAddsASimilarSongOnlyWhenShuffled() {
        options = PlayerOptions(permanentShuffle = false, smartShuffleEvery = 2)
        val other = mixer(similar = songs("a", "z"))
        other.playQueue(songs("a", "b", "c", "d", "e", "f"))
        repeat(4) { other.next() }
        assertTrue(other.smartPicks.value.isEmpty())
        options = PlayerOptions(permanentShuffle = true, smartShuffleEvery = 2)
        other.playQueue(songs("a", "b", "c", "d", "e", "f"))
        other.next()
        assertTrue(other.smartPicks.value.isEmpty())
        other.next()
        assertEquals(setOf("z"), other.smartPicks.value)
        assertEquals("z", other.queue.value[3].id)
    }

    @Test
    fun doubledFileLengthIsIgnored() {
        player.playQueue(songs("a", "b"))
        progress(100_000, 400_000)
        assertEquals(200_000L, player.durationMs.value)
        progress(200_100, 400_000)
        assertEquals("load b", engine.calls.last())
        assertEquals(1, player.currentIndex.value)
    }

    @Test
    fun doubledFileStopsWhenNothingFollows() {
        val quiet = PlayerController(engine, CoroutineScope(Dispatchers.Unconfined), radioWhenQueueEnds = { false }, options = { options })
        quiet.playQueue(songs("a"))
        quiet.onPlaybackStateChanged(isPlaying = true, isBuffering = false)
        quiet.onProgress(200_100, 400_000)
        assertEquals(200_000L, quiet.positionMs.value)
        assertEquals("load a", engine.calls.first())
    }

    @Test
    fun clearUpcomingKeepsTheCurrentSong() {
        player.playQueue(songs("a", "b", "c"), 1)
        player.clearUpcoming()
        assertEquals(listOf("a", "b"), player.queue.value.map { it.id })
    }

    @Test
    fun movingSongsKeepsTheCurrentOne() {
        val player = PlayerController(engine, CoroutineScope(Dispatchers.Unconfined), radioWhenQueueEnds = { false })
        player.playQueue(songs("a", "b", "c", "d"), 1)
        player.moveInQueue(3, 0)
        assertEquals(listOf("d", "a", "b", "c"), player.queue.value.map { it.id })
        assertEquals("b", player.currentSong?.id)
        player.moveInQueue(0, 3)
        assertEquals("b", player.currentSong?.id)
        player.moveInQueue(1, 3)
        assertEquals(listOf("a", "c", "d", "b"), player.queue.value.map { it.id })
        assertEquals("b", player.currentSong?.id)
        assertEquals(listOf("load b"), engine.calls)
    }

    @Test
    fun podcastsResumeAtTheirOwnSpeed() {
        val store = PodcastStore(InMemoryStorage())
        val episode = SongItem(id = "ep", title = "ep", artists = listOf(Artist("Émission", "MPSP1")), duration = 1800, thumbnail = "", isPodcast = true)
        store.record("ep", 600_000L, 1_800_000L, flush = true)
        val player = PlayerController(engine, CoroutineScope(Dispatchers.Unconfined), radioWhenQueueEnds = { false }, podcasts = store)
        player.playQueue(listOf(episode) + songs("a"))
        assertEquals(listOf("load ep", "seek 600000"), engine.calls)
        player.setSpeed(1.5f)
        player.next()
        assertEquals(1f, player.speed.value)
        player.previous()
        assertEquals(1.5f, player.speed.value)
    }

    @Test
    fun aRefusedPlexStreamIsPlayedAgainFromTheOriginal() {
        var retries = 0
        val player =
            PlayerController(
                engine,
                CoroutineScope(Dispatchers.Unconfined),
                radioWhenQueueEnds = { false },
                outsideStreamUrl = { "https://serveur/chanson" },
                retryOutside = { _, _ -> retries++ == 0 },
            )
        player.playQueue(songs("plex:1", "plex:2"))
        player.onPlaybackStateChanged(isPlaying = true, isBuffering = false)
        player.onProgress(42_000L, 200_000L)
        player.onError("format")
        assertEquals(listOf("load plex:1", "load plex:1", "seek 42000"), engine.calls)
        assertEquals(null, player.error.value)
        player.onError("format")
        assertEquals("load plex:2", engine.calls.last())
    }

    @Test
    fun aSongPickedInTheSearchKeepsTheQueue() {
        var keep = true
        val player = PlayerController(engine, CoroutineScope(Dispatchers.Unconfined), radioWhenQueueEnds = { false }, options = { PlayerOptions(playSongKeepsQueue = keep) })
        player.playQueue(songs("a", "b"))
        player.playKeepingQueue(songs("x").first()) { error("the queue must stay") }
        assertEquals(listOf("a", "x", "b"), player.queue.value.map { it.id })
        assertEquals("x", player.currentSong?.id)
        keep = false
        player.playKeepingQueue(songs("y").first()) { player.playQueue(songs("y")) }
        assertEquals(listOf("y"), player.queue.value.map { it.id })
    }
}
