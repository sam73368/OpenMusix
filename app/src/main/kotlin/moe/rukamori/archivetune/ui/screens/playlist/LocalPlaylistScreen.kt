/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.playlist

import moe.rukamori.archivetune.ui.tv.tvSkipFocus
import moe.rukamori.archivetune.ui.tv.tvBackButtonFocus
import android.annotation.SuppressLint
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastSumBy
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalDownloadUtil
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.LocalStableSystemBarsTopPadding
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.AppBarHeight
import moe.rukamori.archivetune.constants.LiquidGlassEnabledKey
import moe.rukamori.archivetune.constants.PlaylistEditLockKey
import moe.rukamori.archivetune.constants.PlaylistSongSortType
import moe.rukamori.archivetune.constants.SwipeToSongKey
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.db.entities.PlaylistSong
import moe.rukamori.archivetune.extensions.move
import moe.rukamori.archivetune.extensions.moveByKey
import moe.rukamori.archivetune.ui.component.KeepDraggedRowComposed
import moe.rukamori.archivetune.ui.component.ReorderDragTracker
import moe.rukamori.archivetune.ui.component.trackReorderPointer
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.ui.component.AssignTagsDialog
import moe.rukamori.archivetune.ui.component.DefaultDialog
import moe.rukamori.archivetune.ui.component.DraggableScrollbar
import moe.rukamori.archivetune.ui.component.EditPlaylistDialog
import moe.rukamori.archivetune.ui.component.EmptyPlaceholder
import moe.rukamori.archivetune.ui.component.ExpressivePullToRefreshBox
import moe.rukamori.archivetune.ui.component.IconButton
import moe.rukamori.archivetune.ui.component.AppleMusicPlaylistHero
import moe.rukamori.archivetune.ui.component.LiquidGlassActionPill
import moe.rukamori.archivetune.ui.component.GlassPillTitleText
import moe.rukamori.archivetune.ui.component.LocalMenuState
import moe.rukamori.archivetune.ui.component.MediaDetailAction
import moe.rukamori.archivetune.ui.component.glassSource
import moe.rukamori.archivetune.ui.component.liquidGlassContentColor
import moe.rukamori.archivetune.ui.component.SongListItem
import moe.rukamori.archivetune.ui.component.SortHeader
import moe.rukamori.archivetune.ui.component.rememberLayerBackdropSettled
import moe.rukamori.archivetune.ui.component.rememberThrottledBackdrop
import moe.rukamori.archivetune.ui.component.ObserveOpenSearchRequest
import moe.rukamori.archivetune.ui.menu.PlaylistMenu
import moe.rukamori.archivetune.ui.menu.SelectionSongMenu
import moe.rukamori.archivetune.ui.menu.SongMenu
import moe.rukamori.archivetune.ui.menu.removeSongFromRemotePlaylist
import dev.chrisbanes.haze.hazeSource
import moe.rukamori.archivetune.ui.screens.playlist.PlaylistSuggestionsSection
import moe.rukamori.archivetune.ui.screens.ScreenHeaderHaze
import moe.rukamori.archivetune.ui.screens.TELEGRAM_BOTS_ROUTE
import moe.rukamori.archivetune.ui.screens.rememberScreenHeaderHaze
import moe.rukamori.archivetune.ui.utils.HeaderDownloadItem
import moe.rukamori.archivetune.ui.utils.HeaderDownloadProgressIndicator
import moe.rukamori.archivetune.ui.utils.HeaderDownloadState
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.ui.utils.headerDownloadState
import moe.rukamori.archivetune.ui.utils.sendAddMissingDownloads
import moe.rukamori.archivetune.ui.utils.sendRemoveDownloads
import moe.rukamori.archivetune.ui.utils.sendPauseRunningDownloads
import moe.rukamori.archivetune.ui.utils.sendResumePausedDownloads
import moe.rukamori.archivetune.ui.utils.navigateHome
import moe.rukamori.archivetune.utils.makeTimeString
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.viewmodels.LocalPlaylistViewModel
import moe.rukamori.archivetune.viewmodels.PlaylistCoverEvent
import moe.rukamori.archivetune.viewmodels.PlaylistCoverState
import moe.rukamori.archivetune.ui.player.LocalPlayerLyricsFullScreen
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.time.LocalDateTime
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

