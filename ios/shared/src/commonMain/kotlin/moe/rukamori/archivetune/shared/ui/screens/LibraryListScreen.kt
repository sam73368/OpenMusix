/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import moe.rukamori.archivetune.shared.covers.albumCover
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.download.DownloadState
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.library.visiblePlaylists
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.stats.LocalStats
import moe.rukamori.archivetune.shared.stats.StatsPeriod
import moe.rukamori.archivetune.shared.stats.StatsStore
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.LibrarySection
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.SongRow
import moe.rukamori.archivetune.shared.ui.Thumbnail
import moe.rukamori.archivetune.shared.ui.currentSongIdState
import kotlin.time.Clock

@Composable
fun LibraryListScreen(
    section: LibrarySection,
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
    platform: PlatformServices,
) {
    val library = LocalLibrary.current
    val data by library.data.collectAsState()
    var tagId by rememberSaveable { mutableStateOf<String?>(null) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var exportMessage by rememberSaveable { mutableStateOf<String?>(null) }
    val currentId = player.currentSongIdState()
    val stats by LocalStats.current.data.collectAsState()
    val topSongs = remember(stats) { StatsStore.summarize(stats, StatsPeriod.ALL, Clock.System.now().epochSeconds, TOP_COUNT).topSongs.map { it.song } }
    val downloads = LocalDownloads.current
    val downloadedSongs by downloads.songs.collectAsState()
    val downloadStates by downloads.states.collectAsState()

    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = section.label, onBack = navigator::back) }
        when (section) {
            LibrarySection.YOUTUBE -> item { YouTubeLibrary(navigator) }
            LibrarySection.PLEX -> item { PlexLibrary(navigator) }
            LibrarySection.STATS -> item { StatsContent(navigator, player) }
            LibrarySection.SMART -> smartPlaylistList(navigator)
            LibrarySection.TOP ->
                songSection(
                    songs = topSongs,
                    currentId = currentId,
                    title = section.label,
                    empty = "Tes chansons les plus écoutées apparaîtront ici.",
                    player = player,
                )
            LibrarySection.ARTISTS -> {
                if (data.artists.isEmpty()) item { EmptyText("Touche le cœur sur la page d'un artiste pour le suivre et le retrouver ici.") }
                items(data.artists, key = { "artist-${it.id}" }) { artist ->
                    CollectionRow(thumbnail = artist.thumbnail, title = artist.name, subtitle = "", shape = CircleShape, onClick = { navigator.push(Screen.Artist(artist.id)) })
                }
            }
            LibrarySection.LIKED -> {
                if (data.likedSongs.isNotEmpty()) {
                    item {
                        TextButton(
                            onClick = { exportCsv(platform, "Favoris", data.likedSongs.map { it.toSongItem() }) { exportMessage = it } },
                            modifier = Modifier.padding(horizontal = 8.dp),
                        ) { Text("Exporter en CSV") }
                    }
                }
                exportMessage?.let { text -> item { Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp)) } }
                songSection(
                    songs = data.likedSongs,
                    currentId = currentId,
                    title = "Favoris",
                    empty = "Touche le cœur dans le lecteur pour garder une chanson ici.",
                    player = player,
                )
            }
            LibrarySection.DOWNLOADS -> {
                val active = downloadStates.count { it.value !is DownloadState.Failed }
                val failed = downloadStates.count { it.value is DownloadState.Failed }
                if (active > 0 || failed > 0) {
                    item {
                        Text(
                            listOfNotNull(
                                "$active en cours".takeIf { active > 0 },
                                "$failed en échec (touche ⬇ dans le lecteur pour réessayer)".takeIf { failed > 0 },
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                }
                songSection(
                    songs = downloadedSongs,
                    currentId = currentId,
                    title = "Téléchargés",
                    empty = "Touche ⬇ dans le lecteur, ou « Télécharger » sur un album ou une playlist, pour écouter sans connexion.",
                    player = player,
                )
            }
            LibrarySection.HISTORY -> {
                if (data.history.isNotEmpty()) {
                    item {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
                            OutlinedButton(onClick = library::clearHistory) { Text("Effacer l'historique") }
                        }
                    }
                }
                songSection(
                    songs = data.history,
                    currentId = currentId,
                    title = "Historique",
                    empty = "Les chansons que tu écoutes apparaîtront ici.",
                    player = player,
                )
            }
            LibrarySection.ALBUMS -> {
                if (data.albums.isEmpty()) {
                    item { EmptyText("Ajoute un album depuis sa page pour le retrouver ici.") }
                }
                items(data.albums, key = { "album-${it.browseId}" }) { album ->
                    CollectionRow(
                        thumbnail = albumCover(album.browseId, album.thumbnail),
                        title = album.title,
                        subtitle = listOfNotNull(album.artists.joinToString { it.name }.takeIf { it.isNotBlank() }, album.year?.toString()).joinToString(" • "),
                        onClick = { navigator.push(Screen.Album(album.browseId)) },
                    )
                }
            }
            LibrarySection.PLAYLISTS -> {
                if (data.playlists.isEmpty()) {
                    item { EmptyText("Ajoute une playlist depuis sa page pour la retrouver ici.") }
                }
                if (data.playlistTags.isNotEmpty() || data.hiddenPlaylists.isNotEmpty()) {
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(data.playlistTags, key = { it.id }) { tag ->
                                FilterChip(
                                    selected = tagId == tag.id,
                                    onClick = { tagId = if (tagId == tag.id) null else tag.id },
                                    label = { Text(tag.name) },
                                    leadingIcon = { TagDot(tag.color) },
                                )
                            }
                            if (data.hiddenPlaylists.isNotEmpty()) {
                                item {
                                    FilterChip(selected = showHidden, onClick = { showHidden = !showHidden }, label = { Text("Masquées (${data.hiddenPlaylists.size})") })
                                }
                            }
                        }
                    }
                }
                items(visiblePlaylists(data, tagId, showHidden), key = { "playlist-${it.id}" }) { playlist ->
                    CollectionRow(
                        thumbnail = playlist.thumbnail,
                        title = playlist.title,
                        subtitle = listOfNotNull(playlist.author, playlist.songCountText).joinToString(" • "),
                        onClick = { navigator.push(Screen.Playlist(playlist.id)) },
                    )
                }
            }
        }
    }
}

internal const val TOP_COUNT = 50

internal fun androidx.compose.foundation.lazy.LazyListScope.songSection(
    songs: List<SavedSong>,
    currentId: String?,
    title: String,
    empty: String,
    player: PlayerController,
) {
    if (songs.isEmpty()) {
        item { EmptyText(empty) }
        return
    }
    item {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${songs.size} titres",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { player.playQueue(songs.map { it.toSongItem() }.shuffled(), 0, title = title) }) {
                Icon(AppIcons.Shuffle, contentDescription = "Aléatoire")
            }
            IconButton(onClick = { player.playQueue(songs.map { it.toSongItem() }, 0, title = title) }) {
                Icon(AppIcons.Play, contentDescription = "Lecture")
            }
        }
    }
    itemsIndexed(songs, key = { _, song -> "$title-${song.id}" }) { index, song ->
        SongRow(
            song = song.toSongItem(),
            isCurrent = currentId == song.id,
            onClick = { player.playQueue(songs.map { it.toSongItem() }, index, title = title) },
        )
    }
}

@Composable
private fun CollectionRow(
    thumbnail: String?,
    title: String,
    subtitle: String,
    shape: Shape = RoundedCornerShape(10.dp),
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(thumbnail, 56.dp, shape = shape)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun EmptyText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(32.dp),
    )
}
