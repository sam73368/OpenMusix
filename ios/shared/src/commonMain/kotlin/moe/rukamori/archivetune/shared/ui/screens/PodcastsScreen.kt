/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.podcast.PODCAST_FEED_PREFIX
import moe.rukamori.archivetune.shared.podcast.PodcastArea
import moe.rukamori.archivetune.shared.podcast.PodcastCatalog
import moe.rukamori.archivetune.shared.podcast.PodcastEpisodeRef
import moe.rukamori.archivetune.shared.podcast.PodcastLibrary
import moe.rukamori.archivetune.shared.podcast.PodcastShelves
import moe.rukamori.archivetune.shared.podcast.PodcastShow
import moe.rukamori.archivetune.shared.podcast.PodcastStore
import moe.rukamori.archivetune.shared.podcast.PodcastTexts
import moe.rukamori.archivetune.shared.podcast.PodcastsModel
import moe.rukamori.archivetune.shared.podcast.SearchPlace
import moe.rukamori.archivetune.shared.podcast.ShowsState
import moe.rukamori.archivetune.shared.podcast.playShow
import moe.rukamori.archivetune.shared.podcast.toSongItem
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.currentSongIdState
import kotlin.time.Clock

private const val NEW_BADGE_MAX = 9
private const val MAX_STARTED = 12
private const val SUGGESTIONS = 12
private const val FRESH_SECONDS = 7 * 86_400L
private val BackdropHeight = 520.dp

