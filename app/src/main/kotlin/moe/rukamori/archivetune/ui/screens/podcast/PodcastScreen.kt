/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens.podcast

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.core.net.toUri
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalDownloadUtil
import moe.rukamori.archivetune.constants.PodcastSubscriptionsKey
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.playback.ExoDownloadService
import moe.rukamori.archivetune.podcast.PodcastLists
import moe.rukamori.archivetune.podcast.PodcastShow
import moe.rukamori.archivetune.ui.tv.LocalTvLayout
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.ui.tv.rememberTvFocusState
import moe.rukamori.archivetune.ui.tv.tvFocusRing
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.podcast.EpisodeProgress
import moe.rukamori.archivetune.podcast.PodcastAction
import moe.rukamori.archivetune.podcast.PodcastEpisodeUiModel
import moe.rukamori.archivetune.podcast.PodcastEvent
import moe.rukamori.archivetune.podcast.PodcastProgress
import moe.rukamori.archivetune.podcast.PodcastScreenState
import moe.rukamori.archivetune.podcast.PodcastSpeeds
import moe.rukamori.archivetune.podcast.PodcastUiState
import moe.rukamori.archivetune.podcast.podcastShowKey
import moe.rukamori.archivetune.ui.component.MediaDetailHero
import moe.rukamori.archivetune.ui.component.MediaDetailStatePanel
import moe.rukamori.archivetune.ui.utils.YtimgResizePolicy
import moe.rukamori.archivetune.ui.utils.navigateHome
import moe.rukamori.archivetune.ui.utils.resize
import moe.rukamori.archivetune.utils.TvPerformance
import moe.rukamori.archivetune.viewmodels.PodcastViewModel

const val PodcastRoute = "podcast/{browseId}"

@Composable
fun PodcastScreen(
    navController: NavController,
    viewModel: PodcastViewModel = hiltViewModel(),
) {
    val state by viewModel.screenState.collectAsStateWithLifecycle()
    val playerConnection = LocalPlayerConnection.current
    val snackbarHostState = remember { SnackbarHostState() }
    val unknownErrorMessage = stringResource(R.string.error_unknown)
    val onRetry = remember(viewModel) { { viewModel.onAction(PodcastAction.Retry) } }
    val onLoadMore = remember(viewModel) { { viewModel.onAction(PodcastAction.LoadMore) } }
    val onPlayEpisode =
        remember(viewModel) {
            { id: String, oldestFirst: Boolean -> viewModel.onAction(PodcastAction.PlayEpisode(id, oldestFirst)) }
        }
    val onBack: () -> Unit = remember(navController) { { navController.navigateUp() } }
    val onHome: () -> Unit = remember(navController) { { navController.navigateHome() } }

    LaunchedEffect(viewModel, playerConnection, unknownErrorMessage) {
        viewModel.events.collect { event ->
            when (event) {
                is PodcastEvent.Play -> {
                    playerConnection?.playQueue(
                        ListQueue(
                            title = event.request.title,
                            items = event.request.items.map { metadata -> metadata.toMediaItem() },
                            startIndex = event.request.startIndex,
                        ),
                    )
                }

                is PodcastEvent.ShowMessage -> {
                    val message =
                        when (event.messageResId) {
                            R.string.error_unknown -> unknownErrorMessage
                            else -> unknownErrorMessage
                        }
                    snackbarHostState.showSnackbar(message)
                }
            }
        }
    }

    PodcastScreenContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onHome = onHome,
        onRetry = onRetry,
        onLoadMore = onLoadMore,
        onPlayEpisode = onPlayEpisode,
    )
}

