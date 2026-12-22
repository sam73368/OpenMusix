/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.platform

import coil3.disk.DiskCache
import okio.FileSystem

internal fun imageDiskCache(megabytes: Int): DiskCache =
    DiskCache
        .Builder()
        .directory(FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "openmusix_images")
        .maxSizeBytes(megabytes * 1_048_576L)
        .build()
