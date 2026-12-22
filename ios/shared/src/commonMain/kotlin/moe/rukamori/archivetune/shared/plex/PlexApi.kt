/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.plex

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

@Serializable
data class PlexServerInfo(
    val name: String,
    val baseUri: String,
    val token: String,
    val sectionKeys: List<String>,
)

data class PlexPin(
    val id: Long,
    val code: String,
)

data class PlexConnection(
    val uri: String,
    val local: Boolean,
    val relay: Boolean,
)

data class PlexServer(
    val name: String,
    val accessToken: String,
    val owned: Boolean,
    val connections: List<PlexConnection>,
)

data class PlexArtist(
    val ratingKey: String,
    val title: String,
    val thumb: String?,
)

data class PlexAlbum(
    val ratingKey: String,
    val title: String,
    val artist: String?,
    val year: Int?,
    val thumb: String?,
)

@Serializable
data class PlexTrack(
    val ratingKey: String,
    val title: String,
    val artist: String,
    val album: String?,
    val albumKey: String?,
    val thumb: String?,
    val index: Int?,
    val durationMs: Long?,
    val partKey: String?,
    val bitrateKbps: Int? = null,
)

data class PlexPlaylist(
    val ratingKey: String,
    val title: String,
    val thumb: String?,
    val count: Int?,
)

data class PlexSearchResult(
    val artists: List<PlexArtist>,
    val albums: List<PlexAlbum>,
    val tracks: List<PlexTrack>,
)

class PlexUnauthorizedException : Exception("Plex a refusé la connexion")

