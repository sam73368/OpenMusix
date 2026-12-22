/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.plex

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.shared.player.PlayState
import kotlin.time.Clock

/**
 * Tells the Plex server what is playing, like Plex's own apps do. The server decides from these
 * reports when a song counts as played; nothing else is sent, or the play would count twice.
 *
 * Reports are best effort: a server that can't be reached never affects playback.
 */
class PlexTimeline(
    private val plex: PlexStore,
    scope: CoroutineScope,
) {
    private class Report(
        val songId: String,
        val state: PlayState,
        val positionMs: Long,
        val durationMs: Long,
    )

    private val session = PlexLowData.newSession()
    private val queue = Channel<Report>(capacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var heldUntil = 0L

    init {
        scope.launch {
            for (report in queue) send(report)
        }
    }

    fun report(
        songId: String,
        state: PlayState,
        positionMs: Long,
        durationMs: Long,
    ) {
        if (!songId.isPlexId() || durationMs <= 0L) return
        queue.trySend(Report(songId, state, positionMs.coerceIn(0L, durationMs), durationMs))
    }

    private suspend fun send(report: Report) {
        val server = plex.server ?: return
        if (now() < heldUntil) return
        try {
            plex.api.timeline(
                server = server,
                ratingKey = report.songId.removePrefix(PLEX_ID_PREFIX),
                state = report.state.name.lowercase(),
                positionMs = report.positionMs,
                durationMs = report.durationMs,
                session = session,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            heldUntil = now() + FAILURE_HOLD_MS
        }
    }

    private fun now(): Long = Clock.System.now().toEpochMilliseconds()

    private companion object {
        const val FAILURE_HOLD_MS = 60_000L
    }
}