@SuppressLint("RememberReturnType")
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LocalPlaylistScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: LocalPlaylistViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val database = LocalDatabase.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()

    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val songs by viewModel.playlistSongs.collectAsStateWithLifecycle()

    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val coverState by viewModel.coverState.collectAsStateWithLifecycle()
    val mutableSongs = remember { mutableStateListOf<PlaylistSong>() }
    val playlistLength =
        remember(songs) {
            songs.fastSumBy { it.song.song.duration }
        }
    val sortType by viewModel.sortType.collectAsStateWithLifecycle()
    val sortDescending by viewModel.sortDescending.collectAsStateWithLifecycle()
    val onSortTypeChange: (PlaylistSongSortType) -> Unit = { viewModel.updateSortPreference(it, sortDescending) }
    val onSortDescendingChange: (Boolean) -> Unit = { viewModel.updateSortPreference(sortType, it) }
    var locked by rememberPreference(PlaylistEditLockKey, defaultValue = true)
    val swipeToSongEnabled by rememberPreference(SwipeToSongKey, defaultValue = true)

    val liquidGlassEnabled by rememberPreference(LiquidGlassEnabledKey, defaultValue = true)
    val liquidGlassHeaderActive =
        liquidGlassEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val lyricsFullScreen = LocalPlayerLyricsFullScreen.current

    val screenSettled = rememberLayerBackdropSettled()

    val glassHeaderActive = liquidGlassHeaderActive && !lyricsFullScreen && screenSettled
    var showAssignTagsDialog by remember { mutableStateOf(false) }

    if (showAssignTagsDialog && playlist != null) {
        AssignTagsDialog(
            playlistId = playlist!!.id,
            onDismiss = { showAssignTagsDialog = false },
        )
    }

    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel, snackbarHostState) {
        viewModel.coverEvents.collect { event ->
            when (event) {
                is PlaylistCoverEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(context.getString(event.messageRes))
                }
            }
        }
    }

    val systemBarsTopPadding = LocalStableSystemBarsTopPadding.current

    var isSearching by rememberSaveable { mutableStateOf(false) }

    ObserveOpenSearchRequest(navController) { isSearching = true }

    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }

    val filteredSongs =
        remember(songs, query) {
            if (query.text.isEmpty()) {
                songs
            } else {
                songs.filter { song ->
                    song.song.song.title
                        .contains(query.text, ignoreCase = true) ||
                        song.song.artists.fastAny { it.name.contains(query.text, ignoreCase = true) }
                }
            }
        }

    val focusRequester = remember { FocusRequester() }

    var savedScrollIndex by remember { mutableIntStateOf(0) }
    var savedScrollOffset by remember { mutableIntStateOf(0) }
    var wasSearching by remember { mutableStateOf(false) }
    LaunchedEffect(isSearching) {
        if (isSearching) {
            focusRequester.requestFocus()
        }
    }

    var selection by remember { mutableStateOf(false) }
    var selectedSongMapIds by remember { mutableStateOf(emptySet<Int>()) }
    val visibleSongMapIds =
        remember(filteredSongs) {
            filteredSongs.map { it.map.id }.toSet()
        }
    val selectedPlaylistSongs =
        remember(filteredSongs, selectedSongMapIds) {
            filteredSongs.filter { it.map.id in selectedSongMapIds }
        }

    LaunchedEffect(selection, visibleSongMapIds) {
        if (selection) {
            val visibleSelectedSongMapIds = selectedSongMapIds.intersect(visibleSongMapIds)
            if (visibleSelectedSongMapIds.size != selectedSongMapIds.size) {
                selectedSongMapIds = visibleSelectedSongMapIds
            }
        } else if (selectedSongMapIds.isNotEmpty()) {
            selectedSongMapIds = emptySet()
        }
    }

    if (isSearching) {
        BackHandler {
            isSearching = false
            query = TextFieldValue()
        }
    } else if (selection) {
        BackHandler {
            selection = false
        }
    } else if (navController.previousBackStackEntry == null) {
        BackHandler {
            try {
                if (!navController.popBackStack()) {
                    navController.navigate("library") {
                        launchSingleTop = true
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    val downloadUtil = LocalDownloadUtil.current
    var downloads by remember { mutableStateOf<Map<String, Download>>(emptyMap()) }
    var downloadState by remember { mutableStateOf<HeaderDownloadState>(HeaderDownloadState.None) }
    val editable: Boolean = playlist?.playlist?.isEditable == true
    val isReorderingEnabled =
        editable &&
            sortType == PlaylistSongSortType.CUSTOM &&
            !locked &&
            !selection &&
            !isSearching
    val isSwipeToDeleteEnabled =
        editable &&
            !locked &&
            !selection &&
            !swipeToSongEnabled &&
            !isReorderingEnabled

    LaunchedEffect(songs) {
        val songIds = songs.map { it.song.id }
        downloadUtil.downloads.collect { currentDownloads ->
            downloads = currentDownloads
            downloadState = headerDownloadState(songIds, currentDownloads)
        }
    }

    val pickCoverLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let(viewModel::updateCover)
        }

    var showEditDialog by remember { mutableStateOf(false) }

    if (showEditDialog) {
        playlist?.let { playlistData ->
            EditPlaylistDialog(
                initialName = playlistData.playlist.name,
                onDismiss = { showEditDialog = false },
                onSave = { name ->
                    database.query {
                        update(
                            playlistData.playlist.copy(
                                name = name,
                                lastUpdateTime = LocalDateTime.now(),
                            ),
                        )
                    }
                    viewModel.viewModelScope.launch(Dispatchers.IO) {
                        playlistData.playlist.browseId?.let { YouTube.renamePlaylist(it, name) }
                    }
                },
            )
        }
    }

    var showRemoveDownloadDialog by remember { mutableStateOf(false) }

    if (showRemoveDownloadDialog) {
        DefaultDialog(
            onDismiss = { showRemoveDownloadDialog = false },
            content = {
                Text(
                    text =
                        stringResource(
                            R.string.remove_download_playlist_confirm,
                            playlist?.playlist!!.name,
                        ),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
            },
            buttons = {
                TextButton(
                    onClick = { showRemoveDownloadDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }

                TextButton(
                    onClick = {
                        showRemoveDownloadDialog = false
                        if (!editable) {
                            database.transaction {
                                playlist?.id?.let { clearPlaylist(it) }
                            }
                        }
                        sendRemoveDownloads(
                            context = context,
                            songIds = songs.map { it.song.id },
                        )
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            },
        )
    }

    var showReorderDialog by remember { mutableStateOf(false) }
    if (showReorderDialog) {
        val isSynced = playlist?.playlist?.browseId != null
        DefaultDialog(
            onDismiss = { showReorderDialog = false },
            content = {
                Text(
                    text = stringResource(R.string.reorder_enable_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(if (isSynced) R.string.reorder_synced_message else R.string.reorder_convert_message),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
            },
            buttons = {
                TextButton(
                    onClick = { showReorderDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }
                TextButton(
                    onClick = {
                        showReorderDialog = false
                        viewModel.adoptDisplayedOrderAsCustom(keepDisplayedOrder = !isSynced)
                        locked = false
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(
                        text =
                            stringResource(
                                if (isSynced) R.string.reorder_switch_order else R.string.reorder_use_current_order,
                            ),
                    )
                }
            },
        )
    }

    var showDeletePlaylistDialog by remember { mutableStateOf(false) }
    if (showDeletePlaylistDialog) {
        DefaultDialog(
            onDismiss = { showDeletePlaylistDialog = false },
            content = {
                Text(
                    text =
                        stringResource(
                            R.string.delete_playlist_confirm,
                            playlist?.playlist!!.name,
                        ),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
            },
            buttons = {
                TextButton(
                    onClick = { showDeletePlaylistDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }
                TextButton(
                    onClick = {
                        showDeletePlaylistDialog = false
                        database.query {
                            playlist?.let { delete(it.playlist) }
                        }
                        viewModel.viewModelScope.launch(Dispatchers.IO) {
                            playlist?.playlist?.browseId?.let { YouTube.deletePlaylist(it) }
                        }
                        navController.popBackStack()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            },
        )
    }

    val headerItems by remember {
        derivedStateOf {
            val current = playlist
            val hasContent =
                current != null &&
                    (current.songCount > 0 || current.playlist.remoteSongCount != 0)
            if (hasContent && !isSearching) 2 else 0
        }
    }
    val lazyListState = rememberLazyListState()
    var draggedMapId by remember { mutableStateOf<Int?>(null) }
    val reorderTracker = remember { ReorderDragTracker() }
    var pendingReorders by remember { mutableIntStateOf(0) }
    var syncedSongs by remember { mutableStateOf<List<PlaylistSong>?>(null) }
    val reorderRequests = remember { Channel<PlaylistReorderRequest>(Channel.UNLIMITED) }
    val remoteReorders = remember { Channel<PlaylistRemoteMove>(Channel.UNLIMITED) }
    val reorderableState =
        rememberReorderableLazyListState(
            lazyListState = lazyListState,
            scrollThresholdPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
        ) onMove@{ from, to ->
            reorderTracker.onMoved(from.key, to.key, from.index, to.index)
            val moved = mutableSongs.moveByKey(from.key, to.key) { it.map.id } ?: return@onMove
            draggedMapId = moved.map.id
            haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        }

    LaunchedEffect(songs, reorderableState.isAnyItemDragging, pendingReorders) {
        if (reorderableState.isAnyItemDragging || pendingReorders > 0 || syncedSongs === songs) return@LaunchedEffect
        syncedSongs = songs
        Snapshot.withMutableSnapshot {
            mutableSongs.clear()
            mutableSongs.addAll(songs)
        }
    }

    LaunchedEffect(isSearching) {
        if (isSearching) {
            wasSearching = true
            savedScrollIndex = lazyListState.firstVisibleItemIndex
            savedScrollOffset = lazyListState.firstVisibleItemScrollOffset
        } else if (wasSearching) {
            wasSearching = false
            withFrameNanos {}
            lazyListState.scrollToItem(savedScrollIndex, savedScrollOffset)
        }
    }

    val requestReorder: (Int) -> Unit = { mapId ->
        pendingReorders += 1
        reorderRequests.trySend(PlaylistReorderRequest(mapId, mutableSongs.map { it.map.id }))
    }

    val moveByOne: (Int, Int) -> Unit = { mapId, offset ->
        val index = mutableSongs.indexOfFirst { it.map.id == mapId }
        val target = index + offset
        if (index != -1 && target in mutableSongs.indices) {
            mutableSongs.move(index, target)
            requestReorder(mapId)
        }
    }

    LaunchedEffect(reorderRequests) {
        for (request in reorderRequests) {
            val before = viewModel.playlistSongs.value
            val result =
                runCatching {
                    withContext(NonCancellable + Dispatchers.IO) {
                        applyPlaylistReorder(database, viewModel.playlistId, request)
                    }
                }
            if (result.isFailure) syncedSongs = null
            val remoteMove = result.getOrNull()
            if (remoteMove != null) {
                withTimeoutOrNull(PLAYLIST_REORDER_SETTLE_TIMEOUT_MS) {
                    viewModel.playlistSongs.first { it !== before }
                }
                val browseId =
                    viewModel.playlist.value
                        ?.playlist
                        ?.browseId
                if (browseId != null && remoteMove.movedSetVideoId != null) {
                    remoteReorders.trySend(remoteMove.copy(browseId = browseId))
                }
            }
            pendingReorders = (pendingReorders - 1).coerceAtLeast(0)
        }
    }

    LaunchedEffect(remoteReorders) {
        for (remoteMove in remoteReorders) {
            val browseId = remoteMove.browseId ?: continue
            val movedSetVideoId = remoteMove.movedSetVideoId ?: continue
            val failed =
                withContext(Dispatchers.IO) {
                    runCatching {
                        YouTube
                            .moveSongPlaylist(
                                browseId,
                                movedSetVideoId,
                                remoteMove.successorSetVideoId,
                            ).getOrThrow()
                    }.isFailure
                }
            if (failed) {
                snackbarHostState.showSnackbar(
                    message = context.getString(R.string.error_unknown),
                    withDismissAction = true,
                )
            }
        }
    }

    LaunchedEffect(reorderableState.isAnyItemDragging) {
        if (!reorderableState.isAnyItemDragging) {
            reorderTracker.onDragStopped(lazyListState)
            val droppedKey = reorderTracker.draggedKey
            val edgeTarget =
                if (isReorderingEnabled) {
                    reorderTracker.dropEdgeTarget(
                        lazyListState = lazyListState,
                        firstKey = mutableSongs.firstOrNull()?.map?.id,
                        lastKey = mutableSongs.lastOrNull()?.map?.id,
                    )
                } else {
                    null
                }
            reorderTracker.reset()
            if (droppedKey != null && edgeTarget != null) {
                mutableSongs.moveByKey(droppedKey, edgeTarget) { it.map.id }?.let { draggedMapId = it.map.id }
            }
            draggedMapId?.let { mapId ->
                draggedMapId = null
                requestReorder(mapId)
            }
        }
    }

    val showTopBarTitle by remember {
        derivedStateOf {
            lazyListState.firstVisibleItemIndex > 0
        }
    }

    val surfaceColor = MaterialTheme.colorScheme.surface

    val transparentAppBar by remember {
        derivedStateOf {
            !selection && !showTopBarTitle && !isSearching
        }
    }

    val artworkBackdrop = rememberThrottledBackdrop(surfaceColor)

    val headerHaze = rememberScreenHeaderHaze()
    ExpressivePullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = viewModel::refresh,
        modifier =
            Modifier
                .fillMaxSize()
                .background(surfaceColor),
    ) {
        LazyColumn(
            state = lazyListState,
            modifier =
                Modifier
                    .fillMaxSize()
                    .trackReorderPointer(reorderTracker)
                    .then(
                        if (liquidGlassHeaderActive) {
                            Modifier.glassSource(artworkBackdrop)
                        } else {
                            Modifier
                        },
                    )
                    .hazeSource(headerHaze),
            contentPadding =
                PaddingValues(

                    top = if (isSearching) systemBarsTopPadding + 64.dp else 0.dp,
                    bottom =
                        LocalPlayerAwareWindowInsets.current
                            .union(WindowInsets.ime)
                            .asPaddingValues()
                            .calculateBottomPadding(),
                ),
        ) {
            playlist?.let { playlist ->
                if (playlist.songCount == 0 && playlist.playlist.remoteSongCount == 0) {
                    item {
                        EmptyPlaceholder(
                            icon = R.drawable.music_note,
                            text = stringResource(R.string.playlist_is_empty),
                        )
                    }
                } else {
                    item(key = "header") {
                        if (!isSearching) {
                            val songCount =
                                if (
                                    playlist.songCount == 0 &&
                                    playlist.playlist.remoteSongCount != null
                                ) {
                                    playlist.playlist.remoteSongCount
                                } else {
                                    playlist.songCount
                                }
                            val metadata =
                                listOfNotNull(
                                    pluralStringResource(
                                        R.plurals.n_song,
                                        songCount,
                                        songCount,
                                    ),
                                    playlistLength
                                        .takeIf { it > 0 }
                                        ?.let { makeTimeString(it * 1000L) },
                                ).joinToString(MediaDetailMetadataSeparator)

                            AppleMusicPlaylistHero(
                                sectionLabel = stringResource(R.string.playlist),
                                title = playlist.playlist.name,
                                subtitle = metadata,
                                accent = MaterialTheme.colorScheme.primary,
                                onPlay =
                                    if (songs.isEmpty()) {
                                        null
                                    } else {
                                        {
                                            playerConnection.playQueue(
                                                ListQueue(
                                                    title = playlist.playlist.name,
                                                    items = songs.map { it.song.toMediaItem() },
                                                ),
                                            )
                                        }
                                    },
                                onShuffle =
                                    if (songs.isEmpty()) {
                                        null
                                    } else {
                                        {
                                            playerConnection.playQueue(
                                                ListQueue(
                                                    title = playlist.playlist.name,
                                                    items =
                                                        songs
                                                            .shuffled()
                                                            .map { it.song.toMediaItem() },
                                                ),
                                            )
                                        }
                                    },
                                additionalActions =
                                    if (songs.isNotEmpty()) {
                                        {
                                            val isCompleted =
                                                downloadState == HeaderDownloadState.Completed
                                            MediaDetailAction(
                                                contentDescription =
                                                    if (isCompleted) {
                                                        R.string.remove_download
                                                    } else {
                                                        R.string.download
                                                    },
                                                contentColor = Color.White,
                                                onClick = {
                                                    val headerState = downloadState
                                                    when (headerState) {
                                                        HeaderDownloadState.Completed -> {
                                                            showRemoveDownloadDialog = true
                                                        }
                                                        is HeaderDownloadState.Partial -> {
                                                            if (headerState.paused) {
                                                                sendResumePausedDownloads(
                                                                    context = context,
                                                                    songIds = songs.map { it.song.id },
                                                                    downloads = downloads,
                                                                )
                                                            } else {
                                                                sendPauseRunningDownloads(
                                                                    context = context,
                                                                    songIds = songs.map { it.song.id },
                                                                    downloads = downloads,
                                                                )
                                                            }
                                                        }
                                                        HeaderDownloadState.None -> {
                                                            sendAddMissingDownloads(
                                                                context = context,
                                                                songs =
                                                                    songs.map {
                                                                        HeaderDownloadItem(
                                                                            id = it.song.id,
                                                                            title = it.song.song.title,
                                                                        )
                                                                    },
                                                                downloads = downloads,
                                                                downloadUtil = downloadUtil,
                                                            )
                                                        }
                                                    }
                                                },
                                            ) {
                                                when (val state = downloadState) {
                                                    HeaderDownloadState.Completed -> {
                                                        Icon(
                                                            painter = painterResource(R.drawable.offline),
                                                            contentDescription = null,
                                                            modifier = Modifier.size(22.dp),
                                                        )
                                                    }
                                                    is HeaderDownloadState.Partial -> {
                                                        HeaderDownloadProgressIndicator(
                                                            progress = state.progress,
                                                            paused = state.paused,
                                                            icon = R.drawable.download,
                                                        )
                                                    }
                                                    HeaderDownloadState.None -> {
                                                        Icon(
                                                            painter = painterResource(R.drawable.download),
                                                            contentDescription = null,
                                                            modifier = Modifier.size(22.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            top = systemBarsTopPadding + AppBarHeight + 8.dp,
                                        ),
                            )
                        }
                    }

                    item(key = "sort_header") {
                        if (!isSearching) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 16.dp),
                            ) {
                                SortHeader(
                                    sortType = sortType,
                                    sortDescending = sortDescending,
                                    onSortTypeChange = onSortTypeChange,
                                    onSortDescendingChange = onSortDescendingChange,
                                    sortTypeText = { sortType ->
                                        when (sortType) {
                                            PlaylistSongSortType.CUSTOM -> R.string.sort_by_custom
                                            PlaylistSongSortType.CREATE_DATE -> R.string.sort_by_create_date
                                            PlaylistSongSortType.NAME -> R.string.sort_by_name
                                            PlaylistSongSortType.ARTIST -> R.string.sort_by_artist
                                            PlaylistSongSortType.PLAY_TIME -> R.string.sort_by_play_time
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                if (editable && sortType == PlaylistSongSortType.CUSTOM) {
                                    IconButton(
                                        onClick = { locked = !locked },
                                        onLongClick = {},
                                        modifier = Modifier.padding(horizontal = 6.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(if (locked) R.drawable.lock else R.drawable.lock_open),
                                            contentDescription = null,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (!selection) {
                itemsIndexed(
                    items = if (isSearching) filteredSongs else mutableSongs,
                    key = { _, song -> song.map.id },
                ) { index, song ->
                    ReorderableItem(
                        state = reorderableState,
                        key = song.map.id,
                        modifier =
                            Modifier.graphicsLayer {
                                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                            },
                    ) {
                        KeepDraggedRowComposed(it, song.map.id)
                        val currentItem by rememberUpdatedState(song)

                        fun deleteFromPlaylist() {
                            val map = currentItem.map
                            val browseId = playlist?.playlist?.browseId
                            coroutineScope.launch(Dispatchers.IO) {
                                if (browseId != null) {
                                    val remoteResult = removeSongFromRemotePlaylist(browseId, map)
                                    if (remoteResult.isFailure) {
                                        withContext(Dispatchers.Main) {
                                            snackbarHostState.showSnackbar(
                                                message = context.getString(R.string.error_unknown),
                                                withDismissAction = true,
                                            )
                                        }
                                        return@launch
                                    }
                                }
                                database.withTransaction {
                                    move(map.playlistId, map.position, Int.MAX_VALUE)
                                    delete(map.copy(position = Int.MAX_VALUE))
                                }
                            }
                        }

                        val dismissBoxState =
                            rememberSwipeToDismissBoxState(
                                positionalThreshold = { totalDistance -> totalDistance },
                                confirmValueChange = { targetValue ->
                                    targetValue == SwipeToDismissBoxValue.Settled || !lazyListState.isScrollInProgress
                                },
                            )
                        var processedDismiss by remember { mutableStateOf(false) }
                        LaunchedEffect(dismissBoxState.currentValue) {
                            val dv = dismissBoxState.currentValue
                            if (!processedDismiss && (
                                    dv == SwipeToDismissBoxValue.StartToEnd ||
                                        dv == SwipeToDismissBoxValue.EndToStart
                                )
                            ) {
                                processedDismiss = true
                                deleteFromPlaylist()
                            }
                            if (dv == SwipeToDismissBoxValue.Settled) {
                                processedDismiss = false
                            }
                        }

                        val content: @Composable () -> Unit = {
                            SongListItem(
                                song = song.song,
                                isActive = song.song.id == mediaMetadata?.id,
                                isPlaying = isPlaying,
                                showInLibraryIcon = true,
                                trailingContent = {
                                    IconButton(
                                        onClick = {
                                            menuState.show {
                                                SongMenu(
                                                    originalSong = song.song,
                                                    playlistSong = song,
                                                    playlistBrowseId = playlist?.playlist?.browseId,
                                                    navController = navController,
                                                    onDismiss = menuState::dismiss,
                                                )
                                            }
                                        },
                                        onLongClick = {},
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.more_vert),
                                            contentDescription = null,
                                        )
                                    }

                                    if (isReorderingEnabled && moe.rukamori.archivetune.utils.TvPerformance.isTelevision) {
                                        IconButton(
                                            onClick = { moveByOne(song.map.id, -1) },
                                            onLongClick = {},
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.arrow_upward),
                                                contentDescription = stringResource(R.string.reorder_move_up),
                                            )
                                        }
                                        IconButton(
                                            onClick = { moveByOne(song.map.id, 1) },
                                            onLongClick = {},
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.arrow_downward),
                                                contentDescription = stringResource(R.string.reorder_move_down),
                                            )
                                        }
                                    } else if (isReorderingEnabled) {
                                        IconButton(
                                            onClick = { },
                                            onLongClick = {},
                                            modifier =
                                                Modifier
                                                    .draggableHandle(
                                                        onDragStarted = {
                                                            reorderTracker.onDragStarted(song.map.id)
                                                            haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                                        },
                                                        onDragStopped = {
                                                            haptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                                        },
                                                    ).graphicsLayer { alpha = 0.99f },
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.drag_handle),
                                                contentDescription = stringResource(R.string.reorder_enable_title),
                                            )
                                        }
                                    } else if (editable && !selection && !isSearching) {
                                        IconButton(
                                            onClick = {
                                                if (sortType != PlaylistSongSortType.CUSTOM) {
                                                    showReorderDialog = true
                                                } else {
                                                    locked = false
                                                }
                                            },
                                            onLongClick = {},
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.drag_handle),
                                                contentDescription = stringResource(R.string.reorder_enable_title),
                                                modifier = Modifier.graphicsLayer { alpha = 0.45f },
                                            )
                                        }
                                    }
                                },
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            onClick = {
                                                if (song.song.id == mediaMetadata?.id) {
                                                    playerConnection.player.togglePlayPause()
                                                } else {
                                                    playerConnection.playQueue(
                                                        ListQueue(
                                                            title = playlist!!.playlist.name,
                                                            items = songs.map { it.song.toMediaItem() },
                                                            startIndex = songs.indexOfFirst { it.map.id == song.map.id },
                                                        ),
                                                    )
                                                }
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                if (!selection) {
                                                    selection = true
                                                }
                                                selectedSongMapIds = setOf(song.map.id)
                                            },
                                        ),
                            )
                        }

                        if (isSwipeToDeleteEnabled) {
                            SwipeToDismissBox(
                                state = dismissBoxState,
                                backgroundContent = {},
                            ) {
                                content()
                            }
                        } else {
                            content()
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = filteredSongs,
                    key = { _, song -> song.map.id },
                ) { index, song ->
                    ReorderableItem(
                        state = reorderableState,
                        key = song.map.id,
                        modifier =
                            Modifier.graphicsLayer {
                                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                            },
                    ) {
                        val content: @Composable () -> Unit = {
                            SongListItem(
                                song = song.song,
                                isActive = song.song.id == mediaMetadata?.id,
                                isPlaying = isPlaying,
                                showInLibraryIcon = true,
                                trailingContent = {
                                    IconButton(
                                        onClick = {
                                            menuState.show {
                                                SongMenu(
                                                    originalSong = song.song,
                                                    playlistBrowseId = playlist?.playlist?.browseId,
                                                    navController = navController,
                                                    onDismiss = menuState::dismiss,
                                                )
                                            }
                                        },
                                        onLongClick = {},
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.more_vert),
                                            contentDescription = null,
                                        )
                                    }
                                },
                                isSelected = song.map.id in selectedSongMapIds,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            onClick = {
                                                if (!selection) {
                                                    if (song.song.id == mediaMetadata?.id) {
                                                        playerConnection.player.togglePlayPause()
                                                    } else {
                                                        playerConnection.playQueue(
                                                            ListQueue(
                                                                title = playlist!!.playlist.name,
                                                                items = songs.map { it.song.toMediaItem() },
                                                                startIndex = songs.indexOfFirst { it.map.id == song.map.id },
                                                            ),
                                                        )
                                                    }
                                                } else {
                                                    selectedSongMapIds =
                                                        if (song.map.id in selectedSongMapIds) {
                                                            selectedSongMapIds - song.map.id
                                                        } else {
                                                            selectedSongMapIds + song.map.id
                                                        }
                                                }
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                if (!selection) {
                                                    selection = true
                                                }
                                                selectedSongMapIds = setOf(song.map.id)
                                            },
                                        ),
                            )
                        }

                        content()
                    }
                }
            }

            val isTelegramPlaylist = playlist?.playlist?.id?.startsWith("LPtg") == true
            val isPlexPlaylist = playlist?.playlist?.id?.let { moe.rukamori.archivetune.plex.isPlexPlaylistId(it) } == true
            if (!selection && !isSearching && !isTelegramPlaylist && !isPlexPlaylist) {
                item {
                    PlaylistSuggestionsSection(
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            }
        }

        DraggableScrollbar(
            modifier =
                Modifier
                    .padding(
                        LocalPlayerAwareWindowInsets.current
                            .union(WindowInsets.ime)
                            .asPaddingValues(),
                    ).align(Alignment.CenterEnd),
            scrollState = lazyListState,
            headerItems = headerItems,
        )

        ScreenHeaderHaze(
            hazeState = headerHaze,
            systemBarsTopPadding = systemBarsTopPadding,
            scrolled = lazyListState.canScrollBackward,
        )

        val currentPlaylist = playlist
        if (glassHeaderActive && !isSearching && currentPlaylist != null) {
            LiquidGlassActionPill(
                backdrop = artworkBackdrop,
                interactive = true,
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 12.dp, top = systemBarsTopPadding + 12.dp),
            ) {
                IconButton(
                    onClick = {
                        if (selection) {
                            selection = false
                            selectedSongMapIds = emptySet()
                        } else {
                            navController.navigateUp()
                        }
                    },
                    onLongClick = {
                        if (!selection) {
                            navController.backToMain()
                        }
                    },
                    modifier = Modifier.size(48.dp).tvBackButtonFocus(),
                ) {
                    Icon(
                        painter =
                            painterResource(
                                if (selection) R.drawable.close else R.drawable.arrow_back,
                            ),
                        contentDescription = stringResource(R.string.library),
                        tint = liquidGlassContentColor(),
                    )
                }
                GlassPillTitleText(
                    text =
                        if (selection) {
                            val count = selectedPlaylistSongs.size
                            pluralStringResource(R.plurals.n_song, count, count)
                        } else {
                            playlist?.playlist?.name ?: stringResource(R.string.playlists)
                        },
                )
            }
            if (selection) {
                val selectedCount = selectedPlaylistSongs.size
                val allSelected = selectedCount == filteredSongs.size && filteredSongs.isNotEmpty()
                LiquidGlassActionPill(
                    backdrop = artworkBackdrop,
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = 12.dp, top = systemBarsTopPadding + 12.dp),
                ) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.material3.IconButton(
                            onClick = {
                                if (allSelected) {
                                    selectedSongMapIds = emptySet()
                                } else {
                                    selectedSongMapIds = visibleSongMapIds
                                }
                            },
                        ) {
                            Icon(
                                painter =
                                    painterResource(
                                        if (allSelected) R.drawable.deselect else R.drawable.select_all,
                                    ),
                                contentDescription = null,
                                tint = liquidGlassContentColor(),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.material3.IconButton(onClick = {
                            menuState.show {
                                SelectionSongMenu(
                                    songSelection =
                                        selectedPlaylistSongs.map { it.song },
                                    songPosition =
                                        selectedPlaylistSongs.map { it.map },
                                    onDismiss = menuState::dismiss,
                                    clearAction = {
                                        selection = false
                                        selectedSongMapIds = emptySet()
                                    },
                                )
                            }
                        }) {
                            Icon(
                                painter = painterResource(R.drawable.more_vert),
                                contentDescription = null,
                                tint = liquidGlassContentColor(),
                            )
                        }
                    }
                }
            } else {
            LiquidGlassActionPill(
                backdrop = artworkBackdrop,
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 12.dp, top = systemBarsTopPadding + 12.dp),
            ) {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.material3.IconButton(modifier = Modifier.tvSkipFocus(), onClick = { navController.navigateHome() }) {
                        Icon(
                            painter = painterResource(R.drawable.home_outlined),
                            contentDescription = stringResource(R.string.home),
                            tint = liquidGlassContentColor(),
                        )
                    }
                }

                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.material3.IconButton(onClick = { isSearching = true }) {
                        Icon(
                            painter = painterResource(R.drawable.search),
                            contentDescription = null,
                            tint = liquidGlassContentColor(),
                        )
                    }
                }

                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.material3.IconButton(onClick = {
                        menuState.show {
                            PlaylistMenu(
                                playlist = currentPlaylist,
                                coroutineScope = coroutineScope,
                                onDismiss = menuState::dismiss,
                                onChangeCover =
                                    if (
                                        currentPlaylist.playlist.isEditable == true &&
                                        coverState !is PlaylistCoverState.Loading
                                    ) {
                                        {
                                            menuState.dismiss()
                                            pickCoverLauncher.launch(arrayOf("image/*"))
                                        }
                                    } else {
                                        null
                                    },
                                onRemoveCover =
                                    if (
                                        currentPlaylist.playlist.hasCustomCover &&
                                        coverState !is PlaylistCoverState.Loading
                                    ) {
                                        {
                                            menuState.dismiss()
                                            viewModel.removeCover()
                                        }
                                    } else {
                                        null
                                    },
                                onAddSongs = {
                                    navController.navigate(TELEGRAM_BOTS_ROUTE)
                                },
                            )
                        }
                    }) {
                        Icon(
                            painter = painterResource(R.drawable.more_horiz),
                            contentDescription = null,
                            tint = liquidGlassContentColor(),
                        )
                    }
                }
            }
            }
        }

        if (!liquidGlassHeaderActive || isSearching) {
        val topAppBarColors =
            if (transparentAppBar) {
                TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                    navigationIconContentColor = Color.White,
                    titleContentColor = Color.White,
                    actionIconContentColor = Color.White,
                )
            } else {
                TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = Color.Transparent,
                )
            }

        TopAppBar(
            colors = topAppBarColors,
            windowInsets =
                WindowInsets(top = systemBarsTopPadding)
                    .union(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal)),
            title = {
                if (selection) {
                    val count = selectedPlaylistSongs.size
                    Text(
                        text = pluralStringResource(R.plurals.n_song, count, count),
                        style = MaterialTheme.typography.titleLarge,
                    )
                } else if (isSearching) {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.search),
                                style = MaterialTheme.typography.titleLarge,
                            )
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleLarge,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        colors =
                            TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent,
                            ),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                    )
                } else if (showTopBarTitle) {
                    Text(playlist?.playlist?.name.orEmpty())
                }
            },
            navigationIcon = {
                if (isSearching || selection || showTopBarTitle || !liquidGlassHeaderActive) {
                    IconButton(
                        modifier = Modifier.tvBackButtonFocus(),
                        onClick = {
                            if (isSearching) {
                                isSearching = false
                                query = TextFieldValue()
                            } else if (selection) {
                                selection = false
                            } else {
                                navController.navigateUp()
                            }
                        },
                        onLongClick = {
                            if (!isSearching) {
                                navController.backToMain()
                            }
                        },
                    ) {
                        Icon(
                            painter =
                                painterResource(
                                    if (selection || isSearching) R.drawable.close else R.drawable.arrow_back,
                                ),
                            contentDescription = null,
                        )
                    }
                }
            },
            actions = {
                if (selection) {
                    val count = selectedPlaylistSongs.size
                    IconButton(
                        onClick = {
                            if (count == filteredSongs.size) {
                                selectedSongMapIds = emptySet()
                            } else {
                                selectedSongMapIds = visibleSongMapIds
                            }
                        },
                        onLongClick = {},
                    ) {
                        Icon(
                            painter =
                                painterResource(
                                    if (count == filteredSongs.size) R.drawable.deselect else R.drawable.select_all,
                                ),
                            contentDescription = null,
                        )
                    }

                    IconButton(
                        onClick = {
                            menuState.show {
                                SelectionSongMenu(
                                    songSelection =
                                        selectedPlaylistSongs.map { it.song },
                                    songPosition =
                                        selectedPlaylistSongs.map { it.map },
                                    onDismiss = menuState::dismiss,
                                    clearAction = {
                                        selection = false
                                        selectedSongMapIds = emptySet()
                                    },
                                )
                            }
                        },
                        onLongClick = {},
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.more_vert),
                            contentDescription = null,
                        )
                    }
                } else if (!isSearching) {
                    if (showTopBarTitle || !liquidGlassHeaderActive) {
                        IconButton(
                            modifier = Modifier.tvSkipFocus(),
                            onClick = { navController.navigateHome() },
                            onLongClick = {},
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.home_outlined),
                                contentDescription = stringResource(R.string.home),
                            )
                        }
                        IconButton(
                            onClick = { isSearching = true },
                            onLongClick = {},
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.search),
                                contentDescription = null,
                            )
                        }
                        playlist?.let { currentPlaylist ->
                            IconButton(
                                onClick = {
                                    menuState.show {
                                        PlaylistMenu(
                                            playlist = currentPlaylist,
                                            coroutineScope = coroutineScope,
                                            onDismiss = menuState::dismiss,
                                            onChangeCover =
                                                if (
                                                    currentPlaylist.playlist.isEditable == true &&
                                                    coverState !is PlaylistCoverState.Loading
                                                ) {
                                                    {
                                                        menuState.dismiss()
                                                        pickCoverLauncher.launch(arrayOf("image/*"))
                                                    }
                                                } else {
                                                    null
                                                },
                                            onRemoveCover =
                                                if (
                                                    currentPlaylist.playlist.hasCustomCover &&
                                                    coverState !is PlaylistCoverState.Loading
                                                ) {
                                                    {
                                                        menuState.dismiss()
                                                        viewModel.removeCover()
                                                    }
                                                } else {
                                                    null
                                                },
                                            onAddSongs = {
                                                navController.navigate(TELEGRAM_BOTS_ROUTE)
                                            },
                                        )
                                    }
                                },
                                onLongClick = {},
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.more_horiz),
                                    contentDescription = stringResource(R.string.more_options),
                                )
                            }
                        }
                    }
                }
            },
        )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier =
                Modifier
                    .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime))
                    .align(Alignment.BottomCenter),
        )
    }
}

