/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * What is said in an episode, for the lyrics page. Shows publish it as WebVTT,
 * SRT, JSON or plain text; OHdio's is in [Ohdio]. Pure Kotlin: the Android and
 * iOS copies of this file only differ by their package name.
 */

package moe.rukamori.archivetune.shared.podcast

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** A piece of text with its time. */
data class TranscriptCue(
    val startMs: Long,
    /** 0 when only the start is known. */
    val endMs: Long,
    val text: String,
    val speaker: String = "",
)

class PodcastTranscript(
    /** Who gives it. */
    val source: String,
    /** Synced lyrics (LRC), or plain text when it has no times. */
    val lyrics: String,
)

object TranscriptParser {
    /** A line longer than this fills a phone's screen with the lyrics' big letters. */
    private const val MAX_LINE = 110

    /** Short pieces are put together up to this length. */
    private const val FULL_LINE = 84
    private const val MAX_PAUSE_MS = 1_500L

    /** Slow speech: a sentence followed by music does not last until the next one. */
    private const val MS_PER_CHAR = 75L
    private const val MAX_TEXT = 900_000

    private val json = Json { ignoreUnknownKeys = true }
    private val clock = Regex("(?:(\\d+):)?(\\d{1,2}):(\\d{1,2})(?:[.,](\\d{1,3}))?")
    private val voice = Regex("<v(?:\\.[^ >]*)?\\s+([^>]+)>", RegexOption.IGNORE_CASE)
    private val hidden = Regex("<(script|style|head)\\b[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE)
    private val breaks = Regex("<\\s*(br|/p|/div|/li|/h[1-6]|/cite|/time)\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val tags = Regex("</?[a-zA-Z!][^>]*>|<\\d[\\d:.]*>")
    private val spaces = Regex("\\s+")
    private val blankLine = Regex("\\n\\s*\\n")
    private val anonymous = Regex("(personne|speaker|spk|intervenante?|locuteur|locutrice|orateur|unknown|inconnue?)[\\s_-]*[\\da-z]?\\d*", RegexOption.IGNORE_CASE)
    private const val SENTENCE_ENDS = ".?!…"
    private const val CLOSERS = "\"»”’)]"
    private const val PAUSES = ",;:–—"

    /** Reads any of the formats, whatever the feed calls it. Null without text. */
    fun parse(
        body: String,
        source: String,
    ): PodcastTranscript? {
        val text = body.trimStart('\uFEFF', ' ', '\n', '\r', '\t').replace("\r\n", "\n").replace('\r', '\n')
        val start = text.firstOrNull() ?: return null
        val cues =
            when {
                start == '{' || start == '[' -> fromJson(text)
                "-->" in text -> fromCaptions(text)
                else -> emptyList()
            }
        if (cues.isNotEmpty()) return of(cues, source)
        if (start == '{' || start == '[' || text.startsWith("WEBVTT")) return null
        val plain =
            PodcastFeedParser
                .decodeEntities(if (start == '<') text.replace(hidden, "").replace('\n', ' ').replace(breaks, "\n").replace(tags, "") else text)
                .lines()
                .map { it.replace(spaces, " ").trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
        return if (plain.isEmpty()) null else PodcastTranscript(source, plain.take(MAX_TEXT))
    }

    /** Lines to read along, from pieces of any length. Null when nothing is said. */
    fun of(
        cues: List<TranscriptCue>,
        source: String,
    ): PodcastTranscript? {
        val lines = lines(cues)
        if (lines.isEmpty()) return null
        return PodcastTranscript(source, lines.joinToString("\n") { "[${stamp(it.startMs)}]${it.text}" })
    }

    fun lines(cues: List<TranscriptCue>): List<TranscriptCue> {
        val clean =
            cues
                .map { it.copy(text = it.text.replace(spaces, " ").trim(), speaker = it.speaker.trim()) }
                .filter { it.text.isNotEmpty() }
                .sortedBy { it.startMs }
        val speakers = clean.map { it.speaker }.distinct()
        // A name on each line says nothing when only one person speaks.
        val dialogue = speakers.size > 1
        val lines = ArrayList<TranscriptCue>()
        joined(clean).filter { line -> line.text.any { it.isLetterOrDigit() } }.forEachIndexed { index, line ->
            val previous = lines.lastOrNull()?.speaker
            val mark =
                when {
                    !dialogue || line.speaker.isEmpty() || line.speaker == previous -> ""
                    anonymous.matches(line.speaker) -> if (index == 0) "" else "– "
                    else -> "${line.speaker} : "
                }
            lines += cut(line.copy(text = mark + line.text))
        }
        return lines
    }

    /** Captions are cut anywhere: they are put back in sentences, as long as one person speaks without a pause. */
    private fun joined(cues: List<TranscriptCue>): List<TranscriptCue> {
        val out = ArrayList<TranscriptCue>()
        cues.forEachIndexed { index, cue ->
            val next = cues.getOrNull(index + 1)?.startMs ?: Long.MAX_VALUE
            val end = (if (cue.endMs > cue.startMs) cue.endMs else cue.startMs + cue.text.length * MS_PER_CHAR).coerceAtMost(maxOf(next, cue.startMs))
            val last = out.lastOrNull()
            val glued = last != null && cue.text.length == 1 && !cue.text[0].isLetterOrDigit()
            if (last != null &&
                last.speaker == cue.speaker &&
                cue.startMs - last.endMs <= MAX_PAUSE_MS &&
                (glued || (!endsSentence(last.text) && last.text.length + cue.text.length < FULL_LINE))
            ) {
                out[out.lastIndex] = last.copy(endMs = maxOf(end, last.endMs), text = last.text + (if (glued) "" else " ") + cue.text)
            } else {
                out += cue.copy(endMs = end)
            }
        }
        return out
    }

    private fun endsSentence(text: String): Boolean = text.trimEnd { it in CLOSERS || it == ' ' || it == '\u00A0' }.lastOrNull()?.let { it in SENTENCE_ENDS } ?: true

    /** A long sentence in several lines, each at its place in the time of the whole. */
    private fun cut(line: TranscriptCue): List<TranscriptCue> {
        val pieces = ArrayList<IntRange>()
        var from = 0
        while (line.text.length - from > MAX_LINE) {
            val left = line.text.length - from
            // Two even halves rather than a full line and a lone word.
            val target = from + if (left < MAX_LINE * 2) left / 2 else FULL_LINE
            val at = breakNear(line.text, from, target)
            if (at <= from) break
            pieces += from until at
            from = at
        }
        pieces += from until line.text.length
        if (pieces.size == 1) return listOf(line)
        val length = line.endMs - line.startMs
        return pieces.map { piece ->
            line.copy(
                startMs = line.startMs + length * piece.first / line.text.length,
                endMs = line.startMs + length * (piece.last + 1) / line.text.length,
                text = line.text.substring(piece).trim(),
            )
        }
    }

    /** After a comma close to [target], or else at the closest space. */
    private fun breakNear(
        text: String,
        from: Int,
        target: Int,
    ): Int {
        val spaces = ((from + 20)..minOf(from + MAX_LINE, text.length - 1)).filter { text[it] == ' ' }
        val pause = spaces.filter { text[it - 1] in PAUSES && (it - target) in -30..26 }.minByOrNull { kotlin.math.abs(it - target) }
        return (pause ?: spaces.minByOrNull { kotlin.math.abs(it - target) } ?: return -1) + 1
    }

    /** WebVTT and SRT: a line with two times, then the text until a blank line. */
    private fun fromCaptions(text: String): List<TranscriptCue> =
        text.split(blankLine).mapNotNull { block ->
            val lines = block.lines()
            val at = lines.indexOfFirst { "-->" in it }
            if (at < 0) return@mapNotNull null
            val start = clock.find(lines[at].substringBefore("-->"))?.let(::millis) ?: return@mapNotNull null
            val end = clock.find(lines[at].substringAfter("-->"))?.let(::millis) ?: 0L
            val said = lines.drop(at + 1).joinToString(" ")
            TranscriptCue(
                startMs = start,
                endMs = end,
                text = PodcastFeedParser.decodeEntities(said.replace(tags, "")),
                speaker = voice.find(said)?.groupValues?.get(1).orEmpty(),
            )
        }

    /** The podcast namespace's own format, `{"segments":[{"startTime":0.5,"body":"…"}]}`. */
    private fun fromJson(text: String): List<TranscriptCue> {
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull()
        val segments = (root as? JsonArray) ?: (root as? JsonObject)?.get("segments") as? JsonArray ?: return emptyList()
        return segments.mapNotNull { element ->
            val segment = element as? JsonObject ?: return@mapNotNull null

            fun field(vararg names: String): JsonPrimitive? = names.firstNotNullOfOrNull { name -> segment[name] as? JsonPrimitive }
            TranscriptCue(
                startMs = field("startTime", "start")?.doubleOrNull?.let { (it * 1000).toLong() } ?: return@mapNotNull null,
                endMs = field("endTime", "end")?.doubleOrNull?.let { (it * 1000).toLong() } ?: 0L,
                text = field("body", "text")?.contentOrNull.orEmpty(),
                speaker = field("speaker")?.contentOrNull.orEmpty(),
            )
        }
    }

    private fun millis(match: MatchResult): Long {
        val (hours, minutes, seconds, fraction) = match.destructured
        return ((hours.toLongOrNull() ?: 0L) * 3600L + minutes.toLong() * 60L + seconds.toLong()) * 1000L + (fraction.padEnd(3, '0').toLongOrNull() ?: 0L)
    }

    private fun stamp(ms: Long): String {
        fun two(value: Long) = value.toString().padStart(2, '0')
        return "${two(ms / 60_000)}:${two(ms / 1000 % 60)}.${two(ms % 1000 / 10)}"
    }
}
