/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * Podcasts tab. "For you": what is started, the followed shows and their new
 * episodes. "Discover": the ways into the shows of a country. The search
 * answers from what the device knows, then from the whole Apple Podcasts
 * catalog, and opens any RSS address pasted in it.
 */

package moe.rukamori.archivetune.ui.screens.podcast

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import kotlinx.coroutines.delay
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.MiniPlayerBottomSpacing
import moe.rukamori.archivetune.constants.MiniPlayerHeight
import moe.rukamori.archivetune.constants.NavigationBarHeight
import moe.rukamori.archivetune.constants.PodcastAreaKey
import moe.rukamori.archivetune.constants.PodcastSearchPlaceKey
import moe.rukamori.archivetune.constants.PodcastSearchesKey
import moe.rukamori.archivetune.constants.PodcastSubscriptionsKey
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.podcast.PODCAST_FEED_PREFIX
import moe.rukamori.archivetune.podcast.PodcastArea
import moe.rukamori.archivetune.podcast.PodcastCatalog
import moe.rukamori.archivetune.podcast.PodcastEpisodeRef
import moe.rukamori.archivetune.podcast.PodcastLists
import moe.rukamori.archivetune.podcast.PodcastPicks
import moe.rukamori.archivetune.podcast.PodcastProgress
import moe.rukamori.archivetune.podcast.PodcastRecents
import moe.rukamori.archivetune.podcast.PodcastShelves
import moe.rukamori.archivetune.podcast.PodcastShow
import moe.rukamori.archivetune.podcast.PodcastTexts
import moe.rukamori.archivetune.podcast.PodcastTheme
import moe.rukamori.archivetune.podcast.SearchPlace
import moe.rukamori.archivetune.podcast.podcastRoute
import moe.rukamori.archivetune.podcast.toMediaMetadata
import moe.rukamori.archivetune.podcast.utcOffsetSec
import moe.rukamori.archivetune.ui.tv.LocalTvLayout
import moe.rukamori.archivetune.ui.tv.TvTextEntryPill
import moe.rukamori.archivetune.ui.tv.TvTokens
import moe.rukamori.archivetune.utils.rememberPreference

private const val NEW_BADGE_MAX = 9
private const val MAX_STARTED = 12
private const val SUGGESTIONS = 12
private const val FRESH_SECONDS = 7 * 86_400L

