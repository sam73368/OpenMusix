/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.lyrics

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs

private val sourceJson =
    Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

@Serializable
data class LrcRedHit(
    val isrc: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val duration: Double? = null,
)

class LrcRedSource(
    private val client: HttpClient,
) {
    @Serializable
    private data class Hits(
        val hits: List<LrcRedHit> = emptyList(),
    )

    suspend fun fetch(
        title: String,
        artist: String,
        durationSeconds: Int?,
    ): Lyrics.Synced? {
        val search = client.get("$BASE/search.json") { parameter("q", "$title $artist".trim()) }
        if (!search.status.isSuccess()) return null
        val hits = sourceJson.decodeFromString(Hits.serializer(), search.bodyAsText()).hits
        val isrc = pick(hits, title, artist, durationSeconds)?.isrc?.trim()?.uppercase() ?: return null
        val document = client.get("$BASE/s/$isrc.ttml")
        return if (document.status.isSuccess()) parseLyricsDocument(document.bodyAsText()) else null
    }

    companion object {
        private const val BASE = "https://lrc.red"
        private const val TOLERANCE_SECONDS = 3.0
        private val ISRC = Regex("""[A-Z]{2}[A-Z0-9]{3}\d{7}""")
        private val VERSION_WORDS =
            setOf(
                "live", "remix", "remixed", "mix", "acoustic", "unplugged", "instrumental",
                "karaoke", "cappella", "acapella", "demo", "edit", "version", "cover",
                "sped", "slowed", "reverb", "nightcore", "lofi", "orchestral", "extended",
            )
        private val BRACKETED = Regex("""[(\[][^)\]]*[)\]]""")

        private fun versionOf(title: String): Set<String> {
            val extras = BRACKETED.findAll(title).joinToString(" ") { it.value } + " " + title.substringAfter(" - ", "")
            return LyricsTitleMatch.words(extras).filter { it in VERSION_WORDS }.toSet()
        }

        fun pick(
            hits: List<LrcRedHit>,
            title: String,
            artist: String,
            durationSeconds: Int?,
        ): LrcRedHit? {
            val wanted = durationSeconds?.takeIf { it > 0 }?.toDouble()

            fun distance(hit: LrcRedHit): Double = if (wanted != null && hit.duration != null) abs(hit.duration - wanted) else 0.0
            return hits
                .filter { hit ->
                    hit.isrc?.trim()?.uppercase()?.let(ISRC::matches) == true &&
                        LyricsTitleMatch.titleMatches(title, hit.title) &&
                        LyricsTitleMatch.artistMatches(artist, hit.artist) &&
                        versionOf(title) == versionOf(hit.title.orEmpty()) &&
                        distance(hit) <= TOLERANCE_SECONDS
                }.minByOrNull(::distance)
        }
    }
}

class BiniLyricsSource(
    private val client: HttpClient,
) {
    @Serializable
    private data class Results(
        val results: List<Hit> = emptyList(),
    )

    @Serializable
    private data class Hit(
        val title: String? = null,
        val trackName: String? = null,
        val track: String? = null,
        val name: String? = null,
        val lyricsUrl: String? = null,
    )

    suspend fun fetch(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
    ): Lyrics.Synced? {
        val search =
            client.get(BASE) {
                parameter("track", title)
                parameter("artist", artist)
                if (!album.isNullOrBlank()) parameter("album", album)
                if (durationSeconds != null && durationSeconds > 0) parameter("duration", durationSeconds)
            }
        if (!search.status.isSuccess()) return null
        val address =
            sourceJson
                .decodeFromString(Results.serializer(), search.bodyAsText())
                .results
                .firstOrNull { hit ->
                    val found = hit.title ?: hit.trackName ?: hit.track ?: hit.name
                    found == null || LyricsTitleMatch.titleMatches(title, found)
                }?.lyricsUrl
                ?.takeIf { it.startsWith("https://") } ?: return null
        val document = client.get(address)
        return if (document.status.isSuccess()) parseLyricsDocument(document.bodyAsText()) else null
    }

    private companion object {
        const val BASE = "https://lyrics-api.binimum.org/"
    }
}

