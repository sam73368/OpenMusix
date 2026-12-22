/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.lyrics.KuGouSource
import moe.rukamori.archivetune.shared.lyrics.LrcParser
import moe.rukamori.archivetune.shared.lyrics.LrcRedHit
import moe.rukamori.archivetune.shared.lyrics.LrcRedSource
import moe.rukamori.archivetune.shared.lyrics.LyricLine
import moe.rukamori.archivetune.shared.lyrics.LyricWord
import moe.rukamori.archivetune.shared.lyrics.Lyrics
import moe.rukamori.archivetune.shared.lyrics.LyricsRepository
import moe.rukamori.archivetune.shared.lyrics.YouLyPlusLyrics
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

    private fun wordsOf(body: String): List<String>? =
        TtmlLyrics.parse("""<tt><p begin="1s" end="5s">$body</p></tt>""").single().words?.map { it.text }

    @Test
    fun ttmlWordsKeepTheirSpaces() {
        val hello = """<span begin="1s" end="2s">Hello</span>"""
        val world = """<span begin="2s" end="3s">world</span>"""
        assertEquals(listOf("Hello ", "world"), wordsOf("$hello $world"))
        assertEquals(listOf("Hello", "world"), wordsOf(hello + world))
        assertEquals(listOf("Hello ", "world"), wordsOf("\n  $hello\n  $world\n".trim()))
        assertEquals(listOf("你好", "世界"), wordsOf("""<span begin="1s" end="2s">你好</span>${"\n"}<span begin="2s" end="3s">世界</span>"""))
        assertEquals(null, wordsOf("$hello $world untimed"))
        val background = """<span ttm:role="x-bg"><span begin="3s" end="4s">(oh)</span></span>"""
        assertEquals(listOf("Hello ", "world "), wordsOf("$hello $world $background"))
    }

    @Test
    fun enhancedLrcWords() {
        val line = LrcParser.parse("[00:10.00]<00:10.00>Les <00:10.50>autres<00:11.20>").single()
        assertEquals("Les autres", line.text)
        assertEquals(listOf(LyricWord(10_000, 10_500, "Les "), LyricWord(10_500, 11_200, "autres")), line.words)
        assertEquals(null, LrcParser.parse("[00:10.00]Les autres").single().words)
    }

    @Test
    fun wordLyricsMustMatchTheUsualOnes() {
        fun synced(
            text: String,
            timed: Boolean,
        ) = Lyrics.Synced(listOf(LyricLine(0, text, if (timed) listOf(LyricWord(0, 1, text)) else null)))
        val usual = synced("les autres c'est nous on a tous un peu peur", false)
        val same = synced("Les autres, c'est nous, on a tous un peu peur", true)
        val other = synced("desolate and full of yearning bodies burning", true)
        assertEquals(same, LyricsRepository.choose(usual, usual, listOf(other, same)))
        assertEquals(usual, LyricsRepository.choose(usual, usual, listOf(other)))
        assertEquals(null, LyricsRepository.choose(null, Lyrics.Plain(usual.lines[0].text), listOf(other)))
        assertEquals(Lyrics.Instrumental, LyricsRepository.choose(Lyrics.Instrumental, Lyrics.Instrumental, listOf(same)))
    }

    @Test
    fun youLyPlusSyllablesBecomeWords() {
        fun syllable(
            time: Long,
            text: String,
        ) = YouLyPlusLyrics.Syllable(time, 100, text)
        val line = YouLyPlusLyrics.Line(1_000, 900, "Have enough, love", listOf(syllable(1_000, "Have"), syllable(1_200, "e"), syllable(1_300, "nough"), syllable(1_400, ","), syllable(1_600, "love")))
        val lyrics = YouLyPlusLyrics("Word", listOf(line)).toLyrics() as Lyrics.Synced
        assertEquals(
            listOf(LyricWord(1_000, 1_100, "Have "), LyricWord(1_200, 1_500, "enough, "), LyricWord(1_600, 1_700, "love")),
            lyrics.lines.single().words,
        )
        assertEquals("Have enough, love", lyrics.lines.single().text)
        assertEquals(Lyrics.Plain("a\nb"), YouLyPlusLyrics(null, listOf(YouLyPlusLyrics.Line(text = "a"), YouLyPlusLyrics.Line(text = "b"))).toLyrics())
    }

    @Test
    fun lrcRedPicksTheRightVersion() {
        val live = LrcRedHit("USSM10000001", "Aerials (Live)", "System Of A Down", 235.0)
        val studio = LrcRedHit("USSM10000002", "Aerials", "System Of A Down", 236.0)
        val longer = LrcRedHit("USSM10000003", "Aerials", "System Of A Down", 371.0)
        assertEquals(studio, LrcRedSource.pick(listOf(live, longer, studio), "Aerials", "System Of A Down", 235))
        assertEquals(null, LrcRedSource.pick(listOf(live, longer), "Aerials", "System Of A Down", 235))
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
