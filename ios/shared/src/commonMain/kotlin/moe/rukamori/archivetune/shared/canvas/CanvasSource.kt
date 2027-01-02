/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.canvas

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.lyrics.LyricsTitleMatch
import moe.rukamori.archivetune.shared.radio.isRadioMediaId

data class CanvasCandidate(
    val albumId: String?,
    val video: String?,
    val score: Int,
)

object CanvasSource {
    private const val WEB_HOME = "https://music.apple.com"
    private const val API = "https://amp-api.music.apple.com/v1/catalog/us"
    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/145.0.0.0 Safari/537.36"
    private const val WEB_ISSUER = "AMPWebPlay"
    private const val HIT_TTL_MS = 86_400_000L
    private const val MISS_TTL_MS = 900_000L
    private const val TOKEN_MARGIN_SEC = 86_400L
    private const val TOKEN_RETRY_MS = 600_000L
    private const val MAX_CACHE = 200
    private const val MAX_ALBUM_LOOKUPS = 2

    private val tokenPattern = Regex("""eyJ[A-Za-z0-9_-]{8,}\.eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}""")
    private val indexBundle = Regex("""(?:src|href)=["']([^"']*index[~\-][A-Za-z0-9._~-]+\.js)["']""")
    private val anyBundle = Regex("""(?:src|data-src)=["']([^"']*/assets/[^"']+\.js)["']""")
    private val compilations =
        listOf("playlist", "set list", "essentials", "dj mix", "mixed", "apple music", "today's hits", "session")
    private val videoShapes = listOf("motionDetailTall", "motionDetailSquare", "motionDetailRaw", "motionDetailStatic")
    private val videoFields = listOf("video", "videoUrl", "hlsUrl", "url")

    private class Entry(
        val url: String?,
        val expiresAtMs: Long,
    )

    private val cache = LinkedHashMap<String, Entry>()
    private val tokenLock = Mutex()
    private var token: String? = null
    private var tokenAttemptMs = 0L

