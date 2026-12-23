/*
 * OpenMusix (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.karaoke

import moe.rukamori.archivetune.db.entities.LyricsEntity
import moe.rukamori.archivetune.karaoke.KaraokeTimeline
import moe.rukamori.archivetune.karaoke.SungLine
import moe.rukamori.archivetune.karaoke.SungWord
import moe.rukamori.archivetune.lyrics.LyricsEntry
import moe.rukamori.archivetune.lyrics.LyricsUtils
import kotlin.math.roundToLong

internal class KaraokeSheet(
    val timeline: KaraokeTimeline,
    /** Lyrics without any timing, to read while singing. */
    val plainText: String?,
)

internal object KaraokeLyrics {
    fun parse(raw: String?): KaraokeSheet {
        if (raw.isNullOrBlank() || raw == LyricsEntity.LYRICS_NOT_FOUND) return KaraokeSheet(KaraokeTimeline(emptyList()), null)
        val entries =
            when {
                LyricsUtils.isTtml(raw) -> LyricsUtils.parseTtml(raw)
                else -> LyricsUtils.parseLyrics(raw)
            }.filter { it.time >= 0 && !it.isInstrumental }
        val firstVoice = entries.firstNotNullOfOrNull { it.agent }
        val timeline = KaraokeTimeline(entries.map { line(it, firstVoice) })
        val plain = if (timeline.isEmpty) LyricsUtils.displayLyricsText(raw).takeIf { it.isNotBlank() } else null
        return KaraokeSheet(timeline, plain)
    }

    private fun line(
        entry: LyricsEntry,
        firstVoice: String?,
    ): SungLine {
        val words =
            entry.words
                ?.takeIf { LyricsUtils.hasTrueWordSync(entry) }
                ?.filter { !it.isBackground }
                .orEmpty()
        return SungLine(
            // The letters counted by the sweep are the ones on screen.
            text = if (words.isEmpty()) entry.text.trim() else spaced(words.map { it.text }, entry.text).joinToString("").trimEnd(),
            startMs = entry.time,
            endMs = if (entry.durationMs > 0) entry.time + entry.durationMs else 0,
            words =
                spaced(words.map { it.text }, entry.text).mapIndexed { index, text ->
                    val word = words[index]
                    SungWord(text, (word.startTime * 1000).roundToLong(), (word.endTime * 1000).roundToLong())
                },
            secondVoice = entry.agent != null && entry.agent != firstVoice,
            translation = LyricsUtils.providedTranslationTextForEntry(entry),
        )
    }

    /** Some providers give the words without their spaces: takes them back from the full line. */
    internal fun spaced(
        words: List<String>,
        line: String,
    ): List<String> {
        if (words.isEmpty()) return words
        if (words.dropLast(1).any { it.endsWith(' ') } || words.drop(1).any { it.startsWith(' ') }) {
            return words.mapIndexed { index, word -> if (index == 0) word.trimStart() else word }
        }
        var from = 0
        return words.mapIndexed { index, word ->
            val at = line.indexOf(word, from)
            if (at < 0) return@mapIndexed if (index < words.lastIndex) "$word " else word
            from = at + word.length
            if (index < words.lastIndex && line.getOrNull(from)?.isWhitespace() == true) "$word " else word
        }
    }
}
