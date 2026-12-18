/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.radio

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import java.io.IOException
import java.util.Locale

/**
 * Uncached data source for live radio.
 *
 * - `omradio:<id>` uris are resolved to the station's current stream address
 *   ([RadioStreamResolver]); a failed open forgets that address and resolves
 *   once more, so a moved stream is picked up on the next retry.
 * - Plain http(s) uris (HLS variant playlists and segments on a known radio
 *   host) go straight to the network.
 *
 * Live streams never touch the song caches: an endless stream would fill
 * them, and a reconnect would replay stale audio from the cache.
 */
@OptIn(UnstableApi::class)
class RadioDataSource private constructor(
    private val upstream: DataSource,
) : DataSource {
    class Factory : DataSource.Factory {
        private val upstreamFactory = OkHttpDataSource.Factory(RadioStreamResolver.client)

        override fun createDataSource(): DataSource = RadioDataSource(upstreamFactory.createDataSource())
    }

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val scheme = dataSpec.uri.scheme?.lowercase(Locale.US)
        if (scheme != RADIO_MEDIA_ID_SCHEME) return upstream.open(dataSpec)

        val mediaId = dataSpec.uri.toString()
        return try {
            upstream.open(dataSpec.withUri(RadioStreamResolver.resolve(mediaId)))
        } catch (error: IOException) {
            runCatching { upstream.close() }
            RadioStreamResolver.invalidate(mediaId)
            upstream.open(dataSpec.withUri(RadioStreamResolver.resolve(mediaId)))
        }
    }

    private fun DataSpec.withUri(url: String): DataSpec =
        buildUpon()
            .setUri(Uri.parse(url))
            .setKey(null)
            .build()

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int = upstream.read(buffer, offset, length)

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        upstream.close()
    }
}
