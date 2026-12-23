/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.player

import java.util.Collections
import moe.rukamori.archivetune.podcast.isPodcastMediaId
import moe.rukamori.archivetune.radio.isRadioMediaId
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.canvas.AppleMusicProvider
import moe.rukamori.archivetune.canvas.SpotifyCanvasProvider
import moe.rukamori.archivetune.canvas.models.CanvasArtwork
import moe.rukamori.archivetune.canvas.models.looselyMatchesSongIdentity
import moe.rukamori.archivetune.canvas.models.matchesSongIdentity
import moe.rukamori.archivetune.constants.PreferredArtworkProvider
import moe.rukamori.archivetune.telegram.isTelegramMediaId
import moe.rukamori.archivetune.plex.isPlexMediaId
import moe.rukamori.archivetune.utils.isLocalMediaId
import timber.log.Timber

internal object CanvasProviderPriority {
    @Volatile
    internal var preferArchiveTuneCanvasFirst: Boolean = false
        private set

    private val failedUpgradeMediaIds: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    fun updateFrom(order: List<PreferredArtworkProvider>) {
        val archiveTuneRank = order.indexOf(PreferredArtworkProvider.ARCHIVETUNE_CANVAS)
        val spotifyRank = order.indexOf(PreferredArtworkProvider.SPOTIFY_CANVAS)
        val preferArchiveTuneFirst =
            archiveTuneRank >= 0 && (spotifyRank < 0 || archiveTuneRank < spotifyRank)
        if (preferArchiveTuneCanvasFirst != preferArchiveTuneFirst) {
            preferArchiveTuneCanvasFirst = preferArchiveTuneFirst
            failedUpgradeMediaIds.clear()
        }
    }

    fun markUpgradeAttemptFailed(mediaId: String) {
        failedUpgradeMediaIds.add(mediaId)
    }

    fun hasFailedUpgradeAttempt(mediaId: String): Boolean = mediaId in failedUpgradeMediaIds

    internal fun providerRank(provider: String?): Int =
        when {
            provider == CanvasArtwork.PROVIDER_APPLE_MUSIC && preferArchiveTuneCanvasFirst -> 0
            provider == CanvasArtwork.PROVIDER_SPOTIFY && !preferArchiveTuneCanvasFirst -> 0
            provider == CanvasArtwork.PROVIDER_APPLE_MUSIC || provider == CanvasArtwork.PROVIDER_SPOTIFY -> 1
            else -> 2
        }
}

