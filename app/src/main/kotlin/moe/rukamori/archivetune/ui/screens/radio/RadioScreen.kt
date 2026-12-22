/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * Radio tab: favorites and recent stations as logo cards, a search that
 * covers the curated list and the Radio Browser directory, filters by country
 * and kind of station, then the stations of each region.
 */

package moe.rukamori.archivetune.ui.screens.radio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.network.HttpException
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.radio.RadioArea
import moe.rukamori.archivetune.radio.RadioGenre
import moe.rukamori.archivetune.radio.RadioLogoRules
import moe.rukamori.archivetune.radio.RadioLogos
import moe.rukamori.archivetune.radio.RadioRegion
import moe.rukamori.archivetune.radio.RadioStations
import moe.rukamori.archivetune.radio.toMediaMetadata
import moe.rukamori.archivetune.radio.RadioFavorite
import moe.rukamori.archivetune.radio.RadioFavorites
import moe.rukamori.archivetune.constants.MiniPlayerBottomSpacing
import moe.rukamori.archivetune.constants.MiniPlayerHeight
import moe.rukamori.archivetune.constants.NavigationBarHeight
import moe.rukamori.archivetune.constants.RadioAreaKey
import moe.rukamori.archivetune.constants.RadioExpandedSectionsKey
import moe.rukamori.archivetune.constants.RadioFavoritesKey
import moe.rukamori.archivetune.constants.RadioRecentsKey
import moe.rukamori.archivetune.ui.tv.LocalTvLayout
import moe.rukamori.archivetune.ui.tv.TvTextEntryPill
import moe.rukamori.archivetune.ui.tv.TvTokens
import moe.rukamori.archivetune.ui.tv.rememberTvFocusState
import moe.rukamori.archivetune.ui.tv.tvFocusRing
import moe.rukamori.archivetune.utils.rememberPreference
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

