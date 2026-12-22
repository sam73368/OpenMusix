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
import kotlinx.coroutines.CancellationException
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.innertube.models.YouTubeClient.Companion.WEB_REMIX
import moe.rukamori.archivetune.innertube.models.response.BrowseResponse
import kotlin.math.abs

@Serializable
data class SimpMusicTrack(
    val duration: Long = 0,
    val syncedLyrics: String? = null,
    val plainLyrics: String? = null,
)

@Serializable
data class SimpMusicResponse(
    val success: Boolean = false,
    val data: List<SimpMusicTrack> = emptyList(),
)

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
    private val betterLyrics = BetterLyricsSource(client)
    private val kuGou = KuGouSource(client)

    suspend fun lyricsFor(song: SongItem): Lyrics? {
        if (cache.containsKey(song.id)) return cache[song.id]
        val title = cleanTitle(song.title)
        val artist = song.artists.firstOrNull()?.name.orEmpty()
        val duration = song.duration
        val isYouTube = VIDEO_ID.matches(song.id)
        val result =
            attempt { exact(title, artist, song.album?.name, duration)?.toLyrics() }
                ?: (if (isYouTube) attempt { simpMusic(song.id, duration) } else null)
                ?: attempt { search(title, artist, duration)?.toLyrics() }
                ?: lastResort(song, title, artist, duration, isYouTube)
        cache[song.id] = result
        return result
    }

    private suspend fun lastResort(
        song: SongItem,
        title: String,
        artist: String,
        duration: Int?,
        isYouTube: Boolean,
    ): Lyrics? {
        val official = if (isYouTube) attempt { youTubeMusic(song.id) } else null
        val officialText = (official as? Lyrics.Plain)?.text

        fun accepted(lyrics: Lyrics?): Lyrics? {
            val synced = lyrics as? Lyrics.Synced ?: return null
            return synced.takeIf { officialText == null || LyricsTitleMatch.sameLyrics(officialText, it.lines.joinToString("\n") { line -> line.text }) }
        }
        return accepted(attempt { betterLyrics.fetch(title, artist, song.album?.name, duration) })
            ?: accepted(attempt { kuGou.fetch(title, artist, duration) })
            ?: official
    }

    private suspend fun attempt(block: suspend () -> Lyrics?): Lyrics? =
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        }

    private suspend fun simpMusic(
        videoId: String,
        duration: Int?,
    ): Lyrics? {
        val response: HttpResponse =
            client.get("$SIMPMUSIC$videoId") {
                header("User-Agent", USER_AGENT)
            }
        if (!response.status.isSuccess()) return null
        val body = response.body<SimpMusicResponse>()
        if (!body.success) return null
        val target = duration ?: 0
        val track =
            body.data
                .filter { target <= 0 || abs(it.duration - target) <= 10 }
                .minByOrNull { abs(it.duration - target) }
                ?: return null
        val lines = track.syncedLyrics?.let(LrcParser::parse).orEmpty()
        if (lines.isNotEmpty()) return Lyrics.Synced(lines)
        return track.plainLyrics?.takeIf { it.isNotBlank() }?.let { Lyrics.Plain(it.trim()) }
    }

    private suspend fun youTubeMusic(videoId: String): Lyrics? {
        val endpoint = YouTube.next(WatchEndpoint(videoId = videoId)).getOrNull()?.lyricsEndpoint ?: return null
        val response = YouTube.innerTube.browse(WEB_REMIX, endpoint.browseId, endpoint.params).body<BrowseResponse>()
        val text =
            response.contents
                ?.sectionListRenderer
                ?.contents
                ?.firstOrNull()
                ?.musicDescriptionShelfRenderer
                ?.description
                ?.runs
                ?.joinToString("") { it.text }
        return text?.takeIf { it.isNotBlank() }?.let { Lyrics.Plain(it.trim()) }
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
        return pickBest(response.body<List<LrcLibTrack>>(), duration, title, artist)
    }

    companion object {
        private const val BASE = "https://lrclib.net/api"
        private const val SIMPMUSIC = "https://api-lyrics.simpmusic.org/v1/"
        private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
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
            title: String? = null,
            artist: String? = null,
        ): LrcLibTrack? {
            val usable =
                candidates.filter { track ->
                    track.hasLyrics() &&
                        (title == null || LyricsTitleMatch.titleMatches(title, track.trackName)) &&
                        (artist == null || LyricsTitleMatch.artistMatches(artist, track.artistName))
                }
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
