/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.viewmodels

import moe.rukamori.archivetune.search.SearchFailureKind
import moe.rukamori.archivetune.search.SearchFallback
import moe.rukamori.archivetune.search.SearchTimeoutException
import moe.rukamori.archivetune.search.LibrarySongs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import moe.rukamori.archivetune.search.YouTubeSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.rukamori.archivetune.innertube.models.isMusicVideoItem
import timber.log.Timber
import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.aicontentfilter.AiContentFilterPolicy
import moe.rukamori.archivetune.aicontentfilter.FilterAiContentUseCase
import moe.rukamori.archivetune.aicontentfilter.LoadAiContentFilterPolicyUseCase
import moe.rukamori.archivetune.constants.HideExplicitKey
import moe.rukamori.archivetune.constants.ShowVideosInSearchKey
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.YouTube.SearchFilter.Companion.FILTER_ALBUM
import moe.rukamori.archivetune.innertube.YouTube.SearchFilter.Companion.FILTER_ARTIST
import moe.rukamori.archivetune.innertube.YouTube.SearchFilter.Companion.FILTER_COMMUNITY_PLAYLIST
import moe.rukamori.archivetune.innertube.YouTube.SearchFilter.Companion.FILTER_FEATURED_PLAYLIST
import moe.rukamori.archivetune.innertube.YouTube.SearchFilter.Companion.FILTER_SONG
import moe.rukamori.archivetune.constants.SearchProvider
import moe.rukamori.archivetune.innertube.YouTube.SearchFilter.Companion.FILTER_VIDEO
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.innertube.models.filterExplicit
import moe.rukamori.archivetune.innertube.models.filterVideo
import moe.rukamori.archivetune.innertube.pages.SearchSummary
import moe.rukamori.archivetune.innertube.pages.SearchSummaryPage
import moe.rukamori.archivetune.spotify.SpotifyGapFinder
import moe.rukamori.archivetune.spotify.SpotifyGaps
import moe.rukamori.archivetune.spotify.withSpotifyGaps
import moe.rukamori.archivetune.models.ItemsPage
import moe.rukamori.archivetune.ui.screens.search.OnlineSearchProviderArgument
import moe.rukamori.archivetune.ui.screens.search.OnlineSearchResultArgument
import moe.rukamori.archivetune.ui.screens.search.decodeOnlineSearchQuery
import moe.rukamori.archivetune.extensions.toEnum
import moe.rukamori.archivetune.constants.PauseSearchHistoryKey
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.utils.ExplicitDuplicates.dropCleanTwins
import moe.rukamori.archivetune.utils.SongVersions
import moe.rukamori.archivetune.utils.SongVersions.dropSingleTwins
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.utils.get
import moe.rukamori.archivetune.utils.reportException
import javax.inject.Inject
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.setValue

enum class OnlineSearchSort {
    DEFAULT,
    VIEWS,
}

val PODCAST_SEARCH_FILTER = YouTube.SearchFilter("CLIENT_PODCASTS_CATEGORY")

private const val SUMMARY_FAILURE_KEY = "summary"
private const val SUGGESTED_ARTISTS_WAIT_MS = 1_500L
private const val MAX_OFFLINE_RETRIES = 20
private const val SLOW_SEARCH_MS = 5_000L
private val AUTO_RETRY_DELAYS_MS = longArrayOf(4_000L, 15_000L, 45_000L)

private fun YTItem.isPodcastEpisode(): Boolean {
    val musicVideoType =
        (this as? SongItem)
            ?.endpoint
            ?.watchEndpointMusicSupportedConfigs
            ?.watchEndpointMusicConfig
            ?.musicVideoType
    return musicVideoType != null && musicVideoType.startsWith("MUSIC_VIDEO_TYPE_PODCAST")
}

