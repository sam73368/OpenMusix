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

class SafeLruCacheEvictor(
    private val maxBytes: Long,
) : CacheEvictor {
    private val spans =
        TreeSet<CacheSpan> { first, second ->
            val byTouch = first.lastTouchTimestamp.compareTo(second.lastTouchTimestamp)
            if (byTouch != 0) byTouch else first.compareTo(second)
        }
    private var currentSize = 0L

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() = Unit

    override fun onStartFile(
        cache: Cache,
        key: String,
        position: Long,
        length: Long,
    ) {
        if (length != C.LENGTH_UNSET.toLong()) evict(cache, length)
    }

    override fun onSpanAdded(
        cache: Cache,
        span: CacheSpan,
    ) {
        if (spans.add(span)) currentSize += span.length
        evict(cache, 0L)
    }

    override fun onSpanRemoved(
        cache: Cache,
        span: CacheSpan,
    ) {
        forget(span)
    }

    override fun onSpanTouched(
        cache: Cache,
        oldSpan: CacheSpan,
        newSpan: CacheSpan,
    ) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    private fun forget(span: CacheSpan) {
        if (spans.remove(span)) currentSize = (currentSize - span.length).coerceAtLeast(0L)
    }

    private fun evict(
        cache: Cache,
        requiredSpace: Long,
    ) {
        while (currentSize + requiredSpace > maxBytes && spans.isNotEmpty()) {
            val oldest = spans.first()
            runCatching { cache.removeSpan(oldest) }
            forget(oldest)
        }
    }
}
