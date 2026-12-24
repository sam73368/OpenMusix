/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens.podcast

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.navigation.NavController
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalDownloadUtil
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.PodcastSubscriptionsKey
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.playback.ExoDownloadService
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.podcast.EpisodeProgress
import moe.rukamori.archivetune.podcast.Ohdio
import moe.rukamori.archivetune.podcast.PodcastAction
import moe.rukamori.archivetune.podcast.PodcastEpisodeUiModel
import moe.rukamori.archivetune.podcast.PodcastEvent
import moe.rukamori.archivetune.podcast.PodcastLists
import moe.rukamori.archivetune.podcast.PodcastNetwork
import moe.rukamori.archivetune.podcast.PodcastPicks
import moe.rukamori.archivetune.podcast.PodcastProgress
import moe.rukamori.archivetune.podcast.PodcastScreenState
import moe.rukamori.archivetune.podcast.PodcastSeason
import moe.rukamori.archivetune.podcast.PodcastShelves
import moe.rukamori.archivetune.podcast.PodcastShow
import moe.rukamori.archivetune.podcast.PodcastSpeeds
import moe.rukamori.archivetune.podcast.PodcastUiState
import moe.rukamori.archivetune.podcast.SearchPlace
import moe.rukamori.archivetune.podcast.podcastShowKey
import moe.rukamori.archivetune.podcast.toEpisodeRef
import moe.rukamori.archivetune.ui.component.MediaDetailStatePanel
import moe.rukamori.archivetune.ui.tv.LocalTvLayout
import moe.rukamori.archivetune.ui.tv.TvTextEntryPill
import moe.rukamori.archivetune.ui.tv.rememberTvFocusState
import moe.rukamori.archivetune.ui.tv.tvFocusRing
import moe.rukamori.archivetune.ui.utils.YtimgResizePolicy
import moe.rukamori.archivetune.ui.utils.navigateHome
import moe.rukamori.archivetune.ui.utils.resize
import moe.rukamori.archivetune.utils.rememberPreference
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
    // The bar covers the page once the show's name reaches it.
    val titleAt = with(LocalDensity.current) { TitleOffset.roundToPx() }
    val scrolled by remember(titleAt) {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > titleAt }
    }
    val strength = animateFloatAsState(if (scrolled) 0.45f else 1f, tween(400), label = "podcastLight")
    val tv = LocalTvLayout.current
    val waited = remember { state is PodcastScreenState.Loading }
    val playRequester = remember { FocusRequester() }
    if (tv && waited && state is PodcastScreenState.Success) {
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { playRequester.requestFocus() }
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        AmbientBackdrop(
            artwork = (state as? PodcastScreenState.Success)?.uiState?.thumbnailUrl,
            tint = null,
            height = 560.dp,
            strength = { strength.value },
        )
        when (state) {
            PodcastScreenState.Loading -> {
                // Holds the remote's focus, which would go to the rail on an empty page.
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center).then(if (tv) Modifier.focusable() else Modifier))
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
                    playRequester = playRequester,
                    onLoadMore = onLoadMore,
                    onPlayEpisode = onPlayEpisode,
                )
            }
        }

        // The remote has its own Back key, and the rail leads home.
        if (!tv) {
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
    playRequester: FocusRequester,
    onLoadMore: () -> Unit,
    onPlayEpisode: (String, Boolean) -> Unit,
) {
    val systemBarsTopPadding = WindowInsets.systemBars.asPaddingValues().calculateTopPadding()
    val bottomPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val context = LocalContext.current
    LaunchedEffect(context) {
        PodcastProgress.load(context)
        PodcastSpeeds.load(context)
        PodcastPicks.load(context)
    }
    val progress by PodcastProgress.entries.collectAsStateWithLifecycle()
    val speeds by PodcastSpeeds.speeds.collectAsStateWithLifecycle()
    val tv = LocalTvLayout.current
    val playerConnection = LocalPlayerConnection.current
    val nowPlaying = playerConnection?.mediaMetadata?.collectAsStateWithLifecycle()?.value
    val isPlaying = playerConnection?.isPlaying?.collectAsStateWithLifecycle()?.value == true

    var followedJson by rememberPreference(PodcastSubscriptionsKey, "")
    val isFollowed = remember(followedJson, uiState.browseId) { PodcastLists.decodeShows(followedJson).any { it.id == uiState.browseId } }
    var filter by rememberSaveable { mutableStateOf(EpisodeFilter.ALL) }
    var oldestFirst by rememberSaveable { mutableStateOf(uiState.serial) }
    var search by rememberSaveable { mutableStateOf("") }
    var season by rememberSaveable { mutableStateOf<Int?>(null) }
    val shown =
        remember(uiState.episodes, filter, oldestFirst, search, season, if (filter == EpisodeFilter.ALL) null else progress) {
            val kept =
                uiState.episodes.filter { episode ->
                    val listed =
                        when (filter) {
                            EpisodeFilter.ALL -> true
                            EpisodeFilter.UNPLAYED -> progress[episode.id]?.finished != true
                            EpisodeFilter.STARTED -> progress[episode.id]?.finished == false
                        }
                    listed && (season == null || episode.season == season) && (search.isBlank() || PodcastShelves.matches(search, "${episode.title} ${episode.description.orEmpty()}"))
                }
            if (oldestFirst) kept.asReversed() else kept
        }
    val playEpisode: (String) -> Unit = { id ->
        if (nowPlaying?.id == id) playerConnection?.player?.togglePlayPause() else onPlayEpisode(id, oldestFirst)
    }
    // Play goes back to what was started last, else to the newest episode, or to the next one of a story.
    val started =
        remember(uiState.episodes, progress) {
            uiState.episodes.filter { progress[it.id]?.finished == false }.maxByOrNull { progress[it.id]?.updatedAt ?: 0L }
        }
    val next =
        remember(uiState.episodes, progress) {
            if (uiState.serial) uiState.episodes.lastOrNull { progress[it.id]?.finished != true } ?: uiState.episodes.lastOrNull() else uiState.episodes.firstOrNull()
        }
    val playingHere = isPlaying && uiState.episodes.any { it.id == nowPlaying?.id }
    val playShow: () -> Unit = {
        if (playingHere) {
            playerConnection?.player?.togglePlayPause()
        } else {
            (started ?: next)?.let { playEpisode(it.id) }
        }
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

    val later by PodcastPicks.later.collectAsStateWithLifecycle()
    var chosenEpisode by remember { mutableStateOf<EpisodeChoice?>(null) }
    chosenEpisode?.let { EpisodeMenu(it, tv, onOpenShow = null) { chosenEpisode = null } }

    // The newest episode stands out while the list starts with it.
    val newestShown = !uiState.serial && filter == EpisodeFilter.ALL && !oldestFirst && search.isBlank()
    val showKey = remember(uiState.episodes) { uiState.episodes.firstOrNull()?.playbackMetadata?.podcastShowKey() }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = bottomPadding + 16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "podcast_header", contentType = "podcast_header") {
            ShowHeader(
                uiState = uiState,
                topPadding = systemBarsTopPadding,
                playLabel =
                    when {
                        playingHere -> stringResource(R.string.podcasts_playing_now)
                        started != null ->
                            progress[started.id]?.takeIf { it.durationMs > 0L }?.let { stringResource(R.string.podcasts_resume_left, minutesLeft(it)) }
                                ?: stringResource(R.string.podcasts_continue)
                        !uiState.serial -> stringResource(R.string.podcasts_play_latest)
                        next?.id == uiState.episodes.lastOrNull()?.id -> stringResource(R.string.podcasts_start)
                        else -> stringResource(R.string.podcasts_next)
                    },
                playing = playingHere,
                followed = isFollowed,
                speed = if (tv || showKey == null) null else speeds[showKey] ?: 1f,
                tv = tv,
                playRequester = playRequester,
                onPlay = playShow,
                onSpeed = { speed -> showKey?.let { PodcastSpeeds.set(context, it, speed) } },
                onToggleFollow = {
                    followedJson =
                        PodcastLists.toggle(
                            followedJson,
                            // The lists know more of it than its page.
                            PodcastNetwork.directory.known.value[SearchPlace.ALL]?.firstOrNull { it.id == uiState.browseId }
                                ?: PodcastShow(uiState.browseId, uiState.title, uiState.author.orEmpty(), uiState.thumbnailUrl.orEmpty()),
                        )
                },
            )
        }

        uiState.description?.takeIf(String::isNotBlank)?.let { description ->
            item(key = "podcast_description", contentType = "podcast_description") {
                PodcastDescription(description, tv)
            }
        }

        if (tv && showKey != null) {
            item(key = "podcast_speed", contentType = "podcast_speed") {
                PodcastSpeedRow(
                    selected = speeds[showKey],
                    onSelect = { speed -> PodcastSpeeds.set(context, showKey, speed) },
                )
            }
        }

        if (uiState.episodes.size >= SearchableEpisodes) {
            item(key = "podcast_search", contentType = "podcast_search") {
                val modifier = Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 8.dp)
                val hint = stringResource(R.string.podcasts_search_episode)
                if (tv) {
                    TvTextEntryPill(text = search, placeholder = hint, onTextChange = { search = it }, modifier = modifier)
                } else {
                    GlassTextField(search, hint, modifier) { search = it }
                }
            }
        }
        if (uiState.seasons.isNotEmpty()) {
            item(key = "podcast_seasons", contentType = "podcast_seasons") {
                SeasonCards(uiState.seasons, season, tv) { season = it }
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

        fun episodeRows(episodes: List<PodcastEpisodeUiModel>) =
            items(
                items = episodes,
                key = PodcastEpisodeUiModel::id,
                contentType = { "podcast_episode" },
            ) { episode ->
                PodcastEpisodeRow(
                    episode = episode,
                    progress = progress[episode.id],
                    current = nowPlaying?.id == episode.id,
                    playing = isPlaying && nowPlaying?.id == episode.id,
                    highlighted = newestShown && episode.id == uiState.episodes.first().id,
                    tv = tv,
                    later = later.any { it.id == episode.id },
                    onLater = { PodcastPicks.toggleLater(context, episode.playbackMetadata.toEpisodeRef()) },
                    onMore = { chosenEpisode = EpisodeChoice(episode.playbackMetadata.toEpisodeRef()) },
                    onClick = { playEpisode(episode.id) },
                )
            }
        if (uiState.seasons.isEmpty()) {
            episodeRows(shown)
        } else {
            val bySeason = shown.groupBy { it.season }
            val seasons = if (oldestFirst) uiState.seasons.sortedBy { if (it.number == 0) Int.MAX_VALUE else it.number } else uiState.seasons
            seasons.forEach { entry ->
                val episodes = bySeason[entry.number] ?: return@forEach
                item(key = "podcast_season_${entry.number}", contentType = "podcast_season") {
                    SeasonHeader(entry, episodes.size, tv) {
                        // From its first episode, then the following ones.
                        onPlayEpisode((if (oldestFirst) episodes.first() else episodes.last()).id, true)
                    }
                }
                episodeRows(episodes)
            }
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

@Composable
private fun seasonName(number: Int): String =
    if (number == 0) stringResource(R.string.podcasts_season_none) else stringResource(R.string.podcasts_season, number)

/** The seasons by their covers: one press keeps only its episodes, another brings them all back. */
@Composable
private fun SeasonCards(
    seasons: List<PodcastSeason>,
    selected: Int?,
    tv: Boolean,
    onSelect: (Int?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column {
        SectionTitle(stringResource(R.string.podcasts_seasons), onSeeAll = { onSelect(null) }.takeIf { selected != null && !tv })
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(seasons, key = { it.number }) { season ->
                val chosen = season.number == selected
                Column(
                    Modifier
                        .width(SeasonCover + 8.dp)
                        .podcastClickable(tv, 20.dp) { onSelect(season.number.takeIf { !chosen }) }
                        .alpha(if (selected == null || chosen) 1f else 0.6f)
                        .padding(4.dp),
                ) {
                    PodcastArtwork(
                        url = season.artwork,
                        size = SeasonCover,
                        corner = 16.dp,
                        modifier = if (chosen) Modifier.border(3.dp, colors.primary, RoundedCornerShape(16.dp)) else Modifier,
                    )
                    Text(
                        text = seasonName(season.number),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (chosen) colors.primary else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
                    )
                    Text(
                        text = pluralStringResource(R.plurals.n_episode, season.episodeCount, season.episodeCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                    )
                }
            }
        }
    }
}

/** Opens a season in the list, and plays it from its first episode. */
@Composable
private fun SeasonHeader(
    season: PodcastSeason,
    count: Int,
    tv: Boolean,
    onPlay: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, top = 24.dp, bottom = 8.dp)
                // The remote cannot reach a button inside a row: the whole row plays.
                .then(if (tv) Modifier.podcastClickable(true, 20.dp, onClick = onPlay) else Modifier.clip(RoundedCornerShape(20.dp)))
                .background(glass(0.08f))
                .padding(12.dp),
    ) {
        PodcastArtwork(season.artwork, 72.dp, 14.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = seasonName(season.number),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(R.plurals.n_episode, count, count),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        val label = stringResource(R.string.podcasts_season_play)
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .then(if (tv) Modifier else Modifier.clickable(onClickLabel = label, onClick = onPlay))
                    .semantics { contentDescription = label },
        ) { PlayRing(playing = false, size = 44.dp, strong = true) }
    }
}

/** Cover, name, and what to do with the show, over the light of its cover. */
@Composable
private fun ShowHeader(
    uiState: PodcastUiState,
    topPadding: Dp,
    playLabel: String,
    playing: Boolean,
    followed: Boolean,
    speed: Float?,
    tv: Boolean,
    playRequester: FocusRequester,
    onPlay: () -> Unit,
    onSpeed: (Float) -> Unit,
    onToggleFollow: () -> Unit,
) {
    val details =
        listOfNotNull(
            if (uiState.canLoadMore) {
                null
            } else {
                pluralStringResource(if (uiState.isBook) R.plurals.podcasts_part_count else R.plurals.n_episode, uiState.episodes.size, uiState.episodes.size)
            },
            uiState.lengthText,
            uiState.episodes.firstOrNull()?.dateText,
        ).joinToString(" · ")
    val cover = uiState.thumbnailUrl.orEmpty()
    if (tv) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 32.dp, top = topPadding + 24.dp, bottom = 16.dp),
        ) {
            PodcastArtwork(cover, 176.dp, 24.dp, Modifier.shadow(16.dp, RoundedCornerShape(24.dp)))
            Column(Modifier.weight(1f)) {
                ShowTexts(uiState, details, TextAlign.Start)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 16.dp)) {
                    Pill(true, playLabel, true, Modifier.focusRequester(playRequester), icon = if (playing) R.drawable.pause else R.drawable.play, onClick = onPlay)
                    Pill(
                        selected = false,
                        text = stringResource(if (followed) R.string.podcasts_followed_state else R.string.podcasts_follow),
                        tv = true,
                        icon = if (followed) R.drawable.done else R.drawable.add,
                        onClick = onToggleFollow,
                    )
                }
            }
        }
        return
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = topPadding + 56.dp, bottom = 8.dp),
    ) {
        PodcastArtwork(cover, 224.dp, 28.dp, Modifier.shadow(24.dp, RoundedCornerShape(28.dp)))
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 20.dp)) {
            ShowTexts(uiState, details, TextAlign.Center)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(top = 20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable(onClick = onPlay)
                        .padding(horizontal = 16.dp),
            ) {
                Icon(
                    painter = painterResource(if (playing) R.drawable.pause else R.drawable.play),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = playLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FollowButton(followed, 52.dp, onClick = onToggleFollow)
            if (speed != null) SpeedButton(speed, onSpeed)
        }
    }
}

