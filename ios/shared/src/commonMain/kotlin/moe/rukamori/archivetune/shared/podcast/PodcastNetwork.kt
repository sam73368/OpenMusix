/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.podcast

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.UserAgent
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.readByteArray
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import kotlin.time.Clock

/** The iPhone's network and cache for [PodcastDirectory]. */
class PodcastNetwork(
    private val storage: KeyValueStorage,
) : PodcastPlatform {
    private val client by lazy {
        HttpClient {
            install(UserAgent) { agent = "OpenMusix (podcasts)" }
            install(HttpTimeout) {
                requestTimeoutMillis = 60_000
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 25_000
            }
        }
    }

    override suspend fun fetch(
        url: String,
        maxBytes: Int,
        headers: Map<String, String>,
    ): PodcastPlatform.Response? =
        try {
            client.prepareGet(url) { headers.forEach { (name, value) -> header(name, value) } }.execute { response ->
                if (response.status.isSuccess()) {
                    PodcastPlatform.Response(
                        response.bodyAsChannel().readRemaining(maxBytes.toLong()).readByteArray(),
                        response.headers[HttpHeaders.ContentType].orEmpty(),
                    )
                } else {
                    null
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        }

    override suspend fun readCache(name: String): String? = withContext(Dispatchers.Default) { storage.get(name) }

    override suspend fun writeCache(
        name: String,
        text: String,
    ) = withContext(Dispatchers.Default) { storage.set(name, text) }

    override fun now(): Long = Clock.System.now().toEpochMilliseconds()
}
