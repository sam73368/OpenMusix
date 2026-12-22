/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.cast

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import timber.log.Timber
import kotlin.math.max
import kotlin.math.min

internal data class CastQueuePlan(
    val window: List<MediaItem>,
    val currentIndex: Int,
    val before: List<MediaItem>,
    val after: List<MediaItem>,
) {
    val totalSize: Int get() = before.size + window.size + after.size

    companion object {
        const val PREVIOUS_ITEMS = 3
        const val NEXT_ITEMS = 15
        const val CHUNK_SIZE = 20

        fun linear(
            items: List<MediaItem>,
            currentIndex: Int,
        ): CastQueuePlan {
            if (items.isEmpty()) return CastQueuePlan(emptyList(), 0, emptyList(), emptyList())
            val current = currentIndex.coerceIn(items.indices)
            val start = max(0, current - PREVIOUS_ITEMS)
            val end = min(items.size, current + NEXT_ITEMS + 1)
            return CastQueuePlan(
                window = items.subList(start, end).toList(),
                currentIndex = current - start,
                before = items.subList(0, start).toList(),
                after = items.subList(end, items.size).toList(),
            )
        }

        fun inPlayOrder(
            source: Player,
            items: List<MediaItem>,
            currentIndex: Int,
        ): CastQueuePlan {
            val timeline = source.currentTimeline
            if (items.isEmpty() || !source.shuffleModeEnabled || timeline.windowCount != items.size) {
                return linear(items, currentIndex)
            }
            val current = currentIndex.coerceIn(items.indices)
            val previous = ArrayDeque<Int>()
            var index = timeline.getPreviousWindowIndex(current, Player.REPEAT_MODE_OFF, true)
            while (index != C.INDEX_UNSET && previous.size < items.size) {
                previous.addFirst(index)
                index = timeline.getPreviousWindowIndex(index, Player.REPEAT_MODE_OFF, true)
            }
            val upcoming = ArrayList<Int>()
            index = timeline.getNextWindowIndex(current, Player.REPEAT_MODE_OFF, true)
            while (index != C.INDEX_UNSET && upcoming.size < items.size) {
                upcoming += index
                index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
            }
            val ordered = (previous + current + upcoming).map(items::get)
            if (ordered.size != items.size) return linear(items, currentIndex)
            return linear(ordered, previous.size)
        }
    }
}

