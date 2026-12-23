/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * Podcasts tab. "For you": what is started, the followed shows and their new
 * episodes. "Discover": charts and themes by country. The search covers the
 * whole Apple Podcasts catalog, and opens any RSS address pasted in it.
 */

package moe.rukamori.archivetune.ui.screens.podcast

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.MiniPlayerBottomSpacing
import moe.rukamori.archivetune.constants.MiniPlayerHeight
import moe.rukamori.archivetune.constants.NavigationBarHeight
import moe.rukamori.archivetune.constants.PodcastAreaKey
import moe.rukamori.archivetune.constants.PodcastSubscriptionsKey
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.podcast.EpisodeAge
import moe.rukamori.archivetune.podcast.EpisodeProgress
import moe.rukamori.archivetune.podcast.PODCAST_FEED_PREFIX
import moe.rukamori.archivetune.podcast.PodcastArea
import moe.rukamori.archivetune.podcast.PodcastCatalog
import moe.rukamori.archivetune.podcast.PodcastEpisodeRef
import moe.rukamori.archivetune.podcast.PodcastLists
import moe.rukamori.archivetune.podcast.PodcastProgress
import moe.rukamori.archivetune.podcast.PodcastRecents
import moe.rukamori.archivetune.podcast.PodcastShow
import moe.rukamori.archivetune.podcast.PodcastTexts
import moe.rukamori.archivetune.podcast.PodcastTheme
import moe.rukamori.archivetune.podcast.podcastCover
import moe.rukamori.archivetune.podcast.podcastRoute
import moe.rukamori.archivetune.podcast.toMediaMetadata
import moe.rukamori.archivetune.podcast.utcOffsetSec
import moe.rukamori.archivetune.ui.tv.LocalTvLayout
import moe.rukamori.archivetune.ui.tv.TvTextEntryPill
import moe.rukamori.archivetune.ui.tv.TvTokens
import moe.rukamori.archivetune.ui.tv.rememberTvFocusState
import moe.rukamori.archivetune.ui.tv.tvFocusRing
import moe.rukamori.archivetune.utils.rememberPreference

private val PagePadding = 16.dp
private const val FEATURED_COUNT = 10
private const val NEW_BADGE_MAX = 9

/** The rail takes the focus when a page closes: ask after it. */
private const val RETURN_FOCUS_DELAY_MS = 250L

/** Text over a theme's color. */
private val OnTile = Color.White