/** The remote runs over the covers: the page's light only follows once it stops. */
private const val TV_LIGHT_DELAY_MS = 350L
private val BackdropHeight = 520.dp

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
    val books by viewModel.books.collectAsStateWithLifecycle()
    val newEpisodes by viewModel.newEpisodes.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val fetching by viewModel.fetching.collectAsStateWithLifecycle()

    val context = LocalContext.current
    LaunchedEffect(context) {
        PodcastProgress.load(context)
        PodcastRecents.load(context)
        PodcastPicks.load(context)
    }
    val progress by PodcastProgress.entries.collectAsStateWithLifecycle()
    val recents by PodcastRecents.episodes.collectAsStateWithLifecycle()
    val hidden by PodcastPicks.hidden.collectAsStateWithLifecycle()
    val keptForLater by PodcastPicks.later.collectAsStateWithLifecycle()
    LaunchedEffect(recents) { viewModel.rememberHeard(recents) }
    val started =
        remember(recents, progress, hidden) { PodcastShelves.toResume(recents, progress, hidden, MAX_STARTED) }
    val history = remember(recents, started) { recents - started.toSet() }
    val later = remember(keptForLater, progress) { keptForLater.filterNot { progress[it.id]?.finished == true } }
    var chosenEpisode by remember { mutableStateOf<EpisodeChoice?>(null) }

    var followedJson by rememberPreference(PodcastSubscriptionsKey, "")
    val followed = remember(followedJson) { PodcastLists.decodeShows(followedJson) }
    val followedIds = remember(followed) { followed.mapTo(HashSet()) { it.id } }
    LaunchedEffect(followedIds) { viewModel.loadEpisodes(followed) }

    var areaName by rememberPreference(PodcastAreaKey, PodcastArea.QUEBEC.name)
    val area = remember(areaName) { PodcastArea.entries.firstOrNull { it.name == areaName } ?: PodcastArea.QUEBEC }
    LaunchedEffect(area) { viewModel.showArea(area) }

    var placeName by rememberPreference(PodcastSearchPlaceKey, SearchPlace.ALL.name)
    val place = remember(placeName) { SearchPlace.named(placeName) }
    LaunchedEffect(place) { viewModel.searchIn(place) }

    var searchesJson by rememberPreference(PodcastSearchesKey, "")
    val searches = remember(searchesJson) { PodcastLists.decodeSearches(searchesJson) }
    var typing by remember { mutableStateOf(false) }
    var episodesChosen by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var booksChosen by rememberSaveable { mutableStateOf(false) }
    var themeChosen by rememberSaveable { mutableStateOf<PodcastTheme?>(null) }
    LaunchedEffect(query.isBlank()) {
        if (query.isNotBlank()) return@LaunchedEffect
        episodesChosen = null
        themeChosen = null
        booksChosen = false
    }

    // A theme, a publisher or the whole list, opened over the tab.
    var collection by rememberSaveable { mutableStateOf<String?>(null) }
    var collectionOpener by rememberSaveable { mutableStateOf<String?>(null) }
    val theme = remember(collection) { Collections.theme(collection) }
    LaunchedEffect(area, theme) { if (theme != null) viewModel.showTheme(area, theme) }

    // A first visit has nothing of its own to show yet.
    var chosenPage by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val forYou = chosenPage ?: (followed.isNotEmpty() || started.isNotEmpty() || later.isNotEmpty())
    var allNew by rememberSaveable { mutableStateOf(false) }
    var allHistory by rememberSaveable { mutableStateOf(false) }
    var maxMinutes by rememberSaveable { mutableStateOf<Int?>(null) }

    val french = LocalConfiguration.current.locales[0].language == "fr"
    val tv = LocalTvLayout.current
    val listState = rememberLazyListState()
    val pages = rememberSaveableStateHolder()

    val scrollToTop =
        navController.currentBackStackEntry
            ?.savedStateHandle
            ?.getStateFlow("scrollToTop", false)
            ?.collectAsStateWithLifecycle()
    LaunchedEffect(scrollToTop?.value) {
        if (scrollToTop?.value == true) {
            collection = null
            listState.animateScrollToItem(0)
            navController.currentBackStackEntry?.savedStateHandle?.set("scrollToTop", false)
        }
    }

    val insets = LocalPlayerAwareWindowInsets.current
    // This page draws its own title: the app's top bar is not shown over it.
    val topPadding = if (tv) TvTokens.SafeTop else WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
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
    // Only a search that led somewhere is worth offering again.
    val keepSearch = { if (query.isNotBlank()) searchesJson = PodcastLists.addSearch(searchesJson, query) }
    val openShow: (String, PodcastShow) -> Unit = { from, show ->
        keepSearch()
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

    var spotlit by remember(area) { mutableStateOf<PodcastShow?>(null) }
    var resumed by remember { mutableStateOf<String?>(null) }
    val actions =
        DiscoverActions(
            open = openShow,
            openCollection = { from, name ->
                keepSearch()
                chosenPage = false
                typing = false
                collectionOpener = from
                collection = name
            },
            toggleFollow = toggleFollow,
            playLatest = { show ->
                viewModel.latestEpisodes(show) { episodes ->
                    // Its page says why the feed cannot be read, and tries again.
                    if (episodes.isEmpty()) openShow("spotlight", show) else play(episodes.first(), episodes.drop(1))
                }
            },
            spotlight = { spotlit = it },
        )
    val closeCollection = {
        returnTo.value = collectionOpener
        collection = null
    }
    BackHandler(enabled = collection != null) { closeCollection() }
    val focusManager = LocalFocusManager.current
    BackHandler(enabled = collection == null && (typing || query.isNotEmpty())) {
        viewModel.onQueryChange("")
        typing = false
        if (!tv) focusManager.clearFocus()
    }

    val featuredShows = (featured as? ShowsState.Loaded)?.shows.orEmpty()
    val suggestions = remember(featuredShows, followedIds, recents) { PodcastShelves.suggestions(featuredShows, followed, recents, SUGGESTIONS) }
    val publisher = Collections.publisher(collection)
    val collected =
        when {
            collection == null -> null
            theme != null -> themed
            collection == Collections.BOOKS -> books
            publisher != null ->
                (featured as? ShowsState.Loaded)?.let { state ->
                    remember(state, publisher, area) {
                        ShowsState.Loaded(PodcastShelves.publishers(state.shows, area).firstOrNull { it.name == publisher }?.shows.orEmpty())
                    }
                } ?: featured
            else -> featured
        }

    val wantedLight =
        when {
            collection != null -> if (theme != null) null else (collected as? ShowsState.Loaded)?.shows?.firstOrNull()?.artwork
            results != null -> results?.shows?.firstOrNull()?.artwork
            forYou -> resumed ?: started.firstOrNull()?.artwork ?: newEpisodes.firstOrNull()?.artwork ?: followed.firstOrNull()?.artwork
            else -> (spotlit ?: featuredShows.firstOrNull())?.artwork
        }
    var light by remember { mutableStateOf(wantedLight) }
    LaunchedEffect(wantedLight) {
        if (tv) delay(TV_LIGHT_DELAY_MS)
        light = wantedLight
    }
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 1 } }
    val strength = animateFloatAsState(if (scrolled && collection == null) 0.5f else 1f, tween(500), label = "podcastLight")
    val covered = animateFloatAsState(if (scrolled || collection != null) 0.86f else 0f, tween(200), label = "statusBar")

    Box(Modifier.fillMaxSize()) {
        AmbientBackdrop(light, theme?.tileColor, BackdropHeight, { strength.value })
        val open = collection
        if (open != null && collected != null) {
            pages.SaveableStateProvider(open) {
                CollectionPage(
                    collection = open,
                    title = theme?.label(french) ?: publisher ?: stringResource(allTitle(open, area)),
                    state = collected,
                    area = area,
                    french = french,
                    tv = tv,
                    followedIds = followedIds,
                    returnTo = returnTo,
                    contentPadding =
                        PaddingValues(
                            start = horizontalPadding + 8.dp,
                            end = horizontalPadding + 8.dp,
                            top = topPadding + 8.dp,
                            bottom = bottomPadding,
                        ),
                    onBack = closeCollection,
                    onRetry = {
                        when {
                            theme != null -> viewModel.showTheme(area, theme)
                            open == Collections.BOOKS -> viewModel.loadBooks()
                            else -> viewModel.showArea(area)
                        }
                    },
                    actions = actions,
                )
            }
        } else {
            pages.SaveableStateProvider("tab") {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding =
                        PaddingValues(start = horizontalPadding, end = horizontalPadding, top = topPadding + 8.dp, bottom = bottomPadding),
                ) {
                    if (!tv) {
                        item(key = "header", contentType = "header") {
                            PageHeader(area.takeIf { !forYou && results == null && !typing }, french) { areaName = it.name }
                        }
                    }
                    item(key = "search", contentType = "search") {
                        SearchField(
                            query = query,
                            place = place,
                            french = french,
                            tv = tv,
                            onFocus = { typing = it },
                            onPlace = { placeName = it.name },
                            onChange = viewModel::onQueryChange,
                        )
                    }
                    if (tv && searches.isNotEmpty()) {
                        item(key = "searches", contentType = "searches") { SearchPills(searches, viewModel::onQueryChange) }
                    }

                    val feedAddress = PodcastCatalog.typedFeed(query)
                    if (feedAddress != null) {
                        item(key = "address", contentType = "address") {
                            AddressRow(feedAddress, tv) { navController.navigate(podcastRoute(PODCAST_FEED_PREFIX + feedAddress)) }
                        }
                        return@LazyColumn
                    }

                    val found = results
                    if (found != null) {
                        searchResults(
                            query = query,
                            results = found,
                            choice = SearchChoice(episodesChosen, themeChosen, booksChosen),
                            progress = progress,
                            nowPlayingId = nowPlaying?.id,
                            isPlaying = isPlaying,
                            followedIds = followedIds,
                            french = french,
                            tv = tv,
                            returnTo = returnTo,
                            onChoice = {
                                episodesChosen = it.episodes
                                themeChosen = it.theme
                                booksChosen = it.books
                            },
                            onRetry = { viewModel.onQueryChange(query) },
                            onEverywhere = { placeName = SearchPlace.ALL.name }.takeIf { place != SearchPlace.ALL },
                            onPlay = {
                                keepSearch()
                                play(it, emptyList())
                            },
                            onChoose = { chosenEpisode = it },
                            actions = actions,
                        )
                        return@LazyColumn
                    }
                    if (typing && !tv) {
                        searchStart(
                            searches = searches,
                            shows = featuredShows,
                            french = french,
                            returnTo = returnTo,
                            onSearch = viewModel::onQueryChange,
                            onClear = { searchesJson = "" },
                            onTheme = { actions.openCollection("tile_${it.name}", Collections.of(it)) },
                        )
                        return@LazyColumn
                    }

                    item(key = "pages", contentType = "pages") {
                        if (tv) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                PageSwitch(forYou, true, Modifier.width(336.dp)) { chosenPage = it }
                                if (!forYou) AreaPills(area, french) { areaName = it.name }
                            }
                        } else {
                            PageSwitch(forYou, false, Modifier.widthIn(max = 480.dp).fillMaxWidth()) { chosenPage = it }
                        }
                    }

                    if (forYou) {
                        forYouPage(
                            lists = ForYouLists(started, later, followed, newEpisodes, suggestions, history),
                            progress = progress,
                            nowPlayingId = nowPlaying?.id,
                            isPlaying = isPlaying,
                            refreshing = refreshing,
                            maxMinutes = maxMinutes,
                            allNew = allNew,
                            allHistory = allHistory,
                            french = french,
                            tv = tv,
                            returnTo = returnTo,
                            actions =
                                ForYouActions(
                                    onMaxMinutes = { maxMinutes = it },
                                    onLight = { resumed = it },
                                    onDiscover = { chosenPage = false },
                                    onOpen = openShow,
                                    onPlay = play,
                                    onChoose = {
                                        // Its last episode gone, the page stays all the same.
                                        chosenPage = true
                                        chosenEpisode = it
                                    },
                                    onShowAllNew = { allNew = true },
                                    onShowAllHistory = { allHistory = true },
                                    onClearHistory = {
                                        chosenPage = true
                                        PodcastRecents.clear(context, started)
                                    },
                                ),
                        )
                    } else {
                        discover(
                            state = featured,
                            books = (books as? ShowsState.Loaded)?.shows.orEmpty(),
                            area = area,
                            french = french,
                            tv = tv,
                            followedIds = followedIds,
                            fetching = fetching,
                            spotlit = spotlit,
                            returnTo = returnTo,
                            actions = actions,
                            onRetry = { viewModel.showArea(area) },
                        )
                    }
                }
            }
        }
        chosenEpisode?.let { choice ->
            EpisodeMenu(
                choice = choice,
                tv = tv,
                onOpenShow = {
                    keepSearch()
                    navController.navigate(podcastRoute(choice.episode.showId))
                }.takeIf { choice.episode.showId.isNotBlank() },
                onDismiss = { chosenEpisode = null },
            )
        }
        if (!tv) {
            // The page scrolls under the status bar: its icons stay readable.
            Box(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .graphicsLayer { alpha = covered.value }
                    .background(MaterialTheme.colorScheme.surface),
            )
        }
    }
}