@Composable
private fun PodcastScreenContent(
    state: PodcastScreenState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onPlayEpisode: (String, Boolean) -> Unit,
) {
    val listState = rememberLazyListState()
    // The bar only covers the page once its cover and title have scrolled away.
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    Box(modifier = Modifier.fillMaxSize()) {
        when (state) {
            PodcastScreenState.Loading -> {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }

            PodcastScreenState.Empty -> {
                MediaDetailStatePanel(
                    title = stringResource(R.string.episodes),
                    description = stringResource(R.string.podcast_has_no_episodes),
                    iconRes = R.drawable.mic,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            is PodcastScreenState.Error -> {
                MediaDetailStatePanel(
                    title = stringResource(R.string.podcast),
                    description = stringResource(state.messageResId),
                    iconRes = R.drawable.error,
                    actionLabel = stringResource(R.string.retry),
                    onAction = onRetry,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            is PodcastScreenState.Success -> {
                PodcastSuccessContent(
                    uiState = state.uiState,
                    listState = listState,
                    onLoadMore = onLoadMore,
                    onPlayEpisode = onPlayEpisode,
                )
            }
        }

        // The remote has its own Back key, and the rail leads home.
        if (!LocalTvLayout.current) {
            PodcastTopAppBar(
                title = (state as? PodcastScreenState.Success)?.uiState?.title.orEmpty().takeIf { scrolled }.orEmpty(),
                opaque = scrolled,
                onBack = onBack,
                onHome = onHome,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(LocalPlayerAwareWindowInsets.current.asPaddingValues()),
        )
    }
}

@Composable
private fun PodcastSuccessContent(
    uiState: PodcastUiState,
    listState: LazyListState,
    onLoadMore: () -> Unit,
    onPlayEpisode: (String, Boolean) -> Unit,
) {
    val systemBarsTopPadding = WindowInsets.systemBars.asPaddingValues().calculateTopPadding()
    val bottomPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val context = LocalContext.current
    LaunchedEffect(context) {
        PodcastProgress.load(context)
        PodcastSpeeds.load(context)
    }
    val progress by PodcastProgress.entries.collectAsStateWithLifecycle()
    val speeds by PodcastSpeeds.speeds.collectAsStateWithLifecycle()
    val subtitle = remember(uiState.author) { uiState.author?.let(::AnnotatedString) }
    val tv = LocalTvLayout.current
    val playerConnection = LocalPlayerConnection.current
    val nowPlaying = playerConnection?.mediaMetadata?.collectAsStateWithLifecycle()?.value
    val isPlaying = playerConnection?.isPlaying?.collectAsStateWithLifecycle()?.value == true

    var followedJson by rememberPreference(PodcastSubscriptionsKey, "")
    val isFollowed = remember(followedJson, uiState.browseId) { PodcastLists.decodeShows(followedJson).any { it.id == uiState.browseId } }
    var filter by rememberSaveable { mutableStateOf(EpisodeFilter.ALL) }
    var oldestFirst by rememberSaveable { mutableStateOf(false) }
    val shown =
        remember(uiState.episodes, filter, oldestFirst, if (filter == EpisodeFilter.ALL) null else progress) {
            val kept =
                uiState.episodes.filter { episode ->
                    when (filter) {
                        EpisodeFilter.ALL -> true
                        EpisodeFilter.UNPLAYED -> progress[episode.id]?.finished != true
                        EpisodeFilter.STARTED -> progress[episode.id]?.finished == false
                    }
                }
            if (oldestFirst) kept.asReversed() else kept
        }
    val playEpisode: (String) -> Unit = { id ->
        if (nowPlaying?.id == id) playerConnection?.player?.togglePlayPause() else onPlayEpisode(id, oldestFirst)
    }
    // Play goes back to what was started last, else to the first episode shown.
    val playShow: () -> Unit = {
        val started =
            uiState.episodes
                .filter { progress[it.id]?.finished == false }
                .maxByOrNull { progress[it.id]?.updatedAt ?: 0L }
        (started ?: shown.firstOrNull() ?: uiState.episodes.firstOrNull())?.let { onPlayEpisode(it.id, oldestFirst) }
    }

    LaunchedEffect(listState, uiState.canLoadMore, uiState.isLoadingMore, uiState.episodes.size) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            layoutInfo.totalItemsCount > 0 && lastVisibleIndex >= layoutInfo.totalItemsCount - PaginationThreshold
        }.distinctUntilChanged()
            .filter { shouldLoad -> shouldLoad && uiState.canLoadMore && !uiState.isLoadingMore }
            .collect { onLoadMore() }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = bottomPadding + 16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "podcast_header", contentType = "podcast_header") {
            MediaDetailHero(
                title = uiState.title,
                thumbnailUrl = uiState.thumbnailUrl,
                fallbackIcon = R.drawable.mic,
                systemBarsTopPadding = systemBarsTopPadding,
                subtitle = subtitle,
                metadata =
                    if (uiState.canLoadMore) {
                        stringResource(R.string.episodes)
                    } else {
                        pluralStringResource(R.plurals.n_episode, uiState.episodes.size, uiState.episodes.size)
                    },
                description = null,
                isAdded = isFollowed,
                addContentDescription = R.string.podcasts_follow,
                removeContentDescription = R.string.podcasts_unfollow,
                onShuffle = null,
                onPlay = playShow,
                onToggleAdd = {
                    followedJson =
                        PodcastLists.toggle(
                            followedJson,
                            PodcastShow(uiState.browseId, uiState.title, uiState.author.orEmpty(), uiState.thumbnailUrl.orEmpty()),
                        )
                },
            )
        }

        uiState.description?.takeIf(String::isNotBlank)?.let { description ->
            item(key = "podcast_description", contentType = "podcast_description") {
                PodcastDescription(description, tv)
            }
        }

        val showKey = uiState.episodes.firstOrNull()?.playbackMetadata?.podcastShowKey()
        if (showKey != null) {
            item(key = "podcast_speed", contentType = "podcast_speed") {
                PodcastSpeedRow(
                    selected = speeds[showKey],
                    onSelect = { speed -> PodcastSpeeds.set(context, showKey, speed) },
                )
            }
        }

        item(key = "podcast_filters", contentType = "podcast_filters") {
            EpisodeFilters(
                filter = filter,
                oldestFirst = oldestFirst,
                tv = tv,
                onFilter = { filter = it },
                onToggleOrder = { oldestFirst = !oldestFirst },
            )
        }
        if (shown.isEmpty()) {
            item(key = "podcast_filter_empty", contentType = "podcast_filter_empty") {
                Text(
                    text = stringResource(R.string.podcasts_filter_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                )
            }
        }

        items(
            items = shown,
            key = PodcastEpisodeUiModel::id,
            contentType = { "podcast_episode" },
        ) { episode ->
            PodcastEpisodeRow(
                episode = episode,
                progress = progress[episode.id],
                current = nowPlaying?.id == episode.id,
                playing = isPlaying && nowPlaying?.id == episode.id,
                tv = tv,
                onClick = { playEpisode(episode.id) },
            )
        }

        if (uiState.isLoadingMore) {
            item(key = "podcast_loading_more", contentType = "podcast_loading_more") {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                }
            }
        }
    }
}

/** Speed of this show only, kept for its next episodes. */
@Composable
private fun PodcastSpeedRow(
    selected: Float?,
    onSelect: (Float) -> Unit,
) {
    val tv = TvPerformance.isTelevision
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(
            text = stringResource(R.string.podcast_speed),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 4.dp),
        ) {
            PodcastSpeeds.options.forEach { speed ->
                val focus = rememberTvFocusState()
                FilterChip(
                    selected = (selected ?: 1f) == speed,
                    onClick = { onSelect(speed) },
                    label = { Text(PodcastSpeeds.label(speed)) },
                    modifier =
                        if (tv) {
                            Modifier
                                .tvFocusRing(focus, 8.dp, 2.dp)
                                .onFocusChanged { focus.focused = it.isFocused }
                        } else {
                            Modifier
                        },
                )
            }
        }
    }
}

