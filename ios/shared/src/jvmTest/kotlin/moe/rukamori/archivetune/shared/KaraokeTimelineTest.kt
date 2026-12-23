package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.karaoke.KaraokeCue
import moe.rukamori.archivetune.shared.karaoke.KaraokeTimeline
import moe.rukamori.archivetune.shared.karaoke.SungLine
import moe.rukamori.archivetune.shared.karaoke.SungWord
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

class KaraokeTimelineTest {
    private fun line(
        text: String,
        start: Long,
        end: Long = 0,
        words: List<SungWord> = emptyList(),
    ) = SungLine(text, start, end, words)

    @Test
    fun introCountsDownToTheFirstLine() {
        val timeline = KaraokeTimeline(listOf(line("Hello", 10_000, 12_000), line("World", 12_500, 14_000)))
        val early = timeline.cueAt(1_000)
        assertEquals(KaraokeCue(line = 0, waitMs = 9_000, breakMs = 10_000), early)
        assertEquals(0, KaraokeTimeline.countdown(early))
        assertEquals(3, KaraokeTimeline.countdown(timeline.cueAt(7_000)))
        assertEquals(2, KaraokeTimeline.countdown(timeline.cueAt(8_500)))
        assertEquals(1, KaraokeTimeline.countdown(timeline.cueAt(9_999)))
        assertEquals(0, KaraokeTimeline.countdown(timeline.cueAt(10_000)))
    }

    @Test
    fun nextLineShowsAsSoonAsTheCurrentOneIsOver() {
        val timeline = KaraokeTimeline(listOf(line("One", 0, 2_000), line("Two", 9_000, 11_000)))
        assertEquals(0, timeline.cueAt(1_999).line)
        assertEquals(1, timeline.cueAt(2_300).line)
        assertEquals(7_000, timeline.cueAt(2_300).breakMs)
    }

    @Test
    fun linesThatFollowEachOtherHaveNoCountdown() {
        val timeline = KaraokeTimeline(listOf(line("One", 0, 2_000), line("Two", 3_000, 5_000)))
        assertEquals(0, timeline.cueAt(2_500).breakMs)
        assertEquals(0, KaraokeTimeline.countdown(timeline.cueAt(2_500)))
    }

    @Test
    fun lineWithoutEndStopsAtTheNextOneOrIsEstimated() {
        val timeline = KaraokeTimeline(listOf(line("Short line", 0), line("Another line", 3_000), line("After a solo", 40_000)))
        assertEquals(3_000, timeline.lines[0].endMs)
        assertTrue(timeline.lines[1].endMs in 4_500..12_000)
        assertTrue(timeline.lines[2].endMs > 40_000)
    }

    @Test
    fun sweepFollowsTheWords() {
        val words = listOf(SungWord("Hello ", 1_000, 2_000), SungWord("you", 3_000, 4_000))
        val timeline = KaraokeTimeline(listOf(line("Hello you", 1_000, 0, words)))
        val sung = timeline.lines.single()
        assertEquals(4_000, sung.endMs)
        assertEquals(0f, KaraokeTimeline.sungLetters(sung, 500))
        assertEquals(3f, KaraokeTimeline.sungLetters(sung, 1_500))
        assertEquals(6f, KaraokeTimeline.sungLetters(sung, 2_500))
        assertEquals(9f, KaraokeTimeline.sungLetters(sung, 5_000))
    }

    @Test
    fun emptyAndLastLine() {
        assertEquals(-1, KaraokeTimeline(emptyList()).cueAt(1_000).line)
        val timeline = KaraokeTimeline(listOf(line("Only", 1_000, 2_000), line(" ", 3_000)))
        assertEquals(1, timeline.lines.size)
        assertEquals(KaraokeCue(0, 0, 0), timeline.cueAt(60_000))
    }
}