internal class CastQueueFeeder(
    private val isRemoteActive: () -> Boolean,
) {
    private companion object {
        const val TICK_MS = 1_000L
        const val LOAD_TIMEOUT_MS = 12_000L
        const val MAX_LOAD_RETRIES = 2
        const val MAX_STALLED_TICKS = 30
    }

    private class Insert(
        val index: Int?,
        val items: List<MediaItem>,
    )

    private val handler = Handler(Looper.getMainLooper())
    private val inserts = ArrayDeque<Insert>()
    private val prepends = ArrayDeque<List<MediaItem>>()
    private var remote: Player? = null
    private var reload: (() -> Unit)? = null
    private var expectedCount = 0
    private var windowConfirmed = false
    private var loadStartedAt = 0L
    private var retriesLeft = 0
    private var stalledTicks = 0

    private val tick = Runnable { onTick() }

    val isFeeding: Boolean get() = remote != null

    fun start(
        remotePlayer: Player,
        plan: CastQueuePlan,
        reloadWindow: () -> Unit,
    ) {
        cancel()
        remote = remotePlayer
        reload = reloadWindow
        expectedCount = plan.window.size
        windowConfirmed = false
        loadStartedAt = SystemClock.elapsedRealtime()
        retriesLeft = MAX_LOAD_RETRIES
        stalledTicks = 0
        plan.after.chunked(CastQueuePlan.CHUNK_SIZE).forEach { inserts.addLast(Insert(null, it)) }
        plan.before.chunked(CastQueuePlan.CHUNK_SIZE).asReversed().forEach { prepends.addLast(it) }
        Timber.tag("Cast").i(
            "Loading %d of %d songs on the receiver first (current=%d), %d more queued",
            plan.window.size,
            plan.totalSize,
            plan.currentIndex,
            plan.before.size + plan.after.size,
        )
        handler.postDelayed(tick, TICK_MS)
    }

    fun startAppending(
        remotePlayer: Player,
        countAfterFirstChunk: Int,
        index: Int?,
        rest: List<MediaItem>,
    ) {
        cancel()
        remote = remotePlayer
        reload = null
        expectedCount = countAfterFirstChunk
        windowConfirmed = true
        loadStartedAt = SystemClock.elapsedRealtime()
        retriesLeft = 0
        stalledTicks = 0
        enqueue(index, rest)
        Timber.tag("Cast").i("Adding %d more songs to the receiver queue in the background", rest.size)
        handler.postDelayed(tick, TICK_MS)
    }

    fun enqueue(
        index: Int?,
        items: List<MediaItem>,
    ) {
        if (remote == null || items.isEmpty()) return
        var insertAt = index
        items.chunked(CastQueuePlan.CHUNK_SIZE).forEach { chunk ->
            inserts.addLast(Insert(insertAt, chunk))
            insertAt = insertAt?.plus(chunk.size)
        }
    }

    fun drainBacklog(): Pair<List<MediaItem>, List<MediaItem>> {
        val before = prepends.toList().asReversed().flatten()
        val after = inserts.flatMap { it.items }
        cancel()
        return before to after
    }

    fun cancel() {
        handler.removeCallbacks(tick)
        inserts.clear()
        prepends.clear()
        remote = null
        reload = null
    }

    private fun onTick() {
        val player = remote ?: return
        if (!isRemoteActive()) {
            Timber.tag("Cast").i("Receiver queue feeding stopped: session no longer active")
            cancel()
            return
        }
        val count = player.mediaItemCount
        if (!windowConfirmed) {
            if (count >= expectedCount && player.playbackState != Player.STATE_IDLE) {
                windowConfirmed = true
                Timber.tag("Cast").i(
                    "Receiver loaded the queue in %d ms (state=%d)",
                    SystemClock.elapsedRealtime() - loadStartedAt,
                    player.playbackState,
                )
            } else if (SystemClock.elapsedRealtime() - loadStartedAt > LOAD_TIMEOUT_MS) {
                if (retriesLeft > 0 && (count == 0 || player.playWhenReady)) {
                    retriesLeft--
                    Timber.tag("Cast").w(
                        "Receiver did not start (items=%d state=%d), sending the queue again",
                        count,
                        player.playbackState,
                    )
                    loadStartedAt = SystemClock.elapsedRealtime()
                    reload?.invoke()
                } else {
                    Timber.tag("Cast").w(
                        "Receiver still idle after retries (items=%d state=%d)",
                        count,
                        player.playbackState,
                    )
                    windowConfirmed = count >= expectedCount
                    if (!windowConfirmed) {
                        cancel()
                        return
                    }
                }
            }
            schedule()
            return
        }
        if (count < expectedCount) {
            stalledTicks++
            if (stalledTicks > MAX_STALLED_TICKS) {
                Timber.tag("Cast").w("Receiver queue feeding stopped: queue changed (items=%d expected=%d)", count, expectedCount)
                cancel()
                return
            }
            schedule()
            return
        }
        stalledTicks = 0
        val insert = inserts.removeFirstOrNull()
        if (insert != null) {
            val index = insert.index
            if (index == null) {
                player.addMediaItems(insert.items)
            } else {
                player.addMediaItems(index.coerceIn(0, count), insert.items)
            }
            expectedCount = count + insert.items.size
            schedule()
            return
        }
        val prepend = prepends.removeFirstOrNull()
        if (prepend != null) {
            player.addMediaItems(0, prepend)
            expectedCount = count + prepend.size
            schedule()
            return
        }
        Timber.tag("Cast").i("Receiver queue complete (%d songs)", count)
        cancel()
    }

    private fun schedule() {
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, TICK_MS)
    }
}

