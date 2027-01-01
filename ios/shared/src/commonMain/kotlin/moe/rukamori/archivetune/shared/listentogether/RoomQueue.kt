/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.listentogether

import moe.rukamori.archivetune.shared.catalog.SongVersions
import kotlin.math.abs

/** The queue of the room holds a song once: picking a song it already has goes to it instead of adding it again. */
object RoomQueue {
    private const val SAME_LENGTH_MS = 5_000L

    /** Where [track] is in [queue], the closest to [current] first, or -1. Another edition of the same recording counts. */
    fun find(
        queue: List<TrackInfo>,
        track: TrackInfo,
        current: Int,
    ): Int {
        val sameId = queue.indices.filter { queue[it].id == track.id }
        val matches =
            sameId.ifEmpty {
                val key = keyOf(track) ?: return -1
                queue.indices.filter { abs(queue[it].duration - track.duration) <= SAME_LENGTH_MS && keyOf(queue[it]) == key }
            }
        return matches.firstOrNull { it >= current } ?: matches.lastOrNull() ?: -1
    }

    private fun keyOf(track: TrackInfo): String? = SongVersions.groupKeyOf(track.title, track.artist.substringBefore(", "))
}
