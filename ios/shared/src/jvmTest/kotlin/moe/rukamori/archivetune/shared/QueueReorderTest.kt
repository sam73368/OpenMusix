/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.ui.player.QueueMove
import moe.rukamori.archivetune.shared.ui.player.queueMove
import moe.rukamori.archivetune.shared.ui.player.queueRows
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
}
