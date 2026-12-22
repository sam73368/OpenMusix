/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.lyrics.KuGouSource
import moe.rukamori.archivetune.shared.lyrics.TtmlLyrics
import moe.rukamori.archivetune.shared.lyrics.LyricsTitleMatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LyricsProvidersTest {
    @Test
    fun ttmlLinesKeepLeadVocalsOnly() {
        val ttml =
            """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><body><div>
            <p begin="00:12.500" end="00:15.000"><span begin="00:12.500">Les</span> <span begin="00:13.000">autres</span> <span ttm:role="x-bg"><span begin="00:14.000">(oh</span> <span begin="00:14.300">oh)</span></span></p>
            <p begin="1:02.25" end="1:05"><span>C&apos;est</span> <span>nous</span></p>
            <p begin="75.5s">Fin &amp; tout</p>
            </div></body></tt>
            """.trimIndent()
        val lines = TtmlLyrics.parse(ttml)
        assertEquals(listOf(12_500L, 62_250L, 75_500L), lines.map { it.timeMs })
        assertEquals(listOf("Les autres", "C'est nous", "Fin & tout"), lines.map { it.text })
    }

    @Test
    fun ttmlTimeFormats() {
        assertEquals(3_723_400L, TtmlLyrics.parseTime("1:02:03.4"))
        assertEquals(1_500L, TtmlLyrics.parseTime("1500ms"))
        assertEquals(9_000L, TtmlLyrics.parseTime("9s"))
    }

    @Test
    fun kuGouDropsCreditLines() {
        val lyricLines = (10 until 50).map { "[00:${it}.00]Line $it" }
        val lrc =
            (
                listOf("[00:00.00]Song - Artist", "[00:01.00]词：Writer", "[00:02.00]曲：Composer") +
                    lyricLines +
                    listOf("[03:00.00]制作人：Producer")
            ).joinToString("\n")
        assertEquals(lyricLines.joinToString("\n"), KuGouSource.normalize(lrc))
        assertEquals("Hello ", KuGouSource.normalizeTitle("Hello (Remastered 2011)"))
    }

    @Test
    fun lyricsOfAnotherSongAreRejected() {
        val official = "Les autres c'est nous\nOn a tous un peu peur des autres"
        assertTrue(LyricsTitleMatch.sameLyrics(official, "les autres c'est nous\non a tous un peu peur\ndes autres"))
        assertFalse(LyricsTitleMatch.sameLyrics(official, "Don't you see their bodies burning\ndesolate and full of yearning"))
    }
}