private enum class EpisodeFilter(
    val labelRes: Int,
) {
    ALL(R.string.podcasts_filter_all),
    UNPLAYED(R.string.podcasts_filter_unplayed),
    STARTED(R.string.podcasts_filter_started),
}

@Composable
private fun EpisodeFilters(
    filter: EpisodeFilter,
    oldestFirst: Boolean,
    tv: Boolean,
    onFilter: (EpisodeFilter) -> Unit,
    onToggleOrder: () -> Unit,
) {
    @Composable
    fun Chip(
        selected: Boolean,
        label: String,
        onClick: () -> Unit,
    ) {
        val focus = rememberTvFocusState()
        FilterChip(
            selected = selected,
            onClick = onClick,
            label = { Text(label) },
            modifier =
                if (tv) {
                    Modifier.tvFocusRing(focus, 8.dp, 2.dp).onFocusChanged { focus.focused = it.isFocused }
                } else {
                    Modifier
                },
        )
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 4.dp),
    ) {
        EpisodeFilter.entries.forEach { entry -> Chip(entry == filter, stringResource(entry.labelRes)) { onFilter(entry) } }
        Chip(oldestFirst, stringResource(if (oldestFirst) R.string.podcasts_sort_oldest else R.string.podcasts_sort_newest), onToggleOrder)
    }
}

/** Three lines, the rest on a tap: the episodes stay close. */
@Composable
private fun PodcastDescription(
    text: String,
    tv: Boolean,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = if (expanded) Int.MAX_VALUE else 3,
        overflow = TextOverflow.Ellipsis,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .podcastClickable(tv, 12.dp) { expanded = !expanded }
                .padding(8.dp),
    )
}

