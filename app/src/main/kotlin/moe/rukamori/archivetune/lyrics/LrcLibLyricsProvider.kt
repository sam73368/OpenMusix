/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.lyrics

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import moe.rukamori.archivetune.constants.EnableLrcLibKey
import moe.rukamori.archivetune.lrclib.LrcLib
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.utils.get
import kotlin.math.abs

object LrcLibLyricsProvider : LyricsProvider {
    override val name = "LrcLib"

    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableLrcLibKey] ?: true

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        album: String?,
        duration: Int,
    ): Result<String> =
        runCatching {
            fetchMatching(title, artist, duration)
                ?: throw IllegalStateException("No matching LrcLib lyrics for $title — $artist")
        }

    override suspend fun getAllLyrics(
        id: String,
        title: String,
        artist: String,
        album: String?,
        duration: Int,
        callback: (String) -> Unit,
    ) {
        LrcLib.getAllLyrics(title, artist, duration, null, callback)
    }

    private suspend fun fetchMatching(
        title: String,
        artist: String,
        duration: Int,
    ): String? =
        withContext(Dispatchers.IO) {
            val cleanArtist = artist.artistForLyricsSearch()
            val query =
                "track_name=" + LyricsProviderHttp.encode(title) +
                    "&artist_name=" + LyricsProviderHttp.encode(cleanArtist)
            val tracks =
                LyricsProviderHttp
                    .get("$BASE_URL/api/search?$query")
                    ?.let(LyricsProviderHttp::parseJson)
                    ?.let { it as? JsonArray }
                    ?.mapNotNull { it.asObject() }
                    .orEmpty()
            tracks
                .filter { track ->
                    LyricsTitleMatch.titleMatches(title, track.string("trackName")) &&
                        LyricsTitleMatch.artistMatches(cleanArtist, track.string("artistName")) &&
                        (duration <= 0 || abs((track.double("duration") ?: -1000.0) - duration) <= DURATION_TOLERANCE_SECONDS)
                }.sortedWith(
                    compareBy(
                        { track -> track.string("syncedLyrics").isNullOrBlank() },
                        { track -> abs((track.double("duration") ?: 0.0) - duration) },
                    ),
                ).firstNotNullOfOrNull { track ->
                    track.string("syncedLyrics")?.takeIf { it.isNotBlank() }
                        ?: track.string("plainLyrics")?.takeIf { it.isNotBlank() }
                }
        }

    private const val BASE_URL = "https://lrclib.net"
    private const val DURATION_TOLERANCE_SECONDS = 3.0
}
