/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.podcast

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.okhttp.OkHttpDataSource

/** Reads an episode (`ompod:<audio address>`) straight from its publisher. */
@OptIn(UnstableApi::class)
class PodcastDataSource private constructor(
    private val upstream: DataSource,
) : DataSource by upstream {
    class Factory : DataSource.Factory {
        private val upstreamFactory = OkHttpDataSource.Factory(PodcastNetwork.client)

        override fun createDataSource(): DataSource = PodcastDataSource(upstreamFactory.createDataSource())
    }

    override fun open(dataSpec: DataSpec): Long {
        val address = dataSpec.uri.toString()
        if (!address.isPodcastMediaId()) return upstream.open(dataSpec)
        return upstream.open(dataSpec.buildUpon().setUri(Uri.parse(podcastAudioUrl(address))).setKey(null).build())
    }

    // Java default method: delegation does not forward it.
    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders
}
