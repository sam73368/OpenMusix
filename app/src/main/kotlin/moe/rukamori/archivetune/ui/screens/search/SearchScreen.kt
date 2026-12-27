/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

@file:OptIn(ExperimentalFoundationApi::class)

package moe.rukamori.archivetune.ui.screens.search

import moe.rukamori.archivetune.search.SearchPriority
import moe.rukamori.archivetune.search.LibrarySongs
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import moe.rukamori.archivetune.search.YouTubeSearch
import moe.rukamori.archivetune.ui.tv.tvBackButtonFocus
import moe.rukamori.archivetune.ui.tv.tvFocusRing
import moe.rukamori.archivetune.ui.tv.tvFocusTracker
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.ui.component.liquidGlassContentColor
import moe.rukamori.archivetune.ui.component.liquidGlass
import moe.rukamori.archivetune.ui.component.glassSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.ExperimentalFoundationApi
import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.hilt.navigation.compose.hiltViewModel
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.DefaultSearchSourceKey
import moe.rukamori.archivetune.constants.DisableBlurKey
import moe.rukamori.archivetune.constants.SearchProvider
import moe.rukamori.archivetune.constants.SearchSource
import moe.rukamori.archivetune.db.entities.SearchHistory
import moe.rukamori.archivetune.ui.component.SearchSourcePicker
import moe.rukamori.archivetune.ui.screens.LocalSearchHazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import dev.chrisbanes.haze.HazeProgressive
import moe.rukamori.archivetune.viewmodels.SearchHistoryViewModel
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import moe.rukamori.archivetune.ui.component.ItemThumbnail
import moe.rukamori.archivetune.utils.SongVersions
import moe.rukamori.archivetune.utils.SongVersions.dropSingleTwins
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.constants.HideExplicitKey
import moe.rukamori.archivetune.constants.ShowVideosInSearchKey
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.SearchSuggestions
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.innertube.models.filterExplicit
import moe.rukamori.archivetune.innertube.models.filterVideo
import moe.rukamori.archivetune.innertube.pages.SearchSummaryPage
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.models.toMediaMetadata
import moe.rukamori.archivetune.playback.PlayerConnection
import moe.rukamori.archivetune.playback.queues.YouTubeQueue
import moe.rukamori.archivetune.ui.component.YouTubeListItem
import androidx.compose.runtime.setValue

