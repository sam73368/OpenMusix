/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.di

import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test

class SafeLruCacheEvictorTest {
    @Test(timeout = 5_000)
    fun evictionEndsWhenTheCacheNeverReportsTheRemoval() {
        val removed = mutableListOf<String>()
        val cache = fakeCache { name, args -> if (name == "removeSpan") removed += (args!![0] as CacheSpan).key }
        val evictor = SafeLruCacheEvictor(maxBytes = 100L)
        evictor.onSpanAdded(cache, span("a", 60L, 1L))
        evictor.onSpanAdded(cache, span("b", 60L, 2L))
        evictor.onStartFile(cache, "c", 0L, 60L)
        assertEquals(listOf("a", "b"), removed)
    }

    @Test
    fun evictsLeastRecentlyTouchedFirst() {
        val removed = mutableListOf<String>()
        val evictor = SafeLruCacheEvictor(maxBytes = 100L)
        lateinit var cache: Cache
        cache =
            fakeCache { name, args ->
                if (name == "removeSpan") {
                    val span = args!![0] as CacheSpan
                    removed += span.key
                    evictor.onSpanRemoved(cache, span)
                }
            }
        val old = span("old", 40L, 1L)
        evictor.onSpanAdded(cache, old)
        evictor.onSpanAdded(cache, span("mid", 40L, 2L))
        evictor.onSpanTouched(cache, old, span("old", 40L, 3L))
        evictor.onStartFile(cache, "new", 0L, 40L)
        assertEquals(listOf("mid"), removed)
    }

    private fun span(
        key: String,
        length: Long,
        touched: Long,
    ) = CacheSpan(key, 0L, length, touched, null)

    private fun fakeCache(call: (String, Array<Any?>?) -> Unit): Cache =
        Proxy.newProxyInstance(Cache::class.java.classLoader, arrayOf(Cache::class.java)) { _, method, args ->
            call(method.name, args)
            null
        } as Cache
}
