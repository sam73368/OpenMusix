/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.lyrics.LrcLibTrack
import moe.rukamori.archivetune.shared.lyrics.LrcParser
import moe.rukamori.archivetune.shared.lyrics.LyricsRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LyricsTest {
    @Test
    fun parsesTimeTagsAndSortsLines() {
        val lines =
            LrcParser.parse(
                """
                [ar:Someone]
                [00:12.50]Deuxième
                [00:01.2]Première
                [01:02.345][01:10.00]Refrain
                """.trimIndent(),
            )
        assertEquals(listOf(1200L, 12500L, 62345L, 70000L), lines.map { it.timeMs })
        assertEquals(listOf("Première", "Deuxième", "Refrain", "Refrain"), lines.map { it.text })
    }

    @Test
    fun findsCurrentLine() {
        val lines = LrcParser.parse("[00:01.00]a\n[00:05.00]b\n[00:09.00]c")
        assertEquals(-1, LrcParser.currentLineIndex(lines, 500))
        assertEquals(0, LrcParser.currentLineIndex(lines, 1000))
        assertEquals(1, LrcParser.currentLineIndex(lines, 8999))
        assertEquals(2, LrcParser.currentLineIndex(lines, 60000))
    }

    @Test
    fun cleansVideoSuffixes() {
        assertEquals("Dommage", LyricsRepository.cleanTitle("Dommage (Clip officiel)"))
        assertEquals("Song", LyricsRepository.cleanTitle("Song [Official Music Video]"))
        assertEquals("Song (feat. X)", LyricsRepository.cleanTitle("Song (feat. X)"))
    }

    @Test
    fun picksSyncedLyricsWithMatchingDuration() {
        val tooLong = LrcLibTrack(duration = 300.0, syncedLyrics = "[00:01.00]x")
        val plain = LrcLibTrack(duration = 201.0, plainLyrics = "y")
        val synced = LrcLibTrack(duration = 199.0, syncedLyrics = "[00:01.00]z")
        assertEquals(synced, LyricsRepository.pickBest(listOf(tooLong, plain, synced), 200))
        assertNull(LyricsRepository.pickBest(listOf(tooLong), 200))
    }

    @Test
    fun rejectsAnotherSongOfTheSameArtist() {
        val wrong = LrcLibTrack(trackName = "Sky Is Over", artistName = "Serj Tankian", duration = 175.0, syncedLyrics = "[00:01.00]sky")
        val right = LrcLibTrack(trackName = "Elect The Dead", artistName = "Serj Tankian", duration = 176.0, syncedLyrics = "[00:01.00]dead")
        assertEquals(right, LyricsRepository.pickBest(listOf(wrong, right), 174, "Elect the Dead", "Serj Tankian"))
        assertNull(LyricsRepository.pickBest(listOf(wrong), 174, "Elect the Dead", "Serj Tankian"))
    }
}