private val SearchHorizontalPadding = 24.dp
private const val RecentsHeightFraction = 0.55f
private val LiveChromeReserve = 84.dp
private const val LiveArtistLimit = 10
private const val LiveSongRefineCount = 3
private const val LiveSearchMinLength = 2
private const val LiveSearchPauseMs = 350L
private const val LiveRefinePauseMs = 900L
private const val LiveMaxPendingSuggestions = 3
private const val LiveLibrarySongLimit = 5
private const val LiveLibraryWaitMs = 700L
private const val LiveSlowSearchMs = 1_500L

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    navController: NavController,
    onSearchQuery: (String) -> Unit,
    onVoiceSearch: () -> Unit = {},
    headerScrollConnection: NestedScrollConnection? = null,
    historyViewModel: SearchHistoryViewModel = hiltViewModel(),
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    BackHandler(enabled = searchQuery.isNotEmpty()) {
        searchQuery = ""
    }
    var searchProvider by rememberEnumPreference(DefaultSearchSourceKey, SearchProvider.YOUTUBE)

    val live = rememberLiveSearchResults(searchQuery, searchProvider)
    val liveSuggestions = live.suggestions
    val liveArtists = live.artists
    val liveSongs = live.songs
    val isTvSearch = moe.rukamori.archivetune.ui.tv.LocalTvLayout.current
    val moodAndGenres =
        if (isTvSearch) {
            null
        } else {
            val moodsViewModel: moe.rukamori.archivetune.viewmodels.MoodAndGenresViewModel = hiltViewModel()
            moodsViewModel.moodAndGenres.collectAsStateWithLifecycle().value
        }

    val onSearchSourceSelection: (SearchSource, SearchProvider) -> Unit = { _, provider ->
        searchProvider = provider
    }
    val recentSearches by historyViewModel.recentSearches.collectAsStateWithLifecycle()
    val searchHazeState = LocalSearchHazeState.current
    val (disableBlur) = rememberPreference(DisableBlurKey, false)

    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val isTvLayout = moe.rukamori.archivetune.ui.tv.LocalTvLayout.current
    val tvKeyboardFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (isTvLayout) return@LaunchedEffect
        var attempt = 0
        while (attempt < 3) {
            delay(if (attempt == 0) 120L else 220L)
            val focused = runCatching { focusRequester.requestFocus() }.isSuccess
            if (focused) break
            attempt++
        }
        keyboardController?.show()
    }

    val barState = rememberSearchResultsBarState()

    androidx.compose.foundation.layout.Row(modifier = Modifier.fillMaxSize()) {
    if (isTvLayout) {
        moe.rukamori.archivetune.ui.tv.TvSearchKeyboard(
            focusRequester = tvKeyboardFocus,
            query = searchQuery,
            onQueryChange = { searchQuery = it },
            onSearch = { text -> if (text.isNotBlank()) onSearchQuery(text.trim()) },
            onVoiceSearch = onVoiceSearch,
        )
    }
    Box(
        modifier =
            Modifier
                .weight(1f)
                .fillMaxSize()
                .let { m -> if (searchHazeState != null) m.hazeSource(searchHazeState) else m }
                .then(
                    if (headerScrollConnection != null) {
                        Modifier.nestedScroll(headerScrollConnection)
                    } else {
                        Modifier
                    },
                ),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .let { m ->
                        if (barState.backdrop != null) m.glassSource(barState.backdrop!!) else m
                    },
        ) {

        }

        BoxWithConstraints(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(
                            WindowInsets.ime.union(
                                LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom),
                            ),
                        ),
            ) {
                val recentsMaxHeight = if (isTvLayout) maxHeight - 40.dp else maxHeight * RecentsHeightFraction
                val statusBarInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val liveMaxHeight =
                    if (isTvLayout) {
                        maxHeight - 40.dp
                    } else {
                        (maxHeight - LiveChromeReserve - statusBarInset - 8.dp)
                            .coerceAtLeast(0.dp)
                    }
                val fillQuery: (String) -> Unit = { picked ->
                    val trimmed = picked.trim()
                    searchQuery = if (trimmed.isEmpty()) "" else "$trimmed "
                    if (!isTvLayout) {
                        runCatching { focusRequester.requestFocus() }
                        keyboardController?.show()
                    }
                }

                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .align(if (isTvLayout) Alignment.TopCenter else Alignment.BottomCenter)
                            .padding(top = if (isTvLayout) 24.dp else 0.dp, bottom = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (searchQuery.isNotBlank()) {
                        LiveSearchSuggestionsPanel(
                            suggestions = liveSuggestions,
                            artists = liveArtists,
                            songs = liveSongs,
                            navController = navController,
                            maxHeight = liveMaxHeight,
                            hazeState = searchHazeState,
                            disableBlur = disableBlur,
                            onQueryPick = { picked ->
                                searchQuery = picked
                                onSearchQuery(picked)
                            },
                            query = searchQuery,
                            loading = live.loading,
                            onQueryFill = fillQuery,
                        )
                    } else {
                        SearchHomePanel(
                            recentSearches = recentSearches,
                            moodAndGenres = moodAndGenres,
                            maxHeight = if (isTvLayout) recentsMaxHeight else liveMaxHeight,
                            fillHeight = !isTvLayout,
                            onClearAll = historyViewModel::clearAll,
                            onPick = onSearchQuery,
                            onFill = fillQuery,
                            onRemove = historyViewModel::remove,
                            onMoodClick = { item ->
                                val encodedBrowseId = android.net.Uri.encode(item.endpoint.browseId)
                                val paramsQuery =
                                    item.endpoint.params
                                        ?.takeIf { it.isNotBlank() }
                                        ?.let { "?params=${android.net.Uri.encode(it)}" }
                                        .orEmpty()
                                navController.navigate("youtube_browse/$encodedBrowseId$paramsQuery")
                            },
                            onSeeAllMoods = { navController.navigate(moe.rukamori.archivetune.ui.screens.Screens.MoodAndGenres.route) },
                        )
                    }

                    if (!isTvLayout) {
                    Spacer(Modifier.height(10.dp))

                    SearchTabBottomChrome(
                        barState = barState,
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        onSearch = {
                            onSearchQuery(it)
                        },
                        onVoiceSearch = onVoiceSearch,
                        onBack = navController::navigateUp,
                        onBackLongClick = navController::backToMain,
                        focusRequester = focusRequester,
                        searchProvider = searchProvider,
                        onSourceSelection = onSearchSourceSelection,
                    )
                    }
                }
            }
    }
    }
}