@Composable
fun PodcastsScreen(
    navController: NavController,
    viewModel: PodcastsViewModel = viewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val nowPlaying by playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val featured by viewModel.featured.collectAsStateWithLifecycle()
    val themed by viewModel.themed.collectAsStateWithLifecycle()
    val newEpisodes by viewModel.newEpisodes.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()

    val context = LocalContext.current
    LaunchedEffect(context) {
        PodcastProgress.load(context)
        PodcastRecents.load(context)
    }
    val progress by PodcastProgress.entries.collectAsStateWithLifecycle()
    val recents by PodcastRecents.episodes.collectAsStateWithLifecycle()
    val started =
        remember(recents, progress) { recents.filter { episode -> progress[episode.id]?.let { !it.finished } == true }.take(12) }

    var followedJson by rememberPreference(PodcastSubscriptionsKey, "")
    val followed = remember(followedJson) { PodcastLists.decodeShows(followedJson) }
    val followedIds = remember(followed) { followed.mapTo(HashSet()) { it.id } }
    LaunchedEffect(followedIds) { viewModel.loadEpisodes(followed) }

    var areaName by rememberPreference(PodcastAreaKey, PodcastArea.QUEBEC.name)
    val area = remember(areaName) { PodcastArea.entries.firstOrNull { it.name == areaName } ?: PodcastArea.QUEBEC }
    LaunchedEffect(area) { viewModel.showArea(area) }
    var themeName by rememberSaveable { mutableStateOf<String?>(null) }
    val theme = remember(themeName) { PodcastTheme.entries.firstOrNull { it.name == themeName } }
    LaunchedEffect(area, theme) { viewModel.showTheme(area, theme) }

    // A first visit has nothing of its own to show yet.
    var chosenPage by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val forYou = chosenPage ?: (followed.isNotEmpty() || started.isNotEmpty())

    val french = LocalConfiguration.current.locales[0].language == "fr"
    val tv = LocalTvLayout.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val scrollToTop =
        navController.currentBackStackEntry
            ?.savedStateHandle
            ?.getStateFlow("scrollToTop", false)
            ?.collectAsStateWithLifecycle()
    LaunchedEffect(scrollToTop?.value) {
        if (scrollToTop?.value == true) {
            listState.animateScrollToItem(0)
            navController.currentBackStackEntry?.savedStateHandle?.set("scrollToTop", false)
        }
    }

    val insets = LocalPlayerAwareWindowInsets.current
    val topPadding = if (tv) TvTokens.SafeTop else insets.asPaddingValues().calculateTopPadding()
    val systemBottom = WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
    val bottomPadding =
        if (tv) {
            TvTokens.ScreenPaddingVertical
        } else {
            maxOf(
                insets.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding(),
                systemBottom + NavigationBarHeight + MiniPlayerHeight + MiniPlayerBottomSpacing,
            ) + 24.dp
        }
    val horizontalPadding = if (tv) 24.dp else 0.dp

    // On TV, coming back from a show puts the remote back on it.
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val returnTo = remember { mutableStateOf(opened) }
    LaunchedEffect(Unit) { opened = null }
    val openShow: (String, PodcastShow) -> Unit = { from, show ->
        opened = "${from}_${show.id}"
        chosenPage = forYou
        navController.navigate(podcastRoute(show.id))
    }
    // A first follow must not swap the page under the finger.
    val toggleFollow: (PodcastShow) -> Unit = {
        chosenPage = forYou
        followedJson = PodcastLists.toggle(followedJson, it)
    }
    val play: (PodcastEpisodeRef, List<PodcastEpisodeRef>) -> Unit = { episode, following ->
        if (nowPlaying?.id == episode.id) {
            playerConnection.player.togglePlayPause()
        } else {
            val queue = (listOf(episode) + following).distinctBy { it.id }.map { it.toMediaMetadata().toMediaItem() }
            playerConnection.playQueue(ListQueue(title = episode.showTitle, items = queue))
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(start = horizontalPadding, end = horizontalPadding, top = topPadding + 8.dp, bottom = bottomPadding),
        ) {
            item(key = "search", contentType = "search") { SearchField(query, tv, viewModel::onQueryChange) }

            val feedAddress = PodcastCatalog.typedFeed(query)
            if (feedAddress != null) {
                item(key = "address", contentType = "address") {
                    AddressRow(feedAddress, tv) { navController.navigate(podcastRoute(PODCAST_FEED_PREFIX + feedAddress)) }
                }
                return@LazyColumn
            }

            val found = results
            if (found != null) {
                title("results", R.string.podcasts_results)
                shows(
                    key = "results",
                    state = found,
                    ranked = false,
                    french = french,
                    tv = tv,
                    followedIds = followedIds,
                    returnTo = returnTo,
                    onRetry = { viewModel.onQueryChange(query) },
                    onOpen = { openShow("results", it) },
                    onToggleFollow = toggleFollow,
                )
                return@LazyColumn
            }

            item(key = "pages", contentType = "pages") { PageSwitch(forYou, tv) { chosenPage = it } }

            if (forYou) {
                if (followed.isEmpty() && started.isEmpty()) {
                    item(key = "empty", contentType = "empty") { EmptyForYou(tv) { chosenPage = false } }
                    return@LazyColumn
                }
                if (started.isNotEmpty()) {
                    title("continue", R.string.podcasts_continue)
                    item(key = "continue_cards", contentType = "continue_cards") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = PagePadding, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(started, key = { it.id }) { episode ->
                                ContinueCard(
                                    episode = episode,
                                    progress = progress[episode.id],
                                    playing = isPlaying && nowPlaying?.id == episode.id,
                                    tv = tv,
                                    onClick = { play(episode, emptyList()) },
                                )
                            }
                        }
                    }
                }
                if (followed.isNotEmpty()) {
                    val waiting = newEpisodes.filter { it.id !in progress }.groupingBy { it.showId }.eachCount()
                    title("followed", R.string.podcasts_followed)
                    item(key = "followed_covers", contentType = "covers") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = PagePadding, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(followed, key = { it.id }) { show ->
                                CoverCard(show, 92.dp, tv, returnTo, "followed_${show.id}", newBadge(waiting[show.id] ?: 0)) {
                                    openShow("followed", show)
                                }
                            }
                        }
                    }
                    title("new", R.string.podcasts_new)
                    if (refreshing) {
                        item(key = "new_loading", contentType = "loading_line") {
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 4.dp))
                        }
                    }
                    episodes(
                        episodes = newEpisodes,
                        progress = progress,
                        nowPlayingId = nowPlaying?.id,
                        isPlaying = isPlaying,
                        loading = refreshing,
                        french = french,
                        tv = tv,
                        onPlay = play,
                    )
                }
                return@LazyColumn
            }

            item(key = "areas", contentType = "areas") { AreaChips(area, french, tv) { areaName = it.name } }

            val top = (featured as? ShowsState.Loaded)?.shows.orEmpty()
            if (top.isNotEmpty()) {
                title("featured", R.string.podcasts_featured)
                item(key = "featured_covers", contentType = "covers") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = PagePadding, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        itemsIndexed(top.take(FEATURED_COUNT), key = { _, show -> show.id }) { _, show ->
                            CoverCard(show, 152.dp, tv, returnTo, "featured_${show.id}") { openShow("featured", show) }
                        }
                    }
                }
            }
            title("themes", R.string.podcasts_themes)
            item(key = "theme_tiles", contentType = "themes") {
                ThemeTiles(selected = theme, french = french, tv = tv) { picked ->
                    themeName = picked.name.takeIf { it != themeName }
                    if (!tv && themeName != null) {
                        // The list changes below the tiles: bring it into view.
                        val index = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "themes" || it.key == "theme_tiles" }?.index
                        if (index != null) scope.launch { listState.animateScrollToItem(index) }
                    }
                }
            }
            item(key = "list_title", contentType = "title") {
                SectionTitle(
                    theme?.label(french)
                        ?: stringResource(if (area == PodcastArea.QUEBEC) R.string.podcasts_quebec else R.string.podcasts_top),
                )
            }
            shows(
                key = "list",
                state = if (theme == null) featured else themed,
                // Québec has no chart: a rank there would be invented.
                ranked = area != PodcastArea.QUEBEC,
                french = french,
                tv = tv,
                followedIds = followedIds,
                returnTo = returnTo,
                onRetry = {
                    if (theme == null) viewModel.showArea(area) else viewModel.showTheme(area, theme)
                },
                onOpen = { openShow("list", it) },
                onToggleFollow = toggleFollow,
            )
        }
        if (!tv) {
            // Opaque backing behind the status bar: the page scrolls under it.
            Box(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(MaterialTheme.colorScheme.surface),
            )
        }
    }
}

