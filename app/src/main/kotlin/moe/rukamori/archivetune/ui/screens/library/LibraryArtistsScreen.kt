/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens.library

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.ArtistFilter
import moe.rukamori.archivetune.constants.ArtistFilterKey
import moe.rukamori.archivetune.constants.ArtistSongSortType
import moe.rukamori.archivetune.constants.ArtistSortDescendingKey
import moe.rukamori.archivetune.constants.ArtistSortType
import moe.rukamori.archivetune.constants.ArtistSortTypeKey
import moe.rukamori.archivetune.constants.LibraryArtistsGridKey
import moe.rukamori.archivetune.db.entities.Artist
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.ui.component.ItemThumbnail
import moe.rukamori.archivetune.ui.component.LocalMenuState
import moe.rukamori.archivetune.ui.menu.ArtistMenu
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.viewmodels.LibraryArtistsViewModel

@Composable
fun LibraryArtistsScreen(
    navController: NavController,
    viewModel: LibraryArtistsViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val playerConnection = LocalPlayerConnection.current
    val database = LocalDatabase.current

    val (sortType, onSortTypeChange) = rememberEnumPreference(ArtistSortTypeKey, ArtistSortType.CREATE_DATE)
    val (sortDescending, onSortDescendingChange) = rememberPreference(ArtistSortDescendingKey, true)
    var filter by rememberEnumPreference(ArtistFilterKey, ArtistFilter.LIKED)
    val (isGrid, onGridChange) = rememberPreference(LibraryArtistsGridKey, true)

    val artists by viewModel.allArtists.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val columns = libraryGridColumns(LibraryArtistCellMinSize)

    val playArtist: (Artist) -> Unit = { artist ->
        coroutineScope.launch {
            val songs = database.artistSongs(artist.id, ArtistSongSortType.CREATE_DATE, true).first()
            if (songs.isNotEmpty()) {
                playerConnection?.playQueue(ListQueue(title = artist.artist.name, items = songs.map { it.toMediaItem() }))
            }
        }
    }
    val openArtist: (Artist) -> Unit = { artist -> navController.navigate("artist/${artist.id}") }
    val showMenu: (Artist) -> Unit = { artist ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        menuState.show {
            ArtistMenu(originalArtist = artist, coroutineScope = coroutineScope, onDismiss = menuState::dismiss)
        }
    }

    LibrarySubpage(
        navController = navController,
        listState = listState,
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.sync() },
    ) { padding ->
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = padding) {
            item(key = "artists_heading", contentType = "heading") {
                LibraryPageHeading(
                    title = stringResource(R.string.artists),
                    subtitle = pluralStringResource(R.plurals.n_artist, artists.size, artists.size),
                )
            }
            item(key = "artists_filters", contentType = "filters") {
                LibraryFilterPills(
                    options =
                        listOf(
                            ArtistFilter.LIKED to stringResource(R.string.library_filter_followed),
                            ArtistFilter.LIBRARY to stringResource(R.string.library_filter_all),
                        ),
                    selected = filter,
                    onSelect = { filter = it },
                )
            }
            item(key = "artists_controls", contentType = "controls") {
                LibraryControlRow(trailing = { LibraryViewToggle(isGrid, onGridChange) }) {
                    LibrarySortControls(
                        options =
                            listOf(
                                ArtistSortType.CREATE_DATE to stringResource(R.string.recently_added),
                                ArtistSortType.NAME to stringResource(R.string.sort_a_to_z),
                                ArtistSortType.SONG_COUNT to stringResource(R.string.tracks_count_label),
                                ArtistSortType.PLAY_TIME to stringResource(R.string.most_played_sort),
                            ),
                        selected = sortType,
                        onSelect = { type ->
                            onSortTypeChange(type)
                            onSortDescendingChange(type != ArtistSortType.NAME)
                        },
                        descending = sortDescending,
                        onDescendingChange = onSortDescendingChange,
                    )
                }
            }

            if (artists.isEmpty()) {
                item(key = "artists_empty") {
                    LibraryEmptyState(R.drawable.person, stringResource(R.string.library_empty_artists))
                }
            } else if (isGrid) {
                libraryGrid(items = artists, columns = columns, key = { it.id }) { artist ->
                    LibraryGridCard(
                        title = artist.artist.name,
                        subtitle = librarySongsText(artist.songCount),
                        onClick = { openArtist(artist) },
                        onLongClick = { showMenu(artist) },
                        centered = true,
                    ) { size -> ArtistPicture(artist, size) }
                }
            } else {
                items(items = artists, key = { it.id }, contentType = { "artist" }) { artist ->
                    LibraryCollectionRow(
                        title = artist.artist.name,
                        subtitle = librarySongsText(artist.songCount),
                        onClick = { openArtist(artist) },
                        onMenu = { showMenu(artist) },
                        onPlay = { playArtist(artist) },
                    ) { size -> ArtistPicture(artist, size) }
                }
            }
        }
    }
}

@Composable
private fun ArtistPicture(
    artist: Artist,
    size: Dp,
) {
    ItemThumbnail(
        thumbnailUrl = artist.thumbnailUrl,
        isActive = false,
        isPlaying = false,
        shape = CircleShape,
        placeholderIconRes = R.drawable.person,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(size),
    )
}
