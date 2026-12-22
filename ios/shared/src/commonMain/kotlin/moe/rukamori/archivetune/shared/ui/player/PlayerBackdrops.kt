/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import moe.rukamori.archivetune.shared.settings.PlayerBackdrop
import moe.rukamori.archivetune.shared.ui.resizedThumbnail
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun PlayerBackdropLayer(
    backdrop: PlayerBackdrop,
    artwork: String?,
    colors: ColorScheme,
    darken: Float = 0.3f,
) {
    Box(Modifier.fillMaxSize().clipToBounds()) {
        when (backdrop) {
            PlayerBackdrop.THEME -> Unit
            PlayerBackdrop.GRADIENT -> {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to colors.primaryContainer,
                            0.5f to colors.tertiaryContainer.copy(alpha = 0.75f),
                            1f to Color.Black,
                        ),
                    ),
                )
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f)))
            }
            PlayerBackdrop.COLORING -> {
                Box(Modifier.fillMaxSize().background(colors.primaryContainer))
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)))
            }
            PlayerBackdrop.BLUR, PlayerBackdrop.BLUR_GRADIENT -> {
                Crossfade(artwork?.resizedThumbnail(256), animationSpec = tween(1_000), modifier = Modifier.fillMaxSize()) { url ->
                    if (url != null) {
                        AsyncImage(
                            model = url,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().scale(1.3f).blur(70.dp),
                        )
                    }
                }
                if (backdrop == PlayerBackdrop.BLUR) {
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = darken)))
                } else {
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                0f to colors.primaryContainer.copy(alpha = 0.35f),
                                0.6f to Color.Black.copy(alpha = 0.45f),
                                1f to Color.Black.copy(alpha = 0.85f),
                            ),
                        ),
                    )
                }
            }
            PlayerBackdrop.GLOW -> Glow(colors, 0f)
            PlayerBackdrop.GLOW_ANIMATED -> {
                val turn = rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Restart))
                Glow(colors, turn.value)
            }
        }
    }
}

@Composable
private fun Glow(
    colors: ColorScheme,
    turn: Float,
) {
    val tones = listOf(colors.primary, colors.tertiary, colors.secondary, colors.primaryContainer)
    val places = listOf(0.15f to 0.1f, 0.9f to 0.3f, 0.2f to 0.75f, 0.85f to 0.95f)
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color(0xFF050505))
        tones.forEachIndexed { index, tone ->
            val angle = (turn + index * 0.25f) * 2 * PI
            val center =
                Offset(
                    size.width * places[index].first + cos(angle).toFloat() * size.width * 0.12f,
                    size.height * places[index].second + sin(angle).toFloat() * size.height * 0.06f,
                )
            val radius = size.maxDimension * 0.5f
            drawCircle(Brush.radialGradient(listOf(tone.copy(alpha = 0.5f), Color.Transparent), center, radius), radius, center)
        }
    }
}
