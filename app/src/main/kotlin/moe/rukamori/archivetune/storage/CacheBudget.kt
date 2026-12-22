/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.storage

import moe.rukamori.archivetune.utils.TvPerformance
import java.io.File

/**
 * How much disk the caches may use.
 *
 * Fire TV sticks and TV boxes often have only a few GB for all apps, and a nearly full flash slows the whole
 * device down, home screen included. On TV the caches start smaller, and whatever size the user picked is an
 * upper bound: the caches give space back as soon as the volume drops below its free-space reserve. Phones
 * keep exactly the size picked in the settings.
 */
internal object CacheBudget {
    private const val BYTES_PER_MB = 1024L * 1024L
    private const val MIN_RESERVE_BYTES = 500L * BYTES_PER_MB
    private const val MAX_RESERVE_BYTES = 2048L * BYTES_PER_MB

    // Enough for the song being played, so shrinking the cache never evicts it under the player.
    private const val MIN_MEDIA_CACHE_BYTES = 64L * BYTES_PER_MB
    private const val MIN_IMAGE_CACHE_BYTES = 32L * BYTES_PER_MB

    val defaultSongCacheMb: Int get() = if (TvPerformance.isTelevision) 256 else 1024
    val defaultImageCacheMb: Int get() = if (TvPerformance.isTelevision) 128 else 512
    val defaultVideoCacheMb: Int get() = if (TvPerformance.isTelevision) 128 else 512

    /** Size picked in the settings, in bytes. -1 means no limit. */
    fun configuredBytes(sizeMb: Int): Long = if (sizeMb < 0) Long.MAX_VALUE else sizeMb * BYTES_PER_MB

    /** Free space the caches leave to the rest of the device: 15 % of the volume, between 500 MB and 2 GB. */
    fun reserveBytes(totalBytes: Long): Long = (totalBytes / 100 * 15).coerceIn(MIN_RESERVE_BYTES, MAX_RESERVE_BYTES)

    fun mediaLimitBytes(
        configuredBytes: Long,
        cacheBytes: Long,
        freeBytes: Long,
        totalBytes: Long,
    ): Long {
        // An unreadable volume reports 0: keep the configured size rather than guess.
        if (totalBytes <= 0L) return configuredBytes
        val room = cacheBytes + freeBytes - reserveBytes(totalBytes)
        return minOf(configuredBytes, room.coerceAtLeast(MIN_MEDIA_CACHE_BYTES))
    }

    /** The image cache size is fixed when the loader is built, so it takes a share of the free space. */
    fun imageLimitBytes(
        configuredBytes: Long,
        freeBytes: Long,
        totalBytes: Long,
    ): Long {
        if (totalBytes <= 0L) return configuredBytes
        return minOf(configuredBytes, (freeBytes / 8).coerceAtLeast(MIN_IMAGE_CACHE_BYTES))
    }

    /** Limit of a media cache stored in [directory] and holding [cacheBytes] now. */
    fun mediaLimitBytes(
        directory: File,
        configuredBytes: Long,
        cacheBytes: Long,
    ): Long {
        if (!TvPerformance.isTelevision) return configuredBytes
        return mediaLimitBytes(configuredBytes, cacheBytes, directory.usableSpace, directory.totalSpace)
    }
}