class PlexApi(
    private val clientId: String,
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val client by lazy {
        HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 30000
                connectTimeoutMillis = 10000
            }
        }
    }

    fun authUrl(code: String): String =
        "https://app.plex.tv/auth#?clientID=${clientId.encodeURLParameter()}&code=${code.encodeURLParameter()}" +
            "&context%5Bdevice%5D%5Bproduct%5D=$PRODUCT"

    private fun HttpRequestBuilder.plexHeaders(token: String?) {
        header("Accept", "application/json")
        header("X-Plex-Product", PRODUCT)
        header("X-Plex-Client-Identifier", clientId)
        header("X-Plex-Platform", "iOS")
        header("X-Plex-Device-Name", PRODUCT)
        if (!token.isNullOrBlank()) header("X-Plex-Token", token)
    }

    private suspend fun parse(response: HttpResponse): JsonElement {
        if (response.status.value == 401) throw PlexUnauthorizedException()
        if (!response.status.isSuccess()) throw IllegalStateException("Plex HTTP ${response.status.value}")
        return json.parseToJsonElement(response.bodyAsText())
    }

    private suspend fun getJson(
        url: String,
        token: String?,
    ): JsonElement = parse(client.get(url) { plexHeaders(token) })

    suspend fun createPin(): PlexPin {
        val body = parse(client.post("$PLEX_TV/api/v2/pins?strong=true") { plexHeaders(null) }) as JsonObject
        return PlexPin(
            id = body.long("id") ?: error("Plex PIN without id"),
            code = body.string("code") ?: error("Plex PIN without code"),
        )
    }

    suspend fun pinToken(pinId: Long): String? = (getJson("$PLEX_TV/api/v2/pins/$pinId", null) as? JsonObject)?.string("authToken")?.takeIf { it.isNotBlank() }

    suspend fun servers(accountToken: String): List<PlexServer> =
        (getJson("$PLEX_TV/api/v2/resources?includeHttps=1&includeRelay=1", accountToken) as? JsonArray)
            .orEmpty()
            .mapNotNull { it as? JsonObject }
            .filter { it.string("provides").orEmpty().split(',').contains("server") }
            .mapNotNull { resource ->
                PlexServer(
                    name = resource.string("name").orEmpty().ifBlank { "Plex" },
                    accessToken = resource.string("accessToken") ?: return@mapNotNull null,
                    owned = resource.bool("owned") ?: false,
                    connections =
                        (resource["connections"] as? JsonArray)
                            .orEmpty()
                            .mapNotNull { it as? JsonObject }
                            .mapNotNull { connection ->
                                val uri = connection.string("uri")?.trimEnd('/') ?: return@mapNotNull null
                                if (!uri.startsWith("https://")) return@mapNotNull null
                                PlexConnection(uri, connection.bool("local") ?: false, connection.bool("relay") ?: false)
                            },
                )
            }.filter { it.connections.isNotEmpty() }
            .sortedByDescending { it.owned }

    suspend fun firstReachable(server: PlexServer): String? {
        val uris =
            server.connections
                .sortedWith(compareBy<PlexConnection> { it.relay }.thenBy { !it.local })
                .map { it.uri }
                .distinct()
        val results =
            coroutineScope {
                uris.map { uri -> async { probe(uri, server.accessToken) } }.awaitAll()
            }
        return uris.indices.firstOrNull { results[it] }?.let { uris[it] }
    }

    private suspend fun probe(
        uri: String,
        token: String,
    ): Boolean =
        runCatching {
            client
                .get("$uri/identity") {
                    plexHeaders(token)
                    timeout {
                        requestTimeoutMillis = 7000
                        connectTimeoutMillis = 5000
                    }
                }.status.value < 500
        }.getOrDefault(false)

    suspend fun musicSections(
        baseUri: String,
        token: String,
    ): List<String> =
        metadataList(getJson("$baseUri/library/sections", token), "Directory")
            .filter { it.string("type") == "artist" }
            .mapNotNull { it.string("key") }

    suspend fun artists(server: PlexServerInfo): List<PlexArtist> =
        server.sectionKeys
            .flatMap { key ->
                metadataList(getJson("${server.baseUri}/library/sections/${key.encodeURLParameter()}/all?type=8", server.token))
                    .mapNotNull(::parseArtist)
            }.distinctBy { it.ratingKey }
            .sortedBy { it.title.lowercase() }

    suspend fun artistAlbums(
        server: PlexServerInfo,
        artistKey: String,
    ): List<PlexAlbum> =
        metadataList(getJson("${server.baseUri}/library/metadata/${artistKey.encodeURLParameter()}/children", server.token))
            .mapNotNull(::parseAlbum)
            .sortedByDescending { it.year ?: 0 }

    suspend fun albumTracks(
        server: PlexServerInfo,
        albumKey: String,
    ): List<PlexTrack> =
        metadataList(getJson("${server.baseUri}/library/metadata/${albumKey.encodeURLParameter()}/children", server.token))
            .mapNotNull(::parseTrack)

    suspend fun track(
        server: PlexServerInfo,
        ratingKey: String,
    ): PlexTrack? =
        metadataList(getJson("${server.baseUri}/library/metadata/${ratingKey.encodeURLParameter()}", server.token))
            .firstOrNull()
            ?.let(::parseTrack)

    suspend fun search(
        server: PlexServerInfo,
        query: String,
    ): PlexSearchResult {
        val hubs =
            ((getJson("${server.baseUri}/hubs/search?query=${query.encodeURLParameter()}&limit=10", server.token) as? JsonObject)
                ?.get("MediaContainer") as? JsonObject)
                ?.get("Hub") as? JsonArray
        val byType =
            hubs
                .orEmpty()
                .mapNotNull { it as? JsonObject }
                .associate { hub -> hub.string("type").orEmpty() to (hub["Metadata"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject } }
        return PlexSearchResult(
            artists = byType["artist"].orEmpty().mapNotNull(::parseArtist),
            albums = byType["album"].orEmpty().mapNotNull(::parseAlbum),
            tracks = byType["track"].orEmpty().mapNotNull(::parseTrack),
        )
    }

    suspend fun allTracks(
        server: PlexServerInfo,
        onProgress: (done: Int, total: Int) -> Unit,
    ): List<PlexTrack> {
        val tracks = LinkedHashMap<String, PlexTrack>()
        var expected = 0
        server.sectionKeys.forEach { section ->
            var start = 0
            var sectionTotal = 0
            do {
                val url = "${server.baseUri}/library/sections/${section.encodeURLParameter()}/all?type=10&X-Plex-Container-Start=$start&X-Plex-Container-Size=$PAGE_SIZE"
                val page = getJson(url, server.token)
                val items = metadataList(page)
                if (start == 0) {
                    sectionTotal = totalSize(page) ?: items.size
                    expected += sectionTotal
                }
                items.mapNotNull(::parseTrack).forEach { tracks[it.ratingKey] = it }
                start += items.size
                onProgress(tracks.size, expected)
            } while (items.isNotEmpty() && start < sectionTotal)
        }
        return tracks.values.sortedWith(compareBy({ it.artist.lowercase() }, { it.album?.lowercase().orEmpty() }, { it.index ?: 0 }))
    }

    suspend fun playlists(server: PlexServerInfo): List<PlexPlaylist> =
        metadataList(getJson("${server.baseUri}/playlists?playlistType=audio", server.token)).mapNotNull(::parsePlaylist)

    /** Tracks of a playlist, in order; the same song may come back several times. */
    suspend fun playlistTracks(
        server: PlexServerInfo,
        playlistKey: String,
    ): List<PlexTrack> {
        val tracks = mutableListOf<PlexTrack>()
        var start = 0
        do {
            val url = "${server.baseUri}/playlists/${playlistKey.encodeURLParameter()}/items?X-Plex-Container-Start=$start&X-Plex-Container-Size=$PAGE_SIZE"
            val page = getJson(url, server.token)
            val items = metadataList(page)
            items.mapNotNullTo(tracks, ::parseTrack)
            start += items.size
        } while (items.isNotEmpty() && start < (totalSize(page) ?: start))
        return tracks
    }

    /** Address of the reduced stream, or null when the server refuses to convert the song. */
    suspend fun reducedStreamUrl(
        server: PlexServerInfo,
        ratingKey: String,
        session: String,
    ): String? {
        val query = PlexLowData.query(clientId, server.token, ratingKey, session)
        val universal = "${server.baseUri}/music/:/transcode/universal"
        // Without a decision first, the server answers 400 to the stream itself.
        val decision =
            parse(
                client.get("$universal/decision?$query") {
                    plexHeaders(server.token)
                    timeout { requestTimeoutMillis = DECISION_TIMEOUT_MS }
                },
            )
        return if (isRefusal(decision)) null else "$universal/start.m3u8?$query"
    }

    suspend fun stopReducedStream(
        server: PlexServerInfo,
        session: String,
    ) {
        client.get("${server.baseUri}/video/:/transcode/universal/stop?session=${session.encodeURLParameter()}") { plexHeaders(server.token) }
    }

    suspend fun timeline(
        server: PlexServerInfo,
        ratingKey: String,
        state: String,
        positionMs: Long,
        durationMs: Long,
        session: String,
    ) {
        val url =
            "${server.baseUri}/:/timeline?ratingKey=${ratingKey.encodeURLParameter()}&key=${"/library/metadata/$ratingKey".encodeURLParameter()}" +
                "&identifier=com.plexapp.plugins.library&state=$state&time=$positionMs&duration=$durationMs"
        val response =
            client.get(url) {
                plexHeaders(server.token)
                header("X-Plex-Session-Identifier", session)
            }
        if (!response.status.isSuccess()) throw IllegalStateException("Plex HTTP ${response.status.value}")
    }

    private fun totalSize(element: JsonElement): Int? = ((element as? JsonObject)?.get("MediaContainer") as? JsonObject)?.int("totalSize")

    private fun metadataList(
        element: JsonElement,
        key: String = "Metadata",
    ): List<JsonObject> =
        (((element as? JsonObject)?.get("MediaContainer") as? JsonObject)?.get(key) as? JsonArray)
            .orEmpty()
            .mapNotNull { it as? JsonObject }

    companion object {
        const val PRODUCT = "OpenMusix"
        private const val PAGE_SIZE = 500
        private const val DECISION_TIMEOUT_MS = 10_000L
        private const val PLEX_TV = "https://plex.tv"

        fun thumbUrl(
            server: PlexServerInfo,
            path: String?,
            size: Int = 544,
        ): String? {
            val thumb = path?.takeIf { it.isNotBlank() } ?: return null
            return "${server.baseUri}/photo/:/transcode?width=$size&height=$size&minSize=1&upscale=1" +
                "&url=${thumb.encodeURLParameter()}&X-Plex-Token=${server.token.encodeURLParameter()}"
        }

        fun streamUrl(
            server: PlexServerInfo,
            partKey: String,
        ): String {
            val separator = if (partKey.contains('?')) '&' else '?'
            return "${server.baseUri}$partKey${separator}X-Plex-Token=${server.token.encodeURLParameter()}"
        }

        fun parseArtist(item: JsonObject): PlexArtist? =
            PlexArtist(
                ratingKey = item.string("ratingKey") ?: return null,
                title = item.string("title").orEmpty().ifBlank { return null },
                thumb = item.string("thumb"),
            )

        fun parseAlbum(item: JsonObject): PlexAlbum? =
            PlexAlbum(
                ratingKey = item.string("ratingKey") ?: return null,
                title = item.string("title").orEmpty().ifBlank { return null },
                artist = item.string("parentTitle"),
                year = item.int("year") ?: item.int("parentYear"),
                thumb = item.string("thumb"),
            )

        fun parsePlaylist(item: JsonObject): PlexPlaylist? {
            val type = item.string("playlistType")
            if (type != null && type != "audio") return null
            return PlexPlaylist(
                ratingKey = item.string("ratingKey") ?: return null,
                title = item.string("title")?.takeIf { it.isNotBlank() } ?: return null,
                thumb = item.string("thumb")?.takeIf { it.isNotBlank() } ?: item.string("composite"),
                count = item.int("leafCount"),
            )
        }

        /** Codes from 1000 to 1999 mean that the server can play; none at all is not a refusal. */
        fun isRefusal(decision: JsonElement): Boolean {
            val code = ((decision as? JsonObject)?.get("MediaContainer") as? JsonObject)?.int("generalDecisionCode")
            return code != null && code !in 1000..1999
        }

        fun parseTrack(item: JsonObject): PlexTrack? {
            val ratingKey = item.string("ratingKey") ?: return null
            val media = (item["Media"] as? JsonArray)?.firstOrNull() as? JsonObject
            val part = (media?.get("Part") as? JsonArray)?.firstOrNull() as? JsonObject
            val albumArtist = item.string("grandparentTitle")?.takeIf { it.isNotBlank() }
            return PlexTrack(
                ratingKey = ratingKey,
                title = item.string("title").orEmpty().ifBlank { "Piste $ratingKey" },
                artist = item.string("originalTitle")?.takeIf { it.isNotBlank() } ?: albumArtist ?: "Artiste inconnu",
                album = item.string("parentTitle")?.takeIf { it.isNotBlank() },
                albumKey = item.string("parentRatingKey"),
                thumb = item.string("parentThumb") ?: item.string("thumb"),
                index = item.int("index"),
                durationMs = item.long("duration"),
                partKey = part?.string("key"),
                bitrateKbps = media?.int("bitrate"),
            )
        }

        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

        private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() }

        private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toIntOrNull() }

        private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
    }
}
