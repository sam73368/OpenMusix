/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsConsensusTest {
    private fun synced(lines: List<String>, offsetSeconds: Int = 0): String =
        lines.mapIndexed { index, line ->
            val seconds = offsetSeconds + index * 4
            "[%02d:%02d.00] %s".format(seconds / 60, seconds % 60, line)
        }.joinToString("\n")

    private val skyIsOver =
        listOf(
            "The sky is over",
            "Even though we can't afford",
            "Behind closed eyes lie the mind's",
            "Ready to awaken you",
            "Are you at war with land and all of its creatures",
            "Your not so gentle persuasion",
            "Has been known to wreck economies",
        )

    private val electTheDead =
        listOf(
            "Pulling the strings of a puppet show",
            "Marching in line where the cold winds blow",
            "We elect the dead to lead the living",
            "Nobody listens to the words unsaid",
            "Bury the hope in a paper bed",
            "We elect the dead to lead the living",
            "Silence the voices that sing ahead",
        )

    @Test
    fun sameSongFromTwoProvidersAgreesDespiteTimingAndCase() {
        val a = synced(electTheDead)
        val b = synced(electTheDead.map { it.uppercase() }, offsetSeconds = 1)
        assertEquals(true, LyricsConsensus.sameSong(a, b))
    }

    @Test
    fun anotherSongOfTheSameArtistDisagrees() {
        assertEquals(false, LyricsConsensus.sameSong(synced(skyIsOver), synced(electTheDead)))
    }

    @Test
    fun majorityDropsTheLyricsOfAnotherSong() {
        val candidates =
            listOf(
                LyricsRanking.Candidate("LrcLib", synced(skyIsOver)),
                LyricsRanking.Candidate("BetterLyrics", synced(electTheDead)),
                LyricsRanking.Candidate("Genius", electTheDead.joinToString("\n")),
            )
        val kept = LyricsConsensus.agreeing(candidates, "Elect the Dead", { it.providerName }, { it.lyrics })
        assertEquals(listOf("BetterLyrics", "Genius"), kept.map { it.providerName })
    }

    @Test
    fun titleMentionBreaksATwoProviderTie() {
        val candidates =
            listOf(
                LyricsRanking.Candidate("LrcLib", synced(skyIsOver)),
                LyricsRanking.Candidate("Kugou", synced(electTheDead)),
            )
        val best = LyricsRanking.pickBest(candidates, durationSeconds = 28, title = "Elect the Dead")
        assertEquals("Kugou", best?.providerName)
    }

    @Test
    fun videoBoundProviderOutweighsOneSearchProvider() {
        val candidates =
            listOf(
                LyricsRanking.Candidate("LrcLib", synced(skyIsOver)),
                LyricsRanking.Candidate("SimpMusic", synced(electTheDead)),
            )
        val kept = LyricsConsensus.agreeing(candidates, "Untitled", { it.providerName }, { it.lyrics })
        assertEquals(listOf("SimpMusic"), kept.map { it.providerName })
    }

    @Test
    fun undecidableTieKeepsEveryCandidate() {
        val candidates =
            listOf(
                LyricsRanking.Candidate("LrcLib", synced(skyIsOver)),
                LyricsRanking.Candidate("Kugou", synced(electTheDead)),
            )
        val kept = LyricsConsensus.agreeing(candidates, "Untitled", { it.providerName }, { it.lyrics })
        assertEquals(2, kept.size)
    }

    @Test
    fun confirmationNeedsAnAgreeingProviderOrAVideoBoundOne() {
        assertFalse(LyricsConsensus.isConfirmed(synced(skyIsOver), "LrcLib", listOf(synced(electTheDead))))
        assertTrue(LyricsConsensus.isConfirmed(synced(electTheDead), "LrcLib", listOf(electTheDead.joinToString("\n"))))
        assertTrue(LyricsConsensus.isConfirmed(synced(skyIsOver), "SimpMusic", emptyList()))
    }

    @Test
    fun titleMatchRejectsAnotherSongAndAcceptsVariants() {
        assertFalse(LyricsTitleMatch.titleMatches("Elect the Dead", "Sky Is Over"))
        assertTrue(LyricsTitleMatch.titleMatches("Elect the Dead", "Elect The Dead (Remastered)"))
        assertTrue(LyricsTitleMatch.titleMatches("Ça va aller", "Ca va aller"))
        assertFalse(LyricsTitleMatch.titleMatches("Elect the Dead", null))
        assertTrue(LyricsTitleMatch.artistMatches("Serj Tankian", "Serj Tankian & Friends"))
        assertFalse(LyricsTitleMatch.artistMatches("Serj Tankian", "System of a Down"))
    }
}