private fun newBadge(count: Int): String? =
    when {
        count <= 0 -> null
        count > NEW_BADGE_MAX -> "$NEW_BADGE_MAX+"
        else -> count.toString()
    }

private fun LazyListScope.title(
    key: String,
    textRes: Int,
) {
    item(key = key, contentType = "title") { SectionTitle(stringResource(textRes)) }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = PagePadding, end = PagePadding, top = 24.dp, bottom = 8.dp),
    )
}

/** Clickable with the remote's focus ring on TV, before the clip that would cut it. */
@Composable
internal fun Modifier.podcastClickable(
    tv: Boolean,
    corner: Dp,
    onClick: () -> Unit,
): Modifier {
    val focus = rememberTvFocusState()
    val ringed = if (tv) tvFocusRing(focus, corner, 2.dp).onFocusChanged { focus.focused = it.isFocused } else this
    return ringed.clip(RoundedCornerShape(corner)).clickable(onClick = onClick)
}

/** Takes the focus once, when the page comes back from the show opened here. */
@Composable
private fun Modifier.returnFocus(
    tv: Boolean,
    returnTo: MutableState<String?>,
    key: String,
): Modifier {
    if (!tv || returnTo.value != key) return this
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(RETURN_FOCUS_DELAY_MS)
        runCatching { requester.requestFocus() }
        returnTo.value = null
    }
    return focusRequester(requester)
}

