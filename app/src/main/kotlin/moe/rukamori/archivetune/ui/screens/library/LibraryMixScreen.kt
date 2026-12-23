/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */
package moe.rukamori.archivetune.ui.screens.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalDownloadUtil
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.HideCachedCardKey
import moe.rukamori.archivetune.constants.HideLikedSongsCardKey
import moe.rukamori.archivetune.constants.HideLocalFilesCardKey
import moe.rukamori.archivetune.constants.HideOfflineCardKey
import moe.rukamori.archivetune.constants.HideTop50CardKey
import moe.rukamori.archivetune.constants.SongSortType
import moe.rukamori.archivetune.constants.TopSize
import moe.rukamori.archivetune.db.entities.Playlist
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.radio.isRadioMediaId
import moe.rukamori.archivetune.ui.component.CreatePlaylistDialog
import moe.rukamori.archivetune.ui.component.ExpressivePullToRefreshBox
import moe.rukamori.archivetune.ui.component.LocalMenuState
import moe.rukamori.archivetune.ui.menu.AlbumMenu
import moe.rukamori.archivetune.ui.menu.ArtistMenu
import moe.rukamori.archivetune.ui.menu.SongMenu
import moe.rukamori.archivetune.ui.screens.SMART_PLAYLISTS_ROUTE
import moe.rukamori.archivetune.ui.tv.LocalTvLayout
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.viewmodels.LibraryMixViewModel

private const val PlaylistShelfSize = 12
private const val RecentShelfSize = 20
private const val AlbumShelfSize = 15
private const val ArtistShelfSize = 20
private const val LikedPreviewSize = 5

internal fun Playlist.isShownInLibrary(): Boolean = !playlist.isHidden && !playlist.name.contains("episode", ignoreCase = true)