/** The Podcasts tab, same page as Android's. */
@Composable
fun PodcastsScreen(
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val model = PodcastsModel.shared
    val library = PodcastLibrary.shared
    val query by model.query.collectAsState()
    val results by model.results.collectAsState()
    val featured by model.featured.collectAsState()
    val newEpisodes by model.newEpisodes.collectAsState()
    val refreshing by model.refreshing.collectAsState()
    val chosenPage by model.forYou.collectAsState()
    val fetching by model.fetching.collectAsState()
    val spotlit by model.spotlit.collectAsState()
    val followed by library.followed.collectAsState()
    val recents by library.recents.collectAsState()
    val area by library.area.collectAsState()
    val progress by PodcastStore.shared.progress.collectAsState()
    val isPlaying by player.isPlaying.collectAsState()
    val hidden by library.hidden.collectAsState()
    val keptForLater by library.later.collectAsState()
    val currentId = player.currentSongIdState()

    val started =
        remember(recents, progress, hidden) { PodcastShelves.toResume(recents, progress, hidden, MAX_STARTED) }
    val history = remember(recents, started) { recents - started.toSet() }
    val later = remember(keptForLater, progress) { keptForLater.filterNot { progress[it.id]?.finished == true } }
    var chosenEpisode by remember { mutableStateOf<EpisodeChoice?>(null) }
    val allNew by model.allNew.collectAsState()
    val allHistory by model.allHistory.collectAsState()
    val followedIds = remember(followed) { followed.mapTo(HashSet()) { it.id } }
    LaunchedEffect(followedIds) { model.loadEpisodes(followed) }
    LaunchedEffect(recents) { model.rememberHeard(recents) }
    val searches by library.searches.collectAsState()
    val episodesChosen by model.episodesChosen.collectAsState()
    val themeChosen by model.themeChosen.collectAsState()
    val booksChosen by model.booksChosen.collectAsState()
    val books by model.books.collectAsState()
    var typing by remember { mutableStateOf(false) }
    LaunchedEffect(area) { model.showArea(area) }
    val place by library.place.collectAsState()
    LaunchedEffect(place) { model.searchIn(place) }
    // A first visit has nothing of its own to show yet.
    val forYou = chosenPage ?: (followed.isNotEmpty() || started.isNotEmpty() || later.isNotEmpty())
    var maxMinutes by remember { mutableStateOf<Int?>(null) }
    var resumed by remember { mutableStateOf<String?>(null) }

    val listState = model.listState
    val actions = rememberDiscoverActions(navigator, player, keepPage = { model.forYou.value = forYou })
    val play: (PodcastEpisodeRef, List<PodcastEpisodeRef>) -> Unit = { episode, following ->
        player.playShow((listOf(episode) + following).distinctBy { it.id }.map { it.toSongItem() }, 0, episode.showTitle)
    }

    val featuredShows = (featured as? ShowsState.Loaded)?.shows.orEmpty()
    val suggestions = remember(featuredShows, followedIds, recents) { PodcastShelves.suggestions(featuredShows, followed, recents, SUGGESTIONS) }
    val light =
        when {
            results != null -> results?.shows?.firstOrNull()?.artwork
            forYou -> resumed ?: started.firstOrNull()?.artwork ?: newEpisodes.firstOrNull()?.artwork ?: followed.firstOrNull()?.artwork
            else -> (spotlit ?: featuredShows.firstOrNull())?.artwork
        }
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 1 } }
    val strength = animateFloatAsState(if (scrolled) 0.5f else 1f, tween(500))

    Box(Modifier.fillMaxSize()) {
        AmbientBackdrop(light, null, BackdropHeight, { strength.value })
        LazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
            item(key = "header") { PageHeader(area.takeIf { !forYou && results == null && !typing }, library::chooseArea) }
            item(key = "search") { SearchField(query, place, onFocus = { typing = it }, onPlace = library::choosePlace, onChange = model::onQueryChange) }

            val feedAddress = PodcastCatalog.typedFeed(query)
            if (feedAddress != null) {
                item(key = "address") { AddressRow(feedAddress) { navigator.push(Screen.Podcast(PODCAST_FEED_PREFIX + feedAddress)) } }
                return@LazyColumn
            }

            val found = results
            if (found != null) {
                searchResults(
                    query = query,
                    results = found,
                    choice = SearchChoice(episodesChosen, themeChosen, booksChosen),
                    progress = progress,
                    nowPlayingId = currentId,
                    isPlaying = isPlaying,
                    followedIds = followedIds,
                    onChoice = {
                        model.episodesChosen.value = it.episodes
                        model.themeChosen.value = it.theme
                        model.booksChosen.value = it.books
                    },
                    onRetry = { model.onQueryChange(query) },
                    onEverywhere = { library.choosePlace(SearchPlace.ALL) }.takeIf { place != SearchPlace.ALL },
                    onPlay = {
                        library.keepSearch(query)
                        play(it, emptyList())
                    },
                    onChoose = { chosenEpisode = it },
                    actions = actions,
                )
                return@LazyColumn
            }
            if (typing) {
                searchStart(
                    searches = searches,
                    shows = featuredShows,
                    onSearch = model::onQueryChange,
                    onClear = library::clearSearches,
                    onTheme = { actions.openCollection(Collections.of(it)) },
                )
                return@LazyColumn
            }

            item(key = "pages") { PageSwitch(forYou, Modifier.widthIn(max = 480.dp).fillMaxWidth()) { model.forYou.value = it } }
            if (forYou) {
                forYouPage(
                    lists = ForYouLists(started, later, followed, newEpisodes, suggestions, history),
                    progress = progress,
                    nowPlayingId = currentId,
                    isPlaying = isPlaying,
                    refreshing = refreshing,
                    maxMinutes = maxMinutes,
                    allNew = allNew,
                    allHistory = allHistory,
                    actions =
                        ForYouActions(
                            onMaxMinutes = { maxMinutes = it },
                            onLight = { resumed = it },
                            onDiscover = { model.forYou.value = false },
                            onOpen = actions.open,
                            onPlay = play,
                            onChoose = {
                                // Its last episode gone, the page stays all the same.
                                model.forYou.value = true
                                chosenEpisode = it
                            },
                            onShowAllNew = { model.allNew.value = true },
                            onShowAllHistory = { model.allHistory.value = true },
                            onClearHistory = {
                                model.forYou.value = true
                                library.clearHistory(started)
                            },
                        ),
                )
            } else {
                discover(
                    state = featured,
                    books = (books as? ShowsState.Loaded)?.shows.orEmpty(),
                    area = area,
                    followedIds = followedIds,
                    fetching = fetching,
                    actions = actions,
                    onRetry = { model.showArea(area) },
                )
            }
        }
        StatusBarShade(contentPadding, visible = scrolled)
        chosenEpisode?.let { choice ->
            EpisodeMenu(
                choice = choice,
                onOpenShow = {
                    library.keepSearch(query)
                    navigator.push(Screen.Podcast(choice.episode.showId))
                }.takeIf { choice.episode.showId.isNotBlank() },
                onDismiss = { chosenEpisode = null },
            )
        }
    }
}

