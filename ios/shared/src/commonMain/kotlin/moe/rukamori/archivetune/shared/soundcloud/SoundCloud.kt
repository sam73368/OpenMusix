/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.soundcloud

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.plex.isPlexId
import moe.rukamori.archivetune.shared.podcast.isPodcastMediaId

const val SOUNDCLOUD_ID_PREFIX = "soundcloud:"

fun String?.isSoundCloudId(): Boolean = this?.startsWith(SOUNDCLOUD_ID_PREFIX) == true

fun String?.isOutsideYouTube(): Boolean = isPlexId() || isSoundCloudId() || isPodcastMediaId()

@Serializable
data class SoundCloudFormat(
    val protocol: String = "",
    @SerialName("mime_type")
    val mimeType: String = "",
)

@Serializable
data class SoundCloudTranscoding(
    val url: String = "",
    val snipped: Boolean = false,
    val format: SoundCloudFormat = SoundCloudFormat(),
)

@Serializable
data class SoundCloudMedia(
    val transcodings: List<SoundCloudTranscoding> = emptyList(),
)

@Serializable
data class SoundCloudPublisher(
    val artist: String? = null,
    @SerialName("album_title")
    val albumTitle: String? = null,
    val explicit: Boolean? = null,
)

@Serializable
data class SoundCloudUser(
    val id: Long = 0,
    val username: String = "",
    @SerialName("avatar_url")
    val avatarUrl: String? = null,
)

@Serializable
data class SoundCloudTrack(
    val id: Long = 0,
    val title: String? = null,
    val policy: String? = null,
    val streamable: Boolean? = null,
    val duration: Long? = null,
    @SerialName("full_duration")
    val fullDuration: Long? = null,
    @SerialName("artwork_url")
    val artworkUrl: String? = null,
    @SerialName("track_authorization")
    val authorization: String? = null,
    @SerialName("publisher_metadata")
    val publisher: SoundCloudPublisher? = null,
    val user: SoundCloudUser? = null,
    val media: SoundCloudMedia? = null,
) {
    val playable: Boolean get() = title != null && streamable != false && policy !in listOf("SNIP", "BLOCK")

    fun toSongItem(): SongItem =
        SongItem(
            id = SOUNDCLOUD_ID_PREFIX + id,
            title = title.orEmpty(),
            artists = listOf(Artist(publisher?.artist?.takeIf { it.isNotBlank() } ?: user?.username.orEmpty(), null)),
            duration = (fullDuration ?: duration)?.let { (it / 1000).toInt() },
            thumbnail = SoundCloud.largeArtwork(artworkUrl ?: user?.avatarUrl).orEmpty(),
            explicit = publisher?.explicit == true,
        )
}

@Serializable
data class SoundCloudSet(
    val id: Long = 0,
    val title: String = "",
    @SerialName("artwork_url")
    val artworkUrl: String? = null,
    @SerialName("track_count")
    val trackCount: Int = 0,
    val user: SoundCloudUser? = null,
    val tracks: List<SoundCloudTrack> = emptyList(),
)

data class SoundCloudResults(
    val tracks: List<SongItem> = emptyList(),
    val sets: List<SoundCloudSet> = emptyList(),
    val users: List<SoundCloudUser> = emptyList(),
)

