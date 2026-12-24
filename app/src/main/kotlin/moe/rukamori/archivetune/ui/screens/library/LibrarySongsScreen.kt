/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.HideExplicitKey
import moe.rukamori.archivetune.constants.SongFilter
import moe.rukamori.archivetune.constants.SongFilterKey
import moe.rukamori.archivetune.constants.SongSortDescendingKey
import moe.rukamori.archivetune.constants.SongSortType
import moe.rukamori.archivetune.constants.SongSortTypeKey
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.ui.component.DraggableScrollbar
import moe.rukamori.archivetune.ui.component.ExpressivePullToRefreshBox
import moe.rukamori.archivetune.ui.component.LocalMenuState
import moe.rukamori.archivetune.ui.component.SongListItem
import moe.rukamori.archivetune.ui.menu.SongMenu
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.viewmodels.LibrarySongsViewModel

private const val HeaderItemCount = 3

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibrarySongsScreen(
    navController: NavController,
    header: @Composable () -> Unit,
    viewModel: LibrarySongsViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()

    val (sortType, onSortTypeChange) = rememberEnumPreference(SongSortTypeKey, SongSortType.CREATE_DATE)
    val (sortDescending, onSortDescendingChange) = rememberPreference(SongSortDescendingKey, true)
    val hideExplicit by rememberPreference(key = HideExplicitKey, defaultValue = false)
    var filter by rememberEnumPreference(SongFilterKey, SongFilter.LIKED)

    val allSongs by viewModel.allSongs.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val songs =
        remember(allSongs, hideExplicit) {
            allSongs.filter { !hideExplicit || !it.song.explicit }.distinctBy { it.id }
        }
    val totalDuration = remember(songs) { songs.sumOf { it.song.duration.coerceAtLeast(0) } }

    val listState = rememberLazyListState()
    LibraryTitleFollowsListOnTv(listState)

    val queueTitle = stringResource(R.string.queue_all_songs)
    val playSongs: (List<Song>, Int) -> Unit = { queue, startIndex ->
        if (queue.isNotEmpty()) {
            playerConnection.playQueue(
                ListQueue(title = queueTitle, items = queue.map { it.toMediaItem() }, startIndex = startIndex),
            )
        }
    }
    val playerInsets = LocalPlayerAwareWindowInsets.current

    ExpressivePullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.refresh(filter) },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    top = playerInsets.asPaddingValues().calculateTopPadding(),
                    bottom = playerInsets.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding() + 24.dp,
                ),
        ) {
            item(key = "songs_chips", contentType = "chips") { header() }
            item(key = "songs_filters", contentType = "filters") {
                LibraryFilterPills(
                    options =
                        listOf(
                            SongFilter.LIKED to stringResource(R.string.library_filter_liked),
                            SongFilter.DOWNLOADED to stringResource(R.string.library_filter_downloaded),
                            SongFilter.LIBRARY to stringResource(R.string.library_filter_all),
                        ),
                    selected = filter,
                    onSelect = { filter = it },
                )
            }
            item(key = "songs_controls", contentType = "controls") {
                LibraryCaption(
                    text = librarySongsSummary(songs.size, totalDuration),
                    modifier = Modifier.padding(start = LibraryPageGutter, end = LibraryPageGutter, top = 10.dp),
                )
                LibraryControlRow(
                    trailing = {
                        if (songs.isNotEmpty()) {
                            LibraryPlayControls(
                                onPlay = { playSongs(songs, 0) },
                                onShuffle = { playSongs(songs.shuffled(), 0) },
                            )
                        }
                    },
                ) {
                    LibrarySortControls(
                        options =
                            listOf(
                                SongSortType.CREATE_DATE to stringResource(R.string.recently_added),
                                SongSortType.NAME to stringResource(R.string.sort_a_to_z),
                                SongSortType.ARTIST to stringResource(R.string.sort_artist),
                                SongSortType.PLAY_TIME to stringResource(R.string.most_played_sort),
                            ),
                        selected = sortType,
                        onSelect = { type ->
                            onSortTypeChange(type)
                            onSortDescendingChange(type == SongSortType.CREATE_DATE || type == SongSortType.PLAY_TIME)
                        },
                        descending = sortDescending,
                        onDescendingChange = onSortDescendingChange,
                    )
                }
            }

            if (songs.isEmpty()) {
                item(key = "songs_empty") {
                    LibraryEmptyState(R.drawable.music_note, stringResource(R.string.library_empty_songs))
                }
            }

            itemsIndexed(
                items = songs,
                key = { _, song -> song.id },
                contentType = { _, _ -> "song" },
            ) { index, song ->
                val showMenu = {
                    menuState.show {
                        SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss)
                    }
                }
                SongListItem(
                    song = song,
                    isActive = song.id == mediaMetadata?.id,
                    isPlaying = isPlaying,
                    showSongIconPlaceholder = true,
                    trailingContent = { LibrarySongTrailing(song.song.duration, showMenu) },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {
                                    if (song.id == mediaMetadata?.id) {
                                        playerConnection.player.togglePlayPause()
                                    } else {
                                        playSongs(songs, index)
                                    }
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showMenu()
                                },
                            ).padding(horizontal = LibraryListRowInset),
                )
            }
        }

        DraggableScrollbar(
            scrollState = listState,
            headerItems = HeaderItemCount,
            modifier = Modifier.align(Alignment.CenterEnd).padding(playerInsets.asPaddingValues()),
        )
    }
}
