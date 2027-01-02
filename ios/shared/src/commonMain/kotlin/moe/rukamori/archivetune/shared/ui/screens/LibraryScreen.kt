/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import moe.rukamori.archivetune.shared.ui.CreatePlaylistDialog
import androidx.compose.foundation.layout.fillMaxWidth
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.library.LibraryStore
import moe.rukamori.archivetune.shared.ui.songsOf
import moe.rukamori.archivetune.shared.library.toItem
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.shared.covers.albumCover
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.library.SavedPlaylist
import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.library.visiblePlaylists
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.plex.PlexIndex
import moe.rukamori.archivetune.shared.plex.PlexSync
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.LibrarySection
import moe.rukamori.archivetune.shared.ui.LocalSongMenu
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.currentSongIdState

private val noPlexIndex = MutableStateFlow(PlexIndex())

private const val SHELF_SIZE = 12
private const val LIKED_ROWS = 5

@Composable
fun LibraryScreen(
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val library = LocalLibrary.current
    val settings by LocalSettings.current.settings.collectAsState()
    val topLength = settings.topLength
    val shown: (LibraryCard) -> Boolean = { it.name !in settings.hiddenLibraryCards }
    val data by library.data.collectAsState()
    val downloaded by LocalDownloads.current.songs.collectAsState()
    val plexIndex by (PlexSync.shared?.index ?: noPlexIndex).collectAsState()
    val currentId = player.currentSongIdState()
    val songMenu = LocalSongMenu.current
    val scope = rememberCoroutineScope()
    var tagId by rememberSaveable { mutableStateOf<String?>(null) }
    val songCount = remember(data.likedSongs, downloaded) { (data.likedSongs + downloaded).distinctBy { it.id }.size }
    val playlistCount = remember(data) { visiblePlaylists(data, null, false).size }
    val playlists = remember(data, tagId) { visiblePlaylists(data, tagId, false).take(SHELF_SIZE) }
    val recent = remember(data.history) { data.history.distinctBy { it.id }.take(SHELF_SIZE) }
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        CreatePlaylistDialog(
            onCreated = { id ->
                creating = false
                navigator.push(Screen.Playlist(id))
            },
            onDismiss = { creating = false },
        )
    }
    val open: (LibrarySection) -> Unit = { navigator.push(Screen.LibraryList(it)) }
    val play: (List<SavedSong>, Int, String) -> Unit = { songs, index, title ->
        player.playQueue(songs.map { it.toSongItem() }, index, title = title)
    }
    val playPlaylist: (SavedPlaylist) -> Unit = { playlist -> scope.launch { player.playSavedPlaylist(playlist, library) } }

    LazyColumn(contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
        item(key = "title") {
            Row(Modifier.fillMaxWidth().padding(end = LibraryGutter - 4.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Bibliothèque",
                fontSize = 32.sp,
                lineHeight = 40.sp,
                letterSpacing = (-0.6).sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f).padding(start = LibraryGutter),
            )
            LibraryRoundButton(AppIcons.Search, "Chercher dans la bibliothèque") { open(LibrarySection.SONGS) }
            LibraryRoundButton(AppIcons.Add, "Créer une playlist") { creating = true }
            }
        }
        item(key = "chips") {
            LazyRow(contentPadding = PaddingValues(horizontal = LibraryGutter, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { LibraryChip(LibrarySection.PLAYLISTS.label, playlistCount) { open(LibrarySection.PLAYLISTS) } }
                item { LibraryChip(LibrarySection.SONGS.label, songCount) { open(LibrarySection.SONGS) } }
                item { LibraryChip(LibrarySection.ALBUMS.label, data.albums.size) { open(LibrarySection.ALBUMS) } }
                item { LibraryChip(LibrarySection.ARTISTS.label, data.artists.size) { open(LibrarySection.ARTISTS) } }
                item { LibraryChip(LibrarySection.YOUTUBE.label, null) { open(LibrarySection.YOUTUBE) } }
            }
        }
        if (shown(LibraryCard.LIKED)) {
            item(key = "favorites") {
                LibraryFavoritesCard(
                    count = data.likedSongs.size,
                    covers = data.likedSongs.take(8).map { albumCover(it.albumId, it.thumbnail) }.distinct().take(2),
                    onClick = { open(LibrarySection.LIKED) },
                    onPlay = { play(data.likedSongs, 0, "Favoris") },
                    onShuffle = { play(data.likedSongs.shuffled(), 0, "Favoris") },
                )
            }
        }
        item(key = "tiles") {
            LibraryTileGrid(
                listOfNotNull(
                    LibraryTile(LibrarySection.DOWNLOADS.label, songsText(downloaded.size), AppIcons.Offline, LibraryAccent.Green) { open(LibrarySection.DOWNLOADS) }.takeIf { shown(LibraryCard.OFFLINE) },
                    LibraryTile(LibrarySection.PLEX.label, songsText(plexIndex.tracks.size), AppIcons.Folder, LibraryAccent.Blue) { open(LibrarySection.PLEX) }.takeIf { shown(LibraryCard.PLEX) },
                    LibraryTile("Mon top $topLength", "Plus écoutés", AppIcons.TrendingUp, LibraryAccent.Orange) { open(LibrarySection.TOP) }.takeIf { shown(LibraryCard.TOP) },
                    LibraryTile(LibrarySection.HISTORY.label, songsText(data.history.size), AppIcons.History, LibraryAccent.Violet) { open(LibrarySection.HISTORY) },
                    LibraryTile("Intelligentes", "Playlists auto", AppIcons.AutoAwesome, LibraryAccent.Pink) { open(LibrarySection.SMART) },
                    LibraryTile(LibrarySection.STATS.label, "Tes écoutes", AppIcons.BarChart, LibraryAccent.Amber) { open(LibrarySection.STATS) },
                ),
            )
        }
        if (playlistCount > 0) {
            item(key = "playlists") {
                LibrarySectionHeader("Mes playlists") { open(LibrarySection.PLAYLISTS) }
                if (data.playlistTags.isNotEmpty()) {
                    LazyRow(contentPadding = PaddingValues(horizontal = LibraryGutter), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                        items(data.playlistTags, key = { it.id }) { tag ->
                            LibraryChip(tag.name, null, selected = tagId == tag.id) { tagId = if (tagId == tag.id) null else tag.id }
                        }
                    }
                }
                LibraryShelf {
                    items(playlists, key = { it.id }) { playlist ->
                        LibraryCard(
                            title = playlist.title,
                            item = playlist.toItem(),
                            subtitle = playlist.songCountText ?: playlist.author.orEmpty(),
                            cover = playlist.thumbnail,
                            size = LibraryCardSize,
                            onPlay = { playPlaylist(playlist) },
                        ) { navigator.push(Screen.Playlist(playlist.id)) }
                    }
                }
            }
        }
        if (recent.isNotEmpty()) {
            item(key = "recent") {
                LibrarySectionHeader("Joués récemment") { open(LibrarySection.HISTORY) }
                LibraryShelf {
                    items(recent, key = { it.id }) { song ->
                        LibraryCard(
                            title = song.title,
                            item = song.toSongItem(),
                            subtitle = song.artists.joinToString { it.name },
                            cover = albumCover(song.albumId, song.thumbnail),
                            size = LibrarySmallCardSize,
                            isActive = song.id == currentId,
                        ) { play(recent, recent.indexOf(song), "Joués récemment") }
                    }
                }
            }
        }
        if (data.albums.isNotEmpty()) {
            item(key = "albums") {
                LibrarySectionHeader(LibrarySection.ALBUMS.label) { open(LibrarySection.ALBUMS) }
                LibraryShelf {
                    items(data.albums.take(SHELF_SIZE), key = { it.browseId }) { album ->
                        LibraryCard(
                            title = album.title,
                            item = album.toItem(),
                            subtitle = album.artists.joinToString { it.name },
                            cover = albumCover(album.browseId, album.thumbnail),
                            size = LibraryCardSize,
                        ) { navigator.push(Screen.Album(album.browseId)) }
                    }
                }
            }
        }
        if (data.artists.isNotEmpty()) {
            item(key = "artists") {
                LibrarySectionHeader(LibrarySection.ARTISTS.label) { open(LibrarySection.ARTISTS) }
                LibraryShelf {
                    items(data.artists.take(SHELF_SIZE), key = { it.id }) { artist ->
                        LibraryArtistCard(artist.name, artist.thumbnail, item = artist.toItem()) { navigator.push(Screen.Artist(artist.id)) }
                    }
                }
            }
        }
        if (data.likedSongs.isNotEmpty()) {
            item(key = "liked-title") { LibrarySectionHeader("Aimés récemment") { open(LibrarySection.LIKED) } }
            items(data.likedSongs.take(LIKED_ROWS), key = { "liked-${it.id}" }) { song ->
                LibrarySongRow(
                    title = song.title,
                    subtitle = song.artists.joinToString { it.name },
                    cover = albumCover(song.albumId, song.thumbnail),
                    isActive = song.id == currentId,
                    onMenu = songMenu?.let { menu -> { menu(song.toSongItem()) } },
                ) { play(data.likedSongs, data.likedSongs.indexOf(song), "Favoris") }
            }
        }
    }
}

@Composable
private fun LibraryChip(
    label: String,
    count: Int?,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val content = if (selected) scheme.onPrimary else scheme.onBackground
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (selected) scheme.primary else libraryTileColor())
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = content, fontSize = 15.sp, letterSpacing = 0.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        if (count != null && count > 0) Text(groupedCount(count), color = content.copy(alpha = 0.6f), fontSize = 15.sp, letterSpacing = 0.sp, lineHeight = 22.sp, maxLines = 1)
    }
}

internal suspend fun PlayerController.playSavedPlaylist(
    playlist: SavedPlaylist,
    library: LibraryStore,
) {
    val songs = songsOf(playlist.toItem(), library)
    if (songs.isNotEmpty()) playQueue(songs, 0, title = playlist.title)
}
