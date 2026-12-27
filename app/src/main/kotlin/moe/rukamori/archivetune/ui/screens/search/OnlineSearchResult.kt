/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens.search

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import moe.rukamori.archivetune.playback.queues.YouTubeAlbumRadio
import moe.rukamori.archivetune.extensions.isMusicVideoClip
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.constants.ShowVideosInSearchKey
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.LocalStableSystemBarsTopPadding
import kotlinx.coroutines.delay
import androidx.compose.material3.TextButton
import moe.rukamori.archivetune.search.SearchFailureKind
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.SearchProvider
import moe.rukamori.archivetune.playback.UserChosenClips
import moe.rukamori.archivetune.constants.SearchSource
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.innertube.YouTube.SearchFilter.Companion.FILTER_ALBUM
import moe.rukamori.archivetune.innertube.YouTube.SearchFilter.Companion.FILTER_ARTIST
import moe.rukamori.archivetune.innertube.YouTube.SearchFilter.Companion.FILTER_COMMUNITY_PLAYLIST
import moe.rukamori.archivetune.innertube.YouTube.SearchFilter.Companion.FILTER_FEATURED_PLAYLIST
import moe.rukamori.archivetune.innertube.YouTube.SearchFilter.Companion.FILTER_SONG
import moe.rukamori.archivetune.innertube.YouTube.SearchFilter.Companion.FILTER_VIDEO
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.EpisodeItem
import moe.rukamori.archivetune.innertube.models.PodcastItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.innertube.pages.SearchSummary
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.models.toMediaMetadata
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.playback.queues.YouTubeQueue
import moe.rukamori.archivetune.spotify.SpotifyOnly
import moe.rukamori.archivetune.spotify.isSpotifyOnlyId
import moe.rukamori.archivetune.spotify.playSpotifyOnlyTrack
import moe.rukamori.archivetune.ui.component.EmptyPlaceholder
import moe.rukamori.archivetune.ui.component.LocalMenuState
import moe.rukamori.archivetune.ui.component.SearchSourcePicker
import moe.rukamori.archivetune.ui.component.YouTubeListItem
import moe.rukamori.archivetune.ui.component.shimmer.ListItemPlaceHolder
import moe.rukamori.archivetune.ui.component.RetryPlaceholder
import moe.rukamori.archivetune.ui.component.shimmer.ShimmerHost
import moe.rukamori.archivetune.ui.menu.YouTubeAlbumMenu
import moe.rukamori.archivetune.ui.menu.YouTubeArtistMenu
import moe.rukamori.archivetune.ui.menu.YouTubePlaylistMenu
import moe.rukamori.archivetune.ui.menu.YouTubeSongMenu
import moe.rukamori.archivetune.ui.screens.ScreenHeaderHaze
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.viewmodels.OnlineSearchSort
import moe.rukamori.archivetune.viewmodels.OnlineSearchViewModel
import moe.rukamori.archivetune.viewmodels.PODCAST_SEARCH_FILTER

private const val AllModeSectionLimit = 5
private const val LoadMoreSettleMs = 120L

private fun searchFailureMessage(kind: SearchFailureKind): Int =
    when (kind) {
        SearchFailureKind.OFFLINE -> R.string.search_error_offline
        SearchFailureKind.BLOCKED -> R.string.search_error_blocked
        SearchFailureKind.OTHER -> R.string.search_error_other
    }

/** Small on purpose: the results under it are usable, they are only less complete. */
@Composable
private fun SearchDegradedNotice(
    kind: SearchFailureKind,
    onRetry: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, bottom = 4.dp),
    ) {
        Text(
            text =
                stringResource(
                    if (kind == SearchFailureKind.OFFLINE) R.string.search_partial_results_slow else R.string.search_partial_results,
                ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry) {
            Text(text = stringResource(R.string.retry))
        }
    }
}

