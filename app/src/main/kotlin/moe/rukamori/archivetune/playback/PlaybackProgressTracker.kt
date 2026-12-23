/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.extensions.metadata
import moe.rukamori.archivetune.plex.PlexPlayState
import moe.rukamori.archivetune.plex.PlexTimeline
import moe.rukamori.archivetune.plex.isPlexMediaId
import moe.rukamori.archivetune.podcast.PodcastEpisodeRef
import moe.rukamori.archivetune.podcast.PodcastProgress
import moe.rukamori.archivetune.podcast.PodcastRecents
import moe.rukamori.archivetune.podcast.podcastShowKey
import moe.rukamori.archivetune.podcast.toEpisodeRef

/**
 * Follows the position of what plays, for the two things that need it: remembering where a podcast
 * episode was left, and reporting Plex songs to their server. Other songs cost nothing here.
 *
 * Every call comes from the player's thread.
 */
class PlaybackProgressTracker(
    private val context: Context,
    private val player: () -> Player,
) {
    private class Tracked(
        val mediaId: String,
        val isPodcast: Boolean,
        metadataDurationMs: Long,
        /** What the podcast page needs to offer the episode again. */
        val episode: PodcastEpisodeRef?,
    ) {
        var positionMs = 0L
        var durationMs = metadataDurationMs
        var started = false
    }

    private var tracked: Tracked? = null
    private var ticker: Job? = null

    private val _podcastShow = MutableStateFlow<String?>(null)

    /** Key of the show being played, null for anything but a podcast. */
    val podcastShow: StateFlow<String?> = _podcastShow.asStateFlow()

    /** The position the item had when the player left it. */
    fun onDiscontinuity(
        oldPosition: Player.PositionInfo,
        reason: Int,
    ) {
        val current = tracked ?: return
        if (oldPosition.mediaItem?.mediaId != current.mediaId) return
        if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION ||
            reason == Player.DISCONTINUITY_REASON_REMOVE
        ) {
            current.positionMs = oldPosition.positionMs
        }
    }

    fun onTransition(
        item: MediaItem?,
        reason: Int,
        scope: CoroutineScope,
    ) {
        // AUTO also covers the crossfade, which leaves a song a few seconds before its end.
        finish(
            playedToEnd =
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT,
        )
        val metadata = item?.metadata
        _podcastShow.value = metadata?.podcastShowKey()
        if (item == null) return
        val isPodcast = metadata?.isPodcast == true
        if (!isPodcast && !item.mediaId.isPlexMediaId()) return
        tracked =
            Tracked(
                mediaId = item.mediaId,
                isPodcast = isPodcast,
                metadataDurationMs = (metadata?.duration ?: 0).coerceAtLeast(0) * 1000L,
                episode = metadata?.takeIf { isPodcast }?.toEpisodeRef(),
            )
        if (isPodcast && reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
            scope.launch {
                val resumeMs = PodcastProgress.resumeMs(context, item.mediaId)
                val active = player()
                // A queue restored at its own position keeps it.
                if (resumeMs > 0L && active.currentMediaItem?.mediaId == item.mediaId &&
                    active.currentPosition < START_WINDOW_MS
                ) {
                    active.seekTo(resumeMs)
                }
            }
        }
        if (player().isPlaying) onIsPlayingChanged(true, scope)
    }

    fun onIsPlayingChanged(
        isPlaying: Boolean,
        scope: CoroutineScope,
    ) {
        ticker?.cancel()
        ticker = null
        val current = tracked ?: return
        if (isPlaying) {
            if (!current.started) current.episode?.let { PodcastRecents.record(context, it) }
            current.started = true
            ticker =
                scope.launch {
                    while (true) {
                        capture(current)
                        report(current, PlexPlayState.PLAYING)
                        if (current.isPodcast) savePodcast(current, flush = false)
                        delay(TICK_MS)
                    }
                }
        } else if (current.started) {
            capture(current)
            if (current.isPodcast) savePodcast(current, flush = true)
            val active = player()
            when {
                active.playbackState == Player.STATE_ENDED -> {
                    report(current, PlexPlayState.STOPPED)
                    current.started = false
                }
                !active.playWhenReady -> report(current, PlexPlayState.PAUSED)
                // Otherwise the player only waits for data.
            }
        }
    }

    /** The item is left for good: next song, queue replaced, or service stopped. */
    private fun finish(playedToEnd: Boolean) {
        ticker?.cancel()
        ticker = null
        val current = tracked ?: return
        tracked = null
        if (!current.started) return
        if (playedToEnd && current.durationMs > 0L) current.positionMs = current.durationMs
        report(current, PlexPlayState.STOPPED)
        if (current.isPodcast) savePodcast(current, flush = true)
    }

    /** Called before the player is released: keeps the last known position. */
    fun release() {
        tracked?.let { runCatching { capture(it) } }
        finish(playedToEnd = false)
    }

    private fun capture(current: Tracked) {
        val active = player()
        if (active.currentMediaItem?.mediaId != current.mediaId) return
        current.positionMs = active.currentPosition
        active.duration.takeIf { it != C.TIME_UNSET && it > 0L }?.let { current.durationMs = it }
    }

    private fun report(
        current: Tracked,
        state: PlexPlayState,
    ) {
        if (current.mediaId.isPlexMediaId()) {
            PlexTimeline.report(context, current.mediaId, state, current.positionMs, current.durationMs)
        }
    }

    private fun savePodcast(
        current: Tracked,
        flush: Boolean,
    ) = PodcastProgress.record(context, current.mediaId, current.positionMs, current.durationMs, flush)

    private companion object {
        const val TICK_MS = 10_000L
        const val START_WINDOW_MS = 3_000L
    }
}