internal suspend fun resolveCanvasArtworkForPlayback(
    mediaId: String,
    songTitleRaw: String,
    artistNameRaw: String,
    storefront: String,
    requireVertical: Boolean,
    allowNetwork: Boolean,
    albumTitle: String? = null,
    trySpotifyCanvas: Boolean = false,

    spotifyTrackId: String? = null,
): CanvasArtwork? {
    val strictIdentity = !((mediaId.isTelegramMediaId() || mediaId.isPlexMediaId() || mediaId.isRadioMediaId() || mediaId.isPodcastMediaId()) || mediaId.isLocalMediaId())

    val preferArchiveTuneCanvasFirst = CanvasProviderPriority.preferArchiveTuneCanvasFirst

    if (allowNetwork && CanvasResolutionMissCache.isRecentlyMissed(mediaId, requireVertical)) {
        Timber.tag(CanvasArtworkLogTag).d("Skipping canvas lookup for %s — negative result is still fresh", mediaId)
        return null
    }

    val cachedArtwork =
        withContext(Dispatchers.IO) {
            CanvasArtworkPlaybackCache.getCachedOnlyFast(mediaId)
                ?: CanvasArtworkPlaybackCache.get(
                    mediaId = mediaId,
                    preferCachedOnly = true,
                )
        }
    if (cachedArtwork != null) {
        val isValid =
            cachedArtwork.hasRequiredCanvasVariant(requireVertical) &&
                cachedArtwork.matchesIdentity(songTitleRaw, artistNameRaw, strictIdentity)
        if (isValid) {
            if (
                allowNetwork &&
                preferArchiveTuneCanvasFirst &&
                cachedArtwork.inferredProvider() == CanvasArtwork.PROVIDER_SPOTIFY &&
                !CanvasProviderPriority.hasFailedUpgradeAttempt(mediaId)
            ) {
                val upgraded =
                    fetchCanvasArtworkForPlayback(
                        songTitleRaw = songTitleRaw,
                        artistNameRaw = artistNameRaw,
                        storefront = storefront,
                        requireVertical = requireVertical,
                        strictIdentity = strictIdentity,
                        albumTitle = albumTitle,
                    )
                if (upgraded != null) {
                    Timber.tag(CanvasArtworkLogTag).d("Upgrading cached Spotify canvas to ArchiveTune canvas for %s", mediaId)
                    return CanvasArtworkPlaybackCache.put(mediaId, upgraded).also { CanvasResolutionMissCache.clear(mediaId) }
                }
                CanvasProviderPriority.markUpgradeAttemptFailed(mediaId)
            }
            return cachedArtwork
        }
    }

    if (!allowNetwork || mediaId.isBlank()) {
        Timber.tag(CanvasArtworkLogTag).d("Skipping canvas network lookup for %s", mediaId)
        return null
    }

    return withContext(Dispatchers.IO) {
        if (preferArchiveTuneCanvasFirst) {
            val fetchedFirst =
                fetchCanvasArtworkForPlayback(
                    songTitleRaw = songTitleRaw,
                    artistNameRaw = artistNameRaw,
                    storefront = storefront,
                    requireVertical = requireVertical,
                    strictIdentity = strictIdentity,
                    albumTitle = albumTitle,
                )
            if (fetchedFirst != null) {
                Timber.tag(CanvasArtworkLogTag).d("ArchiveTune canvas resolved first for %s", mediaId)
                return@withContext CanvasArtworkPlaybackCache.put(mediaId, fetchedFirst).also { CanvasResolutionMissCache.clear(mediaId) }
            }

            if (trySpotifyCanvas && strictIdentity) {
                val spotifyFallback =
                    runCatching {
                        SpotifyCanvasProvider.getByVideoId(
                            videoId = mediaId,
                            songTitle = songTitleRaw,
                            artistName = artistNameRaw,
                            spotifyTrackUri = spotifyTrackId?.takeIf { it.isNotBlank() }?.let { "spotify:track:$it" },
                        )
                    }.onFailure { throwable ->
                        Timber.tag(CanvasArtworkLogTag).w(throwable, "Spotify Canvas lookup failed for %s", mediaId)
                    }.getOrNull()
                if (spotifyFallback != null && spotifyFallback.hasRequiredCanvasVariant(requireVertical)) {
                    Timber.tag(CanvasArtworkLogTag).d("Spotify Canvas fallback resolved for %s", mediaId)
                    return@withContext CanvasArtworkPlaybackCache.put(mediaId, spotifyFallback).also { CanvasResolutionMissCache.clear(mediaId) }
                }
            }

            Timber.tag(CanvasArtworkLogTag).d("No playable canvas resolved for %s", mediaId)
            CanvasResolutionMissCache.markMissed(mediaId, requireVertical)
            return@withContext null
        }

        if (trySpotifyCanvas && strictIdentity) {
            val spotifyCanvas =
                runCatching {
                    SpotifyCanvasProvider.getByVideoId(
                        videoId = mediaId,
                        songTitle = songTitleRaw,
                        artistName = artistNameRaw,

                        spotifyTrackUri = spotifyTrackId?.takeIf { it.isNotBlank() }?.let { "spotify:track:$it" },
                    )
                }.onFailure { throwable ->
                    Timber.tag(CanvasArtworkLogTag).w(throwable, "Spotify Canvas lookup failed for %s", mediaId)
                }.getOrNull()
            if (spotifyCanvas != null && spotifyCanvas.hasRequiredCanvasVariant(requireVertical)) {
                Timber.tag(CanvasArtworkLogTag).d("Spotify Canvas resolved for %s", mediaId)
                return@withContext CanvasArtworkPlaybackCache.put(mediaId, spotifyCanvas).also { CanvasResolutionMissCache.clear(mediaId) }
            }
        }

        val fetched =
            fetchCanvasArtworkForPlayback(
                songTitleRaw = songTitleRaw,
                artistNameRaw = artistNameRaw,
                storefront = storefront,
                requireVertical = requireVertical,
                strictIdentity = strictIdentity,
                albumTitle = albumTitle,
            )

        if (fetched == null) {
            Timber.tag(CanvasArtworkLogTag).d("No playable canvas resolved for %s", mediaId)
            CanvasResolutionMissCache.markMissed(mediaId, requireVertical)
            return@withContext null
        }

        CanvasArtworkPlaybackCache.put(mediaId, fetched).also { CanvasResolutionMissCache.clear(mediaId) }
    }
}

