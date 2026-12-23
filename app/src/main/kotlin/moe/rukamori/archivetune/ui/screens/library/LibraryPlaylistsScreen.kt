/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.LibraryPlaylistsGridKey
import moe.rukamori.archivetune.constants.PlaylistEditLockKey
import moe.rukamori.archivetune.constants.PlaylistSortDescendingKey
import moe.rukamori.archivetune.constants.PlaylistSortType
import moe.rukamori.archivetune.constants.PlaylistSortTypeKey
import moe.rukamori.archivetune.constants.ShowTagsInLibraryKey
import moe.rukamori.archivetune.db.entities.Playlist
import moe.rukamori.archivetune.extensions.moveByKey
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.ui.component.CreatePlaylistDialog
import moe.rukamori.archivetune.ui.component.KeepDraggedRowComposed
import moe.rukamori.archivetune.ui.component.LocalMenuState
import moe.rukamori.archivetune.ui.component.PlaylistThumbnail
import moe.rukamori.archivetune.ui.component.ReorderDragTracker
import moe.rukamori.archivetune.ui.component.TagsManagementDialog
import moe.rukamori.archivetune.ui.component.trackReorderPointer
import moe.rukamori.archivetune.ui.menu.AiPlaylistDialog
import moe.rukamori.archivetune.ui.menu.PlaylistMenu
import moe.rukamori.archivetune.ui.menu.YouTubePlaylistMenu
import moe.rukamori.archivetune.ui.tv.LocalTvLayout
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.viewmodels.LibraryPlaylistsViewModel
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryPlaylistsScreen(
    navController: NavController,
    viewModel: LibraryPlaylistsViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val coroutineScope = rememberCoroutineScope()
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val haptic = LocalHapticFeedback.current

    val (selectedTagIds, onSelectedTagIdsChange) = rememberPlaylistTagFilterState(database)
    val allTags by database.allTags().collectAsStateWithLifecycle(initialValue = emptyList())
    val (showTagsInLibrary) = rememberPreference(ShowTagsInLibraryKey, defaultValue = true)
    val activeSelectedTagIds = if (showTagsInLibrary) selectedTagIds else emptySet()
    var showTagsManagementDialog by rememberSaveable { mutableStateOf(false) }

    if (showTagsManagementDialog) {
        TagsManagementDialog(
            onDismiss = { showTagsManagementDialog = false },
        )
    }

    val (sortType, onSortTypeChange) =
        rememberEnumPreference(
            PlaylistSortTypeKey,
            PlaylistSortType.CUSTOM,
        )
    val (sortDescending, onSortDescendingChange) = rememberPreference(PlaylistSortDescendingKey, true)
    var locked by rememberPreference(PlaylistEditLockKey, defaultValue = true)
    val playlists by viewModel.allPlaylists.collectAsStateWithLifecycle()
    val filteredPlaylistIds by database
        .playlistIdsByTags(
            if (activeSelectedTagIds.isEmpty()) emptyList() else activeSelectedTagIds.toList(),
        ).collectAsStateWithLifecycle(initialValue = emptyList())

    var showHidden by rememberSaveable { mutableStateOf(false) }

    val visiblePlaylists =
        remember(playlists, activeSelectedTagIds, filteredPlaylistIds, showHidden) {
            playlists.filter { playlist ->
                val name = playlist.playlist.name
                val matchesName = !name.contains("episode", ignoreCase = true)
                val matchesTags = activeSelectedTagIds.isEmpty() || playlist.id in filteredPlaylistIds
                val matchesVisibility = showHidden || !playlist.playlist.isHidden
                matchesName && matchesTags && matchesVisibility
            }
        }
    val mutablePlaylists = remember { mutableStateListOf<Playlist>() }

    val isTv = LocalTvLayout.current
    val (prefersGrid, onGridChange) = rememberPreference(LibraryPlaylistsGridKey, true)
    val isReordering = !isTv && sortType == PlaylistSortType.CUSTOM && !locked
    val isGridView = prefersGrid && !isReordering
    val columns = libraryGridColumns(LibraryGridCellMinSize)
    var showCreatePlaylistDialog by rememberSaveable { mutableStateOf(false) }
    var showAiPlaylistDialog by rememberSaveable { mutableStateOf(false) }
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val lazyListState = rememberLazyListState()
    var pendingPlaylistOrderUpdate by remember { mutableStateOf(false) }
    val reorderTracker = remember { ReorderDragTracker() }
    val reorderableState =
        rememberReorderableLazyListState(
            lazyListState = lazyListState,
            scrollThresholdPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
        ) { from, to ->
            reorderTracker.onMoved(from.key, to.key, from.index, to.index)
            if (mutablePlaylists.moveByKey(from.key, to.key) { it.id } != null) {
                pendingPlaylistOrderUpdate = true
            }
        }

    var syncedPlaylists by remember { mutableStateOf<List<Playlist>?>(null) }
    LaunchedEffect(visiblePlaylists, reorderableState.isAnyItemDragging, pendingPlaylistOrderUpdate) {
        if (reorderableState.isAnyItemDragging || pendingPlaylistOrderUpdate || syncedPlaylists === visiblePlaylists) {
            return@LaunchedEffect
        }
        syncedPlaylists = visiblePlaylists
        Snapshot.withMutableSnapshot {
            mutablePlaylists.clear()
            mutablePlaylists.addAll(visiblePlaylists)
        }
    }

    LaunchedEffect(reorderableState.isAnyItemDragging) {
        if (!reorderableState.isAnyItemDragging) {
            reorderTracker.onDragStopped(lazyListState)
            val droppedKey = reorderTracker.draggedKey
            val edgeTarget =
                reorderTracker.dropEdgeTarget(
                    lazyListState = lazyListState,
                    firstKey = mutablePlaylists.firstOrNull()?.id,
                    lastKey = mutablePlaylists.lastOrNull()?.id,
                )
            reorderTracker.reset()
            if (droppedKey != null && edgeTarget != null && mutablePlaylists.moveByKey(droppedKey, edgeTarget) { it.id } != null) {
                pendingPlaylistOrderUpdate = true
            }
        }
        if (!reorderableState.isAnyItemDragging && pendingPlaylistOrderUpdate) {
            viewModel.updateCustomPlaylistOrder(
                mergeVisiblePlaylistOrder(
                    currentOrder = playlists,
                    visibleOrder = mutablePlaylists,
                ),
            )
            syncedPlaylists = visiblePlaylists
            pendingPlaylistOrderUpdate = false
        }
    }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreatePlaylistDialog = false },
        )
    }

    AiPlaylistDialog(
        isVisible = showAiPlaylistDialog,
        onDismiss = { showAiPlaylistDialog = false },
    )

    val playPlaylist: (Playlist) -> Unit = { playlist ->
        coroutineScope.launch {
            val songs = database.playlistSongs(playlist.id).firstOrNull().orEmpty()
            if (songs.isNotEmpty()) {
                playerConnection?.playQueue(
                    ListQueue(title = playlist.playlist.name, items = songs.map { it.song.toMediaItem() }),
                )
            }
        }
    }
    val showMenu: (Playlist) -> Unit = { playlist ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        menuState.show { triggerPlaylistMenu(playlist, coroutineScope, menuState) }
    }

    LibrarySubpage(
        navController = navController,
        listState = lazyListState,
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.sync() },
        actions = {
            if (!isTv && sortType == PlaylistSortType.CUSTOM) {
                LibraryBarAction(
                    iconRes = if (locked) R.drawable.lock else R.drawable.lock_open,
                    description = stringResource(R.string.custom_order),
                    onClick = { locked = !locked },
                )
            }
            LibraryBarAction(R.drawable.auto_awesome, stringResource(R.string.ai_playlist_title)) { showAiPlaylistDialog = true }
            LibraryBarAction(R.drawable.add, stringResource(R.string.create_playlist)) { showCreatePlaylistDialog = true }
        },
    ) { padding ->
        LazyColumn(
            state = lazyListState,
            modifier = Modifier.fillMaxSize().trackReorderPointer(reorderTracker),
            contentPadding = padding,
        ) {
            item(key = "playlists_heading", contentType = "heading") {
                LibraryPageHeading(
                    title = stringResource(R.string.playlists),
                    subtitle = pluralStringResource(R.plurals.n_playlist, visiblePlaylists.size, visiblePlaylists.size),
                )
            }
            if (showTagsInLibrary && allTags.isNotEmpty()) {
                item(key = "playlists_tags", contentType = "filters") {
                    PlaylistTagFilterRow(
                        tags = allTags,
                        selectedTagIds = selectedTagIds,
                        onSelectedTagIdsChange = onSelectedTagIdsChange,
                        onManageTagsClick = { showTagsManagementDialog = true },
                    )
                }
            }
            item(key = "playlists_controls", contentType = "controls") {
                LibraryControlRow(
                    trailing = {
                        if (!isReordering) LibraryViewToggle(isGridView, onGridChange)
                    },
                ) {
                    LibrarySortControls(
                        options =
                            listOf(
                                PlaylistSortType.CUSTOM to stringResource(R.string.custom_order),
                                PlaylistSortType.CREATE_DATE to stringResource(R.string.recently_added),
                                PlaylistSortType.LAST_UPDATED to stringResource(R.string.recently_updated),
                                PlaylistSortType.NAME to stringResource(R.string.sort_a_to_z),
                                PlaylistSortType.SONG_COUNT to stringResource(R.string.tracks_count_label),
                            ),
                        selected = sortType,
                        onSelect = { type ->
                            onSortTypeChange(type)
                            onSortDescendingChange(type != PlaylistSortType.NAME)
                        },
                        descending = sortDescending.takeIf { sortType != PlaylistSortType.CUSTOM },
                        onDescendingChange = onSortDescendingChange,
                    ) { dismiss ->
                        if (!showTagsInLibrary || allTags.isEmpty()) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.manage_tags)) },
                                onClick = {
                                    showTagsManagementDialog = true
                                    dismiss()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.hidden_playlists)) },
                            leadingIcon = { Icon(painterResource(R.drawable.visibility_off), contentDescription = null) },
                            trailingIcon = {
                                if (showHidden) Icon(painterResource(R.drawable.check), contentDescription = null)
                            },
                            onClick = {
                                showHidden = !showHidden
                                dismiss()
                            },
                        )
                    }
                }
            }

            if (visiblePlaylists.isEmpty()) {
                item(key = "playlists_empty") {
                    LibraryEmptyState(R.drawable.queue_music, stringResource(R.string.library_empty_playlists))
                }
            } else if (isGridView) {
                libraryGrid(items = visiblePlaylists, columns = columns, key = { it.id }) { playlist ->
                    LibraryGridCard(
                        title = playlist.playlist.name,
                        subtitle = librarySongsText(playlist.shownSongCount()),
                        onClick = { openPlaylist(navController, playlist) },
                        onLongClick = { showMenu(playlist) },
                        onPlay = { playPlaylist(playlist) },
                        modifier = Modifier.alpha(playlist.shownAlpha()),
                    ) { size -> PlaylistPicture(playlist, size, LibraryCardShape) }
                }
            } else {
                items(
                    items = if (sortType == PlaylistSortType.CUSTOM) mutablePlaylists else visiblePlaylists,
                    key = { playlist -> playlist.id },
                    contentType = { "playlist_list" },
                ) { playlist ->
                    ReorderableItem(state = reorderableState, key = playlist.id) {
                        KeepDraggedRowComposed(it, playlist.id)
                        LibraryCollectionRow(
                            title = playlist.playlist.name,
                            subtitle = librarySongsText(playlist.shownSongCount()),
                            onClick = { openPlaylist(navController, playlist) },
                            onMenu = { showMenu(playlist) },
                            onPlay = if (isReordering) null else ({ playPlaylist(playlist) }),
                            modifier = Modifier.alpha(playlist.shownAlpha()),
                            trailing = {
                                if (isReordering) {
                                    Icon(
                                        painter = painterResource(R.drawable.drag_handle),
                                        contentDescription = null,
                                        tint = librarySecondaryTextColor(),
                                        modifier =
                                            Modifier
                                                .size(40.dp)
                                                .draggableHandle(
                                                    onDragStarted = { reorderTracker.onDragStarted(playlist.id) },
                                                ).padding(8.dp),
                                    )
                                }
                            },
                        ) { size -> PlaylistPicture(playlist, size, RoundedCornerShape(12.dp)) }
                    }
                }
            }
        }
    }
}

