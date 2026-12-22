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
