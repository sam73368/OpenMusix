/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.covers

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.db.MusicDatabase
import java.io.File

/** Writes a chosen cover to the album and its songs, and undoes it. */
object AlbumCoverEditor {
    private const val DIR = "album_covers"

    suspend fun apply(
        context: Context,
        database: MusicDatabase,
        albumId: String,
        currentThumbnail: String?,
        url: String,
    ) = withContext(Dispatchers.IO) {
        val previous = AlbumCoverOverrides.coverFor(albumId)
        AlbumCoverOverrides.set(context, albumId, url, currentThumbnail)
        database.setAlbumThumbnail(albumId, url)
        database.setAlbumSongsThumbnail(albumId, url)
        if (previous != null && previous != url) deleteLocalCopy(context, previous)
    }

    /** Puts the album's original cover back; returns false when there was nothing to undo. */
    suspend fun reset(
        context: Context,
        database: MusicDatabase,
        albumId: String,
    ): Boolean =
        withContext(Dispatchers.IO) {
            val previous = AlbumCoverOverrides.coverFor(albumId) ?: return@withContext false
            val original = AlbumCoverOverrides.clear(context, albumId)
            database.setAlbumThumbnail(albumId, original)
            database.setAlbumSongsThumbnail(albumId, original)
            deleteLocalCopy(context, previous)
            true
        }

    /** Copies an image picked on the phone into the app's storage and returns its file uri. */
    suspend fun importFromDevice(
        context: Context,
        albumId: String,
        source: Uri,
    ): String? =
        withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, DIR).apply { mkdirs() }
            val safeId = albumId.replace(Regex("[^A-Za-z0-9_-]"), "_").takeLast(60)
            val target = File(dir, "$safeId-${System.currentTimeMillis()}.img")
            val copied =
                runCatching {
                    context.contentResolver.openInputStream(source)?.use { input ->
                        target.outputStream().use { input.copyTo(it) }
                    }
                }.getOrNull()
            if (copied == null || target.length() == 0L) {
                target.delete()
                null
            } else {
                Uri.fromFile(target).toString()
            }
        }

    private fun deleteLocalCopy(
        context: Context,
        url: String,
    ) {
        val path = runCatching { Uri.parse(url) }.getOrNull()?.takeIf { it.scheme == "file" }?.path ?: return
        val file = File(path)
        if (file.parentFile?.canonicalPath == File(context.filesDir, DIR).canonicalPath) file.delete()
    }
}
