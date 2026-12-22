/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import moe.rukamori.archivetune.innertube.models.Album
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.scrobble.LastFmApi
import moe.rukamori.archivetune.shared.scrobble.ListenBrainzApi
import moe.rukamori.archivetune.shared.scrobble.ListenListener
import moe.rukamori.archivetune.shared.scrobble.ListenTracker
import moe.rukamori.archivetune.shared.scrobble.ScrobbleTiming
import moe.rukamori.archivetune.shared.scrobble.md5Hex
import moe.rukamori.archivetune.shared.scrobble.toScrobbleTrack
import moe.rukamori.archivetune.shared.stats.StatsPeriod
import moe.rukamori.archivetune.shared.stats.StatsStore
import moe.rukamori.archivetune.shared.stats.formatListeningTime
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScrobbleTest {
    private fun javaMd5(text: String): String =
        MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun song(
        id: String,
        duration: Int? = 200,
        artist: String = "Bigflo & Oli",
        artistId: String? = "UCabc",
        album: String? = "La cour des grands",
    ) = SongItem(
        id = id,
        title = "Titre $id",
        artists = listOf(Artist(artist, artistId)),
        album = album?.let { Album(it, "MPREb_$it") },
        duration = duration,
        thumbnail = "https://example.com/$id.jpg",
    )

    @Test
    fun md5MatchesJava() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", md5Hex(""))
        assertEquals("9e107d9d372bb6826bd81d3542a419d6", md5Hex("The quick brown fox jumps over the lazy dog"))
        val samples = listOf("a", "é à ü 🎵", "x".repeat(55), "y".repeat(56), "z".repeat(63), "w".repeat(64), "v".repeat(1000))
        samples.forEach { assertEquals(javaMd5(it), md5Hex(it), it.take(10)) }
    }

    @Test
    fun lastFmSignatureSortsParamsAndAppendsSecret() {
        val params = LastFmApi(apiKey = "key", secret = "sec").signedParams("track.scrobble", "sk1", mapOf("track[0]" to "T", "artist[0]" to "A"))
        val expected = javaMd5("api_keykeyartist[0]Amethodtrack.scrobblesksk1track[0]Tsec")
        assertEquals(expected, params["api_sig"])
        assertFalse(params.containsKey("format"))
    }

    @Test
    fun listenBrainzBody() {
        val track = song("a1").toScrobbleTrack()!!
        val body = Json.parseToJsonElement(ListenBrainzApi().listenBody(track, 1_700_000_000L)).jsonObject
        assertEquals("single", body["listen_type"]!!.jsonPrimitive.content)
        val listen = body["payload"]!!.jsonArray[0].jsonObject
        assertEquals(1_700_000_000L, listen["listened_at"]!!.jsonPrimitive.long)
        val meta = listen["track_metadata"]!!.jsonObject
        assertEquals("Bigflo & Oli", meta["artist_name"]!!.jsonPrimitive.content)
        assertEquals("La cour des grands", meta["release_name"]!!.jsonPrimitive.content)
        val now = Json.parseToJsonElement(ListenBrainzApi().listenBody(track, null)).jsonObject
        assertEquals("playing_now", now["listen_type"]!!.jsonPrimitive.content)
        assertNull(now["payload"]!!.jsonArray[0].jsonObject["listened_at"])
    }

    @Test
    fun scrobbleThresholds() {
        assertNull(ListenTracker.scrobbleThresholdMs(20))
        assertEquals(100_000L, ListenTracker.scrobbleThresholdMs(200))
        assertEquals(180_000L, ListenTracker.scrobbleThresholdMs(600))
        assertEquals(180_000L, ListenTracker.scrobbleThresholdMs(null))
        val timing = ScrobbleTiming(percent = 25, maxSeconds = 60, minSongSeconds = 45)
        assertNull(ListenTracker.scrobbleThresholdMs(40, timing))
        assertEquals(50_000L, ListenTracker.scrobbleThresholdMs(200, timing))
        assertEquals(60_000L, ListenTracker.scrobbleThresholdMs(600, timing))
    }

    @Test
    fun trackerSendsNowPlayingScrobbleAndEnd() {
        val events = mutableListOf<String>()
        val tracker =
            ListenTracker(
                object : ListenListener {
                    override fun onNowPlaying(song: SongItem) {
                        events += "now:${song.id}"
                    }

                    override fun onScrobble(
                        song: SongItem,
                        startedAtSec: Long,
                    ) {
                        events += "scrobble:${song.id}@$startedAtSec"
                    }

                    override fun onListenEnded(
                        song: SongItem,
                        startedAtMs: Long,
                        listenedMs: Long,
                    ) {
                        events += "end:${song.id}:${listenedMs / 1000}"
                    }
                },
            )
        val a = song("a", duration = 100)
        var now = 1_000_000L
        tracker.tick(a, "1:a", playing = true, nowMs = now)
        repeat(30) {
            now += 1000
            tracker.tick(a, "1:a", playing = true, nowMs = now)
        }
        now += 60_000
        tracker.tick(a, "1:a", playing = false, nowMs = now)
        repeat(25) {
            now += 1000
            tracker.tick(a, "1:a", playing = true, nowMs = now)
        }
        val b = song("b", duration = 100)
        tracker.tick(b, "2:b", playing = true, nowMs = now)
        assertEquals(listOf("now:a", "scrobble:a@1000", "end:a:54", "now:b"), events)
    }

    @Test
    fun trackerPausedSongIsNotCounted() {
        val events = mutableListOf<String>()
        val tracker =
            ListenTracker(
                object : ListenListener {
                    override fun onNowPlaying(song: SongItem) {
                        events += "now"
                    }

                    override fun onScrobble(
                        song: SongItem,
                        startedAtSec: Long,
                    ) {
                        events += "scrobble"
                    }

                    override fun onListenEnded(
                        song: SongItem,
                        startedAtMs: Long,
                        listenedMs: Long,
                    ) {
                        events += "end"
                    }
                },
            )
        tracker.tick(song("a"), "1:a", playing = false, nowMs = 0)
        tracker.tick(null, null, playing = false, nowMs = 1000)
        assertTrue(events.isEmpty())
    }

    @Test
    fun statsCountListensAndRank() {
        val store = StatsStore(InMemoryStorage())
        val day = 86_400_000L
        val now = 400 * day
        store.record(song("a"), now - 1 * day, 120_000)
        store.record(song("a"), now - 2 * day, 120_000)
        store.record(song("b", artist = "Cœur de pirate", artistId = "UCxyz", album = "Blonde"), now - 3 * day, 60_000)
        store.record(song("c"), now - 100 * day, 180_000)
        store.record(song("d"), now - day, 10_000)
        val week = store.summary(StatsPeriod.WEEK, now / 1000)
        assertEquals(3, week.plays)
        assertEquals(300L, week.totalSeconds)
        assertEquals("a", week.topSongs.first().song.id)
        assertEquals(2, week.topSongs.first().plays)
        assertEquals("Bigflo & Oli", week.topArtists.first().name)
        assertEquals(2, week.distinctArtists)
        assertEquals(2, week.topAlbums.size)
        val all = store.summary(StatsPeriod.ALL, now / 1000)
        assertEquals(4, all.plays)
        assertEquals(3, all.distinctSongs)
        val reloaded = StatsStore(InMemoryStorage().also { it.set(StatsStore.KEY, Json.encodeToString(moe.rukamori.archivetune.shared.stats.StatsData.serializer(), store.data.value)) })
        assertEquals(4, reloaded.data.value.events.size)
        store.clear()
        assertEquals(0, store.summary(StatsPeriod.ALL, now / 1000).plays)
    }

    @Test
    fun formatsListeningTime() {
        assertEquals("4 min", formatListeningTime(250))
        assertEquals("2 h 05 min", formatListeningTime(7_500))
    }
}