internal data class LiveSearchResults(
    val suggestions: SearchSuggestions?,
    val artists: List<ArtistItem>,
    val songs: List<SongItem>,
    val loading: Boolean = false,
)

@Composable
internal fun rememberLiveSearchResults(
    rawQuery: String,
    provider: SearchProvider,
): LiveSearchResults {
    var liveSuggestions by remember { mutableStateOf<SearchSuggestions?>(null) }
    var liveArtists by remember { mutableStateOf<List<ArtistItem>>(emptyList()) }
    var liveSongs by remember { mutableStateOf<List<SongItem>>(emptyList()) }
    var liveLoading by remember { mutableStateOf(false) }
    var loadToken by remember { mutableStateOf(0) }
    val (hideExplicit) = rememberPreference(HideExplicitKey, defaultValue = false)
    val (showVideosInSearch) = rememberPreference(ShowVideosInSearchKey, defaultValue = false)
    val hideVideo = !showVideosInSearch
    val database = moe.rukamori.archivetune.LocalDatabase.current
    val currentQuery by rememberUpdatedState(rawQuery)
    val requestScope = rememberCoroutineScope()
    val pendingSuggestions = remember { ArrayDeque<Deferred<SearchSuggestions?>>() }
    var shownPrefix by remember { mutableStateOf("") }

    // Not cancelled by the next letter: on a slow network every answer would otherwise be thrown
    // away before it arrives. An answer for "mar" is shown while "mario" is still on its way.
    fun requestSuggestions(query: String): Deferred<SearchSuggestions?> {
        pendingSuggestions.removeAll { !it.isActive }
        while (pendingSuggestions.size >= LiveMaxPendingSuggestions) pendingSuggestions.removeFirst().cancel()
        return requestScope
            .async {
                val page = YouTubeSearch.searchSuggestions(query).getOrNull() ?: return@async null
                val typed = currentQuery.trim()
                if (typed != query && typed.startsWith(query) && query.length > shownPrefix.length) {
                    shownPrefix = query
                    val recommended = page.recommendedItems.filterExplicit(hideExplicit).filterVideo(hideVideo)
                    liveSuggestions = SearchSuggestions(queries = page.queries, recommendedItems = recommended)
                    liveArtists = recommended.filterIsInstance<ArtistItem>().distinctBy { it.id }
                    liveSongs = recommended.filterIsInstance<SongItem>().distinctBy { it.id }
                }
                page
            }.also { pendingSuggestions.addLast(it) }
    }

    LaunchedEffect(rawQuery, provider, hideExplicit, hideVideo) {
        val query = rawQuery.trim()
        val token = loadToken + 1
        loadToken = token
        if (!query.startsWith(shownPrefix)) shownPrefix = ""
        if (query.isEmpty()) {
            liveSuggestions = null
            liveArtists = emptyList()
            liveSongs = emptyList()
            liveLoading = false
            return@LaunchedEffect
        }
        val cacheKey = LiveSearchCache.key(query, provider, hideExplicit, hideVideo)
        val cached = LiveSearchCache.get(cacheKey)
        if (cached != null) {
            liveSuggestions = cached.suggestions
            liveArtists = cached.artists
            liveSongs = cached.songs
            liveLoading = false
            return@LaunchedEffect
        }
        liveLoading = true
        try {
            val complete =
                loadLiveResults(
                    query = query,
                    provider = provider,
                    hideExplicit = hideExplicit,
                    hideVideo = hideVideo,
                    database = database,
                    loadSuggestions = {
                        val request = requestSuggestions(query)
                        request.join()
                        // Dropped for newer letters, then asked again: the answer is remembered by the gateway.
                        val page = if (request.isCancelled) null else request.await()
                        if (page != null && currentQuery.trim() == query) shownPrefix = query
                        page
                    },
                    isCurrent = { currentQuery.trim() == query },
                    currentArtists = { liveArtists },
                    currentSongs = { liveSongs },
                    publishSuggestions = { liveSuggestions = it },
                    publishArtists = { liveArtists = it },
                    publishSongs = { liveSongs = it },
                )
            if (complete && currentQuery.trim() == query) {
                LiveSearchCache.put(cacheKey, LiveSearchResults(liveSuggestions, liveArtists, liveSongs))
            }
        } finally {
            if (loadToken == token) liveLoading = false
        }
    }

    return LiveSearchResults(liveSuggestions, liveArtists, liveSongs, liveLoading)
}

