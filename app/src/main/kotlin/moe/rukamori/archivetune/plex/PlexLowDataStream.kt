/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.plex

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.rukamori.archivetune.utils.isLowDataModeActive
import timber.log.Timber

/** What the app needs to know about the file behind a Plex track. */
data class PlexFile(
    val partKey: String,
    val bitrateKbps: Int?,
    val durationMs: Long?,
)

/** What became of the last attempt at a reduced stream, shown in the Plex settings. */
enum class PlexReducedOutcome { NONE, USED, REFUSED }

/**
 * Arithmetic of the reduced stream. The server is asked for constant-bitrate MP3, so a byte
 * position and a time are the same thing: that is what makes seeking possible in a stream
 * that has no byte ranges.
 */
object PlexLowData {
    /** Bitrate asked for. The one really received is read from the stream, see [mp3BitrateKbps]. */
    const val BITRATE_KBPS = 128

    /** A file must be clearly heavier than the reduced stream, or converting it saves nothing. */
    private const val WORTHWHILE_KBPS = 170
    private const val ID3_HEADER_BYTES = 10
    private val MPEG1_KBPS = intArrayOf(32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
    private val MPEG2_KBPS = intArrayOf(8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)

    private val _outcome = MutableStateFlow(PlexReducedOutcome.NONE)
    val outcome: StateFlow<PlexReducedOutcome> = _outcome.asStateFlow()

    fun note(outcome: PlexReducedOutcome) {
        _outcome.value = outcome
    }

    fun isWorthwhile(file: PlexFile): Boolean {
        val duration = file.durationMs ?: return false
        return duration > 0L && (file.bitrateKbps ?: return false) >= WORTHWHILE_KBPS
    }

    fun lengthBytes(
        durationMs: Long,
        bitrateKbps: Int,
    ): Long = durationMs * bitrateKbps / 8L

    fun offsetSeconds(
        position: Long,
        bitrateKbps: Int,
    ): String = String.format(Locale.US, "%.3f", position.coerceAtLeast(0L) * 8.0 / (bitrateKbps * 1000.0))

    /** Bitrate of the first MP3 frame in [head], after a possible ID3 tag. Null when it is no MP3. */
    fun mp3BitrateKbps(
        head: ByteArray,
        size: Int,
    ): Int? {
        var at = 0
        if (size >= ID3_HEADER_BYTES && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) {
            at = ID3_HEADER_BYTES + (6..9).fold(0) { sum, i -> (sum shl 7) or (head[i].toInt() and 0x7F) }
            // Only MP3 starts this way. The tag hides the first frame: trust the bitrate asked for.
            if (at + 3 >= size) return BITRATE_KBPS
        }
        while (at + 3 < size) {
            val second = head[at + 1].toInt() and 0xFF
            if (head[at].toInt() and 0xFF == 0xFF && second and 0xE0 == 0xE0) {
                val version = second shr 3 and 3
                val layer = second shr 1 and 3
                val third = head[at + 2].toInt() and 0xFF
                val index = third shr 4
                if (version != 1 && layer == 1 && index in 1..14 && third shr 2 and 3 != 3) {
                    return (if (version == 3) MPEG1_KBPS else MPEG2_KBPS)[index - 1]
                }
            }
            at++
        }
        return null
    }
}

/** The server answered, but not with the reduced stream asked for. */
class ReducedRefusedException(
    message: String,
) : IOException(message)

/**
 * Picks, once per loaded song, between the original file and the server's reduced stream.
 *
 * The reduced stream is used only when the app's low-data mode is active, and never when the
 * original is already on the device. It is not cached: under the song's cache key it would later
 * pass for the original. The choice holds for the whole load, because the extractor chosen for one
 * format can't read the other after a seek. If the server refuses to convert, the original plays.
 */
@UnstableApi
class PlexQualityDataSource(
    private val context: Context,
    private val original: DataSource,
    private val reducedUpstream: DataSource,
    private val hasFullOriginal: (String) -> Boolean,
) : DataSource {
    private var reduced: PlexFile? = null
    private var decided = false
    private var opened: DataSource? = null
    private var sessionId: String? = null
    private var mediaId = ""
    private var position = 0L
    private var resumes = 0
    private var bitrateKbps = PlexLowData.BITRATE_KBPS

    // First bytes of the stream, read ahead to check what the server really sends.
    private val head = ByteArray(HEAD_BYTES)
    private var headSize = 0
    private var headRead = 0

    override fun addTransferListener(transferListener: TransferListener) {
        original.addTransferListener(transferListener)
        reducedUpstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        if (!decided) {
            reduced = chooseReduced(dataSpec)
            decided = true
            reduced?.let { file ->
                try {
                    return openReduced(dataSpec, file).also { PlexLowData.note(PlexReducedOutcome.USED) }
                } catch (error: IOException) {
                    if (Thread.currentThread().isInterrupted) {
                        closeReduced()
                        decided = false
                        throw error
                    }
                    Timber.tag(TAG).w("Reduced Plex stream refused (%s); playing the original", error.message)
                    closeReduced()
                    if (error is ReducedRefusedException) {
                        refusedUntil = SystemClock.elapsedRealtime() + REFUSED_HOLD_MS
                        PlexLowData.note(PlexReducedOutcome.REFUSED)
                    }
                    reduced = null
                }
            }
        }
        val file = reduced
        if (file != null) return openReduced(dataSpec, file)
        opened = original
        return original.open(dataSpec)
    }

    private fun chooseReduced(dataSpec: DataSpec): PlexFile? {
        if (!context.isLowDataModeActive()) return null
        if (SystemClock.elapsedRealtime() < refusedUntil) return null
        val id = dataSpec.uri.toString()
        if (hasFullOriginal(dataSpec.key ?: id)) return null
        return try {
            PlexSession.fileBlocking(context, id).takeIf(PlexLowData::isWorthwhile)
        } catch (error: IOException) {
            if (Thread.currentThread().isInterrupted) {
                decided = false
                throw error
            }
            // The original path reports the failure with its own retries.
            null
        }
    }

    private fun openReduced(
        dataSpec: DataSpec,
        file: PlexFile,
    ): Long {
        mediaId = dataSpec.uri.toString()
        position = dataSpec.position
        resumes = 0
        connect()
        val total = PlexLowData.lengthBytes(file.durationMs ?: 0L, bitrateKbps)
        // An estimate: it gives the player a duration. The real end is where the stream stops.
        val left = (total - dataSpec.position).coerceAtLeast(0L)
        return if (dataSpec.length != C.LENGTH_UNSET.toLong()) minOf(dataSpec.length, left) else left
    }

    private fun connect() {
        val session = UUID.randomUUID().toString()
        headSize = 0
        headRead = 0
        val url =
            PlexSession.reducedStreamUrlBlocking(
                context = context,
                mediaId = mediaId,
                session = session,
                offsetSeconds = PlexLowData.offsetSeconds(position, bitrateKbps),
            )
        sessionId = session
        opened = reducedUpstream
        try {
            reducedUpstream.open(DataSpec(Uri.parse(url)))
        } catch (error: HttpDataSource.InvalidResponseCodeException) {
            throw ReducedRefusedException("HTTP ${error.responseCode}")
        }
        while (headSize < HEAD_BYTES) {
            val read = reducedUpstream.read(head, headSize, HEAD_BYTES - headSize)
            if (read == C.RESULT_END_OF_INPUT) break
            headSize += read
        }
        // Nothing left to send: a seek to the very end.
        if (headSize == 0 && position > 0L) return
        val received = PlexLowData.mp3BitrateKbps(head, headSize) ?: throw ReducedRefusedException("not an MP3 stream")
        if (position == 0L) bitrateKbps = received
    }

    private fun readReduced(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        if (headRead >= headSize) return checkNotNull(opened).read(buffer, offset, length)
        val count = minOf(length, headSize - headRead)
        head.copyInto(buffer, offset, headRead, headRead + count)
        headRead += count
        return count
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        if (reduced == null) return checkNotNull(opened).read(buffer, offset, length)
        while (true) {
            try {
                val read = readReduced(buffer, offset, length)
                if (read > 0) {
                    position += read
                    resumes = 0
                }
                return read
            } catch (error: IOException) {
                if (error is ReducedRefusedException ||
                    error is InterruptedIOException && error !is SocketTimeoutException ||
                    Thread.currentThread().isInterrupted ||
                    resumes >= MAX_RESUMES
                ) {
                    throw error
                }
                resumes++
                Timber.tag(TAG).w("Reduced Plex stream interrupted (%s); resuming (%d/%d)", error.message, resumes, MAX_RESUMES)
                closeReduced()
                if (resumes > 1) PlexSession.invalidate()
                connect()
            }
        }
    }

    override fun getUri(): Uri? = opened?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = opened?.responseHeaders ?: emptyMap()

    private fun closeReduced() {
        runCatching { reducedUpstream.close() }
        sessionId?.let { PlexSession.stopReducedStream(context, it) }
        sessionId = null
        opened = null
    }

    override fun close() {
        if (sessionId != null) {
            closeReduced()
        } else {
            val source = opened
            opened = null
            source?.close()
        }
    }

    class Factory(
        private val context: Context,
        private val originalFactory: DataSource.Factory,
        private val hasFullOriginal: (String) -> Boolean,
    ) : DataSource.Factory {
        private val reducedFactory = OkHttpDataSource.Factory(PlexClient.streamHttp)

        override fun createDataSource(): DataSource =
            PlexQualityDataSource(
                context.applicationContext,
                originalFactory.createDataSource(),
                reducedFactory.createDataSource(),
                hasFullOriginal,
            )
    }

    private companion object {
        const val TAG = "PlexSession"
        const val MAX_RESUMES = 3
        const val HEAD_BYTES = 4096
        const val REFUSED_HOLD_MS = 10 * 60_000L

        @Volatile
        var refusedUntil = 0L
    }
}