private fun Playlist.shownSongCount(): Int = songCount.takeIf { it > 0 } ?: playlist.remoteSongCount ?: 0

private fun Playlist.shownAlpha(): Float = if (playlist.isHidden) 0.45f else 1f

@Composable
private fun PlaylistPicture(
    playlist: Playlist,
    size: Dp,
    shape: Shape,
) {
    PlaylistThumbnail(
        thumbnails = remember(playlist.thumbnails) { playlist.thumbnails.let { if (it.size < 4) it.take(1) else it } },
        size = size,
        placeHolder = {
            Icon(
                painter = painterResource(R.drawable.queue_music),
                contentDescription = null,
                tint = librarySecondaryTextColor(),
                modifier = Modifier.size(size * 0.32f),
            )
        },
        shape = shape,
    )
}

private fun mergeVisiblePlaylistOrder(
    currentOrder: List<Playlist>,
    visibleOrder: List<Playlist>,
): List<Playlist> {
    if (visibleOrder.isEmpty()) return currentOrder

    val visibleIds = visibleOrder.mapTo(HashSet(visibleOrder.size)) { playlist -> playlist.id }
    val reorderedVisible = visibleOrder.iterator()
    return currentOrder.map { playlist ->
        if (playlist.id in visibleIds) {
            reorderedVisible.next()
        } else {
            playlist
        }
    }
}