@Composable
private fun PodcastEpisodeRow(
    episode: PodcastEpisodeUiModel,
    progress: EpisodeProgress?,
    current: Boolean,
    playing: Boolean,
    tv: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowRequester = remember { FocusRequester() }
    val downloadRequester = remember { FocusRequester() }
    val finished = progress?.finished == true
    val details =
        listOfNotNull(
            episode.dateText,
            when {
                finished -> stringResource(R.string.podcast_episode_finished)
                progress != null && progress.durationMs > 0L -> minutesLeft(progress)
                progress != null -> stringResource(R.string.podcast_episode_started)
                else -> episode.durationText
            },
        ).joinToString(MetadataSeparator)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .focusRequester(rowRequester)
                .then(
                    if (tv) {
                        // The button is inside the row's bounds, where focus search never goes.
                        Modifier.onKeyEvent { event ->
                            if (event.key != Key.DirectionRight || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                            runCatching { downloadRequester.requestFocus() }.isSuccess
                        }
                    } else {
                        Modifier
                    },
                ).podcastClickable(tv, 16.dp, onClick)
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PodcastArtwork(
                url =
                    remember(episode.thumbnailUrl) {
                        episode.thumbnailUrl
                            .resize(
                                width = EpisodeArtworkDecodeSize,
                                height = EpisodeArtworkDecodeSize,
                                ytimgResizePolicy = YtimgResizePolicy.PreserveOriginal,
                            )
                    },
                size = 64.dp,
                corner = 12.dp,
            )
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = episode.title,
                    style = MaterialTheme.typography.titleSmall,
                    color =
                        when {
                            current -> MaterialTheme.colorScheme.primary
                            finished -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                episode.description?.takeIf(String::isNotBlank)?.let { description ->
                    Text(
                        text = remember(description) { description.replace('\n', ' ') },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PlayCircle(playing, 32.dp, strong = current)
            Column(Modifier.weight(1f)) {
                Text(
                    text = details,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (progress != null && !finished) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (progress != null && !finished && progress.durationMs > 0L) {
                    LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.width(120.dp).padding(top = 4.dp))
                }
            }
            EpisodeDownloadButton(episode, tv, downloadRequester, onLeft = { runCatching { rowRequester.requestFocus() } })
        }
        HorizontalDivider(Modifier.padding(top = 4.dp, end = 8.dp))
    }
}

@Composable
private fun EpisodeDownloadButton(
    episode: PodcastEpisodeUiModel,
    tv: Boolean,
    requester: FocusRequester,
    onLeft: () -> Unit,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val downloadUtil = LocalDownloadUtil.current
    val download by remember(downloadUtil, episode.id) { downloadUtil.getDownload(episode.id) }.collectAsStateWithLifecycle(null)
    val state = download?.state
    val running = state == Download.STATE_QUEUED || state == Download.STATE_DOWNLOADING || state == Download.STATE_RESTARTING
    val present = running || state == Download.STATE_COMPLETED
    val focus = rememberTvFocusState()
    IconButton(
        onClick = {
            val existing = download
            if (present && existing != null) {
                DownloadService.sendRemoveDownload(context, ExoDownloadService::class.java, existing.request.id, false)
            } else {
                database.transaction { insert(episode.playbackMetadata) }
                val key = downloadUtil.currentSourceDownloadTarget(episode.id).key
                DownloadService.sendAddDownload(
                    context,
                    ExoDownloadService::class.java,
                    DownloadRequest
                        .Builder(key, episode.id.toUri())
                        .setCustomCacheKey(key)
                        .setData(episode.title.toByteArray())
                        .build(),
                    false,
                )
            }
        },
        modifier =
            if (tv) {
                Modifier
                    .tvFocusRing(focus, 20.dp, 2.dp)
                    .onPreviewKeyEvent { event ->
                        if (event.key != Key.DirectionLeft) return@onPreviewKeyEvent false
                        if (event.type == KeyEventType.KeyDown) onLeft()
                        true
                    }.focusRequester(requester)
                    .onFocusChanged { focus.focused = it.isFocused }
            } else {
                Modifier
            },
    ) {
        if (running) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Icon(
                painter = painterResource(if (present) R.drawable.offline else R.drawable.download),
                contentDescription = stringResource(if (present) R.string.podcasts_downloaded else R.string.podcasts_download),
                tint = if (present) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PodcastTopAppBar(
    title: String,
    opaque: Boolean,
    onBack: () -> Unit,
    onHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.arrow_back),
                    contentDescription = stringResource(R.string.back_button_desc),
                )
            }
        },
        actions = {
            IconButton(onClick = onHome) {
                Icon(
                    painter = painterResource(R.drawable.home_outlined),
                    contentDescription = stringResource(R.string.home),
                )
            }
        },
        colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = if (opaque) MaterialTheme.colorScheme.surface else Color.Transparent,
            ),
        modifier = modifier,
    )
}

private const val PaginationThreshold = 4
private const val EpisodeArtworkDecodeSize = 256
private const val MetadataSeparator = "  •  "
