/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import dev.chrisbanes.haze.hazeSource
import moe.rukamori.archivetune.ui.screens.LocalLibraryHazeState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.ChipSortTypeKey
import moe.rukamori.archivetune.constants.LibraryFilter
import moe.rukamori.archivetune.constants.ShowSpotifyPlaylistsKey
import moe.rukamori.archivetune.constants.ShowTagsInLibraryKey
import moe.rukamori.archivetune.db.entities.TagEntity
import moe.rukamori.archivetune.spotify.SpotifyLibraryViewModel
import moe.rukamori.archivetune.ui.component.TagsManagementDialog
import moe.rukamori.archivetune.ui.tv.LocalTvLayout
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.viewmodels.LibraryMixViewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

internal val LibraryHeaderContentPadding = 8.dp
internal val LibraryPullToRefreshIndicatorOffset = 0.dp

val LocalLibraryTitleReveal = staticCompositionLocalOf { mutableStateOf(false) }

@Composable
fun LibraryScreen(
    navController: NavController,
    mixViewModel: LibraryMixViewModel = hiltViewModel(),
    spotifyLibraryViewModel: SpotifyLibraryViewModel = hiltViewModel(),
) {
    val defaultFilter by rememberEnumPreference(ChipSortTypeKey, LibraryFilter.LIBRARY)
    val database = LocalDatabase.current
    val (selectedTagIds, onSelectedTagIdsChange) = rememberPlaylistTagFilterState(database)
    val allTags by database.allTags().collectAsStateWithLifecycle(initialValue = emptyList())
    val (showTagsInLibrary) = rememberPreference(ShowTagsInLibraryKey, defaultValue = true)
    val (showSpotifyPlaylists) = rememberPreference(ShowSpotifyPlaylistsKey, defaultValue = false)
    var showTagsManagementDialog by rememberSaveable { mutableStateOf(false) }
    val activeSelectedTagIds = if (showTagsInLibrary) selectedTagIds else emptySet()
    val libraryFilters =
        remember {
            listOf(
                LibraryFilter.LIBRARY,
                LibraryFilter.SONGS,
                LibraryFilter.ALBUMS,
            )
        }

    if (showTagsManagementDialog) {
        TagsManagementDialog(
            onDismiss = { showTagsManagementDialog = false },
        )
    }

    val defaultPage = remember(defaultFilter, libraryFilters) {
        libraryFilters.indexOf(defaultFilter).takeIf { it >= 0 } ?: 0
    }
    var lastSelectedPage by rememberSaveable { mutableIntStateOf(defaultPage) }
    val pagerState =
        rememberPagerState(
            initialPage = lastSelectedPage,
        ) { libraryFilters.size }

    val isTv = LocalTvLayout.current
    val libraryTitleReveal = LocalLibraryTitleReveal.current
    var chipToFocus by remember { mutableStateOf<LibraryFilter?>(null) }

    LaunchedEffect(pagerState.currentPage) {
        if (!isTv && pagerState.currentPage != lastSelectedPage) {
            lastSelectedPage = pagerState.currentPage
        }
    }

    val coroutineScope = rememberCoroutineScope()
    val openPage: (LibraryFilter) -> Unit = { filter ->
        val target = libraryFilters.indexOf(filter).coerceAtLeast(0)
        if (isTv) {
            chipToFocus = libraryFilters[if (target == 0) lastSelectedPage else target]
            libraryTitleReveal.value = true
            lastSelectedPage = target
        } else {
            coroutineScope.launch { pagerState.animateScrollToPage(target) }
        }
    }
    val currentPage = if (isTv) lastSelectedPage else pagerState.currentPage
    BackHandler(enabled = currentPage != 0) { openPage(LibraryFilter.LIBRARY) }

    val scrollToTop =
        navController.currentBackStackEntry
            ?.savedStateHandle
            ?.getStateFlow("scrollToTop", false)
            ?.collectAsStateWithLifecycle()
    LaunchedEffect(scrollToTop?.value) {
        if (scrollToTop?.value == true && currentPage != 0) {
            openPage(LibraryFilter.LIBRARY)
            navController.currentBackStackEntry?.savedStateHandle?.set("scrollToTop", false)
        }
    }

    val playlists by mixViewModel.playlists.collectAsStateWithLifecycle()
    val artists by mixViewModel.artists.collectAsStateWithLifecycle()
    val albums by mixViewModel.albums.collectAsStateWithLifecycle()
    val spotifyPlaylists by spotifyLibraryViewModel.playlists.collectAsStateWithLifecycle()
    val playlistsCount = remember(playlists) { playlists.count { it.isShownInLibrary() } }
    val categoryChips: @Composable (LibraryFilter?) -> Unit = { selected ->
        LibraryCategoryChips(
            selected = selected,
            chipToFocus = chipToFocus,
            onChipFocused = { chipToFocus = null },
            playlistsCount = playlistsCount,
            albumsCount = albums.size,
            artistsCount = artists.size,
            spotifyCount = if (showSpotifyPlaylists) spotifyPlaylists.size else null,
            onSelect = { filter ->
                when (filter) {
                    LibraryFilter.PLAYLISTS -> navController.navigate("library_playlists")
                    LibraryFilter.ARTISTS -> navController.navigate("library_artists")
                    LibraryFilter.SPOTIFY -> navController.navigate("library_spotify_playlists")
                    selected -> openPage(LibraryFilter.LIBRARY)
                    else -> openPage(filter)
                }
            },
        )
    }

    val libraryHazeState = LocalLibraryHazeState.current

    val titleRevealScrollConnection =
        remember(libraryTitleReveal) {

            var upAccumulator = 0f
            var downAccumulator = 0f
            object : NestedScrollConnection {
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source != NestedScrollSource.UserInput) return Offset.Zero
                    when {

                        available.y < 0f -> {
                            upAccumulator = 0f
                            downAccumulator += available.y
                            if (downAccumulator < -6f) {
                                libraryTitleReveal.value = false
                                downAccumulator = 0f
                            }
                        }

                        available.y > 0f -> {
                            downAccumulator = 0f
                            upAccumulator += available.y
                            if (upAccumulator > 24f) {
                                libraryTitleReveal.value = true
                                upAccumulator = 0f
                            }
                        }
                    }
                    return Offset.Zero
                }
            }
        }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .let { m -> if (libraryHazeState != null) m.hazeSource(libraryHazeState) else m }
                .then(if (isTv) Modifier else Modifier.nestedScroll(titleRevealScrollConnection)),
    ) {

        Column(
            modifier =
                Modifier
                    .fillMaxSize()

                    .windowInsetsPadding(
                        LocalPlayerAwareWindowInsets.current.only(
                            WindowInsetsSides.Horizontal,
                        ),
                    ),
        ) {
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
            ) {
                val pageContent: @Composable (Int) -> Unit = { page ->
                    when (libraryFilters.getOrElse(page) { LibraryFilter.LIBRARY }) {
                        LibraryFilter.SONGS -> {
                            LibrarySongsScreen(
                                navController = navController,
                                header = { categoryChips(LibraryFilter.SONGS) },
                            )
                        }

                        LibraryFilter.ALBUMS -> {
                            LibraryAlbumsScreen(
                                navController = navController,
                                header = { categoryChips(LibraryFilter.ALBUMS) },
                            )
                        }

                        else -> {
                            LibraryMixScreen(
                                navController = navController,
                                categoryChips = { categoryChips(null) },
                                tagFilter =
                                    if (showTagsInLibrary && allTags.isNotEmpty()) {
                                        {
                                            PlaylistTagFilterRow(
                                                tags = allTags,
                                                selectedTagIds = selectedTagIds,
                                                onSelectedTagIdsChange = onSelectedTagIdsChange,
                                                onManageTagsClick = { showTagsManagementDialog = true },
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                selectedTagIds = activeSelectedTagIds,
                                onShowAlbums = { openPage(LibraryFilter.ALBUMS) },
                                viewModel = mixViewModel,
                            )
                        }
                    }
                }
                if (isTv) {
                    pageContent(lastSelectedPage)
                } else {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                    ) { page -> pageContent(page) }
                }
            }
        }
    }
}