@Composable
private fun SearchField(
    query: String,
    tv: Boolean,
    onChange: (String) -> Unit,
) {
    val modifier = Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 4.dp)
    if (tv) {
        TvTextEntryPill(
            text = query,
            placeholder = stringResource(R.string.podcasts_search_hint),
            onTextChange = onChange,
            modifier = modifier,
        )
        return
    }
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.podcasts_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(painterResource(R.drawable.search), contentDescription = null) },
        trailingIcon =
            if (query.isNotEmpty()) {
                { IconButton(onClick = { onChange("") }) { Icon(painterResource(R.drawable.close), contentDescription = null) } }
            } else {
                null
            },
        shape = RoundedCornerShape(28.dp),
        modifier = modifier,
    )
}

@Composable
private fun AddressRow(
    address: String,
    tv: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().padding(8.dp).podcastClickable(tv, 16.dp, onClick).padding(8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
        ) {
            Icon(painterResource(R.drawable.podcasts), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.podcasts_open_address), style = MaterialTheme.typography.titleMedium)
            Text(
                text = address,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PageSwitch(
    forYou: Boolean,
    tv: Boolean,
    onSelect: (Boolean) -> Unit,
) {
    val requesters = remember { listOf(true, false).associateWith { FocusRequester() } }
    Row(
        modifier =
            Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .padding(horizontal = PagePadding, vertical = 8.dp)
                .then(
                    if (tv) {
                        Modifier.focusProperties { enter = { requesters.getValue(forYou) } }.focusGroup()
                    } else {
                        Modifier
                    },
                ).clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(4.dp),
    ) {
        listOf(true to R.string.podcasts_for_you, false to R.string.podcasts_discover).forEach { (page, label) ->
            val selected = page == forYou
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                        .focusRequester(requesters.getValue(page))
                        .podcastClickable(tv, 20.dp) { onSelect(page) }
                        .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent),
            ) {
                Text(
                    text = stringResource(label),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun EmptyForYou(
    tv: Boolean,
    onDiscover: () -> Unit,
) {
    val focus = rememberTvFocusState()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.podcasts),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        )
        Text(
            text = stringResource(R.string.podcasts_empty_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            text = stringResource(R.string.podcasts_empty_text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        Button(
            onClick = onDiscover,
            modifier =
                if (tv) {
                    Modifier.tvFocusRing(focus, 24.dp, 2.dp).onFocusChanged { focus.focused = it.isFocused }
                } else {
                    Modifier
                },
        ) { Text(stringResource(R.string.podcasts_discover)) }
    }
}

@Composable
private fun AreaChips(
    area: PodcastArea,
    french: Boolean,
    tv: Boolean,
    onSelect: (PodcastArea) -> Unit,
) {
    val requesters = remember { PodcastArea.entries.associateWith { FocusRequester() } }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .then(
                    if (tv) {
                        Modifier.focusProperties { enter = { requesters.getValue(area) } }.focusGroup()
                    } else {
                        Modifier
                    },
                ).horizontalScroll(rememberScrollState())
                .padding(horizontal = PagePadding),
    ) {
        PodcastArea.entries.forEach { entry ->
            val focus = rememberTvFocusState()
            FilterChip(
                selected = entry == area,
                onClick = { onSelect(entry) },
                label = { Text(entry.label(french)) },
                modifier =
                    if (tv) {
                        Modifier
                            .tvFocusRing(focus, 8.dp, 2.dp)
                            .focusRequester(requesters.getValue(entry))
                            .onFocusChanged { focus.focused = it.isFocused }
                    } else {
                        Modifier
                    },
            )
        }
    }
}

@Composable
internal fun PodcastArtwork(
    url: String,
    size: Dp,
    corner: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        // Under the cover: seen while it loads, or when there is none.
        Icon(
            painter = painterResource(R.drawable.podcasts),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(size / 3),
        )
        if (url.isNotBlank()) {
            AsyncImage(
                model = remember(url, size) { podcastCover(url, if (size > 100.dp) 400 else 200) },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** An episode to pick up again: what is left matters more than its date. */
@Composable
private fun ContinueCard(
    episode: PodcastEpisodeRef,
    progress: EpisodeProgress?,
    playing: Boolean,
    tv: Boolean,
    onClick: () -> Unit,
) {
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val tint = MaterialTheme.colorScheme.primaryContainer
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier
                .width(320.dp)
                .podcastClickable(tv, 24.dp, onClick)
                .background(remember(base, tint) { Brush.linearGradient(listOf(lerp(base, tint, 0.6f), base)) })
                .padding(12.dp),
    ) {
        PodcastArtwork(episode.artwork, 96.dp, 16.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = episode.showTitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = episode.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    if (progress != null && progress.durationMs > 0L) {
                        LinearProgressIndicator(
                            progress = { progress.fraction },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                        )
                        Text(
                            text = minutesLeft(progress),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                PlayCircle(playing, 40.dp, strong = true)
            }
        }
    }
}

@Composable
internal fun minutesLeft(progress: EpisodeProgress): String {
    val minutes = ((progress.durationMs - progress.positionMs) / 60_000L).toInt().coerceAtLeast(1)
    return pluralStringResource(R.plurals.podcast_minutes_left, minutes, minutes)
}

@Composable
internal fun PlayCircle(
    playing: Boolean,
    size: Dp,
    strong: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(CircleShape).background(if (strong) colors.primary else colors.surfaceContainerHighest),
    ) {
        Icon(
            painter = painterResource(if (playing) R.drawable.pause else R.drawable.play),
            contentDescription = null,
            tint = if (strong) colors.onPrimary else colors.primary,
            modifier = Modifier.size(size / 2),
        )
    }
}

@Composable
private fun CoverCard(
    show: PodcastShow,
    size: Dp,
    tv: Boolean,
    returnTo: MutableState<String?>,
    returnKey: String,
    badge: String? = null,
    onClick: () -> Unit,
) {
    Column(Modifier.width(size).returnFocus(tv, returnTo, returnKey).podcastClickable(tv, 16.dp, onClick)) {
        Box {
            PodcastArtwork(show.artwork, size, 16.dp)
            if (badge != null) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            text = show.title,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
        )
        Text(
            text = show.author,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
        )
    }
}

@Composable
private fun ThemeTiles(
    selected: PodcastTheme?,
    french: Boolean,
    tv: Boolean,
    onSelect: (PodcastTheme) -> Unit,
) {
    // Two rows: twice the themes in view for the same height.
    val columns = remember { PodcastTheme.entries.chunked(2) }
    LazyRow(
        contentPadding = PaddingValues(horizontal = PagePadding, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(columns, key = { it.first().name }) { pair ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { theme ->
                    val color = Color(0xFF000000L or theme.color.toLong())
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier
                                .width(144.dp)
                                .height(56.dp)
                                .podcastClickable(tv, 16.dp) { onSelect(theme) }
                                .background(Brush.linearGradient(listOf(color, lerp(color, Color.Black, 0.35f))))
                                .then(
                                    if (theme == selected) {
                                        Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(16.dp))
                                    } else {
                                        Modifier
                                    },
                                ).padding(horizontal = 12.dp),
                    ) {
                        Text(
                            text = theme.label(french),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = OnTile,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (theme == selected) {
                            Icon(
                                painter = painterResource(R.drawable.done),
                                contentDescription = null,
                                tint = OnTile,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.shows(
    key: String,
    state: ShowsState,
    ranked: Boolean,
    french: Boolean,
    tv: Boolean,
    followedIds: Set<String>,
    returnTo: MutableState<String?>,
    onRetry: () -> Unit,
    onOpen: (PodcastShow) -> Unit,
    onToggleFollow: (PodcastShow) -> Unit,
) {
    when (state) {
        ShowsState.Loading ->
            item(key = "${key}_loading", contentType = "loading") {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(32.dp))
                }
            }

        ShowsState.Failed ->
            item(key = "${key}_failed", contentType = "failed") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.podcasts_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.podcasts_retry)) }
                }
            }

        is ShowsState.Loaded -> {
            if (state.shows.isEmpty()) {
                item(key = "${key}_none", contentType = "message") { Message(R.string.podcasts_nothing_found) }
            }
            itemsIndexed(state.shows, key = { _, show -> "${key}_${show.id}" }, contentType = { _, _ -> "show" }) { index, show ->
                ShowRow(
                    show = show,
                    rank = if (ranked) index + 1 else null,
                    followed = show.id in followedIds,
                    returnTo = returnTo,
                    returnKey = "${key}_${show.id}",
                    french = french,
                    tv = tv,
                    onToggleFollow = { onToggleFollow(show) },
                    onClick = { onOpen(show) },
                )
            }
        }
    }
}

@Composable
private fun Message(textRes: Int) {
    Text(
        text = stringResource(textRes),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = PagePadding, vertical = 8.dp),
    )
}

@Composable
private fun ShowRow(
    show: PodcastShow,
    rank: Int?,
    followed: Boolean,
    returnTo: MutableState<String?>,
    returnKey: String,
    french: Boolean,
    tv: Boolean,
    onToggleFollow: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .returnFocus(tv, returnTo, returnKey)
                .podcastClickable(tv, 16.dp, onClick)
                .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        if (rank != null) {
            Text(
                text = rank.toString(),
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = if (rank <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.width(32.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        PodcastArtwork(show.artwork, 64.dp, 12.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(show.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                text = listOf(show.author, show.theme?.label(french).orEmpty()).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (tv) {
            // The remote follows from the show's page: it cannot reach a button inside a row.
            if (followed) {
                Icon(painterResource(R.drawable.done), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        } else {
            IconButton(onClick = onToggleFollow) {
                Icon(
                    painter = painterResource(if (followed) R.drawable.done else R.drawable.add),
                    contentDescription = stringResource(if (followed) R.string.podcasts_unfollow else R.string.podcasts_follow),
                    tint = if (followed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun LazyListScope.episodes(
    episodes: List<PodcastEpisodeRef>,
    progress: Map<String, EpisodeProgress>,
    nowPlayingId: String?,
    isPlaying: Boolean,
    loading: Boolean,
    french: Boolean,
    tv: Boolean,
    onPlay: (PodcastEpisodeRef, List<PodcastEpisodeRef>) -> Unit,
) {
    val waiting = episodes.filterNot { progress[it.id]?.finished == true }
    if (waiting.isEmpty()) {
        if (!loading) item(key = "new_none", contentType = "message") { Message(R.string.podcasts_no_new) }
        return
    }
    val now = System.currentTimeMillis() / 1000L
    val offset = utcOffsetSec(now)
    waiting.groupBy { PodcastTexts.age(it.publishedAt, now, offset) }.forEach { (age, group) ->
        item(key = "age_$age", contentType = "age") {
            Text(
                text =
                    stringResource(
                        when (age) {
                            EpisodeAge.TODAY -> R.string.podcasts_today
                            EpisodeAge.WEEK -> R.string.podcasts_this_week
                            EpisodeAge.OLDER -> R.string.podcasts_older
                        },
                    ),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = PagePadding, vertical = 8.dp),
            )
        }
        items(group, key = { "new_${it.id}" }, contentType = { "episode" }) { episode ->
            EpisodeRow(
                episode = episode,
                details =
                    listOf(
                        if (age == EpisodeAge.TODAY) "" else PodcastTexts.date(episode.publishedAt, now, offset, french),
                        progress[episode.id]?.takeIf { it.durationMs > 0L }?.let { minutesLeft(it) }
                            ?: PodcastTexts.duration(episode.durationSec),
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                progress = progress[episode.id],
                playing = isPlaying && nowPlayingId == episode.id,
                tv = tv,
                onClick = { onPlay(episode, waiting.dropWhile { it.id != episode.id }.take(30)) },
            )
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: PodcastEpisodeRef,
    details: String,
    progress: EpisodeProgress?,
    playing: Boolean,
    tv: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .podcastClickable(tv, 16.dp, onClick)
                .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        PodcastArtwork(episode.artwork, 64.dp, 12.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = episode.showTitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(episode.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (details.isNotBlank()) {
                Text(
                    text = details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (progress != null && progress.durationMs > 0L) {
                LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
            }
        }
        PlayCircle(playing, 40.dp, strong = playing)
    }
}
