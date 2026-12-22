/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.lyrics

import kotlinx.serialization.Serializable

@Serializable
data class LyricWord(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

@Serializable
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val words: List<LyricWord>? = null,
)

sealed interface Lyrics {
    data class Synced(
        val lines: List<LyricLine>,
    ) : Lyrics {
        val hasWords: Boolean get() = lines.any { it.words != null }
    }

    data class Plain(
        val text: String,
    ) : Lyrics

    data object Instrumental : Lyrics
}

object LrcParser {
    private val timeTag = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

    private val wordTag = Regex("""<(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?>([^<]*)""")
    private const val LAST_WORD_MS = 600L

    private fun stampMs(
        min: String,
        sec: String,
        frac: String,
    ): Long {
        val fracMs =
            when (frac.length) {
                0 -> 0L
                1 -> frac.toLong() * 100
                2 -> frac.toLong() * 10
                else -> frac.take(3).toLong()
            }
        return min.toLong() * 60_000 + sec.toLong() * 1_000 + fracMs
    }

    private fun words(text: String): List<LyricWord>? {
        val tokens = wordTag.findAll(text).map { stampMs(it.groupValues[1], it.groupValues[2], it.groupValues[3]) to it.groupValues[4] }.toList()
        val words =
            tokens.mapIndexedNotNull { index, (start, word) ->
                if (word.isBlank()) return@mapIndexedNotNull null
                LyricWord(start, maxOf(start, tokens.getOrNull(index + 1)?.first ?: (start + LAST_WORD_MS)), word)
            }
        return words.takeIf { it.size > 1 }
    }

    fun parse(lrc: String): List<LyricLine> =
        lrc
            .lineSequence()
            .flatMap { raw ->
                val tags = timeTag.findAll(raw).toList()
                if (tags.isEmpty()) return@flatMap emptySequence()
                val content = raw.substring(tags.last().range.last + 1).trim()
                val words = if (tags.size == 1) words(content) else null
                val text = content.replace(wordTag) { it.groupValues[4] }.trim()
                tags.asSequence().map { tag ->
                    val (min, sec, frac) = tag.destructured
                    LyricLine(stampMs(min, sec, frac), text, words)
                }
            }.sortedBy { it.timeMs }
            .toList()

    fun currentLineIndex(
        lines: List<LyricLine>,
        positionMs: Long,
    ): Int {
        if (lines.isEmpty() || positionMs < lines.first().timeMs) return -1
        var low = 0
        var high = lines.lastIndex
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (lines[mid].timeMs <= positionMs) low = mid else high = mid - 1
        }
        return low
    }
}