@Composable
internal fun PlaylistTagFilterRow(
    tags: List<TagEntity>,
    selectedTagIds: Set<String>,
    onSelectedTagIdsChange: (Set<String>) -> Unit,
    onManageTagsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        contentPadding = PaddingValues(horizontal = LibraryPageGutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "all_playlist_tags", contentType = "playlist_tag_filter_action") {
            PlaylistTagFilterChip(
                label = stringResource(R.string.filter_all),
                selected = selectedTagIds.isEmpty(),
                iconRes = R.drawable.filter_alt,
                onClick = { onSelectedTagIdsChange(emptySet()) },
            )
        }

        items(
            items = tags,
            key = TagEntity::id,
            contentType = { "playlist_tag_filter" },
        ) { tag ->
            PlaylistTagFilterChip(
                label = tag.name,
                selected = tag.id in selectedTagIds,
                accentColor =
                    remember(tag.color) {
                        runCatching { Color(tag.color.toColorInt()) }.getOrDefault(Color.Unspecified)
                    },
                onClick = {
                    val nextSelection =
                        if (tag.id in selectedTagIds) {
                            selectedTagIds - tag.id
                        } else {
                            selectedTagIds + tag.id
                        }
                    onSelectedTagIdsChange(nextSelection)
                },
            )
        }

        item(key = "manage_playlist_tags", contentType = "playlist_tag_filter_action") {
            PlaylistTagFilterChip(
                label = stringResource(R.string.manage_tags),
                selected = false,
                iconRes = R.drawable.add,
                onClick = onManageTagsClick,
            )
        }
    }
}

@Composable
private fun PlaylistTagFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
) {
    val resolvedAccentColor =
        if (accentColor == Color.Unspecified) {
            MaterialTheme.colorScheme.primary
        } else {
            accentColor
        }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue =
            if (isPressed) {
                0.92f
            } else if (selected) {
                1.05f
            } else {
                1.0f
            },
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "PlaylistTagFilterChipScale",
    )
    val containerColor by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            },
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "PlaylistTagFilterChipContainerColor",
    )
    val contentColor by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "PlaylistTagFilterChipContentColor",
    )

    Row(
        modifier =
            modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.heightIn(min = 48.dp)
                .clip(CircleShape)
                .background(containerColor)
                .clickable(
                    interactionSource = interactionSource,
                    indication = moe.rukamori.archivetune.ui.tv.tvFocusIndication(),
                    onClick = onClick,
                ).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        } else {
            Box(
                modifier =
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (selected) contentColor else resolvedAccentColor),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }

        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
        )
    }
}