@Composable
fun RadioScreen(
    navController: NavController,
    viewModel: RadioViewModel = viewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val nowPlaying by playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()
    val directory by viewModel.directory.collectAsStateWithLifecycle()
    val logos by viewModel.logos.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val genreResults by viewModel.genreResults.collectAsStateWithLifecycle()
    var recentsJson by rememberPreference(RadioRecentsKey, "")
    val listState = rememberLazyListState()
    var favoritesJson by rememberPreference(RadioFavoritesKey, "")
    val favorites = remember(favoritesJson) { RadioFavorites.decode(favoritesJson) }
    val favoriteIds = remember(favorites) { favorites.mapTo(HashSet()) { it.mediaId } }
    val recents =
        remember(recentsJson, favoriteIds) { RadioFavorites.decode(recentsJson).filterNot { it.mediaId in favoriteIds } }

    // Chips pick the country (Québec / Canada / États-Unis); each section folds and the open
    // ones are remembered. Everything starts folded except the favorites, so the tab stays short.
    var areaName by rememberPreference(RadioAreaKey, RadioArea.QUEBEC.name)
    val area = remember(areaName) { RadioArea.entries.firstOrNull { it.name == areaName } ?: RadioArea.QUEBEC }
    var expandedJoined by rememberPreference(RadioExpandedSectionsKey, FAVORITES_SECTION)
    val expanded = remember(expandedJoined) { expandedJoined.split(',').filter { it.isNotBlank() }.toSet() }
    val toggleSection: (String) -> Unit = { id ->
        expandedJoined = (if (id in expanded) expanded - id else expanded + id).joinToString(",")
    }
    val french = LocalConfiguration.current.locales[0].language == "fr"
    var genreName by rememberSaveable { mutableStateOf<String?>(null) }
    val genre = remember(genreName) { RadioGenre.entries.firstOrNull { it.name == genreName } }
    LaunchedEffect(area, genre) { viewModel.showGenre(area, genre) }
    val regions = remember(area) { RadioRegion.entries.filter { it.area == area } }
    val curatedByRegion = remember { RadioStations.all.groupBy { it.region } }
    regions.forEach { region ->
        key(region) {
            if (region.name in expanded) {
                LaunchedEffect(Unit) { viewModel.ensureLoaded(region) }
            }
        }
    }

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

    // TV: same tab, driven by the remote. Rows get a focus ring, the search is a pill that
    // opens the app's TV keyboard (a real field would pop the system IME and trap the D-pad) and the list keeps clear of the screen edges.
    val tv = LocalTvLayout.current
    val insets = LocalPlayerAwareWindowInsets.current
    val topPadding = if (tv) TvTokens.SafeTop else insets.asPaddingValues().calculateTopPadding()
    // Phone: never less than the full bottom stack (navigation bar + mini player), so the last
    // stations can always be scrolled above it, even while the bars are in their compact form.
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

    val play: (StationUi) -> Unit = { station ->
        val artwork = logos[station.mediaId] ?: station.favicon
        val entry = RadioFavorite(station.mediaId, station.name, station.subtitle, artwork)
        recentsJson = RadioFavorites.addRecent(recentsJson, entry)
        if (nowPlaying?.id == station.mediaId) {
            playerConnection.player.togglePlayPause()
        } else {
            playerConnection.playQueue(ListQueue(title = station.name, items = listOf(entry.toMediaMetadata().toMediaItem())))
        }
    }
    val toggleFavorite: (StationUi) -> Unit = { station ->
        favoritesJson =
            RadioFavorites.toggle(
                favoritesJson,
                RadioFavorite(station.mediaId, station.name, station.subtitle, logos[station.mediaId] ?: station.favicon),
            )
    }

    @Composable
    fun StationItem(station: StationUi) {
        LaunchedEffect(station.mediaId) { viewModel.findLogo(station) }
        StationRow(
            station = station,
            logo = logos[station.mediaId],
            isCurrent = nowPlaying?.id == station.mediaId,
            isPlaying = isPlaying,
            isFavorite = station.mediaId in favoriteIds,
            tv = tv,
            onToggleFavorite = { toggleFavorite(station) },
            onClick = { play(station) },
        )
    }

    @Composable
    fun StationCards(
        stations: List<StationUi>,
        withHeart: Boolean,
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(stations, key = { it.mediaId }) { station ->
                LaunchedEffect(station.mediaId) { viewModel.findLogo(station) }
                StationCard(
                    station = station,
                    logo = logos[station.mediaId],
                    isCurrent = nowPlaying?.id == station.mediaId,
                    isPlaying = isPlaying,
                    tv = tv,
                    onRemove = if (withHeart) ({ toggleFavorite(station) }) else null,
                    onClick = { play(station) },
                )
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(start = horizontalPadding, end = horizontalPadding, top = topPadding + 8.dp, bottom = bottomPadding),
    ) {
        item(key = "search") {
            if (tv) {
                TvTextEntryPill(
                    text = query,
                    placeholder = stringResource(R.string.radio_search_hint),
                    onTextChange = viewModel::onQueryChange,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                return@item
            }
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::onQueryChange,
                singleLine = true,
                placeholder = { Text(stringResource(R.string.radio_search_hint)) },
                leadingIcon = { Icon(painterResource(R.drawable.search), contentDescription = null) },
                trailingIcon =
                    if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { viewModel.onQueryChange("") }) {
                                Icon(painterResource(R.drawable.close), contentDescription = null)
                            }
                        }
                    } else {
                        null
                    },
                shape = RoundedCornerShape(28.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        val results = searchResults
        if (results != null) {
            header("search_header", R.string.radio_search_results)
            directorySection("search", results, onRetry = { viewModel.onQueryChange(query) }) { StationItem(it) }
            return@LazyColumn
        }

        if (favorites.isNotEmpty() && !tv) {
            header("favorites_header", R.string.radio_favorites)
            item(key = "favorites_cards", contentType = "cards") {
                StationCards(remember(favorites) { favorites.map { it.toUi() } }, withHeart = true)
            }
        }
        if (favorites.isNotEmpty() && tv) {
            // Remote: rows, because their heart can be reached with the D-pad.
            val open = FAVORITES_SECTION in expanded
            sectionHeader(
                key = "favorites_header",
                title = { stringResource(R.string.radio_favorites) },
                count = favorites.size,
                expanded = open,
                tv = tv,
                onToggle = { toggleSection(FAVORITES_SECTION) },
            )
            if (open) {
                items(favorites, key = { "fav_${it.mediaId}" }, contentType = { "station" }) { StationItem(it.toUi()) }
            }
        }
        if (recents.isNotEmpty()) {
            header("recents_header", R.string.radio_recents)
            item(key = "recents_cards", contentType = "cards") {
                StationCards(remember(recents) { recents.map { it.toUi() } }, withHeart = false)
            }
        }
        header("browse_header", R.string.radio_browse)

        item(key = "areas", contentType = "areas") {
            // TV: entering the chip row (DOWN from the wide search pill) lands on the
            // selected country, not on whichever chip is nearest the pill's centre, and
            // the focused chip gets the TV focus ring (M3's focus tint is invisible on TV).
            val chipRequesters = remember { RadioArea.entries.associateWith { FocusRequester() } }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(
                            if (tv) {
                                Modifier
                                    .focusProperties { enter = { chipRequesters.getValue(area) } }
                                    .focusGroup()
                            } else {
                                Modifier
                            },
                        ).horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                RadioArea.entries.forEach { entry ->
                    val chipFocus = rememberTvFocusState()
                    FilterChip(
                        selected = entry == area,
                        onClick = { areaName = entry.name },
                        modifier =
                            if (tv) {
                                Modifier
                                    .tvFocusRing(chipFocus, 8.dp, 2.dp)
                                    .focusRequester(chipRequesters.getValue(entry))
                                    .onFocusChanged { chipFocus.focused = it.isFocused }
                            } else {
                                Modifier
                            },
                        label = {
                            Text(
                                stringResource(
                                    when (entry) {
                                        RadioArea.QUEBEC -> R.string.radio_area_quebec
                                        RadioArea.CANADA -> R.string.radio_area_canada
                                        RadioArea.USA -> R.string.radio_area_usa
                                    },
                                ),
                            )
                        },
                    )
                }
            }
        }

        item(key = "genres", contentType = "genres") {
            val genreRequesters = remember { (listOf(null) + RadioGenre.entries).associateWith { FocusRequester() } }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(
                            if (tv) {
                                Modifier
                                    .focusProperties { enter = { genreRequesters.getValue(genre) } }
                                    .focusGroup()
                            } else {
                                Modifier
                            },
                        ).horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
            ) {
                (listOf(null) + RadioGenre.entries).forEach { entry ->
                    val chipFocus = rememberTvFocusState()
                    FilterChip(
                        selected = entry == genre,
                        onClick = { genreName = entry?.name },
                        modifier =
                            if (tv) {
                                Modifier
                                    .tvFocusRing(chipFocus, 8.dp, 2.dp)
                                    .focusRequester(genreRequesters.getValue(entry))
                                    .onFocusChanged { chipFocus.focused = it.isFocused }
                            } else {
                                Modifier
                            },
                        label = { Text(entry?.label(french) ?: stringResource(R.string.radio_genre_all)) },
                    )
                }
            }
        }

        if (genre != null) {
            directorySection(
                "genre",
                genreResults ?: DirectoryState.Loading,
                onRetry = { viewModel.showGenre(area, genre) },
            ) { StationItem(it) }
            return@LazyColumn
        }

        regions.forEach { region ->
            val curated = curatedByRegion[region].orEmpty()
            val state = directory[region]
            val open = region.name in expanded
            sectionHeader(
                key = "region_${region.name}",
                title = { region.label(french) },
                count = curated.size + ((state as? DirectoryState.Loaded)?.stations?.size ?: 0),
                // Directory sections show their count once loaded.
                countKnown = !region.hasDirectory || state is DirectoryState.Loaded,
                expanded = open,
                tv = tv,
                onToggle = { toggleSection(region.name) },
            )
            if (open) {
                items(curated, key = { it.mediaId }, contentType = { "station" }) { StationItem(it.toUi()) }
                if (region.hasDirectory) {
                    directorySection(
                        "dir_${region.name}",
                        state ?: DirectoryState.Loading,
                        onRetry = { viewModel.load(region) },
                    ) { StationItem(it) }
                }
            }
        }

        item(key = "credit") {
            Text(
                text = stringResource(R.string.radio_directory_credit),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            )
        }
    }
    if (!tv) {
        // Opaque backing behind the status bar: the stations scroll under it instead of
        // showing through the clock and icons.
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(MaterialTheme.colorScheme.surface),
        )
    }
    }
}