@Serializable
data class YouLyPlusLyrics(
    val type: String? = null,
    val lyrics: List<Line> = emptyList(),
) {
    @Serializable
    data class Line(
        val time: Long? = null,
        val duration: Long? = null,
        val text: String? = null,
        val syllabus: List<Syllable>? = null,
    )

    @Serializable
    data class Syllable(
        val time: Long? = null,
        val duration: Long? = null,
        val text: String? = null,
        val isBackground: Boolean = false,
    )

    fun toLyrics(): Lyrics? {
        val timed = lyrics.filter { it.time != null }
        if (timed.isNotEmpty()) {
            val lines =
                timed.map { line ->
                    val words = if (type.equals("Word", ignoreCase = true)) words(line) else null
                    val text = line.text?.trim()?.takeIf { it.isNotEmpty() } ?: words?.joinToString("") { it.text }?.trim().orEmpty()
                    LyricLine(line.time ?: 0L, text, words)
                }
            return if (lines.none { it.text.isNotBlank() }) null else Lyrics.Synced(lines.sortedBy { it.timeMs })
        }
        return lyrics.mapNotNull { it.text?.trim()?.takeIf(String::isNotEmpty) }.takeIf { it.isNotEmpty() }?.let { Lyrics.Plain(it.joinToString("\n")) }
    }

    private fun words(line: Line): List<LyricWord>? {
        val syllables = line.syllabus.orEmpty().filter { !it.isBackground && it.time != null && !it.text.isNullOrBlank() }
        val spaces = spacesAfter(line.text.orEmpty(), syllables)
        val words = mutableListOf<LyricWord>()
        var open = false
        syllables.forEachIndexed { index, syllable ->
            val start = syllable.time ?: 0L
            val length = syllable.duration?.takeIf { it > 0 } ?: ((syllables.getOrNull(index + 1)?.time ?: (start + DEFAULT_WORD_MS)) - start).coerceAtLeast(0L)
            val spaced = spaces?.get(index) ?: (syllable.text?.lastOrNull()?.isWhitespace() == true)
            val text = syllable.text.orEmpty().trim() + if (spaced) " " else ""
            if (open) {
                val previous = words.last()
                words[words.lastIndex] = previous.copy(endMs = start + length, text = previous.text + text)
            } else {
                words += LyricWord(start, start + length, text)
            }
            open = !spaced
        }
        return words.takeIf { it.size > 1 }
    }

    private fun spacesAfter(
        text: String,
        syllables: List<Syllable>,
    ): List<Boolean>? {
        val tokens = syllables.map { it.text.orEmpty().filterNot(Char::isWhitespace) }
        if (!text.filterNot(Char::isWhitespace).equals(tokens.joinToString(""), ignoreCase = true)) return null
        var cursor = 0
        return tokens.map { token ->
            var left = token.length
            while (left > 0) {
                if (!text[cursor].isWhitespace()) left--
                cursor++
            }
            text.getOrNull(cursor)?.isWhitespace() == true
        }
    }

    companion object {
        private const val DEFAULT_WORD_MS = 600L
    }
}

class YouLyPlusSource(
    private val client: HttpClient,
) {
    suspend fun fetch(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
    ): Lyrics? {
        if (title.isBlank() || artist.isBlank()) return null
        val response =
            client.get("https://lyricsplus.binimum.org/v2/lyrics/get") {
                parameter("title", title)
                parameter("artist", artist)
                if (!album.isNullOrBlank()) parameter("album", album)
                if (durationSeconds != null && durationSeconds > 0) parameter("duration", durationSeconds)
            }
        if (!response.status.isSuccess()) return null
        return sourceJson.decodeFromString(YouLyPlusLyrics.serializer(), response.bodyAsText()).toLyrics()
    }
}

class UnisonSource(
    private val client: HttpClient,
) {
    @Serializable
    private data class Answer(
        val data: List<Entry>? = null,
    )

    @Serializable
    private data class Single(
        val data: Entry? = null,
    )

    @Serializable
    private data class Entry(
        val id: Long = 0,
        val song: String = "",
        val artist: String = "",
        val lyrics: String? = null,
    )

    suspend fun fetch(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
    ): Lyrics? {
        if (title.isBlank() || artist.isBlank()) return null
        val search =
            client.get("$BASE/lyrics/search") {
                parameter("song", title)
                parameter("artist", artist)
                if (!album.isNullOrBlank()) parameter("album", album)
                if (durationSeconds != null && durationSeconds > 0) parameter("duration", durationSeconds)
                parameter("limit", 5)
            }
        if (!search.status.isSuccess()) return null
        val hit =
            sourceJson
                .decodeFromString(Answer.serializer(), search.bodyAsText())
                .data
                .orEmpty()
                .firstOrNull { LyricsTitleMatch.titleMatches(title, it.song) && LyricsTitleMatch.artistMatches(artist, it.artist) } ?: return null
        val text = hit.lyrics?.takeIf { it.isNotBlank() } ?: full(hit.id) ?: return null
        return parseLyricsDocument(text)
    }

    private suspend fun full(id: Long): String? {
        val response = client.get("$BASE/lyrics/$id")
        if (!response.status.isSuccess()) return null
        return sourceJson.decodeFromString(Single.serializer(), response.bodyAsText()).data?.lyrics?.takeIf { it.isNotBlank() }
    }

    private companion object {
        const val BASE = "https://unison.boidu.dev"
    }
}