private data class AllModeSection(
    val summary: SearchSummary,
    val filter: moe.rukamori.archivetune.innertube.YouTube.SearchFilter?,
    val isTopResults: Boolean,
)

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun OnlineSearchResult(
    navController: NavController,
    searchSort: OnlineSearchSort,
    onSearchSortChange: (OnlineSearchSort) -> Unit = {},
    viewModel: OnlineSearchViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val haptic = LocalHapticFeedback.current
    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    if (viewModel.searchProvider == SearchProvider.SPOTIFY) {
        SpotifyOnlineSearchResult(
            navController = navController,
            searchSort = searchSort,
            onSearchSortChange = onSearchSortChange,
        )
        return
    }
    if (viewModel.searchProvider == SearchProvider.APPLE_MUSIC) {
        AppleMusicOnlineSearchResult(
            navController = navController,
            searchSort = searchSort,
            onSearchSortChange = onSearchSortChange,
        )
        return
    }
    if (viewModel.searchProvider == SearchProvider.SOUNDCLOUD) {
        SoundCloudOnlineSearchResult(
            navController = navController,
            query = viewModel.query,
        )
        return
    }

    val coroutineScope = rememberCoroutineScope()
    val lazyListState = rememberLazyListState()

    var fieldQuery by rememberSaveable(viewModel.query) { mutableStateOf(viewModel.query) }
    var editingQuery by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val navigateWithQuery: (String, SearchProvider) -> Unit = { text, provider ->
        if (text.isNotBlank()) {
            val replacementRoute = onlineSearchResultRoute(text, provider)
            val currentDestinationId = navController.currentDestination?.id
            if (currentDestinationId != null) {
                navController.navigate(replacementRoute) {
                    popUpTo(currentDestinationId) { inclusive = true }
                    launchSingleTop = true
                }
            } else {
                navController.navigate(replacementRoute)
            }
        }
    }

    val searchFilter by viewModel.filter.collectAsStateWithLifecycle()
    val (showVideos, onShowVideosChange) = rememberPreference(ShowVideosInSearchKey, defaultValue = false)
    LaunchedEffect(showVideos) {
        if (!showVideos && viewModel.filter.value == FILTER_VIDEO) viewModel.filter.value = null
    }
    val searchSummary = viewModel.summaryPage
    val itemsPage by remember(searchFilter) {
        derivedStateOf {
            searchFilter?.value?.let {
                viewModel.viewStateMap[it]
            }
        }
    }
    val allModeSections =
        buildList<AllModeSection> {
            searchSummary
                ?.summaries
                ?.firstOrNull()
                ?.takeIf { it.items.isNotEmpty() }
                ?.let { add(AllModeSection(summary = it, filter = null, isTopResults = true)) }

            listOf(
                FILTER_SONG to stringResource(R.string.filter_songs),
                FILTER_VIDEO to stringResource(R.string.filter_videos),
                FILTER_ALBUM to stringResource(R.string.filter_albums),
                FILTER_ARTIST to stringResource(R.string.filter_artists),
                FILTER_COMMUNITY_PLAYLIST to stringResource(R.string.filter_community_playlists),
                FILTER_FEATURED_PLAYLIST to stringResource(R.string.filter_featured_playlists),
            ).forEach { (sectionFilter, sectionTitle) ->
                if (sectionFilter == FILTER_VIDEO && !showVideos) return@forEach
                viewModel.viewStateMap[sectionFilter.value]
                    ?.items
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { items ->
                        add(
                            AllModeSection(
                                summary = SearchSummary(title = sectionTitle, items = viewModel.sortedItems(items, searchSort)),
                                filter = sectionFilter,
                                isTopResults = false,
                            ),
                        )
                    }
            }
        }
    val plexDatabase = moe.rukamori.archivetune.LocalDatabase.current
    var plexRowArtists by remember(viewModel.query) { mutableStateOf<List<ArtistItem>>(emptyList()) }
    LaunchedEffect(viewModel.query) {
        plexRowArtists = plexArtistsMatching(plexDatabase, viewModel.query)
    }
    val youTubeRowArtists =
        allModeSections
            .flatMap { it.summary.items }
            .filterIsInstance<ArtistItem>()
            .distinctBy { it.id }
    val isAllModeLoaded =
        searchSummary != null ||
            listOf(
                FILTER_SONG,
                FILTER_VIDEO,
                FILTER_ALBUM,
                FILTER_ARTIST,
                FILTER_COMMUNITY_PLAYLIST,
                FILTER_FEATURED_PLAYLIST,
            ).all { viewModel.viewStateMap.containsKey(it.value) }

    // Keyed on the page too: when a new page adds no visible row, "loading" never leaves the screen.
    LaunchedEffect(lazyListState, itemsPage?.continuation) {
        delay(LoadMoreSettleMs)
        snapshotFlow {
            lazyListState.layoutInfo.visibleItemsInfo.any { it.key == "loading" }
        }.collect { shouldLoadMore ->
            if (!shouldLoadMore) return@collect
            viewModel.loadMore()
        }
    }

    val longClickFor: (YTItem) -> (() -> Unit)? = { item ->
        if (item is PodcastItem || item is EpisodeItem || item.id.isSpotifyOnlyId()) {
            null
        } else {
            {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                menuState.show {
                    when (item) {
                        is SongItem -> {
                            YouTubeSongMenu(
                                song = item,
                                navController = navController,
                                onDismiss = menuState::dismiss,
                            )
                        }

                        is AlbumItem -> {
                            YouTubeAlbumMenu(
                                albumItem = item,
                                navController = navController,
                                onDismiss = menuState::dismiss,
                            )
                        }

                        is ArtistItem -> {
                            YouTubeArtistMenu(
                                artist = item,
                                onDismiss = menuState::dismiss,
                            )
                        }

                        is PlaylistItem -> {
                            YouTubePlaylistMenu(
                                playlist = item,
                                coroutineScope = coroutineScope,
                                onDismiss = menuState::dismiss,
                            )
                        }

                        is PodcastItem, is EpisodeItem -> Unit
                    }
                }
            }
        }
    }

    val openItem: (YTItem) -> Unit = { item ->
        when (item) {
            is SongItem -> if (item.id.isSpotifyOnlyId()) {
                if (item.id == mediaMetadata?.id) {
                    playerConnection.player.togglePlayPause()
                } else {
                    playerConnection.playSpotifyOnlyTrack(SpotifyOnly.metadataFor(item))
                }
            } else {
                val playAsVideo = showVideos && (searchFilter == FILTER_VIDEO || item.isMusicVideoClip())
                val sameTrack = item.id == mediaMetadata?.id
                val currentIsVideo = sameTrack && mediaMetadata?.isMusicVideo == true
                if (sameTrack && (!playAsVideo || currentIsVideo)) {
                    playerConnection.player.togglePlayPause()
                } else {
                    val seedMetadata =
                        item.toMediaMetadata().let { metadata ->
                            if (playAsVideo && !metadata.isMusicVideo) {
                                metadata.copy(isMusicVideo = true)
                            } else {
                                metadata
                            }
                        }
                    if (playAsVideo) UserChosenClips.add(item.id)
                    playerConnection.playSongKeepingQueue(
                        seedMetadata,
                        YouTubeQueue(
                            item.endpoint ?: WatchEndpoint(videoId = item.id),
                            seedMetadata,
                        ),
                    )
                }
            }

            is AlbumItem -> {
                navController.navigate(SpotifyOnly.albumRoute(item.id))
            }

            is ArtistItem -> {
                navController.navigate("artist/${item.id}")
            }

            is PlaylistItem -> {
                navController.navigate("online_playlist/${item.id}")
            }

            is PodcastItem -> {
                navController.navigate("podcast/${android.net.Uri.encode(item.browseId)}")
            }

            is EpisodeItem -> {
                playerConnection.playQueue(
                    ListQueue(
                        title = item.podcast?.name ?: item.title,
                        items = listOf(item.toMediaItem()),
                    ),
                )
            }
        }
    }

    val ytItemContent: @Composable LazyItemScope.(YTItem) -> Unit = { item: YTItem ->
        val longClick = longClickFor(item)
        androidx.compose.runtime.CompositionLocalProvider(
            moe.rukamori.archivetune.utils.LocalViewCountGroupLookup provides false,
        ) {
        YouTubeListItem(
            item = item,
            viewCountText = (item as? SongItem)?.viewCountText,
            isActive =
                when (item) {
                    is SongItem -> mediaMetadata?.id == item.id
                    is AlbumItem -> mediaMetadata?.album?.id == item.id
                    else -> false
                },
            isPlaying = isPlaying,
            showTypeLabel = true,
            trailingContent = {
                if (longClick != null) {
                    IconButton(
                        onClick = longClick,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.more_vert),
                            contentDescription = null,
                        )
                    }
                }
            },
            modifier =
                Modifier
                    .combinedClickable(
                        onClick = { openItem(item) },
                        onLongClick = longClick,
                    ).animateItem(),
        )
        }
    }

    val playLabel = stringResource(R.string.play)
    val pauseLabel = stringResource(R.string.search_pause)
    val shuffleLabel = stringResource(R.string.shuffle)
    val radioLabel = stringResource(R.string.search_radio)
    val topResultActions: (YTItem) -> Pair<TopResultAction?, TopResultAction?> = { item ->
        when (item) {
            is SongItem -> {
                val playingThis = item.id == mediaMetadata?.id && isPlaying
                TopResultAction(
                    iconRes = if (playingThis) R.drawable.pause else R.drawable.play,
                    label = if (playingThis) pauseLabel else playLabel,
                    onClick = { openItem(item) },
                ) to
                    if (item.id.isSpotifyOnlyId()) {
                        null
                    } else {
                        TopResultAction(
                            iconRes = R.drawable.radio,
                            label = radioLabel,
                            onClick = { playerConnection.playQueue(YouTubeQueue.radio(item.toMediaMetadata())) },
                        )
                    }
            }

            is AlbumItem -> {
                val play =
                    item.playlistId.takeIf { it.isNotBlank() && !item.id.isSpotifyOnlyId() }?.let { playlistId ->
                        TopResultAction(
                            iconRes = R.drawable.play,
                            label = playLabel,
                            onClick = { playerConnection.playQueue(YouTubeAlbumRadio(playlistId)) },
                        )
                    }
                play to null
            }

            is ArtistItem -> {
                item.shuffleEndpoint?.let { endpoint ->
                    TopResultAction(
                        iconRes = R.drawable.shuffle,
                        label = shuffleLabel,
                        onClick = { playerConnection.playQueue(YouTubeQueue(endpoint)) },
                    )
                } to
                    item.radioEndpoint?.let { endpoint ->
                        TopResultAction(
                            iconRes = R.drawable.radio,
                            label = radioLabel,
                            onClick = { playerConnection.playQueue(YouTubeQueue(endpoint)) },
                        )
                    }
            }

            is PlaylistItem -> {
                item.playEndpoint?.let { endpoint ->
                    TopResultAction(
                        iconRes = R.drawable.play,
                        label = playLabel,
                        onClick = { playerConnection.playQueue(YouTubeQueue.playlist(endpoint)) },
                    )
                } to
                    item.shuffleEndpoint?.let { endpoint ->
                        TopResultAction(
                            iconRes = R.drawable.shuffle,
                            label = shuffleLabel,
                            onClick = { playerConnection.playQueue(YouTubeQueue(endpoint)) },
                        )
                    }
            }

            is PodcastItem, is EpisodeItem -> null to null
        }
    }

    val topResultItem =
        allModeSections
            .firstOrNull { it.isTopResults }
            ?.summary
            ?.items
            ?.firstOrNull()
            ?.takeIf { it.canBeTopResultCard() }
    val topResultId = topResultItem?.id
    val rowArtists =
        remember(searchFilter, isAllModeLoaded, plexRowArtists, youTubeRowArtists, topResultId, viewModel.query) {
            if (searchFilter == null) {
                (
                    (if (isAllModeLoaded) plexRowArtists.notIn(youTubeRowArtists) else emptyList()) +
                        youTubeRowArtists
                ).distinctBy { it.id }
                    .filterNot { it.id == topResultId }
                    .rankedForQuery(viewModel.query)
            } else {
                emptyList()
            }
        }
    val listedSections =
        remember(searchFilter, allModeSections, rowArtists, topResultId, searchSort) {
            if (searchFilter == null) {
                val rowArtistIds = rowArtists.mapTo(HashSet()) { it.id }
                val seenIds = HashSet<String>()
                allModeSections.mapNotNull { section ->
                    val ordered =
                        if (section.isTopResults) {
                            section.summary.items
                        } else {
                            viewModel.sortedItems(section.summary.items, searchSort)
                        }
                    val items =
                        ordered.filterIndexed { itemIndex, item ->
                            val isHero = section.isTopResults && itemIndex == 0 && item.id == topResultId
                            (isHero || item.id !in rowArtistIds) && seenIds.add(item.id)
                        }
                    if (items.isEmpty()) {
                        null
                    } else {
                        section.copy(summary = section.summary.copy(items = items))
                    }
                }
            } else {
                emptyList()
            }
        }

    val barState = rememberSearchResultsBarState()
    val systemBarsTopPadding = LocalStableSystemBarsTopPadding.current
    val playerAwareBottomPadding =
        LocalPlayerAwareWindowInsets.current
            .only(WindowInsetsSides.Bottom)
            .asPaddingValues()
            .calculateBottomPadding()
    val providerName =
        when (viewModel.searchProvider) {
            SearchProvider.SPOTIFY -> "Spotify"
            SearchProvider.APPLE_MUSIC -> "Apple Music"
            else -> "YouTube Music"
        }
    val visibleResultCount =
        (listedSections.sumOf { it.summary.items.size } + rowArtists.size).takeIf { it > 0 }
            ?: itemsPage?.items?.size?.takeIf { it > 0 }
    val headerInfoLine =
        visibleResultCount?.let { count ->
            pluralStringResource(R.plurals.search_results_info, count, count, providerName)
        } ?: providerName

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
    ) {
        LazyColumn(
            state = lazyListState,
            contentPadding =
                LocalPlayerAwareWindowInsets.current
                    .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                    .add(WindowInsets(top = systemBarsTopPadding + 4.dp))
                    .add(WindowInsets(bottom = SearchResultsOverlayReserve))
                    .asPaddingValues(),
            modifier =
                Modifier
                    .fillMaxSize()
                    .searchResultsBarSource(barState),
        ) {
            item(key = "results_header", contentType = "results_header") {
                SearchResultsTopHeader(
                    query = viewModel.query,
                    onBack = { navController.navigateUp() },
                    onBackLongClick = navController::backToMain,
                    infoLine = headerInfoLine,
                    chipsRow = {
                        SolidFilterChipsRow(
                            chips =
                                listOfNotNull(
                                    null to stringResource(R.string.filter_all),
                                    FILTER_SONG to stringResource(R.string.filter_songs),
                                    (FILTER_VIDEO to stringResource(R.string.filter_videos)).takeIf { showVideos },
                                    FILTER_ALBUM to stringResource(R.string.filter_albums),
                                    FILTER_ARTIST to stringResource(R.string.filter_artists),
                                    FILTER_COMMUNITY_PLAYLIST to stringResource(R.string.filter_community_playlists),
                                    FILTER_FEATURED_PLAYLIST to stringResource(R.string.filter_featured_playlists),
                                    PODCAST_SEARCH_FILTER to stringResource(R.string.filter_podcasts),
                                ),
                            currentValue = searchFilter,
                            onValueUpdate = {
                                if (viewModel.filter.value != it) {
                                    viewModel.filter.value = it
                                }
                                coroutineScope.launch {
                                    lazyListState.animateScrollToItem(0)
                                }
                            },
                            trailing = {
                                SearchToggleChip(
                                    label = stringResource(R.string.search_show_music_videos),
                                    checked = showVideos,
                                    iconRes = R.drawable.slow_motion_video,
                                    onCheckedChange = onShowVideosChange,
                                )
                            },
                        )
                    },
                )
            }

            if (viewModel.isDegraded && viewModel.allModeLoads == 0) {
                item(key = "degraded_notice", contentType = "notice") {
                    SearchDegradedNotice(kind = viewModel.failureKind, onRetry = viewModel::retry)
                }
            }

            if (searchFilter == null) {
                if (rowArtists.isNotEmpty()) {
                    item(key = "all_artists_header", contentType = "section_header") {
                        LiveSectionLabel(stringResource(R.string.artists))
                    }
                    item(key = "all_artists_row", contentType = "artists_row") {
                        androidx.compose.foundation.lazy.LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                        ) {
                            items(
                                items = rowArtists,
                                key = { artist -> "row_artist_${artist.id}" },
                            ) { artist ->
                                SearchArtistChip(
                                    artist = artist,
                                    onClick = { navController.navigate("artist/${artist.id}") },
                                )
                            }
                        }
                    }
                }
                listedSections.forEachIndexed { index, section ->
                    val summary = section.summary
                    if (index > 0) {
                        item(key = "divider_$index", contentType = "divider") {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            )
                        }
                    }

                    val heroItem =
                        summary.items
                            .firstOrNull()
                            ?.takeIf { section.isTopResults && it.id == topResultItem?.id }
                    val sectionItems =
                        when {
                            heroItem != null -> summary.items.drop(1)
                            section.isTopResults -> summary.items
                            else -> summary.items.take(AllModeSectionLimit)
                        }
                    val seeAllFilter = section.filter

                    item(
                        key = "section_header_${summary.title}_$index",
                        contentType = "section_header",
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .width(3.dp)
                                        .height(18.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.primary),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = if (summary.title == "Top results") stringResource(R.string.top_results) else summary.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                            )
                            if (seeAllFilter != null) {
                                Text(
                                    text = stringResource(R.string.see_all),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier =
                                        Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                viewModel.filter.value = seeAllFilter
                                                coroutineScope.launch { lazyListState.scrollToItem(0) }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }

                    if (heroItem != null) {
                        item(
                            key = "top_result_${heroItem.id}",
                            contentType = "top_result",
                        ) {
                            val (primaryAction, secondaryAction) = topResultActions(heroItem)
                            SearchTopResultCard(
                                item = heroItem,
                                isActive =
                                    when (heroItem) {
                                        is SongItem -> mediaMetadata?.id == heroItem.id
                                        is AlbumItem -> mediaMetadata?.album?.id == heroItem.id
                                        else -> false
                                    },
                                isPlaying = isPlaying,
                                onOpen = { openItem(heroItem) },
                                onLongClick = longClickFor(heroItem),
                                primaryAction = primaryAction,
                                secondaryAction = secondaryAction,
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }

                    itemsIndexed(
                        items = sectionItems,
                        key = { itemIndex, item -> "${summary.title}/${item.id}/$itemIndex" },
                        contentType = { _, _ -> "search_result" },
                    ) { _, item ->
                        ytItemContent(item)
                    }

                    item(
                        key = "section_spacer_${summary.title}_$index",
                        contentType = "section_spacer",
                    ) {
                        Spacer(Modifier.height(4.dp))
                    }
                }

                if (allModeSections.isEmpty() && rowArtists.isEmpty() && isAllModeLoaded && viewModel.allModeLoads == 0) {
                    item(key = "empty_all", contentType = "empty") {
                        EmptyPlaceholder(
                            icon = R.drawable.search,
                            text = stringResource(R.string.no_results_found),
                        )
                    }
                }
            } else {
                items(
                    items = viewModel.sortedItems(itemsPage?.items.orEmpty().distinctBy { it.id }, searchSort),
                    key = { "filtered_${it.id}" },
                    contentType = { "search_result" },
                    itemContent = ytItemContent,
                )

                if (itemsPage?.continuation != null) {
                    if (viewModel.loadMoreFailed) {
                        item(key = "load_more_error", contentType = "error") {
                            RetryPlaceholder(
                                onRetry = viewModel::loadMore,
                                message = stringResource(R.string.search_error_more),
                            )
                        }
                    } else {
                        item(key = "loading", contentType = "loading") {
                            ShimmerHost {
                                repeat(3) {
                                    ListItemPlaceHolder()
                                }
                            }
                        }
                    }
                }

                if (itemsPage?.items?.isEmpty() == true) {
                    item(key = "empty_filtered", contentType = "empty") {
                        EmptyPlaceholder(
                            icon = R.drawable.search,
                            text = stringResource(R.string.no_results_found),
                        )
                    }
                }
            }

            val initialLoadPending =
                searchFilter == null && allModeSections.isEmpty() && !isAllModeLoaded ||
                    searchFilter != null && itemsPage == null
            if (initialLoadPending) {
                val loadFailed =
                    if (searchFilter == null) {
                        viewModel.failedFilters.isNotEmpty() && viewModel.allModeLoads == 0
                    } else {
                        searchFilter?.value?.let { it in viewModel.failedFilters } == true
                    }
                if (loadFailed) {
                    item(key = "initial_error", contentType = "error") {
                        RetryPlaceholder(
                            onRetry = viewModel::retry,
                            message = stringResource(searchFailureMessage(viewModel.failureKind)),
                        )
                    }
                } else {
                    item(key = "initial_loading", contentType = "loading") {
                        ShimmerHost {
                            repeat(8) {
                                ListItemPlaceHolder()
                            }
                        }
                    }
                }
            }
        }

        ScreenHeaderHaze(
            hazeState = barState.haze,
            systemBarsTopPadding = systemBarsTopPadding + 4.dp,
            scrolled = lazyListState.canScrollBackward,
        )

        val statusScrimAlpha by animateFloatAsState(
            targetValue = if (lazyListState.canScrollBackward) 1f else 0f,
            animationSpec = tween(200),
            label = "searchResultsStatusScrim",
        )
        val scrimColor = MaterialTheme.colorScheme.surface
        Box(
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(systemBarsTopPadding + 12.dp)
                    .graphicsLayer { alpha = statusScrimAlpha }
                    .background(
                        Brush.verticalGradient(
                            listOf(scrimColor.copy(alpha = 0.94f), scrimColor.copy(alpha = 0.78f), Color.Transparent),
                        ),
                    ),
        )

        val editedQuery = fieldQuery.trim()
        val showLiveOverlay = editingQuery && editedQuery.isNotEmpty() && editedQuery != viewModel.query.trim()
        val overlayLive = rememberLiveSearchResults(if (showLiveOverlay) fieldQuery else "", viewModel.searchProvider)
        val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val overlayBottomReserve = (if (imeVisible) 0.dp else playerAwareBottomPadding) + 66.dp
        AnimatedVisibility(
            visible = showLiveOverlay,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(120)),
            modifier = Modifier.fillMaxSize(),
        ) {
            BoxWithConstraints(
                contentAlignment = Alignment.BottomCenter,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(top = systemBarsTopPadding + 8.dp)
                        .imePadding()
                        .padding(bottom = overlayBottomReserve),
            ) {
                LiveSearchSuggestionsPanel(
                    suggestions = overlayLive.suggestions,
                    artists = overlayLive.artists,
                    songs = overlayLive.songs,
                    navController = navController,
                    maxHeight = maxHeight,
                    hazeState = null,
                    disableBlur = true,
                    onQueryPick = { picked ->
                        fieldQuery = picked
                        focusManager.clearFocus()
                        navigateWithQuery(picked, viewModel.searchProvider)
                    },
                    onDismiss = { focusManager.clearFocus() },
                    query = fieldQuery,
                    loading = overlayLive.loading,
                    onQueryFill = { picked -> fieldQuery = "${picked.trim()} " },
                )
            }
        }

        SearchResultsBottomOverlay(
            state = barState,
            query = fieldQuery,
            onQueryChange = { fieldQuery = it },
            onSearch = { navigateWithQuery(it, viewModel.searchProvider) },
            onBack = { navController.navigateUp() },
            onBackLongClick = { navController.backToMain() },
            placeholder = stringResource(R.string.search_yt_music),
            bottomPadding = playerAwareBottomPadding,
            onFieldFocusChange = { editingQuery = it },
            trailing = {
                SearchSourcePicker(
                    currentScope = SearchSource.ONLINE,
                    currentProvider = viewModel.searchProvider,
                    onSelection = { _, provider ->
                        navigateWithQuery(fieldQuery.ifBlank { viewModel.query }, provider)
                    },
                    includeLocal = false,
                )
                SearchResultsSortMenu(
                    selectedSort = searchSort,
                    onSortSelected = onSearchSortChange,
                )
            },
        )
    }
}