/** Returns true when every search answered, so the result may be remembered. */
private suspend fun loadLiveResults(
    query: String,
    provider: SearchProvider,
    hideExplicit: Boolean,
    hideVideo: Boolean,
    database: moe.rukamori.archivetune.db.MusicDatabase,
    loadSuggestions: suspend () -> SearchSuggestions?,
    isCurrent: () -> Boolean,
    currentArtists: () -> List<ArtistItem>,
    currentSongs: () -> List<SongItem>,
    publishSuggestions: (SearchSuggestions) -> Unit,
    publishArtists: (List<ArtistItem>) -> Unit,
    publishSongs: (List<SongItem>) -> Unit,
): Boolean {
    delay(250)
    if (!isCurrent()) return false

    val plexArtists = plexArtistsMatching(database, query)
    val librarySongs = LibrarySongs.matching(database, query, LiveLibrarySongLimit)

    val suggestionPage =
        coroutineScope {
            // The library answers at once: show it when the network does not.
            val libraryJob =
                launch {
                    delay(LiveLibraryWaitMs)
                    if (!isCurrent() || currentSongs().isNotEmpty()) return@launch
                    if (librarySongs.isNotEmpty()) publishSongs(librarySongs)
                    if (plexArtists.isNotEmpty() && currentArtists().isEmpty()) publishArtists(plexArtists)
                }
            loadSuggestions().also { libraryJob.cancel() }
        }
    val recommended =
        suggestionPage
            ?.recommendedItems
            .orEmpty()
            .filterExplicit(hideExplicit)
            .filterVideo(hideVideo)
    if (!isCurrent()) return false
    suggestionPage?.let { page ->
        publishSuggestions(SearchSuggestions(queries = page.queries, recommendedItems = recommended))
    }
    val recommendedArtists = recommended.filterIsInstance<ArtistItem>().distinctBy { it.id }
    val recommendedSongs = recommended.filterIsInstance<SongItem>().ifEmpty { librarySongs }
    val isYouTubeSearch = provider == SearchProvider.YOUTUBE
    if (!isYouTubeSearch) {
        publishArtists(
            withContext(Dispatchers.Default) {
                (plexArtists.notIn(recommendedArtists) + recommendedArtists).distinctBy { it.id }.rankedForQuery(query)
            },
        )
    } else if (currentArtists().isEmpty()) {
        publishArtists(withContext(Dispatchers.Default) { recommendedArtists.rankedForQuery(query) })
    }
    if (!isYouTubeSearch || currentSongs().isEmpty()) {
        publishSongs(
            withContext(Dispatchers.Default) {
                SongVersions.sortByPopularity(
                    SongVersions.mergeSameSongs(recommendedSongs.map { SongVersions.withKnownAlbumVersion(it) }),
                    query,
                )
            },
        )
    }
    if (!isYouTubeSearch) return suggestionPage != null

    // The suggestions above answer every letter. The heavier searches wait for a pause in the typing.
    if (query.length < LiveSearchMinLength) {
        publishArtists(withContext(Dispatchers.Default) { recommendedArtists.rankedForQuery(query) })
        publishSongs(recommendedSongs)
        return suggestionPage != null
    }
    delay(LiveSearchPauseMs)
    if (!isCurrent()) return false

    return coroutineScope {
        val artistsJob =
            async {
                if (recommendedArtists.isNotEmpty()) return@async emptyList()
                YouTubeSearch
                    .search(query, YouTube.SearchFilter.FILTER_ARTIST, priority = SearchPriority.LIVE)
                    .getOrNull()
                    ?.items
                    ?.filterIsInstance<ArtistItem>()
                    ?.take(5)
                    .orEmpty()
            }
        val songsJob =
            async {
                YouTubeSearch
                    .search(query, YouTube.SearchFilter.FILTER_SONG, priority = SearchPriority.LIVE)
                    .getOrNull()
                    ?.items
                    ?.filterIsInstance<SongItem>()
                    ?.filterExplicit(hideExplicit)
                    ?.filterVideo(hideVideo)
            }

        // What is on screen may still belong to fewer letters: do not leave it there for a slow search.
        val slowJob =
            launch {
                delay(LiveSlowSearchMs)
                if (isCurrent() && recommendedSongs.isNotEmpty()) publishSongs(recommendedSongs)
            }

        val foundArtists = recommendedArtists + artistsJob.await()
        val artists =
            withContext(Dispatchers.Default) {
                foundArtists
                    .distinctBy { it.id }
                    .let { youTubeArtists -> plexArtists.notIn(youTubeArtists) + youTubeArtists }
                    .rankedForQuery(query)
                    .take(LiveArtistLimit)
            }
        if (!isCurrent()) return@coroutineScope false
        if (artists.map { it.id } != currentArtists().map { it.id }) publishArtists(artists)

        val searchedSongs = songsJob.await()
        slowJob.cancel()
        val foundSongs = searchedSongs.orEmpty() + recommendedSongs
        if (!isCurrent()) return@coroutineScope false
        val ranked =
            withContext(Dispatchers.Default) {
                foundSongs
                    .map { SongVersions.withKnownAlbumVersion(it) }
                    .let { SongVersions.mergeSameSongs(it) }
                    .let { it.dropSingleTwins() }
                    .let { SongVersions.sortByPopularity(it, query) }
            }

        fun publish(result: List<SongItem>) {
            if (isCurrent() && result.map { it.id } != currentSongs().map { it.id }) publishSongs(result)
        }

        publish(ranked)
        delay(LiveRefinePauseMs)
        val refined =
            withContext(Dispatchers.Default) {
                val head = SongVersions.preferAlbumVersions(ranked.take(LiveSongRefineCount), maxLookups = LiveSongRefineCount)
                SongVersions.sortByPopularity(
                    SongVersions.mergeSameSongs(head + ranked.drop(LiveSongRefineCount)).dropSingleTwins(),
                    query,
                )
            }
        publish(refined)
        searchedSongs != null
    }
}

