/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.ui.player.QueueMove
import moe.rukamori.archivetune.shared.ui.player.ReorderHandle
import moe.rukamori.archivetune.shared.ui.player.queueMove
import moe.rukamori.archivetune.shared.ui.player.queueRows
import moe.rukamori.archivetune.shared.ui.player.rememberQueueReorder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QueueReorderTest {
    private fun songs(vararg ids: String) = ids.map { SongItem(id = it, title = it, artists = listOf(Artist("Artiste", null)), thumbnail = "") }

    @Test
    fun repeatedSongsHaveTheirOwnKeys() {
        assertEquals(listOf("a#0", "b#0", "a#1"), queueRows(songs("a", "b", "a")).map { it.key })
    }

    @Test
    fun aDropFollowsTheSongAbove() {
        val before = queueRows(songs("a", "b", "c", "d"))
        assertEquals(QueueMove(3, 0), queueMove(before, queueRows(songs("d", "a", "b", "c")), "d#0"))
        assertEquals(QueueMove(0, 2), queueMove(before, queueRows(songs("b", "c", "a", "d")), "a#0"))
        assertNull(queueMove(before, before, "b#0"))
    }

    @Test
    fun songsAddedDuringTheDragStayAtTheEnd() {
        val before = queueRows(songs("a", "b", "c", "d", "e"))
        assertEquals(QueueMove(0, 2), queueMove(before, queueRows(songs("b", "c", "a")), "a#0"))
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun aDragWorksUnderOtherItems() =
        runComposeUiTest {
            val songs = songs("a", "b", "c", "d")
            var move: QueueMove? = null
            mainClock.autoAdvance = false
            setContent {
                val list = rememberLazyListState()
                val reorder = rememberQueueReorder(list, songs, itemsAbove = 2)
                LazyColumn(state = list) {
                    item { Box(Modifier.height(80.dp)) }
                    item { Box(Modifier.height(40.dp)) }
                    itemsIndexed(reorder.rows, key = { _, row -> row.key }) { _, row ->
                        ReorderHandle(reorder, row.key, Color.White) { move = reorder.finish(songs) }
                    }
                }
            }
            mainClock.advanceTimeByFrame()
            val handle = onAllNodesWithContentDescription("Déplacer", useUnmergedTree = true)[0]
            handle.performTouchInput { down(center) }
            repeat(10) {
                handle.performTouchInput { moveBy(Offset(0f, 14f)) }
                mainClock.advanceTimeByFrame()
            }
            onAllNodesWithContentDescription("Déplacer", useUnmergedTree = true)[0].performTouchInput { up() }
            mainClock.advanceTimeByFrame()
            assertEquals(QueueMove(0, 2), move)
        }
}