internal class CastQueueForwardingPlayer(
    castPlayer: Player,
    private val isRemoteActive: () -> Boolean,
    private val feeder: CastQueueFeeder,
) : ForwardingPlayer(castPlayer) {
    private fun windowed(
        items: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): Boolean {
        if (!isRemoteActive() || items.isEmpty()) {
            feeder.cancel()
            return false
        }
        val plan = CastQueuePlan.linear(items, if (startIndex == C.INDEX_UNSET) currentMediaItemIndex else startIndex)
        val load = { wrappedPlayer.setMediaItems(plan.window, plan.currentIndex, startPositionMs) }
        CastQueueItems.expect(plan.window)
        load()
        feeder.start(wrappedPlayer, plan, load)
        return true
    }

    override fun setMediaItems(mediaItems: List<MediaItem>) {
        if (!windowed(mediaItems, 0, C.TIME_UNSET)) super.setMediaItems(mediaItems)
    }

    override fun setMediaItems(
        mediaItems: List<MediaItem>,
        resetPosition: Boolean,
    ) {
        val startIndex = if (resetPosition) 0 else currentMediaItemIndex
        val startPosition = if (resetPosition) C.TIME_UNSET else currentPosition
        if (!windowed(mediaItems, startIndex, startPosition)) super.setMediaItems(mediaItems, resetPosition)
    }

    override fun setMediaItems(
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ) {
        if (!windowed(mediaItems, startIndex, startPositionMs)) super.setMediaItems(mediaItems, startIndex, startPositionMs)
    }

    override fun setMediaItem(mediaItem: MediaItem) {
        if (!windowed(listOf(mediaItem), 0, C.TIME_UNSET)) super.setMediaItem(mediaItem)
    }

    override fun setMediaItem(
        mediaItem: MediaItem,
        resetPosition: Boolean,
    ) {
        val startPosition = if (resetPosition) C.TIME_UNSET else currentPosition
        if (!windowed(listOf(mediaItem), 0, startPosition)) super.setMediaItem(mediaItem, resetPosition)
    }

    override fun setMediaItem(
        mediaItem: MediaItem,
        startPositionMs: Long,
    ) {
        if (!windowed(listOf(mediaItem), 0, startPositionMs)) super.setMediaItem(mediaItem, startPositionMs)
    }

    override fun addMediaItem(mediaItem: MediaItem) = addMediaItems(listOf(mediaItem))

    override fun addMediaItem(
        index: Int,
        mediaItem: MediaItem,
    ) = addMediaItems(index, listOf(mediaItem))

    override fun addMediaItems(mediaItems: List<MediaItem>) {
        if (!isRemoteActive()) {
            super.addMediaItems(mediaItems)
            return
        }
        if (mediaItems.isEmpty()) return
        if (feeder.isFeeding) {
            feeder.enqueue(null, mediaItems)
            return
        }
        if (mediaItemCount == 0) {
            Timber.tag("Cast").i("Receiver queue is empty, loading %d added songs", mediaItems.size)
            windowed(mediaItems, 0, C.TIME_UNSET)
            return
        }
        val countBefore = mediaItemCount
        val first = mediaItems.take(CastQueuePlan.CHUNK_SIZE)
        super.addMediaItems(first)
        startAppending(null, mediaItems.drop(first.size), countBefore + first.size)
    }

    override fun addMediaItems(
        index: Int,
        mediaItems: List<MediaItem>,
    ) {
        if (!isRemoteActive()) {
            super.addMediaItems(index, mediaItems)
            return
        }
        if (mediaItems.isEmpty()) return
        if (feeder.isFeeding) {
            feeder.enqueue(index, mediaItems)
            return
        }
        if (mediaItemCount == 0) {
            Timber.tag("Cast").i("Receiver queue is empty, loading %d added songs", mediaItems.size)
            windowed(mediaItems, 0, C.TIME_UNSET)
            return
        }
        val countBefore = mediaItemCount
        val first = mediaItems.take(CastQueuePlan.CHUNK_SIZE)
        super.addMediaItems(index, first)
        startAppending(index + first.size, mediaItems.drop(first.size), countBefore + first.size)
    }

    private fun startAppending(
        index: Int?,
        rest: List<MediaItem>,
        expectedCount: Int,
    ) {
        feeder.startAppending(wrappedPlayer, expectedCount, index, rest)
    }
}
