/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.AlbumFilter
import moe.rukamori.archivetune.constants.AlbumFilterKey
import moe.rukamori.archivetune.constants.AlbumSortDescendingKey
import moe.rukamori.archivetune.constants.AlbumSortType
import moe.rukamori.archivetune.constants.AlbumSortTypeKey
import moe.rukamori.archivetune.constants.HideExplicitKey
import moe.rukamori.archivetune.constants.LibraryAlbumsGridKey
import moe.rukamori.archivetune.constants.YtmSyncKey
import moe.rukamori.archivetune.db.entities.Album
import moe.rukamori.archivetune.playback.queues.LocalAlbumRadio
import moe.rukamori.archivetune.ui.component.ExpressivePullToRefreshBox
import moe.rukamori.archivetune.ui.component.ItemThumbnail
import moe.rukamori.archivetune.ui.component.LocalMenuState
import moe.rukamori.archivetune.ui.menu.AlbumMenu
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.viewmodels.LibraryAlbumsViewModel

@Composable
fun LibraryAlbumsScreen(
    navController: NavController,
    header: @Composable () -> Unit,
    viewModel: LibraryAlbumsViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val coroutineScope = rememberCoroutineScope()
    val database = LocalDatabase.current

    var filter by rememberEnumPreference(AlbumFilterKey, AlbumFilter.LIKED)
    val (sortType, onSortTypeChange) = rememberEnumPreference(AlbumSortTypeKey, AlbumSortType.CREATE_DATE)
    val (sortDescending, onSortDescendingChange) = rememberPreference(AlbumSortDescendingKey, true)
    val (ytmSync) = rememberPreference(YtmSyncKey, true)
    val hideExplicit by rememberPreference(key = HideExplicitKey, defaultValue = false)
    val (isGrid, onGridChange) = rememberPreference(LibraryAlbumsGridKey, true)

    LaunchedEffect(Unit) {
        if (ytmSync) {
            withContext(Dispatchers.IO) {
                viewModel.sync()
            }
        }
    }

    val allAlbums by viewModel.allAlbums.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val albums =
        remember(allAlbums, hideExplicit) {
            allAlbums.filter { !hideExplicit || !it.album.explicit }.distinctBy { it.id }
        }

    val listState = rememberLazyListState()
    LibraryTitleFollowsListOnTv(listState)
    val columns = libraryGridColumns(LibraryGridCellMinSize)
    val playerInsets = LocalPlayerAwareWindowInsets.current

    val playAlbum: (Album) -> Unit = { album ->
        coroutineScope.launch {
            database.albumWithSongs(album.id).firstOrNull()?.let { playerConnection.playQueue(LocalAlbumRadio(it)) }
        }
    }
    val openAlbum: (Album) -> Unit = { album -> navController.navigate("album/${album.id}") }
    val showMenu: (Album) -> Unit = { album ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        menuState.show {
            AlbumMenu(originalAlbum = album, navController = navController, onDismiss = menuState::dismiss)
        }
    }

    ExpressivePullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.sync() },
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
            item(key = "albums_chips", contentType = "chips") { header() }
            item(key = "albums_filters", contentType = "filters") {
                LibraryFilterPills(
                    options =
                        listOf(
                            AlbumFilter.LIKED to stringResource(R.string.library_filter_liked),
                            AlbumFilter.DOWNLOADED_FULL to stringResource(R.string.library_filter_downloaded),
                            AlbumFilter.LIBRARY to stringResource(R.string.library_filter_all),
                        ),
                    selected = if (filter == AlbumFilter.DOWNLOADED) AlbumFilter.DOWNLOADED_FULL else filter,
                    onSelect = { filter = it },
                )
            }
            item(key = "albums_controls", contentType = "controls") {
                LibraryCaption(
                    text = pluralStringResource(R.plurals.n_album, albums.size, albums.size),
                    modifier = Modifier.padding(start = LibraryPageGutter, end = LibraryPageGutter, top = 10.dp),
                )
                LibraryControlRow(trailing = { LibraryViewToggle(isGrid, onGridChange) }) {
                    LibrarySortControls(
                        options =
                            listOf(
                                AlbumSortType.CREATE_DATE to stringResource(R.string.recently_added),
                                AlbumSortType.NAME to stringResource(R.string.sort_a_to_z),
                                AlbumSortType.ARTIST to stringResource(R.string.sort_artist),
                                AlbumSortType.YEAR to stringResource(R.string.year_sort),
                                AlbumSortType.SONG_COUNT to stringResource(R.string.tracks_count_label),
                                AlbumSortType.LENGTH to stringResource(R.string.duration_sort),
                                AlbumSortType.PLAY_TIME to stringResource(R.string.most_played_sort),
                            ),
                        selected = sortType,
                        onSelect = { type ->
                            onSortTypeChange(type)
                            onSortDescendingChange(type != AlbumSortType.NAME && type != AlbumSortType.ARTIST)
                        },
                        descending = sortDescending,
                        onDescendingChange = onSortDescendingChange,
                    )
                }
            }

            if (albums.isEmpty()) {
                item(key = "albums_empty") {
                    LibraryEmptyState(R.drawable.album, stringResource(R.string.library_empty_albums))
                }
            } else if (isGrid) {
                libraryGrid(items = albums, columns = columns, key = { it.id }) { album ->
                    LibraryGridCard(
                        title = album.album.title,
                        subtitle = album.subtitle(),
                        onClick = { openAlbum(album) },
                        onLongClick = { showMenu(album) },
                        onPlay = { playAlbum(album) },
                    ) { size ->
                        ItemThumbnail(
                            thumbnailUrl = album.album.thumbnailUrl,
                            isActive = false,
                            isPlaying = false,
                            shape = LibraryCardShape,
                            placeholderIconRes = R.drawable.album,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(size),
                        )
                    }
                }
            } else {
                items(items = albums, key = { it.id }, contentType = { "album" }) { album ->
                    LibraryCollectionRow(
                        title = album.album.title,
                        subtitle = album.subtitle(),
                        onClick = { openAlbum(album) },
                        onMenu = { showMenu(album) },
                        onPlay = { playAlbum(album) },
                    ) { size ->
                        ItemThumbnail(
                            thumbnailUrl = album.album.thumbnailUrl,
                            isActive = false,
                            isPlaying = false,
                            shape = RoundedCornerShape(12.dp),
                            placeholderIconRes = R.drawable.album,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(size),
                        )
                    }
                }
            }
        }
    }
}

private fun Album.subtitle(): String =
    listOfNotNull(
        artists.joinToString { it.name }.takeIf { it.isNotBlank() },
        album.year?.toString(),
    ).joinToString(" • ")
