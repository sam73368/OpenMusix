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
    fun evictionEndsWhenCacheIgnoresRemoveSpan() {
        val removed = mutableListOf<CacheSpan>()
        // A cache whose index no longer knows the spans: removeSpan never calls back onSpanRemoved.
        val cache = fakeCache { method, args -> if (method == "removeSpan") removed += args[0] as CacheSpan }
        val evictor = SafeLruCacheEvictor(maxBytes = 100L)
        evictor.onSpanAdded(cache, CacheSpan("a", 0L, 60L, 1L, null))
        evictor.onSpanAdded(cache, CacheSpan("b", 0L, 30L, 2L, null))

        evictor.onStartFile(cache, "c", 0L, 50L)

        assertEquals(listOf("a"), removed.map { it.key })
    }

    @Test(timeout = 5_000)
    fun evictsOldestFirstWhenCacheCallsBack() {
        val removed = mutableListOf<String>()
        lateinit var evictor: SafeLruCacheEvictor
        lateinit var cache: Cache
        cache = fakeCache { method, args ->
            if (method == "removeSpan") {
                val span = args[0] as CacheSpan
                removed += span.key
                evictor.onSpanRemoved(cache, span)
            }
        }
        evictor = SafeLruCacheEvictor(maxBytes = 100L)
        evictor.onSpanAdded(cache, CacheSpan("old", 0L, 40L, 1L, null))
        evictor.onSpanAdded(cache, CacheSpan("mid", 0L, 40L, 2L, null))
        evictor.onSpanAdded(cache, CacheSpan("new", 0L, 40L, 3L, null))

        assertEquals(listOf("old"), removed)
    }

    @Test(timeout = 5_000)
    fun dynamicLimitAppliesOnceTheIndexIsLoadedAndIsRefreshed() {
        val removed = mutableListOf<String>()
        var now = 0L
        var limit = 50L
        val cache = fakeCache { method, args -> if (method == "removeSpan") removed += (args[0] as CacheSpan).key }
        val evictor = SafeLruCacheEvictor(maxBytes = 1_000L, nowMs = { now }, dynamicLimitBytes = { limit })

        evictor.onSpanAdded(cache, CacheSpan("a", 0L, 40L, 1L, null))
        evictor.onSpanAdded(cache, CacheSpan("b", 0L, 40L, 2L, null))
        assertEquals(emptyList<String>(), removed)

        evictor.onCacheInitialized()
        evictor.onStartFile(cache, "c", 0L, 0L)
        assertEquals(listOf("a"), removed)

        limit = 10L
        evictor.onStartFile(cache, "c", 0L, 0L)
        assertEquals(listOf("a"), removed)

        now = 30_000L
        evictor.onStartFile(cache, "c", 0L, 0L)
        assertEquals(listOf("a", "b"), removed)
    }

    private fun fakeCache(call: (String, Array<Any?>) -> Unit): Cache =
        Proxy.newProxyInstance(Cache::class.java.classLoader, arrayOf(Cache::class.java)) { _, method, args ->
            call(method.name, args ?: emptyArray())
            null
        } as Cache
}
