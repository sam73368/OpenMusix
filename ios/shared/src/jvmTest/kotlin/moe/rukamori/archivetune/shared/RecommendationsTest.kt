/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.library.LibraryData
import moe.rukamori.archivetune.shared.library.SavedArtist
import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.lyrics.LyricsScript
import moe.rukamori.archivetune.shared.recommendation.RecFeedback
import moe.rukamori.archivetune.shared.recommendation.RecFeedbackKind
import moe.rukamori.archivetune.shared.recommendation.Recommendations
import moe.rukamori.archivetune.shared.stats.ListenEvent
import moe.rukamori.archivetune.shared.stats.StatsData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecommendationsTest {
    private val now = 1_800_000_000_000L
    private val songs = (1..12).map { SavedSong("s$it", "Song $it", listOf(SavedArtist("Artist ${it % 3}", "UC${it % 3}")), duration = 200, thumbnail = "t") }
    private val stats = StatsData(songs.associateBy { it.id }, songs.take(6).flatMap { song -> List(4) { ListenEvent(song.id, now / 1000 - it * 86_400L, 190) } })
    private val library = LibraryData(likedSongs = songs.take(4), history = songs)

    private fun idsFor(data: LibraryData) = Recommendations.build(data, stats, emptyList(), null, 0.5f, now).let { it.forYou + it.discover }.map { it.song.id }

    @Test
    fun suggestsSongsOnceThereIsEnoughToGoOn() {
        val shelves = Recommendations.build(library, stats, emptyList(), null, 0.5f, now)
        assertFalse(shelves.coldStart)
        assertTrue(shelves.forYou.isNotEmpty())
        assertTrue(shelves.discover.all { suggestion -> stats.events.none { it.id == suggestion.song.id } })
    }

    @Test
    fun asksForMoreListeningWhenThereIsNothingYet() {
        assertTrue(Recommendations.build(LibraryData(), StatsData(), emptyList(), null, 0.5f, now).coldStart)
    }

    @Test
    fun aRefusedArtistIsNotSuggestedAgain() {
        val refused = library.copy(recFeedback = listOf(RecFeedback(targetArtistId = "UC1", kind = RecFeedbackKind.EXCLUDE_ARTIST, createdAtMs = now)))
        val byArtist = songs.filter { it.artists.first().id == "UC1" }.map { it.id }.toSet()
        assertTrue(idsFor(library).any { it in byArtist })
        assertTrue(idsFor(refused).none { it in byArtist })
    }

    @Test
    fun aSongNotToRecommendIsLeftOut() {
        val first = idsFor(library).first()
        assertFalse(first in idsFor(library.copy(notRecommended = listOf(first))))
    }

    @Test
    fun tellsTheWritingsApart() {
        assertEquals(LyricsScript.JAPANESE, LyricsScript.of("君の名は", inJapaneseSong = true))
        assertEquals(LyricsScript.CHINESE, LyricsScript.of("月亮代表我", inJapaneseSong = false))
        assertEquals(LyricsScript.KOREAN, LyricsScript.of("사랑", inJapaneseSong = false))
        assertEquals(LyricsScript.HINDI, LyricsScript.of("प्यार", inJapaneseSong = false))
        assertEquals(LyricsScript.OTHER, LyricsScript.of("Катюша", inJapaneseSong = false))
        assertNull(LyricsScript.of("Élégance", inJapaneseSong = false))
    }
}
