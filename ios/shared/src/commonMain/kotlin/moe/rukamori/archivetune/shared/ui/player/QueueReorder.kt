/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.player

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.ui.AppIcons

internal data class QueueRow(
    val key: String,
    val song: SongItem,
)

internal data class QueueMove(
    val from: Int,
    val to: Int,
)

internal fun queueRows(songs: List<SongItem>): List<QueueRow> {
    val seen = HashMap<String, Int>()
    return songs.map { song ->
        val copy = seen[song.id] ?: 0
        seen[song.id] = copy + 1
        QueueRow("${song.id}#$copy", song)
    }
}

internal fun queueMove(
    before: List<QueueRow>,
    shown: List<QueueRow>,
    key: String,
): QueueMove? {
    val from = before.indexOfFirst { it.key == key }
    val place = shown.indexOfFirst { it.key == key }
    if (from < 0 || place < 0) return null
    val rest = before.filter { it.key != key }
    val to = if (place == 0) 0 else rest.indexOfFirst { it.key == shown[place - 1].key } + 1
    return if (to == from || (place > 0 && to == 0)) null else QueueMove(from, to)
}

@Stable
internal class QueueReorderState(
    private val list: LazyListState,
    private val itemsAbove: Int,
) {
    var rows by mutableStateOf(emptyList<QueueRow>())
        private set
    var dragged by mutableStateOf<String?>(null)
        private set
    private var top by mutableFloatStateOf(0f)

    fun show(songs: List<SongItem>) {
        if (dragged == null) rows = queueRows(songs)
    }

    fun start(key: String) {
        val row = rowOf(key) ?: return
        top = row.offset.toFloat()
        dragged = key
    }

    fun drag(delta: Float) {
        if (dragged == null) return
        top += delta
        settle()
    }

    fun offsetOf(key: String): Float = if (key == dragged) rowOf(key)?.let { top - it.offset } ?: 0f else 0f

    fun finish(songs: List<SongItem>): QueueMove? {
        val key = dragged ?: return null
        dragged = null
        val move = queueMove(queueRows(songs), rows, key)
        if (move == null) rows = queueRows(songs)
        return move
    }

    suspend fun followEdges() {
        while (dragged != null) {
            withFrameNanos { }
            val height = dragged?.let(::rowOf)?.size ?: continue
            val layout = list.layoutInfo
            val above = layout.viewportStartOffset + height / 2 - top
            val below = top + height * 3 / 2 - layout.viewportEndOffset
            val step =
                when {
                    above > 0 -> -(above / EDGE_SLOWDOWN).coerceIn(1f, EDGE_MAX)
                    below > 0 -> (below / EDGE_SLOWDOWN).coerceIn(1f, EDGE_MAX)
                    else -> 0f
                }
            if (step != 0f && list.scrollBy(step) != 0f) settle()
        }
    }

    private fun settle() {
        val key = dragged ?: return
        val row = rowOf(key) ?: return
        val from = rows.indexOfFirst { it.key == key }
        if (from < 0 || row.index != from + itemsAbove) return
        val middle = top + row.size / 2
        val target = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key != key && middle >= it.offset && middle < it.offset + it.size } ?: return
        val to = target.index - itemsAbove
        if (to !in rows.indices || rows[to].key != target.key) return
        val first = list.firstVisibleItemIndex - itemsAbove
        if (from == first || to == first) list.requestScrollToItem(first + itemsAbove, list.firstVisibleItemScrollOffset)
        rows = rows.toMutableList().apply { add(to, removeAt(from)) }
    }

    private fun rowOf(key: String): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    private companion object {
        const val EDGE_SLOWDOWN = 8f
        const val EDGE_MAX = 24f
    }
}

@Composable
internal fun rememberQueueReorder(
    list: LazyListState,
    songs: List<SongItem>,
    itemsAbove: Int = 0,
): QueueReorderState {
    val state = remember(list) { QueueReorderState(list, itemsAbove).also { it.show(songs) } }
    LaunchedEffect(state, songs) { state.show(songs) }
    LaunchedEffect(state, state.dragged != null) { state.followEdges() }
    return state
}

@Composable
internal fun ReorderHandle(
    reorder: QueueReorderState,
    key: String,
    tint: Color,
    onDrop: () -> Unit,
) {
    val drop by rememberUpdatedState(onDrop)
    Box(
        Modifier.size(width = 44.dp, height = 56.dp).pointerInput(reorder, key) {
            detectVerticalDragGestures(
                onDragStart = { reorder.start(key) },
                onDragEnd = { drop() },
                onDragCancel = { drop() },
            ) { change, amount ->
                change.consume()
                reorder.drag(amount)
            }
        },
        contentAlignment = Alignment.Center,
    ) { Icon(AppIcons.DragHandle, contentDescription = "Déplacer", tint = tint, modifier = Modifier.size(24.dp)) }
}
