/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.theme

import moe.rukamori.archivetune.shared.covers.albumCover
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.shared.platform.ArtworkPixelsCallback
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.ui.resizedThumbnail
import kotlin.coroutines.resume

private val artworkSeedCache = HashMap<String, Int?>()

@Composable
fun rememberArtworkSeed(
    player: PlayerController,
    platform: PlatformServices,
    enabled: Boolean,
): Int? {
    val queue by player.queue.collectAsState()
    val index by player.currentIndex.collectAsState()
    val song = queue.getOrNull(index)
    val cover = albumCover(song?.album?.id, song?.thumbnail)
    val url = if (enabled) cover?.resizedThumbnail(120) else null
    var seed by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(url) {
        if (url == null) return@LaunchedEffect
        if (artworkSeedCache.containsKey(url)) {
            artworkSeedCache[url]?.let { seed = it }
            return@LaunchedEffect
        }
        val pixels =
            suspendCancellableCoroutine { continuation ->
                platform.loadArtworkPixels(
                    url,
                    object : ArtworkPixelsCallback {
                        override fun onPixels(pixels: IntArray?) {
                            if (continuation.isActive) continuation.resume(pixels)
                        }
                    },
                )
            }
        val found = pixels?.let { withContext(Dispatchers.Default) { ThemeCatalog.seedFromPixels(it) } }
        artworkSeedCache[url] = found
        if (found != null) seed = found
    }
    return if (enabled) seed else null
}

@Composable
private fun animated(target: Color): Color {
    val value by animateColorAsState(target, animationSpec = tween(450))
    return value
}

@Composable
fun animateScheme(target: ColorScheme): ColorScheme =
    target.copy(
        primary = animated(target.primary),
        onPrimary = animated(target.onPrimary),
        primaryContainer = animated(target.primaryContainer),
        onPrimaryContainer = animated(target.onPrimaryContainer),
        secondary = animated(target.secondary),
        secondaryContainer = animated(target.secondaryContainer),
        tertiary = animated(target.tertiary),
        background = animated(target.background),
        onBackground = animated(target.onBackground),
        surface = animated(target.surface),
        onSurface = animated(target.onSurface),
        surfaceVariant = animated(target.surfaceVariant),
        onSurfaceVariant = animated(target.onSurfaceVariant),
        surfaceContainer = animated(target.surfaceContainer),
        surfaceContainerHigh = animated(target.surfaceContainerHigh),
        surfaceContainerHighest = animated(target.surfaceContainerHighest),
        surfaceContainerLow = animated(target.surfaceContainerLow),
    )
