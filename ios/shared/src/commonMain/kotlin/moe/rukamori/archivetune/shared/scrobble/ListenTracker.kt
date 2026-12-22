/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.scrobble

import kotlinx.serialization.Serializable
import moe.rukamori.archivetune.innertube.models.SongItem

interface ListenListener {
    fun onNowPlaying(song: SongItem)

    fun onScrobble(
        song: SongItem,
        startedAtSec: Long,
    )

    fun onListenEnded(
        song: SongItem,
        startedAtMs: Long,
        listenedMs: Long,
    )
}

@Serializable
data class ScrobbleTiming(
    val percent: Int = 50,
    val maxSeconds: Int = 180,
    val minSongSeconds: Int = 30,
)

class ListenTracker(
    private val listener: ListenListener,
    private val timing: () -> ScrobbleTiming = { ScrobbleTiming() },
) {
    private var song: SongItem? = null
    private var key: String? = null
    private var startedAtMs = 0L
    private var listenedMs = 0L
    private var lastTickMs: Long? = null
    private var nowPlayingSent = false
    private var scrobbled = false

    fun tick(
        current: SongItem?,
        sessionKey: String?,
        playing: Boolean,
        nowMs: Long,
    ) {
        if (sessionKey != key) {
            finish()
            song = current
            key = sessionKey
            startedAtMs = nowMs
            listenedMs = 0L
            lastTickMs = null
            nowPlayingSent = false
            scrobbled = false
        }
        val active = song ?: return
        if (!playing) {
            lastTickMs = null
            return
        }
        lastTickMs?.let { last -> listenedMs += (nowMs - last).coerceIn(0L, MAX_TICK_GAP_MS) }
        lastTickMs = nowMs
        if (!nowPlayingSent) {
            nowPlayingSent = true
            listener.onNowPlaying(active)
        }
        val threshold = scrobbleThresholdMs(active.duration, timing())
        if (!scrobbled && threshold != null && listenedMs >= threshold) {
            scrobbled = true
            listener.onScrobble(active, startedAtMs / 1000)
        }
    }

    fun finish() {
        val active = song ?: return
        if (listenedMs > 0) listener.onListenEnded(active, startedAtMs, listenedMs)
        song = null
        key = null
        listenedMs = 0L
    }

    companion object {
        const val MAX_TICK_GAP_MS = 5_000L

        fun scrobbleThresholdMs(
            durationSec: Int?,
            timing: ScrobbleTiming = ScrobbleTiming(),
        ): Long? {
            val longest = timing.maxSeconds * 1000L
            if (durationSec == null || durationSec <= 0) return longest
            if (durationSec < timing.minSongSeconds) return null
            return minOf(durationSec * 10L * timing.percent, longest)
        }
    }
}
