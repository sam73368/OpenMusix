/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.moveSongPlaylist

object PlaylistOrder {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val oneAtATime = Mutex()

    var send: suspend (playlistId: String, song: String, before: String?) -> Result<Unit> = { playlistId, song, before ->
        YouTube.moveSongPlaylist(playlistId, song, before)
    }

    fun canMove(songs: List<SongItem>): Boolean = songs.size > 1 && songs.all { !it.setVideoId.isNullOrBlank() }

    fun move(
        playlistId: String,
        songs: List<SongItem>,
        from: Int,
        to: Int,
        onFailure: () -> Unit,
    ): List<SongItem> {
        if (from !in songs.indices || to !in songs.indices || from == to) return songs
        val moved = songs[from]
        val next = songs.toMutableList().apply { add(to, removeAt(from)) }
        val entry = moved.setVideoId ?: return songs
        scope.launch {
            oneAtATime.withLock {
                send(playlistId, entry, next.getOrNull(to + 1)?.setVideoId).onFailure { error ->
                    if (error is CancellationException) throw error
                    onFailure()
                }
            }
        }
        return next
    }
}
