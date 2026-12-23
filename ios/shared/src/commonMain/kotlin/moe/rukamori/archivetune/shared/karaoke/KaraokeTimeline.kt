/*
 * OpenMusix (2026)
 * GPL-3.0 License | Contributors: see git history
 *
 * Pure Kotlin. Copy of the Android app's karaoke/KaraokeTimeline.kt, package aside: change both together.
 */

package moe.rukamori.archivetune.shared.karaoke

data class SungWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
)

/** A line to sing. [words] is empty when only the start of the line is known. */
data class SungLine(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val words: List<SungWord> = emptyList(),
    /** Second voice of a duet: shown in the other colour. */
    val secondVoice: Boolean = false,
    val translation: String? = null,
)

/** What the singer needs to know at a given moment. */
data class KaraokeCue(
    /** Line to show in the centre: the one being sung, or the next one during a break. */
    val line: Int,
    /** Time left before [line] starts, 0 while it is being sung. */
    val waitMs: Long,
    /** Length of the break before [line], 0 when the lines follow each other. */
    val breakMs: Long,
)

class KaraokeTimeline(lines: List<SungLine>) {
    val lines: List<SungLine> = closeLines(lines.filter { it.text.isNotBlank() }.sortedBy { it.startMs })

    val isEmpty: Boolean get() = lines.isEmpty()

    /** Index of the last line that has started, -1 before the first one. */
    fun startedAt(positionMs: Long): Int {
        var low = 0
        var high = lines.size
        while (low < high) {
            val middle = (low + high) / 2
            if (lines[middle].startMs <= positionMs) low = middle + 1 else high = middle
        }
        return low - 1
    }

    fun cueAt(positionMs: Long): KaraokeCue {
        if (lines.isEmpty()) return KaraokeCue(-1, 0, 0)
        val started = startedAt(positionMs)
        val next = started + 1
        if (next > lines.lastIndex) return KaraokeCue(started, 0, 0)
        val upcoming = lines[next]
        val breakStart = if (started < 0) 0L else lines[started].endMs
        val breakMs = upcoming.startMs - breakStart
        // Turn the page as soon as the line is over, so the next one can be read before it starts.
        val pageTurn = minOf(breakStart + PAGE_TURN_MS, upcoming.startMs)
        if (started >= 0 && positionMs < pageTurn) return KaraokeCue(started, 0, 0)
        return KaraokeCue(
            line = next,
            waitMs = upcoming.startMs - positionMs,
            breakMs = if (breakMs >= MIN_BREAK_MS) breakMs else 0,
        )
    }

    companion object {
        /** Shorter silences do not need a countdown. */
        const val MIN_BREAK_MS = 4_000L
        const val COUNTDOWN_STEPS = 3
        private const val PAGE_TURN_MS = 250L
        private const val LONGEST_LINE_MS = 9_000L
        private const val MS_PER_LETTER = 110L
        private const val SHORTEST_LINE_MS = 1_800L

        /** Dots left in the countdown (3, 2, 1), or 0 when it is too early or too late for one. */
        fun countdown(cue: KaraokeCue): Int {
            if (cue.breakMs <= 0 || cue.waitMs <= 0) return 0
            val step = ((cue.waitMs + 999) / 1_000).toInt()
            return if (step <= COUNTDOWN_STEPS) step else 0
        }

        /**
         * Letters of [line] already sung, as a fraction: 4.5 is halfway through the fifth letter.
         * Without word times the whole line counts as sung once it has started.
         */
        fun sungLetters(
            line: SungLine,
            positionMs: Long,
        ): Float {
            if (positionMs < line.startMs) return 0f
            if (line.words.isEmpty()) return line.text.length.toFloat()
            var letters = 0
            for (word in line.words) {
                if (positionMs >= word.endMs) {
                    letters += word.text.length
                    continue
                }
                if (positionMs <= word.startMs) break
                val share = (positionMs - word.startMs).toFloat() / (word.endMs - word.startMs)
                return letters + share * word.text.length
            }
            return letters.toFloat()
        }

        /** Gives every line an end: word times first, else an estimate that stops at the next line. */
        private fun closeLines(lines: List<SungLine>): List<SungLine> =
            lines.mapIndexed { index, line ->
                val next = lines.getOrNull(index + 1)?.startMs ?: Long.MAX_VALUE
                val end =
                    when {
                        line.words.isNotEmpty() -> maxOf(line.words.last().endMs, line.startMs + 1)
                        line.endMs > line.startMs -> line.endMs
                        else -> {
                            val guess = (line.text.length * MS_PER_LETTER).coerceIn(SHORTEST_LINE_MS, LONGEST_LINE_MS)
                            // A line known only by its start usually lasts until the next one.
                            if (next - line.startMs <= guess + MIN_BREAK_MS) next else line.startMs + guess
                        }
                    }
                line.copy(endMs = if (next > line.startMs) minOf(end, next) else end)
            }
    }
}
