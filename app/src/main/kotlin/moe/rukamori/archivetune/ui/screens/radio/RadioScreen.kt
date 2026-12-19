/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * Radio tab: live Québec stations (curated list) plus the Radio Browser
 * directory (more Québec stations, and a search across Canada).
 */

package moe.rukamori.archivetune.ui.screens.radio

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.radio.DirectoryStation
import moe.rukamori.archivetune.radio.RadioArea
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
    val listState = rememberLazyListState()
    var favoritesJson by rememberPreference(RadioFavoritesKey, "")
    val favorites = remember(favoritesJson) { RadioFavorites.decode(favoritesJson) }
    val favoriteIds = remember(favorites) { favorites.mapTo(HashSet()) { it.mediaId } }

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

    val play: (MediaMetadata) -> Unit = { metadata ->
        if (nowPlaying?.id == metadata.id) {
            playerConnection.player.togglePlayPause()
        } else {
            playerConnection.playQueue(ListQueue(title = metadata.title, items = listOf(metadata.toMediaItem())))
        }
    }

    @Composable
    fun StationItem(
        key: String,
        title: String,
        subtitle: String?,
        artwork: String?,
        metadata: () -> MediaMetadata,
    ) {
        StationRow(
            title = title,
            subtitle = subtitle,
            artwork = artwork,
            isCurrent = nowPlaying?.id == key,
            isPlaying = isPlaying,
            isFavorite = key in favoriteIds,
            tv = tv,
            onToggleFavorite = {
                favoritesJson = RadioFavorites.toggle(favoritesJson, RadioFavorite(key, title, subtitle, artwork))
            },
            onClick = { play(metadata()) },
        )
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
            directorySection("search", results, onRetry = { viewModel.onQueryChange(query) }) { station ->
                StationItem(station.mediaId, station.name, station.describe(), station.favicon) { station.toMediaMetadata() }
            }
            return@LazyColumn
        }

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

        if (favorites.isNotEmpty()) {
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
                items(favorites, key = { "fav_${it.mediaId}" }, contentType = { "station" }) { favorite ->
                    // A curated station picks up its directory logo once it is known.
                    val logo =
                        favorite.artwork
                            ?: RadioStations.forMediaId(favorite.mediaId)?.let { it.logoUrl ?: logos[it.id] }
                    StationItem(favorite.mediaId, favorite.name, favorite.subtitle, logo) {
                        favorite.copy(artwork = logo).toMediaMetadata()
                    }
                }
            }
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
                items(curated, key = { it.mediaId }, contentType = { "station" }) { station ->
                    val logo = station.logoUrl ?: logos[station.id]
                    StationItem(station.mediaId, station.name, station.subtitle, logo) { station.toMediaMetadata(logo) }
                }
                if (region.hasDirectory) {
                    directorySection(
                        "dir_${region.name}",
                        state ?: DirectoryState.Loading,
                        onRetry = { viewModel.load(region) },
                    ) { station ->
                        StationItem(station.mediaId, station.name, station.describe(), station.favicon) { station.toMediaMetadata() }
                    }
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

private fun DirectoryStation.describe(): String? =
    listOfNotNull(
        city,
        tags?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }?.take(2)?.joinToString(", ")?.takeIf { it.isNotBlank() },
        codec?.let { if (bitrate > 0) "$it $bitrate kbps" else it },
    ).joinToString(" · ").takeIf { it.isNotBlank() }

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
    row: @Composable (DirectoryStation) -> Unit,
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
                items(state.stations, key = { "${keyPrefix}_${it.uuid}" }, contentType = { "station" }) { row(it) }
            }
    }
}

@Composable
private fun StationRow(
    title: String,
    subtitle: String?,
    artwork: String?,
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
                title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (isCurrent) FontWeight.Bold else null,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        },
        supportingContent =
            subtitle?.let {
                { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            },
        leadingContent = { StationArtwork(artwork) },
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
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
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

@Composable
private fun StationArtwork(url: String?) {
    Box(
        modifier =
            Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        var loaded by remember(url) { mutableStateOf(false) }
        if (!loaded) {
            Icon(
                painter = painterResource(R.drawable.radio),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp),
            )
        }
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onState = { loaded = it is AsyncImagePainter.State.Success },
                modifier = Modifier.fillMaxSize().padding(4.dp),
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
