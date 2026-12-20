/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.alarm

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.net.toUri
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.acoustics.AcousticAuditSource
import moe.rukamori.archivetune.acoustics.release
import moe.rukamori.archivetune.acoustics.resolveAcousticAuditSource
import java.io.File
import java.io.InputStream

object AlarmToneExporter {
    private const val FOLDER = "OpenMusix"

    sealed interface Result {
        data class Saved(
            val uri: Uri,
            val madeDefault: Boolean,
        ) : Result

        data object NeedsWriteSettings : Result

        data object Unavailable : Result

        data object Failed : Result
    }

    fun canSetDefault(context: Context): Boolean = Settings.System.canWrite(context)

    fun writeSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, "package:${context.packageName}".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    suspend fun export(
        context: Context,
        songId: String,
        title: String,
        artist: String?,
        makeDefault: Boolean,
        onProgress: (Float) -> Unit = {},
    ): Result =
        withContext(Dispatchers.IO) {
            val downloadUtil =
                EntryPointAccessors
                    .fromApplication(context.applicationContext, MusicAlarmEntryPoint::class.java)
                    .alarmDownloadUtil()
            val source =
                runCatching { resolveAcousticAuditSource(context, songId, downloadUtil, onProgress) }.getOrNull()
                    ?: return@withContext Result.Unavailable
            try {
                val saved =
                    openSource(context, source)?.use { input ->
                        val buffered = input.buffered()
                        buffered.mark(16)
                        val header = ByteArray(12)
                        val read = buffered.read(header)
                        buffered.reset()
                        val (mime, extension) = sniff(header.copyOf(read.coerceAtLeast(0)))
                        insert(context, buffered, displayName(title, artist), artist, mime, extension)
                    } ?: return@withContext Result.Failed
                onProgress(1f)
                if (!makeDefault) return@withContext Result.Saved(saved, madeDefault = false)
                if (!canSetDefault(context)) return@withContext Result.NeedsWriteSettings
                val defaultSet =
                    runCatching {
                        RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM, saved)
                    }.isSuccess
                Result.Saved(saved, madeDefault = defaultSet)
            } catch (error: Exception) {
                Result.Failed
            } finally {
                source.release()
            }
        }

    fun setDefault(
        context: Context,
        uri: Uri,
    ): Boolean =
        canSetDefault(context) &&
            runCatching { RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM, uri) }.isSuccess

    private fun openSource(
        context: Context,
        source: AcousticAuditSource,
    ): InputStream? =
        when (source) {
            is AcousticAuditSource.Local -> context.contentResolver.openInputStream(source.uri)
            is AcousticAuditSource.Cached -> source.file.inputStream()
        }

    private fun displayName(
        title: String,
        artist: String?,
    ): String =
        listOfNotNull(artist?.takeIf { it.isNotBlank() }, title.ifBlank { "OpenMusix" })
            .joinToString(" - ")
            .replace(Regex("[\\\\/:*?\"<>|]"), " ")
            .take(80)

    private fun sniff(header: ByteArray): Pair<String, String> {
        fun at(
            offset: Int,
            text: String,
        ): Boolean =
            header.size >= offset + text.length &&
                text.indices.all { header[offset + it] == text[it].code.toByte() }
        return when {
            at(4, "ftyp") -> "audio/mp4" to "m4a"
            header.size >= 4 && header[0] == 0x1A.toByte() && header[1] == 0x45.toByte() &&
                header[2] == 0xDF.toByte() && header[3] == 0xA3.toByte() -> "audio/webm" to "webm"
            at(0, "OggS") -> "audio/ogg" to "ogg"
            at(0, "fLaC") -> "audio/flac" to "flac"
            at(0, "RIFF") -> "audio/wav" to "wav"
            else -> "audio/mpeg" to "mp3"
        }
    }

    private fun insert(
        context: Context,
        input: InputStream,
        name: String,
        artist: String?,
        mime: String,
        extension: String,
    ): Uri? {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val values =
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.$extension")
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_ALARMS}/$FOLDER")
                    put(MediaStore.MediaColumns.TITLE, name)
                    artist?.let { put(MediaStore.Audio.AudioColumns.ARTIST, it) }
                    put(MediaStore.Audio.AudioColumns.IS_ALARM, 1)
                    put(MediaStore.Audio.AudioColumns.IS_MUSIC, 0)
                    put(MediaStore.Audio.AudioColumns.IS_RINGTONE, 0)
                    put(MediaStore.Audio.AudioColumns.IS_NOTIFICATION, 0)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            val uri = resolver.insert(collection, values) ?: return null
            val copied =
                runCatching {
                    resolver.openOutputStream(uri)?.use { output -> input.copyTo(output) } ?: error("no output")
                }.isSuccess
            if (!copied) {
                runCatching { resolver.delete(uri, null, null) }
                return null
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return uri
        }
        @Suppress("DEPRECATION")
        val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_ALARMS), FOLDER)
        if (!folder.exists() && !folder.mkdirs()) return null
        val file = File(folder, "$name.$extension")
        file.outputStream().use { output -> input.copyTo(output) }
        val values =
            ContentValues().apply {
                @Suppress("DEPRECATION")
                put(MediaStore.MediaColumns.DATA, file.absolutePath)
                put(MediaStore.MediaColumns.TITLE, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                artist?.let { put(MediaStore.Audio.AudioColumns.ARTIST, it) }
                put(MediaStore.Audio.AudioColumns.IS_ALARM, true)
                put(MediaStore.Audio.AudioColumns.IS_MUSIC, false)
            }
        @Suppress("DEPRECATION")
        return resolver.insert(MediaStore.Audio.Media.getContentUriForPath(file.absolutePath) ?: return null, values)
    }
}
