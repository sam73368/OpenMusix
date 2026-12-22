/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.player

import moe.rukamori.archivetune.innertube.models.SongItem

/** What the player asks about podcasts: where an episode was left, and how fast its show plays. */
interface PodcastMemory {
    fun resumeMs(song: SongItem): Long

    /** Null when no speed was chosen for the show: it follows the app's own speed. */
    fun speed(song: SongItem): Float?

    fun onSpeedChosen(
        song: SongItem,
        speed: Float,
    )
}

enum class PlayState {
    PLAYING,
    PAUSED,
    STOPPED,
}

/**
 * Follows what plays, for the two things that need it: remembering where a podcast episode was
 * left, and reporting Plex songs to their server. [tick] is called about every second.
 */
class PlaybackProgressTracker(
    private val follows: (SongItem) -> Boolean,
    private val onProgress: (song: SongItem, state: PlayState, positionMs: Long, durationMs: Long) -> Unit,
) {
    private var song: SongItem? = null
    private var key: String? = null
    private var positionMs = 0L
    private var durationMs = 0L
    private var heardMs = 0L
    private var lastTickMs: Long? = null
    private var reportedAtMs = 0L
    private var state = PlayState.STOPPED

    fun tick(
        current: SongItem?,
        sessionKey: String?,
        playing: Boolean,
        buffering: Boolean,
        position: Long,
        duration: Long,
        nowMs: Long,
    ) {
        if (sessionKey != key) {
            if (state != PlayState.STOPPED) report(PlayState.STOPPED, nowMs)
            song = current?.takeIf(follows)
            key = sessionKey
            positionMs = 0L
            durationMs = (current?.duration ?: 0) * 1000L
            heardMs = 0L
            lastTickMs = null
            state = PlayState.STOPPED
        }
        if (song == null) return
        if (duration > 0L) durationMs = duration
        if (playing) {
            lastTickMs?.let { last -> heardMs += (nowMs - last).coerceIn(0L, MAX_TICK_GAP_MS) }
            lastTickMs = nowMs
            positionMs = position
            // The first seconds may still show the position from before a resume.
            if (heardMs < SETTLE_MS) return
            if (state != PlayState.PLAYING || nowMs - reportedAtMs >= REPORT_MS) report(PlayState.PLAYING, nowMs)
            return
        }
        lastTickMs = null
        // Waiting for data is not a pause.
        if (buffering || state != PlayState.PLAYING) return
        positionMs = position
        val ended = durationMs > 0L && durationMs - position <= END_WINDOW_MS
        report(if (ended) PlayState.STOPPED else PlayState.PAUSED, nowMs)
    }

    private fun report(
        next: PlayState,
        nowMs: Long,
    ) {
        state = next
        reportedAtMs = nowMs
        song?.let { onProgress(it, next, positionMs, durationMs) }
    }

    private companion object {
        const val REPORT_MS = 10_000L
        const val SETTLE_MS = 3_000L
        const val MAX_TICK_GAP_MS = 5_000L
        const val END_WINDOW_MS = 2_000L
    }
}
