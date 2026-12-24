/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.lyrics

import android.content.Context
import moe.rukamori.archivetune.podcast.PodcastNetwork
import moe.rukamori.archivetune.podcast.isPodcastMediaId
import moe.rukamori.archivetune.radio.isRadioMediaId
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.rukamori.archivetune.constants.LyricsProviderOrderKey
import moe.rukamori.archivetune.constants.PreferredLyricsProvider
import moe.rukamori.archivetune.constants.PrioritizeWordSyncedLyricsKey
import moe.rukamori.archivetune.constants.deserializeLyricsProviderOrder
import moe.rukamori.archivetune.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.telegram.isTelegramMediaId
import moe.rukamori.archivetune.plex.isPlexMediaId
import moe.rukamori.archivetune.utils.GlobalLog
import moe.rukamori.archivetune.utils.isLocalMediaId
import moe.rukamori.archivetune.utils.NetworkConnectivityObserver
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.utils.get
import moe.rukamori.archivetune.utils.reportException
import javax.inject.Inject

class LyricsHelper
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val networkConnectivity: NetworkConnectivityObserver,
    ) {
        private val baseProviders =
            listOf(
                LrcRedLyricsProvider,
                BiniLyricsProvider,
                BetterLyricsProvider,
                BetterLyricsPortatoProvider,
                YouLyPlusLyricsProvider,

                PaxSenixAppleMusicLyricsProvider,
                PaxSenixSpotifyLyricsProvider,
                PaxSenixMusixmatchLyricsProvider,

                SimpMusicLyricsProvider,

                UnisonLyricsProvider,

                LrcLibLyricsProvider,
                KuGouLyricsProvider,
                MegalobizLyricsProvider,

                AppleMusicAccountLyricsProvider,
                DeezerLyricsProvider,
                YouTubeSubtitleLyricsProvider,
                YouTubeLyricsProvider,

                MusixmatchExperimentalLyricsProvider,

                GeniusLyricsProvider,
            )

        private val cache = LruCache<String, List<LyricsResult>>(MAX_CACHE_SIZE)
        private val singleLyricsCache = LruCache<String, LyricsResult>(MAX_CACHE_SIZE)

        private val inFlightScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val inFlight = HashMap<String, Deferred<LyricsResult>>()
        private val notFoundAt = HashMap<String, Long>()

        private fun isRecentlyNotFound(cacheKey: String): Boolean =
            synchronized(notFoundAt) {
                val at = notFoundAt[cacheKey] ?: return false
                if (SystemClock.elapsedRealtime() - at < NOT_FOUND_RETRY_DELAY_MS) {
                    true
                } else {
                    notFoundAt.remove(cacheKey)
                    false
                }
            }

        private fun markNotFound(
            cacheKey: String,
            notFound: Boolean,
        ) {
            synchronized(notFoundAt) {
                if (notFound) {
                    if (notFoundAt.size >= MAX_CACHE_SIZE * 8) notFoundAt.clear()
                    notFoundAt[cacheKey] = SystemClock.elapsedRealtime()
                } else {
                    notFoundAt.remove(cacheKey)
                }
            }
        }

        suspend fun getLyrics(
            mediaMetadata: MediaMetadata,
            preferredProviderOnly: Boolean = false,
            forceRefresh: Boolean = false,
        ): String = getLyricsWithProvider(
            mediaMetadata = mediaMetadata,
            preferredProviderOnly = preferredProviderOnly,
            forceRefresh = forceRefresh,
        ).lyrics

        suspend fun getLyricsWithProvider(
            mediaMetadata: MediaMetadata,
            preferredProviderOnly: Boolean = false,
            forceRefresh: Boolean = false,
        ): LyricsResult {
            if (forceRefresh || preferredProviderOnly) {
                return fetchLyricsWithProvider(mediaMetadata, preferredProviderOnly, forceRefresh)
            }
            val key = mediaMetadata.lyricsCacheKey
            lateinit var created: Deferred<LyricsResult>
            val shared =
                synchronized(inFlight) {
                    inFlight[key]?.takeIf { it.isActive }
                        ?: inFlightScope
                            .async(start = CoroutineStart.LAZY) {
                                try {
                                    fetchLyricsWithProvider(mediaMetadata, preferredProviderOnly = false, forceRefresh = false)
                                } finally {
                                    synchronized(inFlight) { inFlight.remove(key, created) }
                                }
                            }.also {
                                created = it
                                inFlight[key] = it
                            }
                }
            shared.start()
            return shared.await()
        }

        private suspend fun fetchLyricsWithProvider(
            mediaMetadata: MediaMetadata,
            preferredProviderOnly: Boolean,
            forceRefresh: Boolean,
        ): LyricsResult {
            // A live radio station has no lyrics: don't query every provider with the station name.
            if (mediaMetadata.id.isRadioMediaId()) return LyricsResult(providerName = "", lyrics = LYRICS_NOT_FOUND)
            val cacheKey = mediaMetadata.lyricsCacheKey

            val prioritizeWordSynced =
                !preferredProviderOnly && (context.dataStore[PrioritizeWordSyncedLyricsKey] ?: false)

            if (forceRefresh) {
                invalidateCache(cacheKey)
            } else {
                singleLyricsCache.get(cacheKey)?.let { cached ->
                    val cachedIsWordSynced = LyricsUtils.hasWordSyncedLyrics(cached.lyrics)

                    if (!prioritizeWordSynced || cachedIsWordSynced) {
                        GlobalLog.append(Log.DEBUG, "LyricsHelper", "Found lyrics in cache for ${mediaMetadata.title}")
                        return cached
                    }
                    GlobalLog.append(
                        Log.DEBUG,
                        "LyricsHelper",
                        "Skipping cache for ${mediaMetadata.title}: prioritizeWordSynced=true, cached lyrics not word-synced",
                    )
                }

                val cached =
                    cache
                        .get(cacheKey)
                        ?.map { LyricsRanking.Candidate(it.providerName, it.lyrics) }
                        ?.let { LyricsRanking.pickBest(it, mediaMetadata.duration, mediaMetadata.title) }
                        ?.let { LyricsResult(providerName = it.providerName, lyrics = it.lyrics) }
                if (cached != null) {
                    val cachedIsWordSynced = LyricsUtils.hasWordSyncedLyrics(cached.lyrics)
                    if (!prioritizeWordSynced || cachedIsWordSynced) {
                        GlobalLog.append(Log.DEBUG, "LyricsHelper", "Found lyrics in cache for ${mediaMetadata.title}")
                        return cached
                    }
                }
            }

            GlobalLog.append(
                Log.DEBUG,
                "LyricsHelper",
                "Fetching lyrics for ${mediaMetadata.title} (Artist: ${mediaMetadata.artists.joinToString {
                    it.name
                }}, Album: ${mediaMetadata.album?.title})",
            )

            val isNetworkAvailable =
                try {
                    networkConnectivity.isCurrentlyConnected()
                } catch (e: Exception) {
                    true
                }

            if (!isNetworkAvailable) {
                GlobalLog.append(Log.WARN, "LyricsHelper", "Network unavailable, aborting lyrics fetch")
                return LyricsResult(providerName = "", lyrics = LYRICS_NOT_FOUND)
            }

            if (!forceRefresh && !preferredProviderOnly && isRecentlyNotFound(cacheKey)) {
                return LyricsResult(providerName = "", lyrics = LYRICS_NOT_FOUND)
            }

            if (mediaMetadata.isPodcast || mediaMetadata.id.isPodcastMediaId()) {
                val transcript = transcriptOf(mediaMetadata.id, mediaMetadata.album?.id)
                if (transcript != null) singleLyricsCache.put(cacheKey, transcript)
                markNotFound(cacheKey, transcript == null)
                return transcript ?: LyricsResult(providerName = "", lyrics = LYRICS_NOT_FOUND)
            }

            if (prioritizeWordSynced) {
                GlobalLog.append(
                    Log.DEBUG,
                    "LyricsHelper",
                    "PrioritizeWordSynced=on: querying the word-synced providers for word-synced lyrics",
                )
                val wordSyncedResult = tryFetchWordSyncedFromPriorityProviders(mediaMetadata)
                if (wordSyncedResult != null && isMeaningfulLyrics(wordSyncedResult.lyrics)) {
                    GlobalLog.append(
                        Log.DEBUG,
                        "LyricsHelper",
                        "Word-synced lyrics found via ${wordSyncedResult.providerName}",
                    )
                    singleLyricsCache.put(cacheKey, wordSyncedResult)
                    return wordSyncedResult
                }
                GlobalLog.append(
                    Log.DEBUG,
                    "LyricsHelper",
                    "No word-synced lyrics from priority providers, falling back to normal priority flow",
                )
            }

            val ordered =
                orderedProviders()
                    .filter { it.isEnabled(context) }
                    .filter { supportsMediaId(it, mediaMetadata.id) }
            val providers = if (preferredProviderOnly) ordered.take(1) else ordered

            val result = fetchPriorityLyricsResult(providers, mediaMetadata)
            if (isMeaningfulLyrics(result.lyrics)) {
                singleLyricsCache.put(cacheKey, result)
            }
            if (!preferredProviderOnly && providers.isNotEmpty()) {
                markNotFound(cacheKey, result.lyrics == LYRICS_NOT_FOUND)
            }

            return result
        }

        /** What is said in an episode. The lyrics providers would answer with a song of the same name. */
        private suspend fun transcriptOf(
            mediaId: String,
            showId: String?,
        ): LyricsResult? {
            if (mediaId.isPodcastMediaId()) {
                return PodcastNetwork.directory
                    .transcript(mediaId, showId.orEmpty())
                    ?.let { LyricsResult(providerName = it.source, lyrics = it.lyrics) }
            }
            // An episode of YouTube Music has its captions.
            val captions =
                withContext(Dispatchers.IO) {
                    withTimeoutOrNull(PROVIDER_TIMEOUT_MS) { YouTubeSubtitleLyricsProvider.getLyrics(mediaId, "", "", null, 0).getOrNull() }
                }
            return captions?.takeIf(::isMeaningfulLyrics)?.let { LyricsResult(YouTubeSubtitleLyricsProvider.name, it) }
        }

        private suspend fun tryFetchWordSyncedFromPriorityProviders(
            mediaMetadata: MediaMetadata,
        ): LyricsResult? {
            val wordSyncCapable: List<LyricsProvider> =
                listOf(
                    BetterLyricsProvider,
                    YouLyPlusLyricsProvider,
                    UnisonLyricsProvider,
                    AppleMusicAccountLyricsProvider,
                    KuGouLyricsProvider,

                    LrcRedLyricsProvider,
                    BiniLyricsProvider,
                    PaxSenixAppleMusicLyricsProvider,
                    PaxSenixMusixmatchLyricsProvider,
                    SimpMusicLyricsProvider,
                ).filter { it.isEnabled(context) && supportsMediaId(it, mediaMetadata.id) }

            val artist = mediaMetadata.artists.joinToString { it.name }
            val results =
                supervisorScope {
                    wordSyncCapable
                        .map { provider ->
                            async(Dispatchers.IO) {
                                val lyrics =
                                    withTimeoutOrNull(WORD_SYNC_PROVIDER_TIMEOUT_MS) {
                                        fetchProviderLyrics(provider, mediaMetadata, artist)
                                    }
                                if (lyrics == null) {
                                    GlobalLog.append(
                                        Log.DEBUG,
                                        "LyricsHelper",
                                        "${provider.name} returned no lyrics (timeout or error)",
                                    )
                                    null
                                } else {
                                    val isWordSynced = LyricsUtils.hasWordSyncedLyrics(lyrics)
                                    GlobalLog.append(
                                        Log.DEBUG,
                                        "LyricsHelper",
                                        "${provider.name} returned lyrics (word-synced=$isWordSynced, length=${lyrics.length})",
                                    )
                                    provider.name to lyrics
                                }
                            }
                        }.mapNotNull { it.await() }
                }

            val wordSynced =
                LyricsConsensus
                    .agreeing(results, mediaMetadata.title, { it.first }, { it.second })
                    .filter { LyricsUtils.hasWordSyncedLyrics(it.second) }
            if (wordSynced.isEmpty()) return null

            val first =
                wordSynced
                    .sortedBy { LyricsUncensor.maskedWordCount(it.second) }
                    .firstOrNull { !LyricsUtils.isLikelyTruncated(it.second, mediaMetadata.duration) }
                    ?: return null
            return LyricsResult(providerName = first.first, lyrics = first.second)
        }

        suspend fun getAllLyrics(
            mediaId: String,
            songTitle: String,
            songArtists: String,
            songAlbum: String?,
            duration: Int,
            forceRefresh: Boolean = false,
            callback: (LyricsResult) -> Unit,
        ) {
            val cacheKey = lyricsCacheKey(songTitle, songArtists, duration)
            if (forceRefresh) {
                invalidateCache(cacheKey)
            } else {
                cache.get(cacheKey)?.let { results ->
                    results.forEach(callback)
                    return
                }
            }

            val isNetworkAvailable =
                try {
                    networkConnectivity.isCurrentlyConnected()
                } catch (e: Exception) {
                    true
                }

            if (!isNetworkAvailable) {
                return
            }

            if (mediaId.isPodcastMediaId()) {
                transcriptOf(mediaId, null)?.let(callback)
                return
            }

            val allResult = mutableListOf<LyricsResult>()
            val providers = orderedProviders().filter { it.isEnabled(context) && supportsMediaId(it, mediaId) }

            withContext(Dispatchers.IO) {
                supervisorScope {
                    providers.map { provider ->
                        async {
                            try {
                                withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
                                    provider.getAllLyrics(mediaId, songTitle.forLyricsSearch(), songArtists, songAlbum, duration) lyricsCallback@{ lyrics ->
                                        val normalizedLyrics = LyricsUtils.lyricsOrNotFound(lyrics)
                                        if (normalizedLyrics == LYRICS_NOT_FOUND) return@lyricsCallback
                                        val result = LyricsResult(provider.name, normalizedLyrics)
                                        synchronized(allResult) {
                                            allResult += result
                                        }
                                        callback(result)
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                reportException(e)
                            }
                        }
                    }.forEach { it.await() }
                }
            }
            val found = synchronized(allResult) { allResult.toList() }
            if (found.isNotEmpty()) cache.put(cacheKey, found)
        }

        private suspend fun fetchCandidates(
            providers: List<LyricsProvider>,
            mediaMetadata: MediaMetadata,
            timeoutMs: Long,
        ): List<LyricsRanking.Candidate> {
            if (providers.isEmpty()) return emptyList()
            val artist = mediaMetadata.artists.joinToString { it.name }
            return supervisorScope {
                providers
                    .map { provider ->
                        async(Dispatchers.IO) {
                            val lyrics =
                                withTimeoutOrNull(timeoutMs) {
                                    fetchProviderLyrics(provider, mediaMetadata, artist)
                                }
                            if (lyrics == null) null else LyricsRanking.Candidate(provider.name, lyrics)
                        }
                    }.mapNotNull { it.await() }
            }
        }

        private suspend fun fetchCandidatesProgressive(
            providers: List<LyricsProvider>,
            mediaMetadata: MediaMetadata,
            timeoutMs: Long,
        ): List<LyricsRanking.Candidate> {
            if (providers.isEmpty()) return emptyList()
            val artist = mediaMetadata.artists.joinToString { it.name }
            val duration = mediaMetadata.duration
            val channel = Channel<List<Pair<Int, LyricsRanking.Candidate>>>(Channel.UNLIMITED)
            val jobs =
                providers.mapIndexed { index, provider ->
                    inFlightScope.launch {
                        val lyrics =
                            withTimeoutOrNull(timeoutMs) {
                                fetchProviderLyrics(provider, mediaMetadata, artist)
                            }
                        channel.trySend(
                            lyrics?.let { listOf(index to LyricsRanking.Candidate(provider.name, it)) }.orEmpty(),
                        )
                    }
                }
            val collected = mutableListOf<Pair<Int, LyricsRanking.Candidate>>()
            try {
                var remaining = providers.size
                var graceDeadline = 0L
                var confirmationDeadline = 0L
                while (remaining > 0) {
                    val message =
                        if (graceDeadline == 0L) {
                            channel.receive()
                        } else {
                            val now = SystemClock.elapsedRealtime()
                            if (now >= graceDeadline) {
                                if (hasConfirmedCandidate(collected) || now >= confirmationDeadline) break
                                graceDeadline = confirmationDeadline
                            }
                            val left = graceDeadline - SystemClock.elapsedRealtime()
                            if (left <= 0L) break
                            withTimeoutOrNull(left) { channel.receive() } ?: continue
                        }
                    remaining--
                    val entry = message.firstOrNull() ?: continue
                    collected += entry
                    val lyrics = entry.second.lyrics
                    val complete =
                        !LyricsUtils.isLikelyTruncated(lyrics, duration) &&
                            !LyricsUtils.isLikelyTooLong(lyrics, duration)
                    if (!complete) continue
                    val tier = LyricsRanking.syncTier(lyrics)
                    val confirmed =
                        LyricsConsensus.isConfirmed(
                            candidate = lyrics,
                            provider = entry.second.providerName,
                            others = collected.filter { it !== entry }.map { it.second.lyrics },
                        )
                    if (tier == LyricsRanking.TIER_WORD_SYNCED && LyricsRanking.residualMaskedWords(lyrics) == 0 && confirmed) break
                    if (tier >= LyricsRanking.TIER_LINE_SYNCED && graceDeadline == 0L) {
                        val now = SystemClock.elapsedRealtime()
                        graceDeadline = now + EARLY_RESULT_GRACE_MS
                        confirmationDeadline = now + CONFIRMATION_WAIT_MS
                    }
                }
            } finally {
                jobs.forEach { it.cancel() }
                channel.close()
            }
            return collected.sortedBy { it.first }.map { it.second }
        }

        private fun hasConfirmedCandidate(collected: List<Pair<Int, LyricsRanking.Candidate>>): Boolean {
            val lyrics = collected.map { it.second }
            return lyrics.any { candidate ->
                LyricsRanking.isSynced(candidate.lyrics) &&
                    LyricsConsensus.isConfirmed(
                        candidate = candidate.lyrics,
                        provider = candidate.providerName,
                        others = lyrics.filter { it !== candidate }.map { it.lyrics },
                    )
            }
        }

        private suspend fun fetchPriorityLyricsResult(
            providers: List<LyricsProvider>,
            mediaMetadata: MediaMetadata,
        ): LyricsResult {
            val candidates = fetchCandidatesProgressive(providers, mediaMetadata, PROVIDER_TIMEOUT_MS)
            candidates.forEach { candidate ->
                GlobalLog.append(
                    Log.DEBUG,
                    "LyricsHelper",
                    "${candidate.providerName}: sync tier ${LyricsRanking.syncTier(candidate.lyrics)}",
                )
            }
            val best =
                LyricsRanking.pickBest(candidates, mediaMetadata.duration, mediaMetadata.title)
                    ?: return LyricsResult(providerName = "", lyrics = LYRICS_NOT_FOUND)
            return LyricsResult(providerName = best.providerName, lyrics = best.lyrics)
        }

        suspend fun findSyncedUpgrade(mediaMetadata: MediaMetadata): LyricsResult? {
            if (mediaMetadata.isPodcast) return null
            val isNetworkAvailable =
                try {
                    networkConnectivity.isCurrentlyConnected()
                } catch (e: Exception) {
                    true
                }
            if (!isNetworkAvailable) return null
            val providers =
                orderedProviders()
                    .filter { it.isEnabled(context) }
                    .filter { supportsMediaId(it, mediaMetadata.id) }
            val fetched =
                fetchCandidates(providers, mediaMetadata, UPGRADE_PROVIDER_TIMEOUT_MS)
                    .filter { isMeaningfulLyrics(it.lyrics) }
            val synced =
                LyricsConsensus
                    .agreeing(fetched, mediaMetadata.title, { it.providerName }, { it.lyrics })
                    .filter { LyricsRanking.isSynced(it.lyrics) }
            val best = LyricsRanking.pickBest(synced, mediaMetadata.duration, mediaMetadata.title) ?: return null
            if (!LyricsRanking.isSynced(best.lyrics)) return null
            val result = LyricsResult(providerName = best.providerName, lyrics = best.lyrics)
            singleLyricsCache.put(mediaMetadata.lyricsCacheKey, result)
            return result
        }

        private suspend fun fetchProviderLyrics(
            provider: LyricsProvider,
            mediaMetadata: MediaMetadata,
            artist: String,
        ): String? =
            try {
                provider
                    .getLyrics(
                        mediaMetadata.id,
                        mediaMetadata.title.forLyricsSearch(),
                        artist,
                        mediaMetadata.album?.title,
                        mediaMetadata.duration,
                        mediaMetadata.isrc,
                    ).fold(
                        onSuccess = { lyrics ->
                            LyricsUtils.lyricsOrNotFound(lyrics).takeIf { it != LYRICS_NOT_FOUND }
                        },
                        onFailure = {
                            reportException(it)
                            null
                        },
                    )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportException(e)
                null
            }

        private suspend fun orderedProviders(): List<LyricsProvider> {
            val orderStr = context.dataStore.data.first()[LyricsProviderOrderKey]
            val orderedEnums = deserializeLyricsProviderOrder(orderStr)
            val providerMap: Map<PreferredLyricsProvider, LyricsProvider> =
                mapOf(
                    PreferredLyricsProvider.LRC_RED to LrcRedLyricsProvider,
                    PreferredLyricsProvider.BINI_LYRICS to BiniLyricsProvider,
                    PreferredLyricsProvider.BETTER_LYRICS to BetterLyricsProvider,
                    PreferredLyricsProvider.BETTER_LYRICS_PORTATO to BetterLyricsPortatoProvider,
                    PreferredLyricsProvider.YOULY_PLUS to YouLyPlusLyricsProvider,
                    PreferredLyricsProvider.PAXSENIX to PaxSenixAppleMusicLyricsProvider,
                    PreferredLyricsProvider.PAXSENIX_SPOTIFY to PaxSenixSpotifyLyricsProvider,
                    PreferredLyricsProvider.PAXSENIX_MUSIXMATCH to PaxSenixMusixmatchLyricsProvider,
                    PreferredLyricsProvider.SIMP_MUSIC to SimpMusicLyricsProvider,

                    PreferredLyricsProvider.LRCLIB to LrcLibLyricsProvider,
                    PreferredLyricsProvider.KUGOU to KuGouLyricsProvider,
                    PreferredLyricsProvider.MEGALOBIZ to MegalobizLyricsProvider,

                    PreferredLyricsProvider.APPLE_MUSIC to AppleMusicAccountLyricsProvider,
                    PreferredLyricsProvider.UNISON to UnisonLyricsProvider,
                    PreferredLyricsProvider.MUSIXMATCH_EXPERIMENTAL to MusixmatchExperimentalLyricsProvider,
                    PreferredLyricsProvider.GENIUS to GeniusLyricsProvider,
                )
            val userOrdered = orderedEnums.mapNotNull { providerMap[it] }
            val rest = baseProviders.filterNot { it in userOrdered }
            return userOrdered + rest
        }

        private fun isMeaningfulLyrics(lyrics: String): Boolean = LyricsUtils.hasMeaningfulLyricsContent(lyrics)

        private fun supportsMediaId(
            provider: LyricsProvider,
            mediaId: String,
        ): Boolean {
            val isNonYouTubeId = (mediaId.isTelegramMediaId() || mediaId.isPlexMediaId() || mediaId.isRadioMediaId() || mediaId.isPodcastMediaId()) || mediaId.isLocalMediaId()
            if (!isNonYouTubeId) return true

            return provider !is YouTubeLyricsProvider &&
                provider !is YouTubeSubtitleLyricsProvider &&

                provider !is SimpMusicLyricsProvider
        }

        fun clearCache() {
            cache.evictAll()
            singleLyricsCache.evictAll()
            synchronized(notFoundAt) { notFoundAt.clear() }
        }

        suspend fun testAllProviders(): List<LyricsProviderTestResult> {
            val testTitle = "Shape of You"
            val testArtist = "Ed Sheeran"
            val testDuration = 233
            val testId = "test-ed-sheeran-shape-of-you"

            val enabled = baseProviders.filter { it.isEnabled(context) }
            return coroutineScope {
                enabled.map { provider ->
                    async(Dispatchers.IO) {
                        fun classify(result: Result<String>?): LyricsProviderTestOutcome =
                            when {
                                result == null -> LyricsProviderTestOutcome.TIMEOUT
                                result.isFailure -> LyricsProviderTestOutcome.FAILED
                                result.getOrNull().isNullOrBlank() ||
                                    result.getOrNull() == LYRICS_NOT_FOUND -> LyricsProviderTestOutcome.NO_MATCH
                                else -> LyricsProviderTestOutcome.OK
                            }

                        val outcome =
                            try {
                                val first =
                                    withTimeoutOrNull(PROVIDER_TEST_TIMEOUT_MS) {
                                        provider.getLyrics(testId, testTitle, testArtist, null, testDuration)
                                    }.let(::classify)
                                if (first == LyricsProviderTestOutcome.OK || first == LyricsProviderTestOutcome.NO_MATCH) {
                                    first
                                } else {
                                    val second =
                                        withTimeoutOrNull(PROVIDER_TEST_RETRY_TIMEOUT_MS) {
                                            provider.getLyrics(testId, testTitle, testArtist, null, testDuration)
                                        }.let(::classify)
                                    if (second == LyricsProviderTestOutcome.OK || second == LyricsProviderTestOutcome.NO_MATCH) {
                                        second
                                    } else {
                                        first
                                    }
                                }
                            } catch (_: CancellationException) {
                                throw CancellationException()
                            } catch (_: Throwable) {
                                LyricsProviderTestOutcome.FAILED
                            }
                        LyricsProviderTestResult(
                            providerName = provider.name,
                            outcome = outcome,
                        )
                    }
                }.awaitAll()
            }
        }

        private fun invalidateCache(cacheKey: String) {
            cache.remove(cacheKey)
            singleLyricsCache.remove(cacheKey)
            markNotFound(cacheKey, false)
        }

        private val MediaMetadata.lyricsCacheKey: String
            get() =
                lyricsCacheKey(
                    title = title,
                    artists = artists.joinToString { it.name },
                    durationSeconds = duration,
                )

        private fun lyricsCacheKey(
            title: String,
            artists: String,
            durationSeconds: Int = 0,
        ): String {
            val base = "$artists-$title".replace(" ", "")
            return if (durationSeconds > 0) "$base#${durationSeconds / LYRICS_KEY_DURATION_BUCKET_SECONDS}" else base
        }

        companion object {
            private const val MAX_CACHE_SIZE = 16
            private const val LYRICS_KEY_DURATION_BUCKET_SECONDS = 15

            private const val PROVIDER_TIMEOUT_MS = 8_000L
            private const val EARLY_RESULT_GRACE_MS = 2_000L
            private const val CONFIRMATION_WAIT_MS = 5_000L
            private const val NOT_FOUND_RETRY_DELAY_MS = 10 * 60_000L

            private const val WORD_SYNC_PROVIDER_TIMEOUT_MS = 15_000L
            private const val UPGRADE_PROVIDER_TIMEOUT_MS = 15_000L

            private const val PROVIDER_TEST_TIMEOUT_MS = 12_000L

            private const val PROVIDER_TEST_RETRY_TIMEOUT_MS = 20_000L
        }
    }

data class LyricsResult(
    val providerName: String,
    val lyrics: String,
)

enum class LyricsProviderTestOutcome {
    OK,
    NO_MATCH,
    TIMEOUT,
    FAILED,
}

data class LyricsProviderTestResult(
    val providerName: String,
    val outcome: LyricsProviderTestOutcome,
)