private fun LazyListScope.header(
    key: String,
    titleRes: Int,
) {
    item(key = key, contentType = "header") {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp),
        )
    }
}

private const val FAVORITES_SECTION = "FAVORITES"

/** A foldable section title: name, station count and a chevron; the whole row toggles. */
private fun LazyListScope.sectionHeader(
    key: String,
    title: @Composable () -> String,
    count: Int,
    expanded: Boolean,
    tv: Boolean,
    onToggle: () -> Unit,
    countKnown: Boolean = true,
) {
    item(key = key, contentType = "header") {
        val focus = rememberTvFocusState()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = 6.dp)
                    .then(
                        if (tv) {
                            Modifier
                                .tvFocusRing(focus, 16.dp, 2.dp)
                                .onFocusChanged { focus.focused = it.isFocused }
                        } else {
                            Modifier
                        },
                    ).clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onToggle)
                    .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        ) {
            // Title + count share one weighted slot so the chevron always sits at the end
            // (two weights split the free space and left the chevrons at ragged positions).
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Text(
                text = title(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (countKnown && count > 0) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                        Modifier
                            .padding(start = 8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            }
            Icon(
                painter = painterResource(if (expanded) R.drawable.expand_less else R.drawable.expand_more),
                contentDescription =
                    stringResource(if (expanded) R.string.radio_collapse_section else R.string.radio_expand_section),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun LazyListScope.directorySection(
    keyPrefix: String,
    state: DirectoryState,
    onRetry: () -> Unit,
    row: @Composable (StationUi) -> Unit,
) {
    when (state) {
        DirectoryState.Loading ->
            item(key = "${keyPrefix}_loading") {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }

        DirectoryState.Failed ->
            item(key = "${keyPrefix}_failed") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.radio_loading_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.radio_retry)) }
                }
            }

        is DirectoryState.Loaded ->
            if (state.stations.isEmpty()) {
                item(key = "${keyPrefix}_empty") {
                    Text(
                        stringResource(R.string.radio_no_results),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            } else {
                items(state.stations, key = { "${keyPrefix}_${it.mediaId}" }, contentType = { "station" }) { row(it) }
                if (state.searching) {
                    item(key = "${keyPrefix}_more") {
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp))
                    }
                }
            }
    }
}

