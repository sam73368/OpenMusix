/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.settings.SliderLook
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun PlaybackSlider(
    look: SliderLook,
    fraction: Float,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val value = fraction.coerceIn(0f, 1f)
    if (look == SliderLook.STANDARD) {
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onFinished,
            colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color, inactiveTrackColor = color.copy(alpha = 0.24f)),
            modifier = modifier,
        )
        return
    }
    val change by rememberUpdatedState(onChange)
    val finish by rememberUpdatedState(onFinished)
    val waves = look == SliderLook.WAVY || look == SliderLook.CIRCULAR
    val amplitude by animateFloatAsState(if (waves && isPlaying) 1f else 0f)
    val motion =
        if (waves && isPlaying) {
            rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(1_600, easing = LinearEasing), RepeatMode.Restart))
        } else {
            null
        }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .progressSemantics(value)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    change((down.position.x / size.width).coerceIn(0f, 1f))
                    horizontalDrag(down.id) { pointer ->
                        pointer.consume()
                        change((pointer.position.x / size.width).coerceIn(0f, 1f))
                    }
                    finish()
                }
            },
    ) {
        val stroke =
            when (look) {
                SliderLook.THICK -> 12.dp.toPx()
                SliderLook.SIMPLE -> 3.dp.toPx()
                else -> 5.dp.toPx()
            }
        val left = stroke / 2
        val right = size.width - stroke / 2
        val middle = size.height / 2
        val at = left + (right - left) * value
        drawLine(color.copy(alpha = 0.24f), Offset(if (waves) at else left, middle), Offset(right, middle), stroke, StrokeCap.Round)
        if (waves) {
            val phase = motion?.value ?: 0f
            val length = 32.dp.toPx()
            val height = 4.dp.toPx() * amplitude
            val path = Path()
            var x = left
            path.moveTo(x, middle + height * sin((x / length - phase) * 2 * PI).toFloat())
            while (x < at) {
                x = minOf(x + 3f, at)
                path.lineTo(x, middle + height * sin((x / length - phase) * 2 * PI).toFloat())
            }
            drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round))
            if (look == SliderLook.CIRCULAR) {
                drawCircle(color, 9.dp.toPx(), Offset(at, middle))
            } else {
                drawLine(color, Offset(at, middle - 10.dp.toPx()), Offset(at, middle + 10.dp.toPx()), stroke, StrokeCap.Round)
            }
        } else {
            drawLine(color, Offset(left, middle), Offset(at, middle), stroke, StrokeCap.Round)
        }
    }
}
