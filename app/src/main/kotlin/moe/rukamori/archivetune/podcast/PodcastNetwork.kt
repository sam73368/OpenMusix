/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.podcast

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.App
import okhttp3.Headers.Companion.toHeaders
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import timber.log.Timber

/** Android's network and cache for the podcasts. */
object PodcastNetwork : PodcastPlatform {
    private const val TAG = "Podcasts"

    // Generic on purpose: publishers receive it at each request.
    private const val USER_AGENT = "OpenMusix (podcasts)"

    val client: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
            }.build()
    }

    /** One for the whole app, so the tab and the show page share what was read. */
    val directory: PodcastDirectory by lazy { PodcastDirectory(this) }

    /** Address of the audio of an episode. Blocking: call from a loader / IO thread. */
    @Throws(IOException::class)
    fun audioAddress(mediaId: String): String =
        runBlocking { directory.audioAddress(mediaId) } ?: throw IOException("No audio for $mediaId")

    /** Hosts of the pieces of a stream, whose list gives their full addresses. */
    fun isStreamHost(host: String?): Boolean = host != null && host.startsWith("rcavmedias") && host.endsWith(".akamaized.net")

    override suspend fun fetch(
        url: String,
        maxBytes: Int,
        headers: Map<String, String>,
    ): PodcastPlatform.Response? =
        try {
            runInterruptible(Dispatchers.IO) {
                client.newCall(Request.Builder().url(url).headers(headers.toHeaders()).build()).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val source = response.body.source()
                    val buffer = Buffer()
                    while (buffer.size < maxBytes) {
                        if (source.read(buffer, minOf(64L * 1024, maxBytes - buffer.size)) < 0) break
                    }
                    PodcastPlatform.Response(buffer.readByteArray(), response.header("Content-Type").orEmpty())
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "Could not read %s", url)
            null
        }

    override suspend fun readCache(name: String): String? =
        withContext(Dispatchers.IO) { runCatching { File(folder(), name).takeIf(File::exists)?.readText() }.getOrNull() }

    override suspend fun writeCache(
        name: String,
        text: String,
    ) {
        withContext(Dispatchers.IO) { runCatching { File(folder(), name).writeText(text) } }
    }

    override fun now(): Long = System.currentTimeMillis()

    private fun folder() = File(App.instance.cacheDir, "podcasts").apply { mkdirs() }
}