@Composable
private fun StationRow(
    station: StationUi,
    logo: String?,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    tv: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
) {
    // Only the row's own focus draws the ring (not the heart inside it), so the
    // remote shows clearly whether OK plays the station or pins it.
    val rowFocus = rememberTvFocusState()
    val heartFocus = rememberTvFocusState()
    // The heart sits inside the row's bounds, so D-pad focus search never reaches it
    // (the TV crawl showed RIGHT doing nothing): RIGHT/LEFT jump between them by hand.
    val rowRequester = remember { FocusRequester() }
    val heartRequester = remember { FocusRequester() }
    ListItem(
        headlineContent = {
            Text(
                station.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (isCurrent) FontWeight.Bold else null,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        },
        supportingContent =
            station.subtitle?.let {
                { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            },
        leadingContent = { StationArtwork(station, logo, 56.dp) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isCurrent) {
                    LiveBadge()
                    Spacer(Modifier.width(4.dp))
                }
                IconButton(
                    onClick = onToggleFavorite,
                    modifier =
                        if (tv) {
                            Modifier
                                .tvFocusRing(heartFocus, 20.dp, 2.dp)
                                .onPreviewKeyEvent { event ->
                                    if (event.key != Key.DirectionLeft) return@onPreviewKeyEvent false
                                    if (event.type == KeyEventType.KeyDown) runCatching { rowRequester.requestFocus() }
                                    true
                                }.focusRequester(heartRequester)
                                .onFocusChanged { heartFocus.focused = it.isFocused }
                        } else {
                            Modifier
                        },
                ) {
                    Icon(
                        painter = painterResource(if (isFavorite) R.drawable.favorite else R.drawable.favorite_border),
                        contentDescription =
                            stringResource(if (isFavorite) R.string.radio_unpin else R.string.radio_pin),
                        tint = if (isFavorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    painter = painterResource(if (isCurrent && isPlaying) R.drawable.pause else R.drawable.play),
                    contentDescription = null,
                    tint = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier =
            Modifier
                .padding(horizontal = 8.dp)
                .then(
                    if (tv) {
                        Modifier
                            .padding(vertical = 2.dp)
                            .tvFocusRing(rowFocus, 16.dp, 2.dp)
                            .onPreviewKeyEvent { event ->
                                // Only while the row itself is focused (not the heart inside it).
                                if (!rowFocus.focused || event.key != Key.DirectionRight) return@onPreviewKeyEvent false
                                if (event.type == KeyEventType.KeyDown) runCatching { heartRequester.requestFocus() }
                                true
                            }.focusRequester(rowRequester)
                            .onFocusChanged { rowFocus.focused = it.isFocused }
                    } else {
                        Modifier
                    },
                ).clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onClick),
    )
}

/** A station as a logo card, for the favorites and the recent stations. */
@Composable
private fun StationCard(
    station: StationUi,
    logo: String?,
    isCurrent: Boolean,
    isPlaying: Boolean,
    tv: Boolean,
    onRemove: (() -> Unit)?,
    onClick: () -> Unit,
) {
    val focus = rememberTvFocusState()
    Box(
        modifier =
            Modifier
                .then(
                    if (tv) {
                        Modifier
                            .tvFocusRing(focus, 20.dp, 2.dp)
                            .onFocusChanged { focus.focused = it.isFocused }
                    } else {
                        Modifier
                    },
                ).clip(RoundedCornerShape(20.dp))
                .clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(4.dp).width(CARD_SIZE)) {
            Box {
                StationArtwork(
                    station = station,
                    logo = logo,
                    size = CARD_SIZE,
                    modifier =
                        if (isCurrent) {
                            Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(CARD_SIZE / 4))
                        } else {
                            Modifier
                        },
                )
                if (isCurrent) {
                    Icon(
                        painter = painterResource(if (isPlaying) R.drawable.pause else R.drawable.play),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier =
                            Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(4.dp)
                                .size(20.dp),
                    )
                }
            }
            Text(
                text = station.name,
                style = MaterialTheme.typography.labelLarge,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
            )
            Text(
                text = station.subtitle.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(
                    painter = painterResource(R.drawable.favorite),
                    contentDescription = stringResource(R.string.radio_unpin),
                    tint = MaterialTheme.colorScheme.error,
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                            .padding(6.dp)
                            .size(16.dp),
                )
            }
        }
    }
}

private val CARD_SIZE = 116.dp

/**
 * The station's logo on white (most are drawn for a white page). Until one is found, or when there is
 * none, a colored tile with the station's frequency or initials, so two stations never look the same.
 */
@Composable
private fun StationArtwork(
    station: StationUi,
    logo: String?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    var loaded by remember(logo) { mutableStateOf(false) }
    val label = remember(station.name) { RadioLogoRules.initials(station.name) }
    val tile = remember(station.name) { Color.hsv(RadioLogoRules.hue(station.name), 0.55f, 0.5f) }
    Box(
        modifier =
            modifier
                .size(size)
                .clip(RoundedCornerShape(size / 4))
                .background(if (loaded) Color.White else tile),
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded) {
            Text(
                text = label,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                fontSize = with(LocalDensity.current) { (size * (if (label.length > 4) 0.22f else 0.27f)).toSp() },
            )
        }
        if (logo != null) {
            AsyncImage(
                model = logo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onState = { state ->
                    loaded = state is AsyncImagePainter.State.Success
                    // The address is dead, not the connection: look for another one next time.
                    if ((state as? AsyncImagePainter.State.Error)?.result?.throwable is HttpException) {
                        RadioLogos.forget(station.mediaId)
                    }
                },
                modifier = Modifier.fillMaxSize().padding(size / 16),
            )
        }
    }
}

@Composable
private fun LiveBadge() {
    Text(
        text = stringResource(R.string.radio_live),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onError,
        modifier =
            Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.error)
                .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