private object CanvasFetchFlights {
    private class Flight(
        val job: Deferred<CanvasArtwork?>,
    ) {
        var waiters = 0
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val flights = HashMap<String, Flight>()

    suspend fun join(
        key: String,
        block: suspend () -> CanvasArtwork?,
    ): CanvasArtwork? {
        val flight =
            synchronized(lock) {
                val running = flights[key]?.takeIf { it.job.isActive }
                if (running != null) {
                    running.waiters++
                    running
                } else {
                    val created = Flight(scope.async { block() })
                    created.waiters = 1
                    flights[key] = created
                    created.job.invokeOnCompletion {
                        synchronized(lock) { if (flights[key] === created) flights.remove(key) }
                    }
                    created
                }
            }
        try {
            return flight.job.await()
        } finally {
            synchronized(lock) {
                flight.waiters--
                if (flight.waiters == 0 && flight.job.isActive) {
                    flight.job.cancel()
                    if (flights[key] === flight) flights.remove(key)
                }
            }
        }
    }
}

internal suspend fun fetchCanvasArtworkForPlayback(
    songTitleRaw: String,
    artistNameRaw: String,
    storefront: String,
    requireVertical: Boolean,
    forceRefresh: Boolean = false,
    strictIdentity: Boolean = true,
    albumTitle: String? = null,
): CanvasArtwork? {
    if (forceRefresh) {
        return fetchCanvasArtworkForPlaybackNow(
            songTitleRaw, artistNameRaw, storefront, requireVertical, forceRefresh, strictIdentity, albumTitle,
        )
    }
    val key =
        listOf(songTitleRaw, artistNameRaw, storefront, requireVertical, strictIdentity, albumTitle.orEmpty())
            .joinToString("\u0000")
    return CanvasFetchFlights.join(key) {
        fetchCanvasArtworkForPlaybackNow(
            songTitleRaw, artistNameRaw, storefront, requireVertical, forceRefresh, strictIdentity, albumTitle,
        )
    }
}

private suspend fun fetchCanvasArtworkForPlaybackNow(
    songTitleRaw: String,
    artistNameRaw: String,
    storefront: String,
    requireVertical: Boolean,
    forceRefresh: Boolean,
    strictIdentity: Boolean,
    albumTitle: String?,
): CanvasArtwork? {
    val songTitle = normalizeCanvasSongTitle(songTitleRaw)
    val artistName = normalizeCanvasArtistName(artistNameRaw)
    val candidates =
        linkedSetOf(
            songTitle to artistName,
            songTitleRaw to artistName,
            songTitle to artistNameRaw,
            songTitleRaw to artistNameRaw,
        ).filter { (song, artist) ->
            song.isNotBlank() && artist.isNotBlank()
        }

    return candidates.firstNotNullOfOrNull { (song, artist) ->
        AppleMusicProvider
            .getBySongArtist(
                song = song,
                artist = artist,
                storefront = storefront,
                forceRefresh = forceRefresh,
                album = albumTitle,
            )?.takeIf { artwork ->
                artwork.matchesIdentity(songTitleRaw, artistNameRaw, strictIdentity) &&
                    artwork.hasRequiredCanvasVariant(requireVertical)
            }
    }
}

internal suspend fun hasAnyCanvasSource(
    mediaId: String,
    songTitleRaw: String,
    artistNameRaw: String,
    storefront: String,
    albumTitle: String? = null,
    includeAppleMusic: Boolean = true,
    includeSpotify: Boolean = true,
): Boolean {
    if (mediaId.isBlank()) return false
    if (CanvasArtworkPlaybackCache.hasEntry(mediaId)) return true
    if (CanvasResolutionMissCache.isRecentlyMissed(mediaId, requireVertical = false)) return false

    val strictIdentity = !((mediaId.isTelegramMediaId() || mediaId.isPlexMediaId() || mediaId.isRadioMediaId() || mediaId.isPodcastMediaId()) || mediaId.isLocalMediaId())

    if (includeAppleMusic) {
        val appleMusic =
            fetchCanvasArtworkForPlayback(
                songTitleRaw = songTitleRaw,
                artistNameRaw = artistNameRaw,
                storefront = storefront,
                requireVertical = false,
                strictIdentity = strictIdentity,
                albumTitle = albumTitle,
            )
        if (appleMusic != null) return true
    }

    if (includeSpotify && strictIdentity) {
        val spotify =
            runCatching {
                SpotifyCanvasProvider.getByVideoId(
                    videoId = mediaId,
                    songTitle = songTitleRaw,
                    artistName = artistNameRaw,
                )
            }.getOrNull()
        if (spotify != null && !spotify.preferredAnimationUrl.isNullOrBlank()) return true
    }

    if (includeAppleMusic || (includeSpotify && strictIdentity)) {
        CanvasResolutionMissCache.markMissed(mediaId, requireVertical = false)
    }
    return false
}

internal suspend fun refetchCanvasArtworkForPlayback(
    mediaId: String,
    songTitleRaw: String,
    artistNameRaw: String,
    storefront: String,
    requireVertical: Boolean,
    albumTitle: String? = null,
): CanvasArtwork? {
    if (mediaId.isBlank()) return null

    return withContext(Dispatchers.IO) {
        val fetched =
            fetchCanvasArtworkForPlayback(
                songTitleRaw = songTitleRaw,
                artistNameRaw = artistNameRaw,
                storefront = storefront,
                requireVertical = requireVertical,
                forceRefresh = true,
                strictIdentity = !((mediaId.isTelegramMediaId() || mediaId.isPlexMediaId() || mediaId.isRadioMediaId() || mediaId.isPodcastMediaId()) || mediaId.isLocalMediaId()),
                albumTitle = albumTitle,
            ) ?: return@withContext null

        CanvasArtworkPlaybackCache.replace(mediaId, fetched).also { CanvasResolutionMissCache.clear(mediaId) }
    }
}

private fun CanvasArtwork.matchesIdentity(
    songTitleRaw: String,
    artistNameRaw: String,
    strict: Boolean,
): Boolean =
    if (strict) {
        matchesSongIdentity(songTitleRaw, artistNameRaw)
    } else {
        looselyMatchesSongIdentity(songTitleRaw, artistNameRaw) || !albumName.isNullOrBlank()
    }

private fun CanvasArtwork.hasRequiredCanvasVariant(requireVertical: Boolean): Boolean =
    if (requireVertical) {
        !preferredVerticalAnimationUrl.isNullOrBlank()
    } else {
        !preferredAnimationUrl.isNullOrBlank()
    }

private const val CanvasArtworkLogTag = "CanvasArtwork"

private fun normalizeCanvasSongTitle(raw: String): String {
    val stripped =
        raw

            .replace(Regex("^\\s*\\d{1,3}\\s*[.\\-]\\s*"), "")
            .replace(Regex("\\s*\\[[^]]*]"), "")
            .replace(
                Regex(
                    "\\s*\\((?:feat\\.?|ft\\.?|featuring|with)\\b[^)]*\\)",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            ).replace(
                Regex(
                    "\\s*\\((?:official\\s*)?(?:music\\s*)?(?:video|mv|lyrics?|audio|visualizer|live|remaster(?:ed)?|version|edit|mix|remix)[^)]*\\)",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            ).replace(
                Regex(
                    "\\s*-\\s*(?:official\\s*)?(?:music\\s*)?(?:video|mv|lyrics?|audio|visualizer|live|remaster(?:ed)?|version|edit|mix|remix)\\b.*$",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            ).replace(Regex("\\s+"), " ")
            .trim()

    return stripped
        .trim('-')
        .replace(Regex("\\s+"), " ")
        .trim()
}

private fun normalizeCanvasArtistName(raw: String): String {
    val first =
        raw
            .split(
                Regex(
                    "(?:\\s*,\\s*|\\s*&\\s*|\\s+x\\s+|\\bfeat\\.?\\b|\\bft\\.?\\b|\\bfeaturing\\b|\\bwith\\b)",
                    RegexOption.IGNORE_CASE,
                ),
                limit = 2,
            ).firstOrNull()
            .orEmpty()

    return first.replace(Regex("\\s+"), " ").trim()
}

internal object CanvasResolutionMissCache {
    private const val TTL_MS = 10 * 60 * 1000L
    private val misses = ConcurrentHashMap<String, Long>()

    private fun key(mediaId: String, requireVertical: Boolean) = "$mediaId|v$requireVertical"

    fun isRecentlyMissed(mediaId: String, requireVertical: Boolean): Boolean {
        val markedAtMs = misses[key(mediaId, requireVertical)] ?: return false
        val fresh = System.currentTimeMillis() - markedAtMs < TTL_MS
        if (!fresh) misses.remove(key(mediaId, requireVertical))
        return fresh
    }

    fun markMissed(mediaId: String, requireVertical: Boolean) {
        misses[key(mediaId, requireVertical)] = System.currentTimeMillis()
    }

    fun clear(mediaId: String) {
        misses.keys.removeAll { it.substringBeforeLast("|v") == mediaId }
    }
}