@HiltViewModel
class OnlineSearchViewModel
    @Inject
    constructor(
        @ApplicationContext val context: Context,
        savedStateHandle: SavedStateHandle,
        private val loadAiContentFilterPolicy: LoadAiContentFilterPolicyUseCase,
        private val filterAiContent: FilterAiContentUseCase,
        private val spotifyGapFinder: SpotifyGapFinder,
        private val database: MusicDatabase,
    ) : ViewModel() {
        val query =
            decodeOnlineSearchQuery(
                savedStateHandle.get<String>(OnlineSearchResultArgument).orEmpty(),
            )
        val searchProvider: SearchProvider =
            savedStateHandle
                .get<String>(OnlineSearchProviderArgument)
                .toEnum(SearchProvider.YOUTUBE)
        val filter = MutableStateFlow<YouTube.SearchFilter?>(null)
        var summaryPage by mutableStateOf<SearchSummaryPage?>(null)
        val viewStateMap = mutableStateMapOf<String, ItemsPage?>()
        val failedFilters = mutableStateSetOf<String>()
        var loadMoreFailed by mutableStateOf(false)
            private set

        /** Why the last search failed, for the message on screen. */
        var failureKind by mutableStateOf(SearchFailureKind.OTHER)
            private set

        /** True when what is shown comes from [YouTubeSearch.fallback] instead of a real search. */
        var isDegraded by mutableStateOf(false)
            private set

        /** Searches of the "all" page still running: its error must wait for all of them. */
        var allModeLoads by mutableIntStateOf(0)
            private set
        private val degradedFilters = mutableSetOf<String>()
        private val fallbackMutex = Mutex()
        private var fallbackLoaded = false
        private var fallbackResults: SearchFallback.Results? = null
        private var autoRetryJob: Job? = null
        private var autoRetries = 0
        private var loadGeneration = 0
        private var isLoadingMore = false

        /** In screen order. Each step waits for the one before, so one search is never a burst. */
        private val allModeSteps =
            listOf(
                listOf(FILTER_SONG, FILTER_VIDEO),
                listOf(FILTER_ALBUM, FILTER_ARTIST),
                listOf(FILTER_COMMUNITY_PLAYLIST, FILTER_FEATURED_PLAYLIST),
            )
        private var suggestedArtistsCache: List<ArtistItem>? = null
        private var spotifyGapsCache: SpotifyGaps? = null
        private val spotifyGapsMutex = Mutex()
        private var isSummaryLoading = false
        private val pendingReplacement = mutableSetOf<String>()
        private var replaceSummary = false
        private val loadingFilters = mutableSetOf<String>()

        init {
            val historyQuery = query.trim()
            if (historyQuery.isNotEmpty()) {
                viewModelScope.launch {
                    if (!context.dataStore.get(PauseSearchHistoryKey, false)) {
                        database.query { recordSearchQuery(historyQuery) }
                    }
                }
            }
            if (searchProvider == SearchProvider.YOUTUBE) {
                viewModelScope.launch {
                    filter.collect { selectedFilter -> loadFor(selectedFilter) }
                }
                viewModelScope.launch {
                    context.dataStore.data
                        .map { it[ShowVideosInSearchKey] ?: false }
                        .distinctUntilChanged()
                        .drop(1)
                        .collect {
                            loadGeneration++
                            summaryPage = null
                            viewStateMap.clear()
                            failedFilters.clear()
                            loadMoreFailed = false
                            isLoadingMore = false
                            loadingFilters.clear()
                            isSummaryLoading = false
                            clearDegraded()
                            loadFor(filter.value)
                        }
                }
            }
        }

        fun retry() {
            autoRetries = 0
            reload()
        }

        private fun reload() {
            autoRetryJob?.cancel()
            autoRetryJob = null
            // Partial results stay on screen until the real ones replace them.
            degradedFilters.forEach { key -> if (key != SUMMARY_FAILURE_KEY) pendingReplacement += key }
            replaceSummary = replaceSummary || SUMMARY_FAILURE_KEY in degradedFilters
            degradedFilters.clear()
            fallbackLoaded = false
            fallbackResults = null
            failedFilters.clear()
            loadFor(filter.value)
        }

        private fun clearDegraded() {
            autoRetryJob?.cancel()
            autoRetryJob = null
            autoRetries = 0
            degradedFilters.clear()
            pendingReplacement.clear()
            replaceSummary = false
            fallbackLoaded = false
            fallbackResults = null
            isDegraded = false
        }

        /** An error page with nothing on it tries again by itself a few times. */
        private fun scheduleAutoRetry() {
            // A lost connection can last: keep trying, slowly, until the network is back.
            val limit = if (failureKind == SearchFailureKind.OFFLINE) MAX_OFFLINE_RETRIES else AUTO_RETRY_DELAYS_MS.size
            if (autoRetryJob?.isActive == true || autoRetries >= limit) return
            val waitMs = AUTO_RETRY_DELAYS_MS[autoRetries.coerceAtMost(AUTO_RETRY_DELAYS_MS.lastIndex)]
            autoRetryJob =
                viewModelScope.launch {
                    delay(waitMs)
                    val current = filter.value
                    val nothingShown =
                        if (current == null) {
                            summaryPage == null && viewStateMap.values.none { it?.items?.isNotEmpty() == true }
                        } else {
                            viewStateMap[current.value] == null
                        }
                    autoRetryJob = null
                    if (!nothingShown || failedFilters.isEmpty()) return@launch
                    autoRetries++
                    reload()
                }
        }

        private fun noteFailure(
            key: String,
            error: Throwable?,
        ) {
            failureKind = YouTubeSearch.traffic.kindOf(error)
            failedFilters.add(key)
            scheduleAutoRetry()
        }

        private fun loadFor(selectedFilter: YouTube.SearchFilter?) {
            if (query.isBlank()) {
                summaryPage = SearchSummaryPage(emptyList())
                selectedFilter?.let { viewStateMap[it.value] = ItemsPage(emptyList(), null) }
                return
            }
            if (selectedFilter == null) {
                allModeLoads++
                viewModelScope.launch {
                    try {
                        coroutineScope {
                            launch { loadSummaryIfNeeded() }
                            for (step in allModeSteps) {
                                coroutineScope {
                                    step.forEach { stepFilter -> launch { loadFilterIfNeeded(stepFilter) } }
                                }
                                // Without a network the next steps would only delay the message.
                                if (FILTER_SONG.value in failedFilters && failureKind == SearchFailureKind.OFFLINE) break
                            }
                        }
                    } finally {
                        allModeLoads--
                    }
                }
            } else {
                viewModelScope.launch {
                    loadFilterIfNeeded(selectedFilter)
                }
            }
        }

        private suspend fun fallback(error: Throwable): SearchFallback.Results? {
            // A search that took too long says nothing about the much smaller suggestions.
            if (error !is SearchTimeoutException && YouTubeSearch.traffic.kindOf(error) == SearchFailureKind.OFFLINE) return null
            return fallbackResults()
        }

        private suspend fun fallbackResults(): SearchFallback.Results? =
            fallbackMutex.withLock {
                if (!fallbackLoaded) {
                    val found = YouTubeSearch.fallback(query)
                    fallbackResults = found ?: SearchFallback.assemble(LibrarySongs.matching(database, query), null)
                    fallbackLoaded = true
                    Timber.tag("Search").i("Results without a search: suggestions=%b items=%d", found != null, fallbackResults?.top?.size ?: 0)
                }
                fallbackResults
            }

        /** On a slow network, shows the lighter suggestions while the real search is still on its way. */
        private fun CoroutineScope.showWhileSlow(
            key: String,
            generation: Int,
            pick: (SearchFallback.Results) -> List<YTItem>,
            isEmpty: () -> Boolean,
            show: (List<YTItem>) -> Unit,
        ): Job =
            launch {
                delay(SLOW_SEARCH_MS)
                if (!isEmpty()) return@launch
                val items = fallbackResults()?.let(pick)?.shown(loadAiContentFilterPolicy()).orEmpty()
                if (items.isEmpty() || generation != loadGeneration || !isEmpty()) return@launch
                show(items)
                noteDegraded(key, SearchTimeoutException())
            }

        private fun SearchFallback.Results.itemsFor(filter: YouTube.SearchFilter): List<YTItem> =
            when (filter) {
                FILTER_SONG -> songs.filterNot { it.isMusicVideoItem }
                FILTER_VIDEO -> songs.filter { it.isMusicVideoItem }
                FILTER_ALBUM -> albums
                FILTER_ARTIST -> artists
                FILTER_COMMUNITY_PLAYLIST -> playlists
                else -> emptyList()
            }

        private fun <T : YTItem> List<T>.shown(policy: AiContentFilterPolicy): List<YTItem> =
            filterAiContent(
                distinctBy { it.id }
                    .filterExplicit(context.dataStore.get(HideExplicitKey, false))
                    .filterVideo(!context.dataStore.get(ShowVideosInSearchKey, false))
                    .dropCleanTwins(),
                policy,
            )

        private suspend fun spotifyGaps(known: List<YTItem>): SpotifyGaps =
            spotifyGapsMutex.withLock {
                spotifyGapsCache?.let { return@withLock it }
                val gaps =
                    try {
                        spotifyGapFinder.missingForSearch(
                            query = query,
                            known = known,
                            hideExplicit = context.dataStore.get(HideExplicitKey, false),
                        )
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Throwable) {
                        SpotifyGaps.EMPTY
                    }
                spotifyGapsCache = gaps
                gaps
            }

        private suspend fun withSpotifyOnlyItems(
            filter: YouTube.SearchFilter,
            items: List<YTItem>,
        ): List<YTItem> {
            if (filter != FILTER_SONG && filter != FILTER_ALBUM) return items
            val gaps = spotifyGaps((items + viewStateMap.values.flatMap { it?.items.orEmpty() }).distinctBy { it.id })
            if (gaps.isEmpty) return items
            return if (filter == FILTER_SONG) {
                items.withSpotifyGaps(gaps.songs)
            } else {
                items.withSpotifyGaps(gaps.albums)
            }
        }

        /** Artists YouTube suggests for the words typed; optional, so it never holds the results back for long. */
        private suspend fun suggestedArtists(): List<ArtistItem> {
            suggestedArtistsCache?.let { return it }
            return withTimeoutOrNull(SUGGESTED_ARTISTS_WAIT_MS) {
                val page = YouTubeSearch.searchSuggestions(query).getOrNull()
                page
                    ?.recommendedItems
                    ?.filterIsInstance<ArtistItem>()
                    .orEmpty()
                    .distinctBy { it.id }
                    .take(3)
                    .also { if (page != null) suggestedArtistsCache = it }
            }.orEmpty()
        }

        private suspend fun loadSummaryIfNeeded() {
            if ((summaryPage != null && !replaceSummary) || isSummaryLoading) return

            isSummaryLoading = true
            val generation = loadGeneration
            failedFilters.remove(SUMMARY_FAILURE_KEY)
            try {
                coroutineScope {
                    val extraArtistsJob = async { suggestedArtists() }
                    val slowJob =
                        showWhileSlow(
                            SUMMARY_FAILURE_KEY,
                            generation,
                            pick = { it.top },
                            isEmpty = { summaryPage == null },
                            show = { summaryPage = topResultsPage(it) },
                        )
                    val search = YouTubeSearch.searchSummary(query)
                    slowJob.cancelAndJoin()
                    search
                        .onSuccess { page ->
                            val policy = loadAiContentFilterPolicy()
                            val extraArtists = extraArtistsJob.await()
                            // The page only shows the first shelf: the others come from the filtered searches.
                            val top =
                                page
                                    .filterExplicit(context.dataStore.get(HideExplicitKey, false))
                                    .filterVideo(!context.dataStore.get(ShowVideosInSearchKey, false))
                                    .summaries
                                    .firstOrNull()
                            val items =
                                filterAiContent(
                                    (extraArtists + top?.items.orEmpty())
                                        .distinctBy { it.id }
                                        .dropCleanTwins()
                                        .let { SongVersions.withKnownAlbumVersions(it) }
                                        .dropSingleTwins(),
                                    policy,
                                )
                            if (generation == loadGeneration) {
                                summaryPage = topResultsPage(items)
                                replaceSummary = false
                                noteRecovered(SUMMARY_FAILURE_KEY)
                            }
                        }.onFailure { error ->
                            extraArtistsJob.cancel()
                            report(error)
                            val policy = loadAiContentFilterPolicy()
                            val items = fallback(error)?.top?.shown(policy).orEmpty()
                            if (generation != loadGeneration) return@onFailure
                            if (items.isNotEmpty()) summaryPage = topResultsPage(items)
                            replaceSummary = false
                            if (summaryPage != null) {
                                noteDegraded(SUMMARY_FAILURE_KEY, error)
                            } else {
                                noteFailure(SUMMARY_FAILURE_KEY, error)
                            }
                        }
                }
            } finally {
                if (generation == loadGeneration) isSummaryLoading = false
            }
        }

        private fun topResultsPage(items: List<YTItem>) =
            SearchSummaryPage(if (items.isEmpty()) emptyList() else listOf(SearchSummary("Top results", items)))

        private fun noteDegraded(
            key: String,
            error: Throwable?,
        ) {
            failureKind = YouTubeSearch.traffic.kindOf(error)
            degradedFilters += key
            isDegraded = true
        }

        private fun noteRecovered(key: String) {
            degradedFilters -= key
            isDegraded = degradedFilters.isNotEmpty() || pendingReplacement.isNotEmpty()
        }

        private fun report(error: Throwable) {
            // A refusal hits every search at once: one line in the log is enough.
            if (YouTubeSearch.traffic.kindOf(error) == SearchFailureKind.BLOCKED) {
                Timber.tag("Search").w("YouTube refuses searches for now: %s", YouTubeSearch.describe(error))
            } else {
                Timber.tag("Search").w("Search failed: %s", YouTubeSearch.describe(error))
                reportException(error)
            }
        }

        private suspend fun loadFilterIfNeeded(filter: YouTube.SearchFilter) {
            val filterKey = filter.value
            if (viewStateMap.containsKey(filterKey) && filterKey !in pendingReplacement) return
            if (!loadingFilters.add(filterKey)) return

            val generation = loadGeneration
            failedFilters.remove(filterKey)
            try {
                if (filter == PODCAST_SEARCH_FILTER) {
                    loadPodcastFilter()
                    return
                }
                if (filter == FILTER_VIDEO && !context.dataStore.get(ShowVideosInSearchKey, false)) {
                    viewStateMap[filterKey] = ItemsPage(emptyList(), null)
                    return
                }
                val search =
                    coroutineScope {
                        val slowJob =
                            showWhileSlow(
                                filterKey,
                                generation,
                                pick = { it.itemsFor(filter) },
                                isEmpty = { viewStateMap[filterKey] == null },
                                show = { viewStateMap[filterKey] = ItemsPage(it, null) },
                            )
                        YouTubeSearch.search(query, filter).also { slowJob.cancelAndJoin() }
                    }
                search
                    .onSuccess { result ->
                        val policy = loadAiContentFilterPolicy()
                        val extraArtists = if (filter == FILTER_ARTIST) suggestedArtists() else emptyList()
                        val items =
                            withContext(Dispatchers.Default) {
                                (extraArtists + result.items)
                                    .shown(policy)
                                    .let { if (filter == FILTER_SONG) SongVersions.withKnownAlbumVersions(it) else it }
                                    .dropSingleTwins()
                            }
                        if (generation != loadGeneration) return@onSuccess
                        viewStateMap[filterKey] = ItemsPage(items, result.continuation)
                        pendingReplacement -= filterKey
                        noteRecovered(filterKey)
                        if (filter == FILTER_SONG || filter == FILTER_ALBUM) {
                            viewModelScope.launch { refine(filter, items, policy, generation) }
                        }
                    }.onFailure { error ->
                        report(error)
                        val policy = loadAiContentFilterPolicy()
                        val items = fallback(error)?.itemsFor(filter)?.shown(policy).orEmpty()
                        if (generation != loadGeneration) return@onFailure
                        pendingReplacement -= filterKey
                        if (items.isNotEmpty()) viewStateMap[filterKey] = ItemsPage(items, null)
                        if (viewStateMap.containsKey(filterKey)) {
                            noteDegraded(filterKey, error)
                        } else {
                            noteFailure(filterKey, error)
                        }
                    }
            } finally {
                if (generation == loadGeneration) loadingFilters.remove(filterKey)
            }
        }

        /** Album versions and Spotify-only items arrive after the results instead of delaying them. */
        private suspend fun refine(
            filter: YouTube.SearchFilter,
            items: List<YTItem>,
            policy: AiContentFilterPolicy,
            generation: Int,
        ) {
            val refined =
                try {
                    val resolved =
                        if (filter == FILTER_SONG) {
                            withContext(Dispatchers.Default) { SongVersions.resolveForDisplay(items).dropSingleTwins() }
                        } else {
                            items
                        }
                    filterAiContent(withSpotifyOnlyItems(filter, resolved), policy)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    reportException(error)
                    return
                }
            if (generation != loadGeneration) return
            val shown = viewStateMap[filter.value] ?: return
            // Someone already scrolled to a next page: leave the list alone.
            if (shown.items !== items || refined.map { it.id } == items.map { it.id }) return
            viewStateMap[filter.value] = ItemsPage(refined, shown.continuation)
        }

        private suspend fun loadPodcastFilter() {
            val generation = loadGeneration
            try {
                val songsResult = YouTubeSearch.search(query, FILTER_SONG)
                val videosResult = YouTubeSearch.search(query, FILTER_VIDEO)
                if (songsResult.isFailure && videosResult.isFailure) {
                    if (generation == loadGeneration) noteFailure(PODCAST_SEARCH_FILTER.value, songsResult.exceptionOrNull())
                    return
                }
                val episodes =
                    (songsResult.getOrNull()?.items.orEmpty() + videosResult.getOrNull()?.items.orEmpty())
                        .filter { it.isPodcastEpisode() }
                        .distinctBy { it.id }
                val aiContentFilterPolicy = loadAiContentFilterPolicy()
                if (generation != loadGeneration) return
                pendingReplacement -= PODCAST_SEARCH_FILTER.value
                viewStateMap[PODCAST_SEARCH_FILTER.value] =
                    ItemsPage(
                        filterAiContent(
                            episodes,
                            aiContentFilterPolicy,
                        ),
                        null,
                    )
            } finally {
                if (generation == loadGeneration) loadingFilters.remove(PODCAST_SEARCH_FILTER.value)
            }
        }

        fun loadMore() {
            val filter = filter.value?.value
            if (isLoadingMore) return
            val generation = loadGeneration
            loadMoreFailed = false
            viewModelScope.launch {
                if (filter == null) return@launch
                val viewState = viewStateMap[filter] ?: return@launch
                val continuation = viewState.continuation
                if (continuation != null) {
                    isLoadingMore = true
                    try {
                        loadMoreInternal(filter, viewState, continuation, generation)
                    } finally {
                        isLoadingMore = false
                    }
                }
            }
        }

        private suspend fun loadMoreInternal(
            filter: String,
            viewState: ItemsPage,
            continuation: String,
            generation: Int,
        ) {
            val searchResult = YouTubeSearch.searchContinuation(continuation).getOrNull()
            if (searchResult == null) {
                if (generation == loadGeneration) loadMoreFailed = true
                return
            }
            if (generation != loadGeneration) return
            val aiContentFilterPolicy = loadAiContentFilterPolicy()
            val continuedItems =
                filterAiContent(
                    searchResult.items
                        .filterExplicit(context.dataStore.get(HideExplicitKey, false))
                        .filterVideo(!context.dataStore.get(ShowVideosInSearchKey, false)),
                    aiContentFilterPolicy,
                )
            if (generation != loadGeneration) return
            viewStateMap[filter] =
                ItemsPage(
                    SongVersions
                        .withKnownAlbumVersions((viewState.items + continuedItems).distinctBy { it.id }.dropCleanTwins())
                        .dropSingleTwins(),
                    searchResult.continuation,
                )
        }

        fun sortedItems(
            items: List<YTItem>,
            sort: OnlineSearchSort = OnlineSearchSort.DEFAULT,
        ): List<YTItem> =
            when (sort) {
                OnlineSearchSort.DEFAULT -> {
                    items
                }

                OnlineSearchSort.VIEWS -> {
                    items
                        .withIndex()
                        .sortedWith(
                            compareByDescending<IndexedValue<YTItem>> {
                                (it.value as? SongItem)?.viewCount ?: Long.MIN_VALUE
                            }.thenBy { it.index },
                        ).map { it.value }
                }
            }
    }
