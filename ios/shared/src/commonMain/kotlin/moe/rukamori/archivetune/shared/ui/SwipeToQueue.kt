/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.player.PlayerController
import kotlin.math.abs
import kotlin.math.roundToInt

val LocalSwipePlayer = staticCompositionLocalOf<PlayerController?> { null }

@Composable
internal fun SwipeToQueue(
    song: SongItem,
    content: @Composable () -> Unit,
) {
    val player = LocalSwipePlayer.current
    if (player == null) {
        content()
        return
    }
    val limit = with(LocalDensity.current) { 120.dp.toPx() }
    val threshold = limit * 0.6f
    var offset by remember(song.id) { mutableFloatStateOf(0f) }
    val drag = rememberDraggableState { delta -> offset = (offset + delta).coerceIn(-limit, limit) }
    Box(
        Modifier.draggable(
            state = drag,
            orientation = Orientation.Horizontal,
            onDragStopped = {
                if (offset >= threshold) player.playNext(song)
                if (offset <= -threshold) player.addToQueue(listOf(song))
                animate(offset, 0f) { value, _ -> offset = value }
            },
        ),
    ) {
        if (offset != 0f) {
            Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.secondaryContainer)) {
                Text(
                    if (offset > 0) "Lire ensuite" else "Ajouter à la file",
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = if (abs(offset) >= threshold) 1f else 0.5f),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.align(if (offset > 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 12.dp),
                )
            }
        }
        Box(
            Modifier
                .offset { IntOffset(offset.roundToInt(), 0) }
                .then(if (offset != 0f) Modifier.background(MaterialTheme.colorScheme.background) else Modifier),
        ) { content() }
    }
}