@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
internal fun LiveSearchSuggestionsPanel(
    suggestions: SearchSuggestions?,
    artists: List<ArtistItem>,
    songs: List<SongItem>,
    navController: NavController,
    maxHeight: Dp,
    hazeState: HazeState?,
    disableBlur: Boolean,
    onQueryPick: (String) -> Unit,
    onDismiss: () -> Unit = {},
    query: String = "",
    loading: Boolean = false,
    onQueryFill: ((String) -> Unit)? = null,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val tv = moe.rukamori.archivetune.ui.tv.LocalTvLayout.current

    val queries = remember(suggestions) { suggestions?.queries.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.distinct() }
    val pinnedQueries = !tv && queries.isNotEmpty()

    if (queries.isEmpty() && artists.isEmpty() && songs.isEmpty()) {
        Box(
            contentAlignment = Alignment.BottomCenter,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight),
        ) {
            if (loading) {
                moe.rukamori.archivetune.ui.component.shimmer.ShimmerHost {
                    repeat(4) {
                        moe.rukamori.archivetune.ui.component.shimmer.ListItemPlaceHolder()
                    }
                }
            } else if (query.isNotBlank()) {
                Text(
                    text = stringResource(R.string.search_no_live_results),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = SearchHorizontalPadding, vertical = 20.dp),
                )
            }
        }
        return
    }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                moe.rukamori.archivetune.utils.LocalViewCountGroupLookup provides false,
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (artists.isNotEmpty()) {
                        item(key = "artists_header", contentType = "header") {
                            LiveSectionLabel(stringResource(R.string.artists))
                        }
                        item(key = "artists_row", contentType = "artists_row") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = SearchHorizontalPadding),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                            ) {
                                items(
                                    items = artists,
                                    key = { artist -> "artist_${artist.id}" },
                                ) { artist ->
                                    SearchArtistChip(
                                        artist = artist,
                                        onClick = {
                                            navController.navigate("artist/${artist.id}")
                                            onDismiss()
                                        },
                                    )
                                }
                            }
                        }
                    }

                    if (songs.isNotEmpty()) {
                        item(key = "songs_header", contentType = "header") {
                            LiveSectionLabel(stringResource(R.string.songs))
                        }
                    }

                    items(
                        items = songs,
                        key = { item -> "song_${item.id}" },
                        contentType = { 2 },
                    ) { item ->
                        SuggestedResultRow(
                            item = item,
                            currentMediaId = mediaMetadata?.id,
                            currentAlbumId = mediaMetadata?.album?.id,
                            isPlaying = isPlaying,
                            navController = navController,
                            playerConnection = playerConnection,
                            haptic = haptic,
                            onDismiss = onDismiss,
                        )
                    }

                    if (!pinnedQueries && queries.isNotEmpty()) {
                        item(key = "queries_header", contentType = "header") {
                            LiveSectionLabel(stringResource(R.string.suggestions))
                        }
                        items(
                            count = queries.size,
                            key = { index -> "query_$index" },
                            contentType = { 1 },
                        ) { index ->
                            val suggestion = queries[index]
                            val queryFocus = moe.rukamori.archivetune.ui.tv.rememberTvFocusState()
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (tv) {
                                                Modifier
                                                    .tvFocusTracker(queryFocus)
                                                    .background(
                                                        if (queryFocus.focused) {
                                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                                                        } else {
                                                            Color.Transparent
                                                        },
                                                    )
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .combinedClickable(
                                            onClick = { onQueryPick(suggestion) },
                                            onLongClick = { onQueryFill?.invoke(suggestion) },
                                        )
                                        .padding(horizontal = SearchHorizontalPadding, vertical = 10.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.search),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = highlightedSuggestion(suggestion, query),
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            if (hazeState != null && !disableBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val scrolledAway by remember {
                    derivedStateOf {
                        listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
                    }
                }
                val fadeAlpha by animateFloatAsState(
                    targetValue = if (scrolledAway) 1f else 0f,
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                    label = "searchSuggestionsHaze",
                )
                if (fadeAlpha > 0.01f) {
                    val pageColor = MaterialTheme.colorScheme.surface
                    Box(
                        modifier =
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(28.dp)
                                .graphicsLayer { alpha = fadeAlpha }
                                .hazeEffect(
                                    state = hazeState,
                                    style = HazeMaterials.ultraThin(pageColor),
                                ) {
                                    progressive =
                                        HazeProgressive.verticalGradient(
                                            easing = EaseOutCubic,
                                            startIntensity = 0.75f,
                                            endIntensity = 0f,
                                        )
                                    noiseFactor = 0f
                                },
                    )
                    Box(
                        modifier =
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(28.dp)
                                .graphicsLayer { alpha = fadeAlpha }
                                .background(
                                    Brush.verticalGradient(
                                        colorStops =
                                            Array(4) { i ->
                                                val t = i / 3f
                                                t to pageColor.copy(alpha = 0.30f * (1f - t))
                                            },
                                    ),
                                ),
                    )
                }
            }
        }

        if (pinnedQueries) {
            LiveQueryChipsRow(
                queries = queries,
                typed = query,
                onPick = onQueryPick,
                onFill = onQueryFill,
            )
        }
    }
}

