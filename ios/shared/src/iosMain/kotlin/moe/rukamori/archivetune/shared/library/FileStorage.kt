/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.library

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile

@OptIn(ExperimentalForeignApi::class)
class FileStorage : KeyValueStorage {
    private val directory: String = supportFolder("OpenMusixData")

    override fun get(key: String): String? = NSString.stringWithContentsOfFile("$directory/$key", NSUTF8StringEncoding, null)

    @Suppress("CAST_NEVER_SUCCEEDS")
    override fun set(
        key: String,
        value: String,
    ) {
        NSFileManager.defaultManager.createDirectoryAtPath(directory, withIntermediateDirectories = true, attributes = null, error = null)
        (value as NSString).writeToFile("$directory/$key", atomically = true, encoding = NSUTF8StringEncoding, error = null)
    }
}

private fun supportFolder(name: String): String =
    (NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first() as String) + "/" + name

@OptIn(ExperimentalForeignApi::class)
private fun fileNames(folder: String): List<String> = NSFileManager.defaultManager.contentsOfDirectoryAtPath(folder, null).orEmpty().filterIsInstance<String>()

@OptIn(ExperimentalForeignApi::class)
internal fun folderBytes(name: String): Long {
    val folder = supportFolder(name)
    return fileNames(folder).sumOf { file ->
        (NSFileManager.defaultManager.attributesOfItemAtPath("$folder/$file", null)?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L
    }
}

@OptIn(ExperimentalForeignApi::class)
internal fun freeDiskBytes(): Long? =
    (NSFileManager.defaultManager.attributesOfFileSystemForPath(NSHomeDirectory(), null)?.get(NSFileSystemFreeSize) as? NSNumber)?.longLongValue

@OptIn(ExperimentalForeignApi::class)
internal fun deleteStoredFiles(prefix: String) {
    val folder = supportFolder("OpenMusixData")
    fileNames(folder).filter { it.startsWith(prefix) }.forEach { NSFileManager.defaultManager.removeItemAtPath("$folder/$it", null) }
}