@Composable
private fun ShowTexts(
    uiState: PodcastUiState,
    details: String,
    align: TextAlign,
) {
    Text(
        text = uiState.title,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        textAlign = align,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    uiState.author?.takeIf(String::isNotBlank)?.let { author ->
        Text(
            text = author,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            textAlign = align,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    if (details.isNotBlank()) {
        Text(
            text = details,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = align,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun SpeedButton(
    speed: Float,
    onSpeed: (Float) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val changed = speed != 1f
    Box {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(if (changed) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else glass(0.12f))
                    .clickable(onClickLabel = stringResource(R.string.podcast_speed)) { expanded = true },
        ) {
            Text(
                text = PodcastSpeeds.label(speed),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (changed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Text(
                text = stringResource(R.string.podcast_speed),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            PodcastSpeeds.options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(PodcastSpeeds.label(option), fontWeight = if (option == speed) FontWeight.Bold else null) },
                    onClick = {
                        expanded = false
                        onSpeed(option)
                    },
                )
            }
        }
    }
}

/** Speed of this show only, kept for its next episodes. On a phone it is a button of the header. */
@Composable
private fun PodcastSpeedRow(
    selected: Float?,
    onSelect: (Float) -> Unit,
) {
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
                Pill((selected ?: 1f) == speed, PodcastSpeeds.label(speed), true) { onSelect(speed) }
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
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = PagePadding, vertical = 8.dp),
    ) {
        EpisodeFilter.entries.forEach { entry -> Pill(entry == filter, stringResource(entry.labelRes), tv) { onFilter(entry) } }
        Pill(
            selected = false,
            text = stringResource(if (oldestFirst) R.string.podcasts_sort_oldest else R.string.podcasts_sort_newest),
            tv = tv,
            icon = R.drawable.sort_alt,
            onClick = onToggleOrder,
        )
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
    highlighted: Boolean,
    tv: Boolean,
    /** Kept for later. */
    later: Boolean,
    onLater: () -> Unit,
    onMore: () -> Unit,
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
                ).podcastClickable(tv, 24.dp, onLongClick = onMore, onClick = onClick)
                .background(
                    when {
                        current -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        highlighted -> glass(0.08f)
                        else -> Color.Transparent
                    },
                ).padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
    ) {
        if (highlighted) {
            Text(
                text = stringResource(R.string.podcasts_latest_episode).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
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
                size = 68.dp,
                corner = 14.dp,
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
                        maxLines = if (highlighted) 3 else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PlayRing(playing, 40.dp, strong = current || highlighted, fraction = progress?.takeIf { !finished }?.fraction)
            Column(Modifier.weight(1f)) {
                Text(
                    text = details,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (progress != null && !finished) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // On TV it is in the menu that holding OK opens.
            if (!tv) {
                IconButton(onClick = onLater) {
                    Icon(
                        painter = painterResource(if (later) R.drawable.bookmark_filled else R.drawable.bookmark),
                        contentDescription = stringResource(if (later) R.string.podcasts_later_remove else R.string.podcasts_later_add),
                        tint = if (later) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // Some only exist as a stream: there is no file to keep.
            if (!Ohdio.isStream(episode.id)) EpisodeDownloadButton(episode, tv, downloadRequester, onLeft = { runCatching { rowRequester.requestFocus() } })
        }
        if (!highlighted && !current) HorizontalDivider(Modifier.padding(top = 4.dp, end = 8.dp), color = glass(0.08f))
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
                        // Held, it is not a long press of the row around it.
                        if (event.key != Key.DirectionLeft) return@onPreviewKeyEvent event.isHeldOk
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
                containerColor = if (opaque) MaterialTheme.colorScheme.surface.copy(alpha = 0.94f) else Color.Transparent,
            ),
        modifier = modifier,
    )
}

private const val PaginationThreshold = 4

/** How far the page scrolls before the show's name passes under the bar. */
private val TitleOffset = 256.dp
private val SeasonCover = 112.dp

/** Under this many episodes, looking is faster than typing. */
private const val SearchableEpisodes = 12
private const val EpisodeArtworkDecodeSize = 256
private const val MetadataSeparator = "  •  "
