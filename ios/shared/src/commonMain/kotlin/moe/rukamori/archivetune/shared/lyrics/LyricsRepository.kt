/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.lyrics

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.innertube.models.SongItem
import kotlin.math.abs

@Serializable
data class LrcLibTrack(
    val trackName: String? = null,
    val artistName: String? = null,
    val duration: Double? = null,
    val instrumental: Boolean = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null,
)

class LyricsRepository(
    private val client: HttpClient = defaultClient(),
) {
    private val cache = mutableMapOf<String, Lyrics?>()

    suspend fun lyricsFor(song: SongItem): Lyrics? {
        if (cache.containsKey(song.id)) return cache[song.id]
        val title = cleanTitle(song.title)
        val artist = song.artists.firstOrNull()?.name.orEmpty()
        val duration = song.duration
        val result =
            runCatching {
                exact(title, artist, song.album?.name, duration)?.toLyrics()
                    ?: search(title, artist, duration)?.toLyrics()
            }.getOrNull()
        cache[song.id] = result
        return result
    }

    private suspend fun exact(
        title: String,
        artist: String,
        album: String?,
        duration: Int?,
    ): LrcLibTrack? {
        if (artist.isBlank()) return null
        val response: HttpResponse =
            client.get("$BASE/get") {
                header("User-Agent", USER_AGENT)
                parameter("track_name", title)
                parameter("artist_name", artist)
                if (!album.isNullOrBlank()) parameter("album_name", album)
                if (duration != null && duration > 0) parameter("duration", duration)
            }
        if (!response.status.isSuccess()) return null
        return response.body<LrcLibTrack>().takeIf { it.hasLyrics() }
    }

    private suspend fun search(
        title: String,
        artist: String,
        duration: Int?,
    ): LrcLibTrack? {
        val response: HttpResponse =
            client.get("$BASE/search") {
                header("User-Agent", USER_AGENT)
                parameter("track_name", title)
                if (artist.isNotBlank()) parameter("artist_name", artist)
            }
        if (!response.status.isSuccess()) return null
        return pickBest(response.body<List<LrcLibTrack>>(), duration)
    }

    companion object {
        private const val BASE = "https://lrclib.net/api"
        private const val USER_AGENT = "OpenMusix iOS (https://github.com/sam73368/OpenMusix)"

        fun defaultClient(): HttpClient =
            HttpClient {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 12000
                    connectTimeoutMillis = 8000
                }
            }

        fun cleanTitle(title: String): String =
            title
                .replace(Regex("""\s*[(\[][^)\]]*(official|video|clip|audio|lyric|paroles|visuali[sz]er|remaster)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")
                .trim()

        fun pickBest(
            candidates: List<LrcLibTrack>,
            duration: Int?,
        ): LrcLibTrack? {
            val usable = candidates.filter { it.hasLyrics() }
            val closeEnough =
                if (duration == null || duration <= 0) {
                    usable
                } else {
                    usable.filter { it.duration == null || abs(it.duration - duration) <= 5 }
                }
            return closeEnough.firstOrNull { !it.syncedLyrics.isNullOrBlank() } ?: closeEnough.firstOrNull()
        }
    }
}

private fun LrcLibTrack.hasLyrics(): Boolean = instrumental || !syncedLyrics.isNullOrBlank() || !plainLyrics.isNullOrBlank()

private fun LrcLibTrack.toLyrics(): Lyrics? {
    if (instrumental) return Lyrics.Instrumental
    syncedLyrics?.takeIf { it.isNotBlank() }?.let { lrc ->
        val lines = LrcParser.parse(lrc)
        if (lines.isNotEmpty()) return Lyrics.Synced(lines)
    }
    return plainLyrics?.takeIf { it.isNotBlank() }?.let { Lyrics.Plain(it.trim()) }
}
