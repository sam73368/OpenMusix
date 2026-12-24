/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.spotify.SpotifyLibraryViewModel
import moe.rukamori.archivetune.ui.component.LocalMenuState
import moe.rukamori.archivetune.ui.component.ObserveOpenSearchRequest
import moe.rukamori.archivetune.ui.component.SpotifyLibraryPlaylistListItem
import moe.rukamori.archivetune.ui.component.SpotifyLikedSongsListItem
import moe.rukamori.archivetune.ui.menu.SpotifyPlaylistMenu

@Composable
fun LibrarySpotifyPlaylistsScreen(
    navController: NavController,
    viewModel: SpotifyLibraryViewModel = hiltViewModel(),
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val menuState = LocalMenuState.current
    val coroutineScope = rememberCoroutineScope()

    var sort by rememberSaveable { mutableStateOf(SpotifySort.RECENT) }
    var sortDescending by remember { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(false) }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSearchField by rememberSaveable { mutableStateOf(false) }

    ObserveOpenSearchRequest(navController) { showSearchField = true }

    val hiddenPlaylistIds by viewModel.hiddenPlaylistIds.collectAsStateWithLifecycle()
    val visiblePlaylists =
        remember(playlists, sort, sortDescending, showHidden, hiddenPlaylistIds.size, searchQuery) {
            val hiddenSnapshot = hiddenPlaylistIds
            val query = searchQuery.trim()
            playlists
                .filter { playlist -> showHidden || playlist.id !in hiddenSnapshot }
                .filter { playlist -> query.isBlank() || playlist.name.contains(query, ignoreCase = true) }
                .let { source ->
                    when {
                        sort == SpotifySort.NAME -> if (sortDescending) source.sortedByDescending { it.name.lowercase() } else source.sortedBy { it.name.lowercase() }
                        sort == SpotifySort.TRACKS -> if (sortDescending) source.sortedByDescending { it.tracks?.total ?: 0 } else source.sortedBy { it.tracks?.total ?: 0 }
                        else -> source
                    }
                }
        }
    val listState = rememberLazyListState()
    val searchField: @Composable () -> Unit = {
        Row(
            modifier =
                Modifier
                    .padding(horizontal = LibraryPageGutter, vertical = 6.dp)
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(libraryTileColor())
                    .heightIn(min = 46.dp)
                    .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.search),
                contentDescription = null,
                tint = librarySecondaryTextColor(),
                modifier = Modifier.size(18.dp),
            )
            BasicTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onBackground),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    searchQuery = ""
                    showSearchField = false
                },
            ) {
                Icon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = stringResource(R.string.close),
                    tint = librarySecondaryTextColor(),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }

    LibrarySubpage(
        navController = navController,
        listState = listState,
        isRefreshing = isRefreshing,
        onRefresh = viewModel::refreshPlaylists,
        actions = {
            LibraryBarAction(R.drawable.search, stringResource(R.string.search)) { showSearchField = !showSearchField }
            LibraryBarAction(R.drawable.sync, stringResource(R.string.refresh)) { if (!isRefreshing) viewModel.refreshPlaylists() }
        },
    ) { padding ->
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = padding) {
            item(key = "spotify_heading", contentType = "heading") {
                LibraryPageHeading(
                    title = stringResource(R.string.spotify),
                    subtitle = pluralStringResource(R.plurals.n_playlist, playlists.size, playlists.size),
                )
            }
            if (showSearchField) {
                item(key = "spotify_search", contentType = "search") { searchField() }
            }
            item(key = "spotify_controls", contentType = "controls") {
                LibraryControlRow {
                    LibrarySortControls(
                        options =
                            listOf(
                                SpotifySort.RECENT to stringResource(R.string.recently_added),
                                SpotifySort.NAME to stringResource(R.string.sort_a_to_z),
                                SpotifySort.TRACKS to stringResource(R.string.tracks_count_label),
                            ),
                        selected = sort,
                        onSelect = { selected ->
                            sort = selected
                            sortDescending = selected == SpotifySort.TRACKS
                        },
                        descending = sortDescending.takeIf { sort != SpotifySort.RECENT },
                        onDescendingChange = { sortDescending = it },
                    ) { dismiss ->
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
            item(key = "spotify_liked_songs", contentType = "spotify_liked_songs") {
                SpotifyLikedSongsListItem(navController = navController)
            }
            if (playlists.isEmpty()) {
                item(key = "spotify_empty", contentType = "empty") {
                    LibraryEmptyState(R.drawable.queue_music, stringResource(R.string.spotify_no_sources))
                }
            }
            items(
                items = visiblePlaylists,
                key = { playlist -> playlist.id },
                contentType = { "spotify_playlist" },
            ) { playlist ->
                SpotifyLibraryPlaylistListItem(
                    playlist = playlist,
                    navController = navController,
                    onMenuClick = {
                        menuState.show {
                            SpotifyPlaylistMenu(
                                playlist = playlist,
                                coroutineScope = coroutineScope,
                                onDismiss = menuState::dismiss,
                                onHide = { viewModel.toggleHiddenPlaylist(playlist.id) },
                            )
                        }
                    },
                )
            }
        }
    }
}

private enum class SpotifySort { RECENT, NAME, TRACKS }
