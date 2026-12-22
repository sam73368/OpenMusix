/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.plex

import android.content.Context
import android.os.SystemClock
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.constants.PauseListenHistoryKey
import moe.rukamori.archivetune.constants.PlexReportPlaysKey
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.utils.getAsync
import timber.log.Timber

enum class PlexPlayState(
    val wire: String,
) {
    PLAYING("playing"),
    PAUSED("paused"),
    STOPPED("stopped"),
}

/**
 * Tells the Plex server what is playing, like Plex's own apps do. The server decides from these
 * reports when a song counts as played; nothing else is sent, or the play would count twice.
 *
 * Reports are best effort: a server that can't be reached never affects playback.
 */
object PlexTimeline {
    private const val FAILURE_HOLD_MS = 60_000L

    private class Report(
        val context: Context,
        val mediaId: String,
        val state: PlexPlayState,
        val positionMs: Long,
        val durationMs: Long,
    )

    private val session = UUID.randomUUID().toString()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<Report>(capacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var heldUntil = 0L

    init {
        scope.launch {
            for (report in queue) send(report)
        }
    }

    fun report(
        context: Context,
        mediaId: String,
        state: PlexPlayState,
        positionMs: Long,
        durationMs: Long,
    ) {
        if (!mediaId.isPlexMediaId() || durationMs <= 0L) return
        queue.trySend(
            Report(context.applicationContext, mediaId, state, positionMs.coerceIn(0L, durationMs), durationMs),
        )
    }

    private suspend fun send(report: Report) {
        if (SystemClock.elapsedRealtime() < heldUntil) return
        try {
            val store = report.context.dataStore
            if (store.getAsync(PlexReportPlaysKey, true) == false || store.getAsync(PauseListenHistoryKey, false) == true) return
            PlexSession.reportTimelineBlocking(
                context = report.context,
                mediaId = report.mediaId,
                state = report.state.wire,
                positionMs = report.positionMs,
                durationMs = report.durationMs,
                session = session,
            )
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            heldUntil = SystemClock.elapsedRealtime() + FAILURE_HOLD_MS
            Timber.tag("PlexTimeline").w("Play not reported to Plex: %s", error.message)
        }
    }
}