private fun allTitle(
    collection: String,
    area: PodcastArea,
): Int =
    when {
        collection == Collections.RECENT -> R.string.podcasts_fresh
        collection == Collections.BOOKS -> R.string.podcasts_books
        area == PodcastArea.QUEBEC -> R.string.podcasts_quebec
        else -> R.string.podcasts_top
    }

internal fun newBadge(count: Int): String? =
    when {
        count <= 0 -> null
        count > NEW_BADGE_MAX -> "$NEW_BADGE_MAX+"
        else -> count.toString()
    }

/** [area] is null where the country changes nothing. */
@Composable
private fun PageHeader(
    area: PodcastArea?,
    french: Boolean,
    onArea: (PodcastArea) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = PagePadding),
    ) {
        Text(
            text = stringResource(R.string.podcasts_tab),
            fontSize = 32.sp,
            lineHeight = 40.sp,
            letterSpacing = (-0.5).sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (area == null) return@Row
        var expanded by remember { mutableStateOf(false) }
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .heightIn(min = 40.dp)
                        .clip(CircleShape)
                        .background(glass(0.1f))
                        .clickable(onClickLabel = stringResource(R.string.podcasts_area)) { expanded = true }
                        .padding(start = 16.dp, end = 8.dp),
            ) {
                Text(area.label(french), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                Icon(painterResource(R.drawable.expand_more), contentDescription = null, modifier = Modifier.size(20.dp))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                PodcastArea.entries.forEach { entry ->
                    DropdownMenuItem(
                        text = { Text(entry.label(french), fontWeight = if (entry == area) FontWeight.Bold else null) },
                        onClick = {
                            expanded = false
                            onArea(entry)
                        },
                        trailingIcon =
                            if (entry == area) {
                                { Icon(painterResource(R.drawable.done), contentDescription = null) }
                            } else {
                                null
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    place: SearchPlace,
    french: Boolean,
    tv: Boolean,
    onFocus: (Boolean) -> Unit,
    onPlace: (SearchPlace) -> Unit,
    onChange: (String) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 8.dp),
    ) {
        val hint = stringResource(R.string.podcasts_search_hint)
        if (tv) {
            TvTextEntryPill(text = query, placeholder = hint, onTextChange = onChange, modifier = Modifier.weight(1f))
        } else {
            GlassTextField(query, hint, Modifier.weight(1f).onFocusChanged { onFocus(it.isFocused) }, onChange)
        }
        PlacePill(place, french, tv, onPlace)
    }
}

/** Where the search looks, beside its field. */
@Composable
private fun PlacePill(
    place: SearchPlace,
    french: Boolean,
    tv: Boolean,
    onSelect: (SearchPlace) -> Unit,
) {
    if (tv) {
        // One press for the next place: a menu would cost the remote three.
        Pill(place != SearchPlace.ALL, place.label(french), true, icon = R.drawable.location_on) { onSelect(place.next) }
        return
    }
    val colors = MaterialTheme.colorScheme
    val narrowed = place != SearchPlace.ALL
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier =
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .background(if (narrowed) colors.primary.copy(alpha = 0.2f) else glass(0.1f))
                    .clickable(onClickLabel = stringResource(R.string.podcasts_place)) { expanded = true }
                    .padding(start = 12.dp, end = 16.dp),
        ) {
            val content = if (narrowed) colors.primary else colors.onSurface
            Icon(painterResource(R.drawable.location_on), contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
            Text(place.label(french), style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Text(
                text = stringResource(R.string.podcasts_place),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            SearchPlace.entries.forEach { entry ->
                DropdownMenuItem(
                    text = { Text(entry.label(french), fontWeight = if (entry == place) FontWeight.Bold else null) },
                    onClick = {
                        expanded = false
                        onSelect(entry)
                    },
                    trailingIcon =
                        if (entry == place) {
                            { Icon(painterResource(R.drawable.done), contentDescription = null) }
                        } else {
                            null
                        },
                )
            }
        }
    }
}

/** Search field of the podcast pages: it lets the page's light through. */
@Composable
internal fun GlassTextField(
    text: String,
    hint: String,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    BasicTextField(
        value = text,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        modifier = modifier,
        decorationBox = { field ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CircleShape).background(glass(0.1f)).padding(start = 16.dp),
            ) {
                Icon(painterResource(R.drawable.search), contentDescription = null, tint = muted, modifier = Modifier.size(22.dp))
                Box(Modifier.weight(1f)) {
                    if (text.isEmpty()) {
                        Text(hint, style = MaterialTheme.typography.bodyLarge, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    field()
                }
                if (text.isNotEmpty()) {
                    IconButton(onClick = { onChange("") }) {
                        Icon(painterResource(R.drawable.close), contentDescription = null, tint = muted, modifier = Modifier.size(20.dp))
                    }
                }
            }
        },
    )
}

@Composable
private fun PageSwitch(
    forYou: Boolean,
    tv: Boolean,
    modifier: Modifier,
    onSelect: (Boolean) -> Unit,
) {
    val requesters = remember { listOf(true, false).associateWith { FocusRequester() } }
    val position = animateFloatAsState(if (forYou) 0f else 1f, tween(260), label = "podcastPage")
    BoxWithConstraints(
        modifier
            .padding(horizontal = PagePadding, vertical = 8.dp)
            .then(if (tv) Modifier.focusProperties { enter = { requesters.getValue(forYou) } }.focusGroup() else Modifier)
            .clip(CircleShape)
            .background(glass(0.1f))
            .padding(4.dp),
    ) {
        val half = maxWidth / 2
        Box(
            Modifier
                .width(half)
                .height(40.dp)
                .graphicsLayer { translationX = position.value * size.width }
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
        Row {
            listOf(true to R.string.podcasts_for_you, false to R.string.podcasts_discover).forEach { (page, label) ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(40.dp)
                            .focusRequester(requesters.getValue(page))
                            .podcastClickable(tv, 20.dp) { onSelect(page) },
                ) {
                    Text(
                        text = stringResource(label),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (page == forYou) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** A choice among a few, on one line. */
@Composable
internal fun Pill(
    selected: Boolean,
    text: String,
    tv: Boolean,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val content = if (selected) colors.onPrimary else colors.onSurface
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            modifier
                .podcastClickable(tv, 20.dp, onClick = onClick)
                .background(if (selected) colors.primary else glass(0.08f))
                .heightIn(min = 40.dp)
                .padding(horizontal = 16.dp),
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
    }
}

@Composable
private fun AreaPills(
    area: PodcastArea,
    french: Boolean,
    onSelect: (PodcastArea) -> Unit,
) {
    val requesters = remember { PodcastArea.entries.associateWith { FocusRequester() } }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            Modifier
                .focusProperties { enter = { requesters.getValue(area) } }
                .focusGroup()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        PodcastArea.entries.forEach { entry ->
            Pill(entry == area, entry.label(french), true, Modifier.focusRequester(requesters.getValue(entry))) { onSelect(entry) }
        }
    }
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
        modifier = Modifier.fillMaxWidth().padding(8.dp).podcastClickable(tv, 16.dp, onClick = onClick).padding(8.dp),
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
internal fun Message(textRes: Int) {
    Text(
        text = stringResource(textRes),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = PagePadding, vertical = 8.dp),
    )
}

@Composable
internal fun ShowRow(
    show: PodcastShow,
    rank: Int?,
    followed: Boolean,
    returnTo: MutableState<String?>,
    returnKey: String,
    french: Boolean,
    tv: Boolean,
    /** Says when the last episode came out, however old it is. */
    dated: Boolean = false,
    onFocus: (() -> Unit)? = null,
    onToggleFollow: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .returnFocus(tv, returnTo, returnKey)
                .podcastClickable(tv, 16.dp, onFocus, onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        PodcastArtwork(show.artwork, 64.dp, 14.dp)
        if (rank != null) {
            Text(
                text = rank.toString(),
                fontSize = if (rank < 10) 28.sp else 22.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-1).sp,
                color = if (rank <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.padding(start = 8.dp).widthIn(min = 36.dp),
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = if (rank != null) 8.dp else 12.dp)) {
            Text(show.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                text = PodcastShelves.caption(show, french),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val now = remember(show) { System.currentTimeMillis() / 1000L }
            val fresh = show.updatedAt >= now - FRESH_SECONDS
            if (show.updatedAt > 0L && (fresh || dated)) {
                Text(
                    text =
                        stringResource(
                            if (fresh) R.string.podcasts_new_episode else R.string.podcasts_last_episode,
                            PodcastTexts.date(show.updatedAt, now, utcOffsetSec(now), french),
                        ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (fresh) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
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

@Composable
internal fun CoverCard(
    show: PodcastShow,
    size: Dp,
    tv: Boolean,
    returnTo: MutableState<String?>,
    returnKey: String,
    onFocus: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    // The remote's ring hugs the card: the text keeps clear of it.
    val inset = if (tv) 8.dp else 4.dp
    Column(Modifier.width(size).returnFocus(tv, returnTo, returnKey).podcastClickable(tv, 18.dp, onFocus, onClick = onClick)) {
        PodcastArtwork(show.artwork, size, 18.dp)
        Text(
            text = show.title,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = inset, end = inset, top = 8.dp),
        )
        Text(
            text = show.hosts.takeIf { show.isBook.not() && it.isNotBlank() } ?: show.author,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = inset, end = inset, bottom = if (tv) 8.dp else 4.dp),
        )
    }
}