/** A theme, a publisher or the whole list, opened from the tab. */
@Composable
fun PodcastShowsScreen(
    screen: Screen.PodcastShows,
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val model = PodcastsModel.shared
    val library = PodcastLibrary.shared
    val featured by model.featured.collectAsState()
    val themed by model.themed.collectAsState()
    val books by model.books.collectAsState()
    val followed by library.followed.collectAsState()
    val area by library.area.collectAsState()
    val followedIds = remember(followed) { followed.mapTo(HashSet()) { it.id } }
    val theme = remember(screen) { Collections.theme(screen.collection) }
    val publisher = remember(screen) { Collections.publisher(screen.collection) }
    LaunchedEffect(theme) { if (theme != null) model.showTheme(theme) }
    val all = featured
    val state =
        when {
            theme != null -> themed
            screen.collection == Collections.BOOKS -> books
            publisher != null && all is ShowsState.Loaded ->
                remember(all, publisher, area) {
                    ShowsState.Loaded(PodcastShelves.publishers(all.shows, area).firstOrNull { it.name == publisher }?.shows.orEmpty())
                }
            else -> all
        }
    Box(Modifier.fillMaxSize()) {
        val light = if (theme != null) null else (state as? ShowsState.Loaded)?.shows?.firstOrNull()?.artwork
        AmbientBackdrop(light, theme?.tileColor, BackdropHeight, { 1f })
        CollectionPage(
            collection = screen.collection,
            title =
                theme?.label(french = true) ?: publisher ?: when {
                    screen.collection == Collections.RECENT -> "Mis à jour récemment"
                    screen.collection == Collections.BOOKS -> "Livres audio"
                    area == PodcastArea.QUEBEC -> "Balados du Québec"
                    else -> "Les plus écoutés"
                },
            state = state,
            area = area,
            followedIds = followedIds,
            contentPadding =
                PaddingValues(
                    start = 8.dp,
                    end = 8.dp,
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding(),
                ),
            onBack = navigator::back,
            onRetry = {
                when {
                    theme != null -> model.showTheme(theme)
                    screen.collection == Collections.BOOKS -> model.loadBooks()
                    else -> model.showArea(area)
                }
            },
            actions = rememberDiscoverActions(navigator, player, keepPage = {}),
        )
        StatusBarShade(contentPadding, visible = true)
    }
}

/** [keepPage] pins the page on screen: a first follow must not swap it under the finger. */
@Composable
private fun rememberDiscoverActions(
    navigator: Navigator,
    player: PlayerController,
    keepPage: () -> Unit,
): DiscoverActions {
    val model = PodcastsModel.shared
    val keep by rememberUpdatedState(keepPage)
    return remember(navigator, player) {
        val open: (PodcastShow) -> Unit = {
            keep()
            // Only a search that led somewhere is worth offering again.
            PodcastLibrary.shared.keepSearch(model.query.value)
            navigator.push(Screen.Podcast(it.id))
        }
        DiscoverActions(
            open = open,
            openCollection = {
                keep()
                PodcastLibrary.shared.keepSearch(model.query.value)
                model.showsView = null
                navigator.push(Screen.PodcastShows(it))
            },
            toggleFollow = {
                keep()
                PodcastLibrary.shared.toggle(it)
            },
            playLatest = { show ->
                model.latestEpisodes(show) { episodes ->
                    // Its page says why the feed cannot be read, and tries again.
                    if (episodes.isEmpty()) open(show) else player.playShow(episodes.map { it.toSongItem() }, 0, show.title)
                }
            },
            spotlight = { model.spotlit.value = it },
        )
    }
}