private fun openPlaylist(
    navController: NavController,
    playlist: Playlist,
) {
    if (!playlist.playlist.isEditable && playlist.songCount == 0 && playlist.playlist.remoteSongCount != 0) {
        navController.navigate("online_playlist/${playlist.playlist.browseId}")
    } else {
        navController.navigate("local_playlist/${playlist.id}")
    }
}

@Composable
internal fun triggerPlaylistMenu(
    playlist: Playlist,
    coroutineScope: kotlinx.coroutines.CoroutineScope,
    menuState: moe.rukamori.archivetune.ui.component.MenuState,
) {
    if (playlist.playlist.isEditable || playlist.songCount != 0) {
        PlaylistMenu(
            playlist = playlist,
            coroutineScope = coroutineScope,
            onDismiss = menuState::dismiss,
        )
    } else {
        playlist.playlist.browseId?.let { browseId ->
            YouTubePlaylistMenu(
                playlist =
                    PlaylistItem(
                        id = browseId,
                        title = playlist.playlist.name,
                        author = null,
                        songCountText = null,
                        thumbnail = playlist.thumbnails.getOrNull(0) ?: "",
                        playEndpoint =
                            WatchEndpoint(
                                playlistId = browseId,
                                params = playlist.playlist.playEndpointParams,
                            ),
                        shuffleEndpoint =
                            WatchEndpoint(
                                playlistId = browseId,
                                params = playlist.playlist.shuffleEndpointParams,
                            ),
                        radioEndpoint =
                            WatchEndpoint(
                                playlistId = "RDAMPL$browseId",
                                params = playlist.playlist.radioEndpointParams,
                            ),
                        isEditable = false,
                    ),
                coroutineScope = coroutineScope,
                onDismiss = menuState::dismiss,
            )
        }
    }
}