private const val MediaDetailMetadataSeparator = "  •  "

private const val PLAYLIST_REORDER_SETTLE_TIMEOUT_MS = 2_000L

private data class PlaylistReorderRequest(
    val mapId: Int,
    val visibleOrder: List<Int>,
)

private data class PlaylistRemoteMove(
    val browseId: String?,
    val movedSetVideoId: String?,
    val successorSetVideoId: String?,
)

private suspend fun applyPlaylistReorder(
    database: MusicDatabase,
    playlistId: String,
    request: PlaylistReorderRequest,
): PlaylistRemoteMove? {
    val fullPlaylist = database.playlistSongs(playlistId).first()
    val moved = fullPlaylist.firstOrNull { it.map.id == request.mapId } ?: return null
    val visibleIndex = request.visibleOrder.indexOf(request.mapId)
    if (visibleIndex == -1) return null
    val positionById = fullPlaylist.associate { it.map.id to it.map.position }
    val fromPosition = moved.map.position
    val predecessorPosition = request.visibleOrder.getOrNull(visibleIndex - 1)?.let(positionById::get)
    val successorPosition = request.visibleOrder.getOrNull(visibleIndex + 1)?.let(positionById::get)
    val toPosition =
        when {
            predecessorPosition != null && predecessorPosition > fromPosition -> predecessorPosition
            successorPosition != null && successorPosition < fromPosition -> successorPosition
            else -> return null
        }
    val targetIndex = fullPlaylist.indexOfFirst { it.map.position == toPosition }
    val successorSetVideoId =
        if (targetIndex < 0) {
            null
        } else {
            fullPlaylist.getOrNull(if (fromPosition > toPosition) targetIndex else targetIndex + 1)?.map?.setVideoId
        }
    database.withTransaction {
        move(playlistId, fromPosition, toPosition)
    }
    return PlaylistRemoteMove(
        browseId = null,
        movedSetVideoId = moved.map.setVideoId,
        successorSetVideoId = successorSetVideoId,
    )
}