    private val client by lazy {
        HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 25_000
                connectTimeoutMillis = 10_000
            }
            expectSuccess = false
        }
    }

    /** The next [videoFor] asks again. */
    fun forget(songId: String) {
        cache.remove(songId)
        reloads.value++
    }

    val reloads = MutableStateFlow(0)

    suspend fun videoFor(song: SongItem): String? {
        val artist = song.artists.firstOrNull()?.name.orEmpty()
        if (song.id.isRadioMediaId() || song.title.isBlank() || artist.isBlank()) return null
        val now = Clock.System.now().toEpochMilliseconds()
        cache[song.id]?.takeIf { it.expiresAtMs > now }?.let { return it.url }
        val url =
            try {
                find(song.title, artist, song.album?.name)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                null
            }
        cache[song.id] = Entry(url, now + if (url != null) HIT_TTL_MS else MISS_TTL_MS)
        while (cache.size > MAX_CACHE) cache.remove(cache.keys.first())
        return url
    }

    private suspend fun find(
        title: String,
        artist: String,
        album: String?,
    ): String? {
        val query = listOfNotNull(artist, title, album?.takeIf { it.isNotBlank() && !title.contains(it, ignoreCase = true) }).joinToString(" ")
        val body =
            request("$API/search", mapOf("term" to query, "types" to "songs", "limit" to "10", "extend" to "editorialVideo", "include" to "albums"))
                ?: return null
        val candidates = candidates(body, title, artist, album)
        candidates.firstOrNull { it.video != null }?.let { return it.video }
        candidates.mapNotNull { it.albumId }.distinct().take(MAX_ALBUM_LOOKUPS).forEach { id ->
            val video = request("$API/albums/$id", mapOf("extend" to "editorialVideo"))?.let(::albumVideo)
            if (video != null) return video
        }
        return null
    }

    fun candidates(
        body: JsonObject,
        title: String,
        artist: String,
        album: String?,
    ): List<CanvasCandidate> =
        items(((body["results"] as? JsonObject)?.get("songs") as? JsonObject)?.get("data"))
            .mapNotNull { item ->
                val attributes = item["attributes"] as? JsonObject ?: return@mapNotNull null
                val name = attributes.text("name") ?: return@mapNotNull null
                val collection = attributes.text("albumName") ?: attributes.text("collectionName").orEmpty()
                if (isCompilation(name) || isCompilation(collection)) return@mapNotNull null
                if (!LyricsTitleMatch.titleMatches(title, name)) return@mapNotNull null
                if (!LyricsTitleMatch.artistMatches(artist, attributes.text("artistName"))) return@mapNotNull null
                val albums = ((item["relationships"] as? JsonObject)?.get("albums") as? JsonObject)?.get("data")
                CanvasCandidate(
                    albumId = items(albums).firstOrNull()?.text("id")?.takeUnless { it.startsWith("pl.") },
                    video = video(attributes),
                    score = (if (name.equals(title, ignoreCase = true)) 2 else 0) + albumScore(album, collection),
                )
            }.sortedByDescending { it.score }

    fun albumVideo(body: JsonObject): String? {
        val attributes = items(body["data"]).firstOrNull()?.get("attributes") as? JsonObject ?: return null
        if (isCompilation(attributes.text("name").orEmpty())) return null
        return video(attributes)
    }

    private fun albumScore(
        wanted: String?,
        found: String,
    ): Int =
        when {
            wanted.isNullOrBlank() || found.isBlank() -> 0
            found.equals(wanted, ignoreCase = true) -> 4
            found.contains(wanted, ignoreCase = true) || wanted.contains(found, ignoreCase = true) -> 3
            else -> 0
        }

    private fun isCompilation(name: String): Boolean = compilations.any { name.contains(it, ignoreCase = true) }

    private fun video(attributes: JsonObject): String? {
        val editorial = attributes["editorialVideo"] as? JsonObject ?: return null
        return videoShapes.firstNotNullOfOrNull { shape ->
            val item = editorial[shape] as? JsonObject
            videoFields.firstNotNullOfOrNull { field -> item?.text(field)?.takeIf { it.startsWith("https://") } }
        }
    }

    private suspend fun request(
        url: String,
        parameters: Map<String, String>,
    ): JsonObject? {
        val first = token(refresh = false) ?: return null
        var response = send(url, parameters, first)
        if (response.status == HttpStatusCode.Unauthorized) {
            response = send(url, parameters, token(refresh = true) ?: return null)
        }
        if (!response.status.isSuccess()) return null
        return Json.parseToJsonElement(response.bodyAsText()).jsonObject
    }

    private suspend fun send(
        url: String,
        parameters: Map<String, String>,
        token: String,
    ): HttpResponse =
        client.get(url) {
            header("Authorization", "Bearer $token")
            header("Origin", WEB_HOME)
            header("Referer", "$WEB_HOME/")
            header("User-Agent", USER_AGENT)
            parameters.forEach { (key, value) -> parameter(key, value) }
        }

    private suspend fun token(refresh: Boolean): String? =
        tokenLock.withLock {
            val nowMs = Clock.System.now().toEpochMilliseconds()
            token?.takeIf { !refresh && expiresAt(it) - nowMs / 1000 > TOKEN_MARGIN_SEC }?.let { return@withLock it }
            if (nowMs - tokenAttemptMs < TOKEN_RETRY_MS) return@withLock token.takeUnless { refresh }
            tokenAttemptMs = nowMs
            token = fetchToken(nowMs / 1000)
            token
        }

    private suspend fun fetchToken(nowSec: Long): String? {
        val home = page("$WEB_HOME/") ?: return null
        pickToken(home, nowSec)?.let { return it }
        bundles(home).forEach { url -> page(url)?.let { pickToken(it, nowSec) }?.let { return it } }
        return null
    }

    private suspend fun page(url: String): String? =
        client.get(url) { header("User-Agent", USER_AGENT) }.takeIf { it.status.isSuccess() }?.bodyAsText()

    fun bundles(html: String): List<String> =
        (indexBundle.findAll(html) + anyBundle.findAll(html))
            .map { it.groupValues[1] }
            .distinct()
            .map { path ->
                when {
                    path.startsWith("http") -> path
                    path.startsWith("//") -> "https:$path"
                    path.startsWith("/") -> WEB_HOME + path
                    else -> "$WEB_HOME/$path"
                }
            }.take(4)
            .toList()

    fun pickToken(
        text: String,
        nowSec: Long,
    ): String? {
        val valid = tokenPattern.findAll(text).map { it.value }.distinct().filter { expiresAt(it) > nowSec }.toList()
        return valid.firstOrNull { payload(it)?.text("iss") == WEB_ISSUER } ?: valid.firstOrNull()
    }

    private fun expiresAt(token: String): Long = payload(token)?.text("exp")?.toLongOrNull() ?: 0L

    private fun payload(token: String): JsonObject? =
        runCatching {
            val part = token.split('.')[1]
            val decoded = Base64.UrlSafe.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL).decode(part)
            Json.parseToJsonElement(decoded.decodeToString()).jsonObject
        }.getOrNull()

    private fun items(value: JsonElement?): List<JsonObject> = (value as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
}
