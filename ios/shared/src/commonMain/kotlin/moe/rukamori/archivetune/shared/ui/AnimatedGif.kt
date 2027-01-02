/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

interface GifFrames {
    val count: Int

    fun durationMs(index: Int): Int

    fun frame(index: Int): ImageBitmap
}

object GifLoader {
    var decoder: ((ByteArray) -> GifFrames?)? = null

    private const val MAX_BYTES = 20 * 1024 * 1024
    private const val MAX_CACHED = 12
    private val cache = LinkedHashMap<String, ByteArray>()

    private val client by lazy {
        HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 30_000
                connectTimeoutMillis = 8_000
            }
        }
    }

    suspend fun load(url: String): GifFrames? {
        val decode = decoder ?: return null
        return try {
            val bytes = cache[url] ?: fetch(url) ?: return null
            withContext(Dispatchers.Default) { decode(bytes) }?.takeIf { it.count > 1 }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            null
        }
    }

    /** A cover at full size, ready to be shared or saved to Photos. */
    suspend fun still(url: String): ImageBitmap? {
        val decode = ImageSharing.decode ?: return null
        return try {
            val bytes = fetch(url) ?: return null
            withContext(Dispatchers.Default) { decode(bytes) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            null
        }
    }

    private suspend fun fetch(url: String): ByteArray? {
        val response = client.get(url)
        if (!response.status.isSuccess()) return null
        val bytes = response.readRawBytes()
        if (bytes.size > MAX_BYTES) return null
        cache[url] = bytes
        while (cache.size > MAX_CACHED) cache.remove(cache.keys.first())
        return bytes
    }
}

@Composable
fun AnimatedGif(
    url: String,
    modifier: Modifier = Modifier,
) {
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) {
        val frames = GifLoader.load(url) ?: return@LaunchedEffect
        var index = 0
        while (true) {
            val next =
                try {
                    withContext(Dispatchers.Default) { frames.frame(index) }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    return@LaunchedEffect
                }
            bitmap = next
            delay(frames.durationMs(index).let { if (it < 20) 100 else it }.toLong())
            index = (index + 1) % frames.count
        }
    }
    val current = bitmap
    if (current != null) {
        Image(current, contentDescription = "GIF", contentScale = ContentScale.Crop, modifier = modifier)
    } else {
        AsyncImage(model = url, contentDescription = "GIF", contentScale = ContentScale.Crop, modifier = modifier)
    }
}
