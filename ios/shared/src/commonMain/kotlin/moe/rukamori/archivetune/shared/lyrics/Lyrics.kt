/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.lyrics

data class LyricLine(
    val timeMs: Long,
    val text: String,
)

sealed interface Lyrics {
    data class Synced(
        val lines: List<LyricLine>,
    ) : Lyrics

    data class Plain(
        val text: String,
    ) : Lyrics

    data object Instrumental : Lyrics
}

object LrcParser {
    private val timeTag = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

    fun parse(lrc: String): List<LyricLine> =
        lrc
            .lineSequence()
            .flatMap { raw ->
                val tags = timeTag.findAll(raw).toList()
                if (tags.isEmpty()) return@flatMap emptySequence()
                val text = raw.substring(tags.last().range.last + 1).trim()
                tags.asSequence().map { tag ->
                    val (min, sec, frac) = tag.destructured
                    val fracMs =
                        when (frac.length) {
                            0 -> 0L
                            1 -> frac.toLong() * 100
                            2 -> frac.toLong() * 10
                            else -> frac.take(3).toLong()
                        }
                    LyricLine(min.toLong() * 60_000 + sec.toLong() * 1_000 + fracMs, text)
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
