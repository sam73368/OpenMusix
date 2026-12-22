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
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.math.abs
import kotlin.math.min

private val lenientJson =
    Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

object TtmlLyrics {
    private val paragraph = Regex("""<p\b([^>]*)>([\s\S]*?)</p>""", RegexOption.IGNORE_CASE)
    private val beginAttr = Regex("""\bbegin\s*=\s*"([^"]+)"""")
    private val backgroundStart = Regex("""<span\b[^>]*ttm:role\s*=\s*"x-(?:bg|translation|roman)"[^>]*>""", RegexOption.IGNORE_CASE)
    private val spanTag = Regex("""<(/?)span\b[^>]*?(/?)>""", RegexOption.IGNORE_CASE)
    private val timedSpan = Regex("""<span\b([^>]*)>([^<]*)</span>([^<]*)""", RegexOption.IGNORE_CASE)
    private val endAttr = Regex("""\bend\s*=\s*"([^"]+)"""")
    private val tag = Regex("<[^>]+>")
    private val spaces = Regex("""\s+""")
    private const val CJK_START = 0x2E80

    fun parse(ttml: String): List<LyricLine> =
        paragraph
            .findAll(ttml)
            .mapNotNull { match ->
                val begin = beginAttr.find(match.groupValues[1])?.groupValues?.get(1) ?: return@mapNotNull null
                val timeMs = parseTime(begin) ?: return@mapNotNull null
                val lead = removeBackground(match.groupValues[2])
                val text = decodeEntities(lead.replace(tag, "")).replace(spaces, " ").trim()
                val words = words(lead, text)
                LyricLine(timeMs, words?.joinToString("") { it.text }?.trim() ?: text, words)
            }.sortedBy { it.timeMs }
            .toList()

    private fun words(
        lead: String,
        text: String,
    ): List<LyricWord>? {
        val words = mutableListOf<LyricWord>()
        for (match in timedSpan.findAll(lead)) {
            val attributes = match.groupValues[1]
            val raw = decodeEntities(match.groupValues[2])
            val gap = decodeEntities(match.groupValues[3])
            val word = raw.replace(spaces, " ").trim()
            if (words.isNotEmpty() && raw.firstOrNull()?.isWhitespace() == true) words.closeWithSpace()
            if (word.isEmpty()) {
                if (words.isNotEmpty()) words.closeWithSpace()
                continue
            }
            val start = beginAttr.find(attributes)?.groupValues?.get(1)?.let(::parseTime) ?: return null
            val end = endAttr.find(attributes)?.groupValues?.get(1)?.let(::parseTime) ?: start
            val isLayout = '\n' in gap && word.last().code >= CJK_START
            words += LyricWord(start, maxOf(start, end), word)
            if (raw.last().isWhitespace() || (gap.firstOrNull()?.isWhitespace() == true && !isLayout)) words.closeWithSpace()
        }
        val complete = words.joinToString("") { it.text }.filterNot { it.isWhitespace() } == text.filterNot { it.isWhitespace() }
        return words.takeIf { it.size > 1 && complete }
    }

    private fun MutableList<LyricWord>.closeWithSpace() {
        val last = last()
        if (!last.text.endsWith(' ')) this[lastIndex] = last.copy(text = last.text + " ")
    }

    fun removeBackground(html: String): String {
        var text = html
        while (true) {
            val open = backgroundStart.find(text) ?: return text
            var depth = 1
            var cursor = open.range.last + 1
            var end = text.length
            while (depth > 0) {
                val next = spanTag.find(text, cursor) ?: break
                when {
                    next.groupValues[2] == "/" -> Unit
                    next.groupValues[1] == "/" -> depth--
                    else -> depth++
                }
                cursor = next.range.last + 1
                if (depth == 0) end = cursor
            }
            text = text.removeRange(open.range.first, end)
        }
    }

    fun parseTime(value: String): Long? {
        val raw = value.trim()
        if (raw.endsWith("ms")) return raw.removeSuffix("ms").toDoubleOrNull()?.toLong()
        if (raw.endsWith("s")) return raw.removeSuffix("s").toDoubleOrNull()?.let { (it * 1000).toLong() }
        val parts = raw.split(':')
        val seconds = parts.last().toDoubleOrNull() ?: return null
        val minutes = parts.getOrNull(parts.size - 2)?.toLongOrNull() ?: 0L
        val hours = if (parts.size >= 3) parts[parts.size - 3].toLongOrNull() ?: 0L else 0L
        return hours * 3_600_000L + minutes * 60_000L + (seconds * 1000).toLong()
    }

    private fun decodeEntities(text: String): String =
        text
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
}

internal fun parseLyricsDocument(raw: String): Lyrics.Synced? {
    val body = raw.replace("\uFEFF", "").trim()
    val document =
        if (body.startsWith("{")) {
            val obj = lenientJson.decodeFromString(JsonObject.serializer(), body)
            (obj["ttml"] ?: obj["lyrics"])?.jsonPrimitive?.contentOrNull.orEmpty()
        } else {
            body
        }
    val lines = if (document.trimStart().startsWith("<")) TtmlLyrics.parse(document) else LrcParser.parse(document)
    return if (lines.none { it.text.isNotBlank() }) null else Lyrics.Synced(lines)
}

class BetterLyricsSource(
    private val client: HttpClient,
) {
    suspend fun fetch(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
        path: String = PATH,
    ): Lyrics? {
        if (title.isBlank() || artist.isBlank()) return null
        val response =
            client.get("$BASE$path") {
                parameter("s", title.trim())
                parameter("a", artist.trim())
                if (!album.isNullOrBlank()) parameter("al", album.trim())
                if (durationSeconds != null && durationSeconds > 0) parameter("d", durationSeconds)
            }
        if (!response.status.isSuccess()) return null
        return parseLyricsDocument(response.bodyAsText())
    }

    companion object {
        const val PORTATO_PATH = "qq/getLyrics"
        private const val BASE = "https://lyrics-api.boidu.dev/"
        private const val PATH = "getLyrics"
    }
}

@Serializable
private data class KuGouSongs(
    val data: Data = Data(),
) {
    @Serializable
    data class Data(
        val info: List<Info> = emptyList(),
    )

    @Serializable
    data class Info(
        val duration: Int = 0,
        val hash: String = "",
        val songname: String = "",
        val singername: String = "",
    )
}

@Serializable
private data class KuGouCandidates(
    val candidates: List<Candidate> = emptyList(),
) {
    @Serializable
    data class Candidate(
        val id: Long,
        @SerialName("product_from")
        val productFrom: String = "",
        val duration: Long = 0,
        val accesskey: String,
        val song: String = "",
        val singer: String = "",
    )
}

@Serializable
private data class KuGouDownload(
    val content: String = "",
)

class KuGouSource(
    private val client: HttpClient,
) {
    suspend fun fetch(
        title: String,
        artist: String,
        durationSeconds: Int?,
    ): Lyrics? {
        val keyword = "${normalizeTitle(title)} - ${normalizeArtist(artist)}"
        val duration = durationSeconds ?: -1
        val candidate = candidate(keyword, title, artist, duration) ?: return null
        val lrc = download(candidate.id, candidate.accesskey) ?: return null
        val lines = LrcParser.parse(lrc)
        return if (lines.isEmpty()) null else Lyrics.Synced(lines)
    }

    private suspend fun candidate(
        keyword: String,
        title: String,
        artist: String,
        duration: Int,
    ): KuGouCandidates.Candidate? {
        fun matches(
            foundTitle: String,
            foundArtist: String,
        ) = LyricsTitleMatch.titleMatches(title, foundTitle) && LyricsTitleMatch.artistMatches(artist, foundArtist)

        attempt { searchSongs(keyword) }?.data?.info.orEmpty().forEach { song ->
            if ((duration == -1 || abs(song.duration - duration) <= DURATION_TOLERANCE) && matches(song.songname, song.singername)) {
                val found = attempt { searchByHash(song.hash) }?.candidates?.firstOrNull()
                if (found != null) return found
            }
        }
        return attempt { searchByKeyword(keyword, duration) }?.candidates?.firstOrNull { matches(it.song, it.singer) }
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? =
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        }

    private suspend fun getJson(
        url: String,
        build: io.ktor.client.request.HttpRequestBuilder.() -> Unit,
    ): String {
        val response = client.get(url, build)
        check(response.status.isSuccess()) { "HTTP ${response.status.value}" }
        return response.bodyAsText()
    }

    private suspend fun searchSongs(keyword: String): KuGouSongs =
        lenientJson.decodeFromString(
            KuGouSongs.serializer(),
            getJson("https://mobileservice.kugou.com/api/v3/search/song") {
                parameter("version", 9108)
                parameter("plat", 0)
                parameter("pagesize", PAGE_SIZE)
                parameter("showtype", 0)
                url.encodedParameters.append("keyword", keyword.encodeURLParameter(spaceToPlus = false))
            },
        )

    private suspend fun searchByKeyword(
        keyword: String,
        duration: Int,
    ): KuGouCandidates =
        lenientJson.decodeFromString(
            KuGouCandidates.serializer(),
            getJson("https://lyrics.kugou.com/search") {
                parameter("ver", 1)
                parameter("man", "yes")
                parameter("client", "pc")
                if (duration != -1) parameter("duration", duration * 1000)
                url.encodedParameters.append("keyword", keyword.encodeURLParameter(spaceToPlus = false))
            },
        )

    private suspend fun searchByHash(hash: String): KuGouCandidates =
        lenientJson.decodeFromString(
            KuGouCandidates.serializer(),
            getJson("https://lyrics.kugou.com/search") {
                parameter("ver", 1)
                parameter("man", "yes")
                parameter("client", "pc")
                parameter("hash", hash)
            },
        )

    private suspend fun download(
        id: Long,
        accessKey: String,
    ): String? {
        val body =
            lenientJson.decodeFromString(
                KuGouDownload.serializer(),
                getJson("https://lyrics.kugou.com/download") {
                    parameter("fmt", "lrc")
                    parameter("charset", "utf8")
                    parameter("client", "pc")
                    parameter("ver", 1)
                    parameter("id", id)
                    parameter("accesskey", accessKey)
                },
            )
        val lrc = runCatching { Base64.Default.decode(body.content).decodeToString() }.getOrNull() ?: return null
        return lrc.takeIf { it.isNotBlank() }?.let(::normalize)
    }

    companion object {
        private const val PAGE_SIZE = 8
        private const val HEAD_CUT_LIMIT = 30
        private const val DURATION_TOLERANCE = 8
        private val ACCEPTED = Regex("""\[(\d\d):(\d\d)\.(\d{2,3})].*""")
        private val BANNED = Regex(""".+].+[:：].+""")

        fun normalizeTitle(title: String): String =
            title
                .replace(Regex("""\(.*\)"""), "")
                .replace(Regex("（.*）"), "")
                .replace(Regex("「.*」"), "")
                .replace(Regex("『.*』"), "")
                .replace(Regex("<.*>"), "")
                .replace(Regex("《.*》"), "")
                .replace(Regex("〈.*〉"), "")
                .replace(Regex("＜.*＞"), "")

        fun normalizeArtist(artist: String): String =
            artist
                .replace(", ", "、")
                .replace(" & ", "、")
                .replace(".", "")
                .replace("和", "、")
                .replace(Regex("""\(.*\)"""), "")
                .replace(Regex("（.*）"), "")

        fun normalize(lrc: String): String {
            val lines = lrc.replace("&apos;", "'").lines().filter { it.matches(ACCEPTED) }
            if (lines.isEmpty()) return ""
            var headCut = 0
            for (i in min(HEAD_CUT_LIMIT, lines.lastIndex) downTo 0) {
                if (lines[i].matches(BANNED)) {
                    headCut = i + 1
                    break
                }
            }
            var tailCut = 0
            for (i in min(HEAD_CUT_LIMIT, lines.lastIndex) downTo 0) {
                if (lines[lines.lastIndex - i].matches(BANNED)) {
                    tailCut = i + 1
                    break
                }
            }
            return lines.drop(headCut).dropLast(tailCut).joinToString("\n")
        }
    }
}
