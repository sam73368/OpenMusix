/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.platform

object DeviceStorage {
    var freeBytes: () -> Long? = { null }
    var downloadsBytes: () -> Long = { 0L }
    var clearLyrics: () -> Unit = {}
}

internal fun fileSize(bytes: Long): String {
    fun tenths(unit: Long): String {
        val value = bytes * 10 / unit
        return if (value % 10 == 0L) "${value / 10}" else "${value / 10},${value % 10}"
    }
    return when {
        bytes >= 1_073_741_824L -> "${tenths(1_073_741_824L)} Go"
        bytes >= 1_048_576L -> "${tenths(1_048_576L)} Mo"
        bytes > 0L -> "${(bytes / 1024L).coerceAtLeast(1L)} Ko"
        else -> "0 Mo"
    }
}
