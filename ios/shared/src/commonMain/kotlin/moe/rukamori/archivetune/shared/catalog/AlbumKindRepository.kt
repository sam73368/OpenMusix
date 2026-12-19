/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.catalog

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

class AlbumKindRepository(
    private val storage: KeyValueStorage,
) {
    @Serializable
    private data class CachedArtist(
        val fetchedAt: Long,
        val found: Boolean,
        val entries: List<AlbumKindCatalog.Entry> = emptyList(),
    )

    @Serializable
    private data class Store(
        val artists: Map<String, CachedArtist> = emptyMap(),
    )

    private val client =
        HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 25_000
                connectTimeoutMillis = 10_000
            }
            expectSuccess = false
        }

    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var store: MutableMap<String, CachedArtist>? = null
    private var lastRequestAt = 0L

    private fun now(): Long = Clock.System.now().toEpochMilliseconds()

    suspend fun entriesFor(artistName: String): List<AlbumKindCatalog.Entry>? {
        val key = AlbumKindCatalog.normalizeArtist(artistName)
        if (key.isBlank()) return null
        return mutex.withLock {
            val cache = loadStore()
            val cached = cache[key]
            val now = now()
            val ttl = if (cached?.found == true) FOUND_TTL_MS else MISSING_TTL_MS
            if (cached != null && now - cached.fetchedAt < ttl) return@withLock cached.entries
            val fetched =
                try {
                    fetchArtist(artistName)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    null
                }
            if (fetched == null) return@withLock cached?.entries
            cache[key] = fetched
            persist(cache)
            fetched.entries
        }
    }

    private suspend fun fetchArtist(artistName: String): CachedArtist? {
        val escaped = artistName.replace("\\", "\\\\").replace("\"", "\\\"")
        val artistBody =
            request("$BASE_URL/artist", listOf("query" to "artist:\"$escaped\"", "limit" to "5", "fmt" to "json")) ?: return null
        val mbid =
            AlbumKindCatalog.parseBestArtistId(artistBody, artistName)
                ?: return CachedArtist(now(), found = false)
        val entries = mutableListOf<AlbumKindCatalog.Entry>()
        var offset = 0
        var pages = 0
        while (pages < MAX_PAGES) {
            val body =
                request(
                    "$BASE_URL/release-group",
                    listOf(
                        "artist" to mbid,
                        "type" to "album|ep|single",
                        "limit" to PAGE_SIZE.toString(),
                        "offset" to offset.toString(),
                        "fmt" to "json",
                    ),
                ) ?: return null
            val page = AlbumKindCatalog.parseReleaseGroups(body) ?: return null
            entries += page.entries
            offset += PAGE_SIZE
            pages++
            if (offset >= page.total) break
        }
        return CachedArtist(now(), found = entries.isNotEmpty(), entries = entries)
    }

    private suspend fun request(
        url: String,
        params: List<Pair<String, String>>,
    ): String? {
        repeat(2) { attempt ->
            val wait = lastRequestAt + MIN_INTERVAL_MS - now()
            if (wait > 0) delay(wait)
            lastRequestAt = now()
            val response =
                client.get(url) {
                    params.forEach { (name, value) -> parameter(name, value) }
                    header("User-Agent", USER_AGENT)
                    header("Accept", "application/json")
                }
            when {
                response.status.isSuccess() -> return response.bodyAsText()
                response.status.value == 503 || response.status.value == 429 -> if (attempt == 0) delay(RETRY_DELAY_MS)
                else -> return null
            }
        }
        return null
    }

    private fun loadStore(): MutableMap<String, CachedArtist> {
        store?.let { return it }
        val loaded =
            storage.get(KEY)?.let { runCatching { json.decodeFromString(Store.serializer(), it).artists.toMutableMap() }.getOrNull() }
                ?: mutableMapOf()
        store = loaded
        return loaded
    }

    private fun persist(cache: Map<String, CachedArtist>) {
        val trimmed =
            if (cache.size > MAX_ARTISTS) {
                cache.entries.sortedByDescending { it.value.fetchedAt }.take(MAX_ARTISTS).associate { it.key to it.value }
            } else {
                cache
            }
        runCatching { storage.set(KEY, json.encodeToString(Store.serializer(), Store(trimmed))) }
    }

    private companion object {
        const val KEY = "openmusix.album.kinds.v1"
        const val BASE_URL = "https://musicbrainz.org/ws/2"
        const val USER_AGENT = "OpenMusix/1.0 ( https://github.com/sam73368/OpenMusix )"
        const val PAGE_SIZE = 100
        const val MAX_PAGES = 5
        const val MAX_ARTISTS = 150
        const val MIN_INTERVAL_MS = 1_100L
        const val RETRY_DELAY_MS = 2_500L
        const val FOUND_TTL_MS = 30L * 24 * 60 * 60 * 1000
        const val MISSING_TTL_MS = 3L * 24 * 60 * 60 * 1000
    }
}
