/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class CacheBudgetTest {
    private val mb = 1024L * 1024L

    @Test
    fun configuredSizeIsKeptWhenThereIsRoom() {
        assertEquals(256 * mb, CacheBudget.mediaLimitBytes(256 * mb, 0L, 10_000 * mb, 16_000 * mb))
    }

    @Test
    fun cacheGivesSpaceBackWhenTheVolumeIsNearlyFull() {
        // 5000 MB volume: 750 MB reserve. 1000 MB cached and 100 MB free leave 350 MB.
        assertEquals(350 * mb, CacheBudget.mediaLimitBytes(1024 * mb, 1000 * mb, 100 * mb, 5000 * mb))
    }

    @Test
    fun unlimitedCacheStillLeavesTheReserve() {
        assertEquals(350 * mb, CacheBudget.mediaLimitBytes(Long.MAX_VALUE, 1000 * mb, 100 * mb, 5000 * mb))
    }

    @Test
    fun limitNeverDropsBelowOneSongUnlessConfiguredSmaller() {
        assertEquals(64 * mb, CacheBudget.mediaLimitBytes(1024 * mb, 0L, 10 * mb, 5000 * mb))
        assertEquals(0L, CacheBudget.mediaLimitBytes(0L, 0L, 10 * mb, 5000 * mb))
    }

    @Test
    fun imageCacheFollowsFreeSpace() {
        assertEquals(128 * mb, CacheBudget.imageLimitBytes(128 * mb, 4000 * mb, 8000 * mb))
        assertEquals(50 * mb, CacheBudget.imageLimitBytes(512 * mb, 400 * mb, 8000 * mb))
        assertEquals(32 * mb, CacheBudget.imageLimitBytes(512 * mb, 0L, 8000 * mb))
    }

    @Test
    fun unreadableVolumeKeepsConfiguredSize() {
        assertEquals(512 * mb, CacheBudget.mediaLimitBytes(512 * mb, 0L, 0L, 0L))
        assertEquals(512 * mb, CacheBudget.imageLimitBytes(512 * mb, 0L, 0L))
    }
}
