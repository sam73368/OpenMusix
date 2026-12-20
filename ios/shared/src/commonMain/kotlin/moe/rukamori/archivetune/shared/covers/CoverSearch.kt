/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.covers

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.coroutines.cancellation.CancellationException

data class CoverCandidate(
    val url: String,
    val previewUrl: String,
    val title: String,
    val artist: String?,
    val source: String,
    val size: Int? = null,
) {
    val sourceLabel: String get() = listOfNotNull(source, size?.let { "$it×$it" }).joinToString(" · ")
}

object CoverSearch {
    private const val USER_AGENT = "OpenMusix/1.0 ( https://github.com/sam73368/openmusix )"

    private val client =
        HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 12_000
                connectTimeoutMillis = 8_000
            }
            expectSuccess = false
        }

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun search(query: String): List<CoverCandidate> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        if (q.startsWith("http://", ignoreCase = true) || q.startsWith("https://", ignoreCase = true)) {
            return listOf(CoverCandidate(url = q, previewUrl = q, title = q.substringAfterLast('/'), artist = null, source = "Lien"))
        }
        return coroutineScope {
            val itunes = async { safe { itunes(q) } }
            val deezer = async { safe { deezer(q) } }
            val musicBrainz = async { safe { musicBrainz(q) } }
            interleave(listOf(itunes.await(), deezer.await(), musicBrainz.await())).distinctBy { it.url }
        }
    }

    fun interleave(lists: List<List<CoverCandidate>>): List<CoverCandidate> {
        val out = ArrayList<CoverCandidate>()
        val max = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) lists.forEach { list -> list.getOrNull(i)?.let(out::add) }
        return out
    }

    private suspend fun safe(block: suspend () -> List<CoverCandidate>): List<CoverCandidate> =
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            emptyList()
        }

    private suspend fun getJson(
        url: String,
        params: Map<String, String>,
    ): JsonObject {
        val response =
            client.get(url) {
                header("User-Agent", USER_AGENT)
                header("Accept", "application/json")
                params.forEach { (key, value) -> parameter(key, value) }
            }
        if (!response.status.isSuccess()) error("HTTP ${response.status.value}")
        return json.parseToJsonElement(response.bodyAsText()).jsonObject
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private suspend fun itunes(q: String): List<CoverCandidate> =
        parseItunes(getJson("https://itunes.apple.com/search", mapOf("media" to "music", "entity" to "album", "limit" to "20", "term" to q)))

    private suspend fun deezer(q: String): List<CoverCandidate> =
        parseDeezer(getJson("https://api.deezer.com/search/album", mapOf("limit" to "20", "q" to q)))

    private suspend fun musicBrainz(q: String): List<CoverCandidate> =
        parseMusicBrainz(getJson("https://musicbrainz.org/ws/2/release-group/", mapOf("fmt" to "json", "limit" to "12", "query" to q)))

    fun parseItunes(root: JsonObject): List<CoverCandidate> =
        (root["results"] as? JsonArray).orEmpty().mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val art = item.text("artworkUrl100") ?: return@mapNotNull null
            CoverCandidate(
                url = art.replace("100x100bb", "1400x1400bb"),
                previewUrl = art.replace("100x100bb", "400x400bb"),
                title = item.text("collectionName").orEmpty(),
                artist = item.text("artistName"),
                source = "Apple Music",
                size = 1400,
            )
        }

    fun parseDeezer(root: JsonObject): List<CoverCandidate> =
        (root["data"] as? JsonArray).orEmpty().mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val xl = item.text("cover_xl") ?: return@mapNotNull null
            CoverCandidate(
                url = xl,
                previewUrl = item.text("cover_big") ?: xl,
                title = item.text("title").orEmpty(),
                artist = (item["artist"] as? JsonObject)?.text("name"),
                source = "Deezer",
                size = 1000,
            )
        }

    fun parseMusicBrainz(root: JsonObject): List<CoverCandidate> =
        (root["release-groups"] as? JsonArray).orEmpty().mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val id = item.text("id") ?: return@mapNotNull null
            val artist =
                (item["artist-credit"] as? JsonArray)
                    ?.joinToString("") { part ->
                        val credit = part as? JsonObject
                        credit?.text("name").orEmpty() + (credit?.get("joinphrase")?.jsonPrimitive?.contentOrNull).orEmpty()
                    }?.takeIf { it.isNotBlank() }
            CoverCandidate(
                url = "https://coverartarchive.org/release-group/$id/front-1200",
                previewUrl = "https://coverartarchive.org/release-group/$id/front-500",
                title = item.text("title").orEmpty(),
                artist = artist,
                source = "MusicBrainz",
                size = 1200,
            )
        }
}
