/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.di

import androidx.media3.common.C
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import java.util.TreeSet

/**
 * Least-recently-used evictor that always terminates.
 *
 * media3's LeastRecentlyUsedCacheEvictor loops `while (tooBig) cache.removeSpan(oldest)` and relies on the
 * cache calling back onSpanRemoved. When the cache no longer knows that span (its index and the evictor
 * disagree), SimpleCache.removeSpan returns silently, the span stays first in the set and the loop spins
 * forever while holding the cache lock. Field logs showed a loader thread stuck there for 12 minutes,
 * which froze every song-cache read and write. Here the span is dropped from the set either way.
 */
internal class SafeLruCacheEvictor(
    private val maxBytes: Long,
) : CacheEvictor {
    private val leastRecentlyUsed = TreeSet<CacheSpan>(::compareSpans)
    private var currentSize = 0L

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() = Unit

    override fun onStartFile(
        cache: Cache,
        key: String,
        position: Long,
        length: Long,
    ) {
        if (length != C.LENGTH_UNSET.toLong()) evictCache(cache, length)
    }

    override fun onSpanAdded(
        cache: Cache,
        span: CacheSpan,
    ) {
        if (leastRecentlyUsed.add(span)) currentSize += span.length
        evictCache(cache, 0L)
    }

    override fun onSpanRemoved(
        cache: Cache,
        span: CacheSpan,
    ) {
        if (leastRecentlyUsed.remove(span)) currentSize -= span.length
    }

    override fun onSpanTouched(
        cache: Cache,
        oldSpan: CacheSpan,
        newSpan: CacheSpan,
    ) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    private fun evictCache(
        cache: Cache,
        requiredSpace: Long,
    ) {
        while (currentSize + requiredSpace > maxBytes && leastRecentlyUsed.isNotEmpty()) {
            val oldest = leastRecentlyUsed.first()
            runCatching { cache.removeSpan(oldest) }
            // Normally removeSpan already called onSpanRemoved; if it did not, forget the span ourselves.
            if (leastRecentlyUsed.remove(oldest)) currentSize -= oldest.length
        }
    }

    private companion object {
        fun compareSpans(
            lhs: CacheSpan,
            rhs: CacheSpan,
        ): Int =
            if (lhs.lastTouchTimestamp == rhs.lastTouchTimestamp) {
                lhs.compareTo(rhs)
            } else if (lhs.lastTouchTimestamp < rhs.lastTouchTimestamp) {
                -1
            } else {
                1
            }
    }
}
