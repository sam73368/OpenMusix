/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.materialkolor.quantize.QuantizerCelebi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.shared.platform.ArtworkPixelsCallback
import moe.rukamori.archivetune.shared.platform.LocalPlatform
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.ui.resizedThumbnail
import kotlin.coroutines.resume

private val toneCache = HashMap<String, Color?>()

internal suspend fun PlatformServices.artworkPixels(url: String): IntArray? =
    suspendCancellableCoroutine { continuation ->
        loadArtworkPixels(
            url,
            object : ArtworkPixelsCallback {
                override fun onPixels(pixels: IntArray?) {
                    if (continuation.isActive) continuation.resume(pixels)
                }
            },
        )
    }

internal fun dominantColor(pixels: IntArray): Color? {
    val lower = pixels.copyOfRange((pixels.size * LOWER_BAND_START).toInt(), pixels.size)
    if (lower.isEmpty()) return null
    val argb = QuantizerCelebi.quantize(lower, 24).maxByOrNull { it.value }?.key ?: return null
    return Color(argb.toLong() and 0xFFFFFFFFL)
}

@Composable
fun rememberArtworkTone(url: String?): Color? {
    val platform = LocalPlatform.current
    val small = url?.resizedThumbnail(120)
    var tone by remember { mutableStateOf(small?.let { toneCache[it] }) }
    LaunchedEffect(small) {
        if (small == null) {
            tone = null
            return@LaunchedEffect
        }
        if (small !in toneCache) {
            val pixels = platform.artworkPixels(small) ?: return@LaunchedEffect
            toneCache[small] = withContext(Dispatchers.Default) { dominantColor(pixels) }
        }
        tone = toneCache[small]
    }
    return tone
}

fun Color.backdropTone(
    valueMin: Float,
    valueMax: Float,
    saturationScale: Float = 1.27f,
    saturationCap: Float = 1f,
): Color {
    val high = maxOf(red, green, blue)
    val spread = high - minOf(red, green, blue)
    val hue =
        when {
            spread == 0f -> 0f
            high == red -> 60f * ((green - blue) / spread)
            high == green -> 60f * ((blue - red) / spread + 2f)
            else -> 60f * ((red - green) / spread + 4f)
        }.let { if (it < 0f) it + 360f else it }
    val raw = if (high == 0f) 0f else spread / high
    val saturation = if (raw < 0.12f) raw.coerceAtMost(0.08f) else (raw * saturationScale).coerceIn(0f, saturationCap)
    return Color.hsv(hue.coerceIn(0f, 360f), saturation, high.coerceIn(valueMin, valueMax))
}

private const val LOWER_BAND_START = 0.62f