/** The page scrolls under the status bar: its icons stay readable. */
@Composable
internal fun StatusBarShade(
    contentPadding: PaddingValues,
    visible: Boolean,
) {
    val alpha = animateFloatAsState(if (visible) 0.86f else 0f, tween(200))
    Box(
        Modifier
            .fillMaxWidth()
            .height(contentPadding.calculateTopPadding())
            .graphicsLayer { this.alpha = alpha.value }
            .background(MaterialTheme.colorScheme.background),
    )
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
    onArea: (PodcastArea) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = PagePadding),
    ) {
        Text(
            text = "Balados",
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
                        .clickable(onClickLabel = "Pays") { expanded = true }
                        .padding(start = 16.dp, end = 8.dp),
            ) {
                Text(area.label(french = true), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                Icon(AppIcons.ExpandMore, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                PodcastArea.entries.forEach { entry ->
                    DropdownMenuItem(
                        text = { Text(entry.label(french = true), fontWeight = if (entry == area) FontWeight.Bold else null) },
                        onClick = {
                            expanded = false
                            onArea(entry)
                        },
                        trailingIcon =
                            if (entry == area) {
                                { Icon(AppIcons.Check, contentDescription = null) }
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
    onFocus: (Boolean) -> Unit,
    onPlace: (SearchPlace) -> Unit,
    onChange: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        GlassTextField(
            text = query,
            hint = "Balado, livre ou épisode",
            modifier =
                Modifier
                    .weight(1f)
                    .padding(start = PagePadding, end = 8.dp)
                    .onFocusChanged {
                        focused = it.isFocused
                        onFocus(it.isFocused)
                    },
            onChange = onChange,
        )
        // Only its pin while typing: the button that leaves the search needs the room.
        PlacePill(place, compact = focused, Modifier.padding(end = if (focused) 0.dp else PagePadding), onPlace)
        // There is no Back key here to leave the search.
        if (focused) {
            TextButton(
                onClick = {
                    onChange("")
                    focusManager.clearFocus()
                },
            ) { Text("Annuler") }
        }
    }
}

/** Where the search looks, beside its field. */
@Composable
private fun PlacePill(
    place: SearchPlace,
    compact: Boolean,
    modifier: Modifier,
    onSelect: (SearchPlace) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val narrowed = place != SearchPlace.ALL
    val content = if (narrowed) colors.primary else colors.onSurface
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier =
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .background(if (narrowed) colors.primary.copy(alpha = 0.2f) else glass(0.1f))
                    .clickable(onClickLabel = "Où chercher") { expanded = true }
                    .padding(start = if (compact) 14.dp else 12.dp, end = if (compact) 14.dp else 16.dp),
        ) {
            Icon(AppIcons.Place, contentDescription = if (compact) place.label(french = true) else null, tint = content, modifier = Modifier.size(20.dp))
            if (!compact) Text(place.label(french = true), style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Text(
                text = "Où chercher",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            SearchPlace.entries.forEach { entry ->
                DropdownMenuItem(
                    text = { Text(entry.label(french = true), fontWeight = if (entry == place) FontWeight.Bold else null) },
                    onClick = {
                        expanded = false
                        onSelect(entry)
                    },
                    trailingIcon =
                        if (entry == place) {
                            { Icon(AppIcons.Check, contentDescription = null) }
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
                Icon(AppIcons.Search, contentDescription = null, tint = muted, modifier = Modifier.size(22.dp))
                Box(Modifier.weight(1f)) {
                    if (text.isEmpty()) {
                        Text(hint, style = MaterialTheme.typography.bodyLarge, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    field()
                }
                if (text.isNotEmpty()) {
                    IconButton(onClick = { onChange("") }) {
                        Icon(AppIcons.Close, contentDescription = null, tint = muted, modifier = Modifier.size(20.dp))
                    }
                }
            }
        },
    )
}

@Composable
private fun PageSwitch(
    forYou: Boolean,
    modifier: Modifier,
    onSelect: (Boolean) -> Unit,
) {
    val position = animateFloatAsState(if (forYou) 0f else 1f, tween(260), label = "podcastPage")
    BoxWithConstraints(
        modifier
            .padding(horizontal = PagePadding, vertical = 8.dp)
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
            listOf(true to "Pour toi", false to "Découvrir").forEach { (page, label) ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(40.dp)
                            .roundedClickable(20.dp) { onSelect(page) },
                ) {
                    Text(
                        text = label,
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
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val content = if (selected) colors.onPrimary else colors.onSurface
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            modifier
                .roundedClickable(20.dp, onClick = onClick)
                .background(if (selected) colors.primary else glass(0.08f))
                .heightIn(min = 40.dp)
                .padding(horizontal = 16.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
    }
}

@Composable
private fun AddressRow(
    address: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().padding(8.dp).roundedClickable(16.dp, onClick = onClick).padding(8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
        ) {
            Icon(AppIcons.Podcasts, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text("Ouvrir cette adresse RSS", style = MaterialTheme.typography.titleMedium)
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
internal fun Message(text: String) {
    Text(
        text = text,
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
    /** Says when the last episode came out, however old it is. */
    dated: Boolean = false,
    onToggleFollow: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .roundedClickable(16.dp, onClick = onClick)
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
                text = PodcastShelves.caption(show, french = true),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val now = remember(show) { Clock.System.now().epochSeconds }
            val fresh = show.updatedAt >= now - FRESH_SECONDS
            if (show.updatedAt > 0L && (fresh || dated)) {
                val date = PodcastTexts.date(show.updatedAt, now, PodcastLibrary.utcOffsetSec(), french = true)
                Text(
                    text = if (fresh) "Nouvel épisode · $date" else "Dernier épisode · $date",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (fresh) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        IconButton(onClick = onToggleFollow) {
            Icon(
                imageVector = if (followed) AppIcons.Check else AppIcons.Add,
                contentDescription = if (followed) "Ne plus suivre" else "Suivre",
                tint = if (followed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun CoverCard(
    show: PodcastShow,
    size: Dp,
    onClick: () -> Unit,
) {
    Column(Modifier.width(size).roundedClickable(18.dp, onClick = onClick)) {
        PodcastArtwork(show.artwork, size, 18.dp)
        Text(
            text = show.title,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
        )
        Text(
            text = show.hosts.ifBlank { show.author },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
        )
    }
}