@Composable
private fun LiveQueryChipsRow(
    queries: List<String>,
    typed: String,
    onPick: (String) -> Unit,
    onFill: ((String) -> Unit)?,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
    ) {
        items(
            items = queries,
            key = { suggestion -> "chip_$suggestion" },
        ) { suggestion ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .combinedClickable(
                            onClick = { onPick(suggestion) },
                            onLongClick = { onFill?.invoke(suggestion) },
                        )
                        .padding(start = 12.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.search),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = highlightedSuggestion(suggestion, typed),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun highlightedSuggestion(
    suggestion: String,
    typed: String,
): AnnotatedString {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val strong = MaterialTheme.colorScheme.onSurface
    return remember(suggestion, typed, muted, strong) {
        val prefix = typed.trim()
        buildAnnotatedString {
            if (prefix.isNotEmpty() && prefix.length < suggestion.length && suggestion.startsWith(prefix, ignoreCase = true)) {
                withStyle(SpanStyle(color = muted)) { append(suggestion.substring(0, prefix.length)) }
                withStyle(SpanStyle(color = strong, fontWeight = FontWeight.SemiBold)) {
                    append(suggestion.substring(prefix.length))
                }
            } else {
                withStyle(SpanStyle(color = strong)) { append(suggestion) }
            }
        }
    }
}

internal fun List<ArtistItem>.notIn(youTubeArtists: List<ArtistItem>): List<ArtistItem> {
    if (isEmpty()) return this
    val names =
        youTubeArtists
            .map { moe.rukamori.archivetune.utils.AlbumKindCatalog.normalizeArtist(it.title) }
            .toHashSet()
    return filterNot { moe.rukamori.archivetune.utils.AlbumKindCatalog.normalizeArtist(it.title) in names }
}

internal suspend fun plexArtistsMatching(
    database: moe.rukamori.archivetune.db.MusicDatabase,
    query: String,
): List<ArtistItem> {
    val words =
        moe.rukamori.archivetune.utils.AlbumKindCatalog
            .normalizeArtist(query)
            .split(' ')
            .filter { it.isNotBlank() }
    if (words.isEmpty()) return emptyList()
    return PlexArtistListCache
        .artists(database)
        .filter { artist ->
            val name = moe.rukamori.archivetune.utils.AlbumKindCatalog.normalizeArtist(artist.name)
            words.all { word -> name.split(' ').any { it.startsWith(word) } }
        }.sortedBy { it.name.length }
        .take(4)
        .map { artist ->
            ArtistItem(
                id = artist.id,
                title = artist.name,
                thumbnail = artist.thumbnailUrl,
                shuffleEndpoint = null,
                radioEndpoint = null,
            )
        }
}

@Composable
internal fun LiveSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = SearchHorizontalPadding, end = SearchHorizontalPadding, top = 12.dp, bottom = 6.dp),
    )
}