@Composable
fun LibraryMixScreen(
    navController: NavController,
    categoryChips: @Composable () -> Unit,
    tagFilter: (@Composable () -> Unit)?,
    selectedTagIds: Set<String>,
    onShowAlbums: () -> Unit,
    viewModel: LibraryMixViewModel,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val downloadUtil = LocalDownloadUtil.current
    val database = LocalDatabase.current
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val isTv = LocalTvLayout.current

    val likedSongsCount by remember(database) { database.likedSongsCount() }.collectAsStateWithLifecycle(initialValue = 0)
    val historyEventsCount by remember(database) { database.historyEventsCount() }.collectAsStateWithLifecycle(initialValue = 0)
    val localSongsCount by remember(database) { database.localSongsCount() }.collectAsStateWithLifecycle(initialValue = 0)
    val likedPreview by remember(database) { database.recentlyLikedSongs(LikedPreviewSize) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val playedSongs by remember(database) { database.recentSongs(RecentShelfSize) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val recentSongs = remember(playedSongs) { playedSongs.filterNot { it.id.isRadioMediaId() } }

    val downloads by downloadUtil.downloads.collectAsStateWithLifecycle()
    val downloadedSongsCount = remember(downloads) { downloads.values.count { it.state == Download.STATE_COMPLETED } }

    val (hideLikedSongsCard) = rememberPreference(HideLikedSongsCardKey, false)
    val (hideOfflineCard) = rememberPreference(HideOfflineCardKey, false)
    val (hideCachedCard) = rememberPreference(HideCachedCardKey, false)
    val (hideLocalFilesCard) = rememberPreference(HideLocalFilesCardKey, false)
    val (hideTop50Card) = rememberPreference(HideTop50CardKey, false)
    val (topSize) = rememberPreference(TopSize, "50")

    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val artists by viewModel.artists.collectAsStateWithLifecycle()
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()

    val taggedPlaylistIds by remember(database, selectedTagIds) { database.playlistIdsByTags(selectedTagIds.toList()) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val visiblePlaylists =
        remember(playlists, selectedTagIds, taggedPlaylistIds) {
            playlists
                .filter { it.isShownInLibrary() && (selectedTagIds.isEmpty() || it.id in taggedPlaylistIds) }
                .take(PlaylistShelfSize)
        }

    var showCreatePlaylistDialog by rememberSaveable { mutableStateOf(false) }
    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(onDismiss = { showCreatePlaylistDialog = false })
    }

    val likedQueueTitle = stringResource(R.string.liked_songs)
    val recentQueueTitle = stringResource(R.string.recently_played)

    val playLikedSongs: (String?, Boolean) -> Unit = { startSongId, shuffled ->
        coroutineScope.launch {
            val songs = database.likedSongs(SongSortType.CREATE_DATE, descending = true).first()
            if (songs.isNotEmpty()) {
                val ordered = if (shuffled) songs.shuffled() else songs
                playerConnection.playQueue(
                    ListQueue(
                        title = likedQueueTitle,
                        items = ordered.map { it.toMediaItem() },
                        startIndex = ordered.indexOfFirst { it.id == startSongId }.coerceAtLeast(0),
                    ),
                )
            }
        }
    }
    val playPlaylist: (Playlist) -> Unit = { playlist ->
        coroutineScope.launch {
            val songs = database.playlistSongs(playlist.id).first()
            if (songs.isNotEmpty()) {
                playerConnection.playQueue(
                    ListQueue(title = playlist.playlist.name, items = songs.map { it.song.toMediaItem() }),
                )
            }
        }
    }
    val openPlaylist: (Playlist) -> Unit = { playlist ->
        val entity = playlist.playlist
        val isRemoteOnly = !entity.isEditable && playlist.songCount == 0 && entity.remoteSongCount != 0 && entity.browseId != null
        navController.navigate(if (isRemoteOnly) "online_playlist/${entity.browseId}" else "local_playlist/${playlist.id}")
    }
    val showMenu: (@Composable () -> Unit) -> Unit = { menu ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        menuState.show { menu() }
    }
    val showSongMenu: (Song) -> Unit = { song ->
        showMenu { SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss) }
    }

    val bottomPadding =
        LocalPlayerAwareWindowInsets.current
            .only(WindowInsetsSides.Bottom)
            .asPaddingValues()
            .calculateBottomPadding() + 24.dp
    val topPadding =
        LocalPlayerAwareWindowInsets.current
            .asPaddingValues()
            .calculateTopPadding()

    val listState = rememberLazyListState()
    val libraryTitleReveal = LocalLibraryTitleReveal.current
    if (isTv) {
        LaunchedEffect(listState, libraryTitleReveal) {
            snapshotFlow { !listState.canScrollBackward }.collect { atTop -> libraryTitleReveal.value = atTop }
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

    ExpressivePullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.syncAllLibrary() },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
        ) {
            item(key = "library_chips", contentType = "chips") {
                categoryChips()
            }

            if (!hideLikedSongsCard) {
                item(key = "library_favorites", contentType = "favorites") {
                    LibraryFavoritesCard(
                        count = likedSongsCount,
                        artworkUrls = remember(likedPreview) { likedPreview.mapNotNull { it.song.thumbnailUrl }.distinct().take(2) },
                        showActions = !isTv && likedSongsCount > 0,
                        onClick = { navController.navigate("auto_playlist/liked") },
                        onPlay = { playLikedSongs(null, false) },
                        onShuffle = { playLikedSongs(null, true) },
                    )
                }
            }

            item(key = "library_tiles", contentType = "tiles") {
                val tiles =
                    buildList {
                        if (!hideOfflineCard) {
                            add(
                                LibraryTile(
                                    title = stringResource(R.string.offline_shortcut),
                                    subtitle = librarySongsText(downloadedSongsCount),
                                    iconRes = R.drawable.download,
                                    accent = LibraryAccent.Green,
                                    onClick = { navController.navigate("auto_playlist/downloaded") },
                                ),
                            )
                        }
                        if (!hideCachedCard) {
                            add(
                                LibraryTile(
                                    title = stringResource(R.string.cached),
                                    subtitle = stringResource(R.string.library_cached_hint),
                                    iconRes = R.drawable.bolt,
                                    accent = LibraryAccent.Amber,
                                    onClick = { navController.navigate("cache_playlist/cached") },
                                ),
                            )
                        }
                        if (!hideLocalFilesCard) {
                            add(
                                LibraryTile(
                                    title = stringResource(R.string.local_files),
                                    subtitle = librarySongsText(localSongsCount),
                                    iconRes = R.drawable.snippet_folder,
                                    accent = LibraryAccent.Blue,
                                    onClick = { navController.navigate("local_songs") },
                                ),
                            )
                        }
                        if (!hideTop50Card) {
                            add(
                                LibraryTile(
                                    title = "${stringResource(R.string.my_top)} $topSize",
                                    subtitle = stringResource(R.string.library_top_hint),
                                    iconRes = R.drawable.trending_up,
                                    accent = LibraryAccent.Orange,
                                    onClick = { navController.navigate("top_playlist/$topSize") },
                                ),
                            )
                        }
                        add(
                            LibraryTile(
                                title = stringResource(R.string.history),
                                subtitle = libraryPlaysText(historyEventsCount),
                                iconRes = R.drawable.history,
                                accent = LibraryAccent.Violet,
                                onClick = { navController.navigate("history") },
                            ),
                        )
                        add(
                            LibraryTile(
                                title = stringResource(R.string.library_smart_tile),
                                subtitle = stringResource(R.string.library_smart_tile_hint),
                                iconRes = R.drawable.auto_awesome,
                                accent = LibraryAccent.Pink,
                                onClick = { navController.navigate(SMART_PLAYLISTS_ROUTE) },
                            ),
                        )
                    }
                LibraryTileGrid(tiles)
            }

            item(key = "library_playlists", contentType = "shelf") {
                Column {
                    LibrarySectionHeader(
                        title = stringResource(R.string.library_my_playlists),
                        actionLabel = stringResource(R.string.see_all),
                        onAction = { navController.navigate("library_playlists") },
                    )
                    tagFilter?.invoke()
                    LibraryShelf {
                        items(visiblePlaylists, key = { it.id }, contentType = { "playlist" }) { playlist ->
                            LibraryPlaylistCard(
                                playlist = playlist,
                                onPlay = if (playlist.songCount > 0 && !isTv) ({ playPlaylist(playlist) }) else null,
                                onClick = { openPlaylist(playlist) },
                                onLongClick = { showMenu { triggerPlaylistMenu(playlist, coroutineScope, menuState) } },
                            )
                        }
                        if (visiblePlaylists.isEmpty() || isTv) {
                            item(key = "new_playlist", contentType = "new_playlist") {
                                LibraryNewPlaylistCard(onClick = { showCreatePlaylistDialog = true })
                            }
                        }
                    }
                }
            }

            if (recentSongs.isNotEmpty()) {
                item(key = "library_recent", contentType = "shelf") {
                    Column {
                        LibrarySectionHeader(
                            title = recentQueueTitle,
                            actionLabel = stringResource(R.string.see_all),
                            onAction = { navController.navigate("history") },
                        )
                        LibraryShelf {
                            items(recentSongs, key = { it.id }, contentType = { "song" }) { song ->
                                LibraryMediaCard(
                                    title = song.song.title,
                                    subtitle = song.artists.joinToString { it.name },
                                    artworkUrl = song.song.thumbnailUrl,
                                    size = LibrarySmallCardSize,
                                    isActive = song.id == mediaMetadata?.id,
                                    onClick = {
                                        playerConnection.playQueue(
                                            ListQueue(
                                                title = recentQueueTitle,
                                                items = recentSongs.map { it.toMediaItem() },
                                                startIndex = recentSongs.indexOf(song).coerceAtLeast(0),
                                            ),
                                        )
                                    },
                                    onLongClick = { showSongMenu(song) },
                                )
                            }
                        }
                    }
                }
            }

            if (albums.isNotEmpty()) {
                item(key = "library_albums", contentType = "shelf") {
                    Column {
                        LibrarySectionHeader(
                            title = stringResource(R.string.albums),
                            actionLabel = stringResource(R.string.see_all),
                            onAction = onShowAlbums,
                        )
                        LibraryShelf {
                            items(albums.take(AlbumShelfSize), key = { it.id }, contentType = { "album" }) { album ->
                                LibraryMediaCard(
                                    title = album.album.title,
                                    subtitle = album.artists.joinToString { it.name },
                                    artworkUrl = album.album.thumbnailUrl,
                                    size = LibraryCardSize,
                                    isActive = album.id == mediaMetadata?.album?.id,
                                    onClick = { navController.navigate("album/${album.id}") },
                                    onLongClick = {
                                        showMenu {
                                            AlbumMenu(
                                                originalAlbum = album,
                                                navController = navController,
                                                onDismiss = menuState::dismiss,
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (artists.isNotEmpty()) {
                item(key = "library_artists", contentType = "shelf") {
                    Column {
                        LibrarySectionHeader(
                            title = stringResource(R.string.artists),
                            actionLabel = stringResource(R.string.see_all),
                            onAction = { navController.navigate("library_artists") },
                        )
                        LibraryShelf {
                            items(artists.take(ArtistShelfSize), key = { it.id }, contentType = { "artist" }) { artist ->
                                LibraryArtistCard(
                                    name = artist.artist.name,
                                    artworkUrl = artist.artist.thumbnailUrl,
                                    onClick = { navController.navigate("artist/${artist.id}") },
                                    onLongClick = {
                                        showMenu {
                                            ArtistMenu(
                                                originalArtist = artist,
                                                coroutineScope = coroutineScope,
                                                onDismiss = menuState::dismiss,
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (likedPreview.isNotEmpty()) {
                item(key = "library_liked_header", contentType = "header") {
                    LibrarySectionHeader(
                        title = stringResource(R.string.recently_liked),
                        actionLabel = stringResource(R.string.see_all),
                        onAction = { navController.navigate("auto_playlist/liked") },
                    )
                }
                items(likedPreview, key = { "liked_${it.id}" }, contentType = { "liked_song" }) { song ->
                    LibrarySongRow(
                        title = song.song.title,
                        subtitle = song.artists.joinToString { it.name },
                        artworkUrl = song.song.thumbnailUrl,
                        isActive = song.id == mediaMetadata?.id,
                        onClick = { playLikedSongs(song.id, false) },
                        onMenu = { showSongMenu(song) },
                        showMenuButton = !isTv,
                        modifier = Modifier.padding(horizontal = LibraryPageGutter - LibraryRowInset),
                    )
                }
            }
        }
    }
}
