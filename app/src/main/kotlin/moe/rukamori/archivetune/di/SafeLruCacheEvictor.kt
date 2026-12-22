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
    private val nowMs: () -> Long = System::currentTimeMillis,
    // Current limit for the given cache size, for caches that give space back when the volume fills up.
    private val dynamicLimitBytes: ((cacheBytes: Long) -> Long)? = null,
) : CacheEvictor {
    private val leastRecentlyUsed = TreeSet<CacheSpan>(::compareSpans)
    private var currentSize = 0L
    private var initialized = false
    private var limitBytes = maxBytes
    private var limitCheckedAtMs = Long.MIN_VALUE

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() {
        initialized = true
    }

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
        val limit = currentLimitBytes()
        while (currentSize > limit - requiredSpace && leastRecentlyUsed.isNotEmpty()) {
            val oldest = leastRecentlyUsed.first()
            runCatching { cache.removeSpan(oldest) }
            // Normally removeSpan already called onSpanRemoved; if it did not, forget the span ourselves.
            if (leastRecentlyUsed.remove(oldest)) currentSize -= oldest.length
        }
    }

    private fun currentLimitBytes(): Long {
        // While the index loads, currentSize misses the spans not read yet: the volume would look fuller than it is.
        if (dynamicLimitBytes == null || !initialized) return maxBytes
        val now = nowMs()
        if (limitCheckedAtMs == Long.MIN_VALUE || now - limitCheckedAtMs !in 0 until LIMIT_REFRESH_MS) {
            limitCheckedAtMs = now
            limitBytes = minOf(maxBytes, dynamicLimitBytes.invoke(currentSize))
        }
        return limitBytes
    }

    private companion object {
        const val LIMIT_REFRESH_MS = 30_000L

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