@Composable
internal fun SearchArtistChip(
    artist: ArtistItem,
    onClick: () -> Unit,
) {
    val tv = moe.rukamori.archivetune.ui.tv.LocalTvLayout.current
    val tvFocus = moe.rukamori.archivetune.ui.tv.rememberTvFocusState()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .width(if (tv) 96.dp else 80.dp)
                .then(
                    if (tv) {
                        Modifier
                            .tvFocusRing(tvFocus, 12.dp)
                            .tvFocusTracker(tvFocus)
                    } else {
                        Modifier
                    },
                )
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(vertical = 4.dp),
    ) {
        ItemThumbnail(
            thumbnailUrl = artist.thumbnail,
            isActive = false,
            isPlaying = false,
            shape = CircleShape,
            modifier = Modifier.size(72.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = artist.title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SuggestedResultRow(
    item: YTItem,
    currentMediaId: String?,
    currentAlbumId: String?,
    isPlaying: Boolean,
    navController: NavController,
    playerConnection: PlayerConnection,
    haptic: HapticFeedback,
    onDismiss: () -> Unit = {},
) {
    val tv = moe.rukamori.archivetune.ui.tv.LocalTvLayout.current
    val menuState = moe.rukamori.archivetune.ui.component.LocalMenuState.current
    YouTubeListItem(
        item = item,
        isActive =
            when (item) {
                is SongItem -> currentMediaId == item.id
                is AlbumItem -> currentAlbumId == item.id
                else -> false
            },
        isPlaying = isPlaying,
        isSwipeable = false,
        modifier =
            Modifier.combinedClickable(
                onClick = {
                    when (item) {
                        is SongItem -> {
                            if (item.id == currentMediaId) {
                                playerConnection.player.togglePlayPause()
                            } else {
                                playerConnection.playSongKeepingQueue(
                                    item.toMediaMetadata(),
                                    YouTubeQueue(
                                        item.endpoint ?: WatchEndpoint(videoId = item.id),
                                        item.toMediaMetadata(),
                                    ),
                                )
                                onDismiss()
                            }
                        }

                        is AlbumItem -> {
                            navController.navigate("album/${item.id}")
                            onDismiss()
                        }

                        is ArtistItem -> {
                            navController.navigate("artist/${item.id}")
                            onDismiss()
                        }

                        is PlaylistItem -> {
                            navController.navigate("online_playlist/${item.id}")
                            onDismiss()
                        }

                        else -> {}
                    }
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (tv && item is SongItem) {
                        menuState.show {
                            moe.rukamori.archivetune.ui.menu.YouTubeSongMenu(
                                song = item,
                                navController = navController,
                                onDismiss = {
                                    menuState.dismiss()
                                    onDismiss()
                                },
                            )
                        }
                    }
                },
            ),
    )
}

@Composable
private fun SearchTabBottomChrome(
    barState: SearchResultsBarState,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onVoiceSearch: () -> Unit,
    onBack: () -> Unit,
    onBackLongClick: () -> Unit,
    focusRequester: FocusRequester,
    searchProvider: SearchProvider,
    onSourceSelection: (SearchSource, SearchProvider) -> Unit,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val backdrop = barState.backdrop
    val glassContentColor = if (backdrop != null) liquidGlassContentColor() else MaterialTheme.colorScheme.onSurface
    var fieldState by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    val fieldValue = if (fieldState.text == query) fieldState else TextFieldValue(query, TextRange(query.length))
    SideEffect {
        if (fieldState != fieldValue) fieldState = fieldValue
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                ),
    ) {
        val backShape = CircleShape
        val backModifier =
            if (backdrop != null) {
                Modifier.liquidGlass(
                    backdrop = backdrop,
                    shape = backShape,
                    interactive = true,
                )
            } else {
                Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow, backShape)
            }
        Box(
            modifier =
                backModifier
                    .size(48.dp)
                    .tvBackButtonFocus()
                    .combinedClickable(
                        onClick = onBack,
                        onLongClick = onBackLongClick,
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.arrow_back),
                contentDescription = stringResource(R.string.back_button_desc),
                tint = glassContentColor,
                modifier = Modifier.size(22.dp),
            )
        }

        val pillShape = RoundedCornerShape(24.dp)
        val pillModifier =
            if (backdrop != null) {
                Modifier.liquidGlass(
                    backdrop = backdrop,
                    shape = pillShape,
                    interactive = true,
                )
            } else {
                Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow, pillShape)
            }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .weight(1f)
                    .height(52.dp)
                    .then(pillModifier)
                    .padding(start = 6.dp, end = 2.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.search),
                contentDescription = null,
                tint = glassContentColor.copy(alpha = 0.72f),
                modifier =
                    Modifier
                        .padding(start = 12.dp)
                        .size(22.dp),
            )
            BasicTextField(
                value = fieldValue,
                onValueChange = { updated ->
                    fieldState = updated
                    if (updated.text != query) onQueryChange(updated.text)
                },
                singleLine = true,
                textStyle =
                    MaterialTheme.typography.titleMedium
                        .copy(fontSize = 16.sp)
                        .copy(color = glassContentColor),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions =
                    KeyboardActions(
                        onSearch = {
                            if (query.isNotEmpty()) {
                                onSearch(query)
                                keyboardController?.hide()
                            }
                        },
                    ),
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp)
                        .focusRequester(focusRequester),
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text =
                                    stringResource(
                                        if (searchProvider == SearchProvider.SPOTIFY) {
                                            R.string.search_source_spotify
                                        } else if (searchProvider == SearchProvider.APPLE_MUSIC) {
                                            R.string.search_source_apple_music
                                        } else if (searchProvider == SearchProvider.SOUNDCLOUD) {
                                            R.string.search_source_soundcloud
                                        } else {
                                            R.string.search_yt_music
                                        },
                                    ),
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                                color = glassContentColor.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = {
                        onQueryChange("")
                        runCatching { focusRequester.requestFocus() }
                    },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.close),
                        contentDescription = stringResource(R.string.search_clear_text),
                        tint = glassContentColor.copy(alpha = 0.72f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            IconButton(
                onClick = onVoiceSearch,
                modifier = Modifier.padding(end = 2.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.mic),
                    contentDescription = stringResource(R.string.voice_search),
                    tint = glassContentColor.copy(alpha = 0.72f),
                    modifier = Modifier.size(22.dp),
                )
            }

            Box(modifier = Modifier.padding(end = 6.dp)) {
                SearchSourcePicker(
                    currentScope = SearchSource.ONLINE,
                    currentProvider = searchProvider,
                    onSelection = onSourceSelection,
                    includeLocal = false,
                )
            }
        }
    }
}