class SoundCloud(
    private val client: HttpClient = defaultClient(),
) {
    @Serializable
    private data class Page<T>(
        val collection: List<T> = emptyList(),
    )

    private val mutex = Mutex()
    private var clientId: String? = null

    suspend fun search(query: String): SoundCloudResults =
        coroutineScope {
            val tracks = async { page("search/tracks", SoundCloudTrack.serializer(), "q" to query, "limit" to "30") }
            val sets = async { attempt { page("search/playlists", SoundCloudSet.serializer(), "q" to query, "limit" to "12") }.orEmpty() }
            val users = async { attempt { page("search/users", SoundCloudUser.serializer(), "q" to query, "limit" to "8") }.orEmpty() }
            SoundCloudResults(
                tracks = tracks.await().filter { it.playable }.map { it.toSongItem() }.distinctBy { it.id },
                sets = sets.await().distinctBy { it.id },
                users = users.await().distinctBy { it.id },
            )
        }

    suspend fun userTracks(id: Long): List<SongItem> =
        page("users/$id/tracks", SoundCloudTrack.serializer(), "limit" to "50")
            .filter { it.playable }
            .map { it.toSongItem() }
            .distinctBy { it.id }

    suspend fun setTracks(id: Long): List<SongItem> {
        val set = json.decodeFromString(SoundCloudSet.serializer(), api("playlists/$id"))
        val missing = set.tracks.filter { it.title == null }.map { it.id }
        val loaded =
            missing
                .chunked(TRACKS_PER_CALL)
                .flatMap { json.decodeFromString(ListSerializer(SoundCloudTrack.serializer()), api("tracks", "ids" to it.joinToString(","))) }
                .associateBy { it.id }
        return set.tracks
            .map { loaded[it.id] ?: it }
            .filter { it.playable }
            .map { it.toSongItem() }
            .distinctBy { it.id }
    }

    suspend fun streamUrl(songId: String): String? =
        attempt {
            val track = json.decodeFromString(SoundCloudTrack.serializer(), api("tracks/${songId.removePrefix(SOUNDCLOUD_ID_PREFIX)}"))
            val choice = pick(track.media?.transcodings.orEmpty()) ?: return@attempt null
            val parameters = listOfNotNull(track.authorization?.let { "track_authorization" to it })
            val answer = json.decodeFromString(JsonObject.serializer(), call(choice.url, parameters))
            answer["url"]?.jsonPrimitive?.contentOrNull
        }

    private suspend fun <T> page(
        path: String,
        serializer: kotlinx.serialization.KSerializer<T>,
        vararg parameters: Pair<String, String>,
    ): List<T> = json.decodeFromString(Page.serializer(serializer), api(path, *parameters)).collection

    private suspend fun api(
        path: String,
        vararg parameters: Pair<String, String>,
    ): String = call("$BASE/$path", parameters.toList())

    private suspend fun call(
        address: String,
        parameters: List<Pair<String, String>>,
    ): String {
        val first = request(address, parameters, clientId(refresh = false))
        if (first.first !in RETRY_CODES) return first.second ?: error("SoundCloud HTTP ${first.first}")
        val second = request(address, parameters, clientId(refresh = true))
        return second.second ?: error("SoundCloud HTTP ${second.first}")
    }

    private suspend fun request(
        address: String,
        parameters: List<Pair<String, String>>,
        id: String,
    ): Pair<Int, String?> {
        val response =
            client.get(address) {
                header("Accept", "application/json")
                parameters.forEach { (name, value) -> parameter(name, value) }
                parameter("client_id", id)
            }
        return response.status.value to if (response.status.isSuccess()) response.bodyAsText() else null
    }

    private suspend fun clientId(refresh: Boolean): String =
        mutex.withLock {
            clientId?.takeIf { !refresh }?.let { return@withLock it }
            val home = client.get("https://soundcloud.com").bodyAsText()
            val found =
                findClientId(home) ?: coroutineScope {
                    SCRIPT
                        .findAll(home)
                        .map { it.value }
                        .distinct()
                        .toList()
                        .map { address -> async { attempt { findClientId(client.get(address).bodyAsText()) } } }
                        .awaitAll()
                        .firstNotNullOfOrNull { it }
                }
            clientId = found
            found ?: error("SoundCloud ne répond pas.")
        }

    private suspend fun <T> attempt(block: suspend () -> T?): T? =
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        }

    companion object {
        private const val BASE = "https://api-v2.soundcloud.com"
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Mobile Safari/537.36"
        private const val TRACKS_PER_CALL = 50
        private val RETRY_CODES = setOf(401, 403)
        private val SCRIPT = Regex("""https://[a-z0-9-]+\.sndcdn\.com/[^"'<>!]+\.js""")
        private val CLIENT_ID = Regex("""client_?id["']?\s*[:=]\s*["']([A-Za-z0-9]{20,})["']""", RegexOption.IGNORE_CASE)
        private val json =
            Json {
                ignoreUnknownKeys = true
                coerceInputValues = true
            }

        private fun defaultClient(): HttpClient =
            HttpClient {
                install(HttpTimeout) {
                    requestTimeoutMillis = 15_000
                    connectTimeoutMillis = 8_000
                }
                defaultRequest { header("User-Agent", USER_AGENT) }
            }

        val shared: SoundCloud by lazy { SoundCloud() }

        fun findClientId(text: String): String? = CLIENT_ID.find(text)?.groupValues?.get(1)

        fun largeArtwork(url: String?): String? = url?.replace("-large.", "-t500x500.")

        fun pick(transcodings: List<SoundCloudTranscoding>): SoundCloudTranscoding? {
            val readable =
                transcodings.filter { entry ->
                    val mime = entry.format.mimeType.lowercase()
                    entry.url.startsWith("https://") && !entry.snipped && listOf("mpeg", "mp3", "aac", "mp4").any { it in mime }
                }
            return readable.firstOrNull { it.format.protocol == "progressive" }
                ?: readable.filter { it.format.protocol == "hls" }.let { hls -> hls.firstOrNull { "mp4" in it.format.mimeType || "aac" in it.format.mimeType } ?: hls.firstOrNull() }
        }
    }
}
