/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.shared.covers.albumCover
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.library.SavedPlaylist
import moe.rukamori.archivetune.shared.library.visiblePlaylists
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.plex.PlexIndex
import moe.rukamori.archivetune.shared.plex.PlexSync
import moe.rukamori.archivetune.shared.stats.LocalStats
import moe.rukamori.archivetune.shared.stats.StatsPeriod
import moe.rukamori.archivetune.shared.stats.StatsStore
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.LibrarySection
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.Thumbnail
import moe.rukamori.archivetune.shared.ui.resizedThumbnail
import kotlin.time.Clock

private val noPlexIndex = MutableStateFlow(PlexIndex())

private class LibraryCategory(
    val section: LibrarySection,
    val icon: ImageVector,
    val count: Int? = null,
)

@Composable
fun LibraryScreen(
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val data by LocalLibrary.current.data.collectAsState()
    val downloaded by LocalDownloads.current.songs.collectAsState()
    val plexIndex by (PlexSync.shared?.index ?: noPlexIndex).collectAsState()
    val stats by LocalStats.current.data.collectAsState()
    val topCount = remember(stats) { StatsStore.summarize(stats, StatsPeriod.ALL, Clock.System.now().epochSeconds, TOP_COUNT).topSongs.size }
    val playlists = remember(data) { visiblePlaylists(data, null, false) }
    val scope = rememberCoroutineScope()
    val categories =
        listOf(
            LibraryCategory(LibrarySection.PLAYLISTS, AppIcons.PlaylistPlay, playlists.size),
            LibraryCategory(LibrarySection.ARTISTS, AppIcons.Person, data.artists.size),
            LibraryCategory(LibrarySection.ALBUMS, AppIcons.Album, data.albums.size),
            LibraryCategory(LibrarySection.LIKED, AppIcons.FavoriteBorder, data.likedSongs.size),
            LibraryCategory(LibrarySection.DOWNLOADS, AppIcons.Offline, downloaded.size),
            LibraryCategory(LibrarySection.PLEX, AppIcons.Folder, plexIndex.tracks.size),
            LibraryCategory(LibrarySection.YOUTUBE, AppIcons.YouTube),
            LibraryCategory(LibrarySection.TOP, AppIcons.TrendingUp, topCount),
            LibraryCategory(LibrarySection.HISTORY, AppIcons.History, data.history.size),
            LibraryCategory(LibrarySection.STATS, AppIcons.BarChart),
        )

    LazyColumn(contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
        item(key = "title") {
            Text(
                "Bibliothèque",
                fontSize = 38.sp,
                lineHeight = 46.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp),
            )
        }
        items(categories, key = { it.section.name }) { category -> CategoryRow(category) { navigator.push(Screen.LibraryList(category.section)) } }
        item(key = "smart") { SmartRow { navigator.push(Screen.LibraryList(LibrarySection.SMART)) } }
        if (playlists.isNotEmpty()) {
            item(key = "recent-title") { LibraryTitle("Ajoutés récemment") }
            items(playlists.take(6).chunked(2), key = { row -> "recent-${row.first().id}" }) { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    row.forEach { playlist ->
                        PlaylistTile(
                            playlist,
                            Modifier.weight(1f),
                            onPlay = {
                                scope.launch {
                                    YouTube.playlistAllSongs(playlist.id).getOrNull()?.second?.takeIf { it.isNotEmpty() }?.let { player.playQueue(it, 0, title = playlist.title) }
                                }
                            },
                        ) { navigator.push(Screen.Playlist(playlist.id)) }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        if (data.likedSongs.isNotEmpty()) {
            item(key = "liked") {
                LibraryTitle("Aimés récemment")
                val liked = data.likedSongs.take(15)
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(liked, key = { it.id }) { song ->
                        Column(Modifier.width(160.dp).clip(RoundedCornerShape(12.dp)).clickable { player.playQueue(liked.map { it.toSongItem() }, liked.indexOf(song), title = "Aimés récemment") }) {
                            Thumbnail(albumCover(song.albumId, song.thumbnail), 160.dp, shape = RoundedCornerShape(12.dp))
                            TileTexts(song.title, song.artists.joinToString { it.name })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryRow(
    category: LibraryCategory,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(category.icon, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(18.dp))
            Text(category.section.label, fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (category.count != null) Text(category.count.toString(), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
            Icon(AppIcons.NavigateNext, contentDescription = null, tint = scheme.onSurfaceVariant.copy(alpha = 0.6f), modifier = Modifier.padding(start = 8.dp).size(22.dp))
        }
        HorizontalDivider(Modifier.padding(start = 66.dp), color = scheme.outlineVariant.copy(alpha = 0.4f))
    }
}

@Composable
private fun SmartRow(onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(AppIcons.LibraryMusic, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(LibrarySection.SMART.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("Des playlists qui se remplissent toutes seules selon ta bibliothèque et tes écoutes", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        Icon(AppIcons.NavigateNext, contentDescription = null, tint = scheme.onSurfaceVariant.copy(alpha = 0.6f), modifier = Modifier.padding(start = 8.dp).size(22.dp))
    }
}

@Composable
private fun LibraryTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun PlaylistTile(
    playlist: SavedPlaylist,
    modifier: Modifier,
    onPlay: () -> Unit,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(scheme.surfaceVariant)) {
            AsyncImage(playlist.thumbnail.resizedThumbnail(600), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(
                Modifier.align(Alignment.BottomEnd).padding(8.dp).size(40.dp).clip(CircleShape).background(scheme.primary).clickable(onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) { Icon(AppIcons.Play, contentDescription = "Lecture", tint = scheme.onPrimary, modifier = Modifier.size(24.dp)) }
        }
        TileTexts(playlist.title, listOfNotNull(playlist.author, playlist.songCountText).joinToString(" • "))
    }
}

@Composable
private fun TileTexts(
    title: String,
    subtitle: String,
) {
    Text(
        title,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 8.dp),
    )
    if (subtitle.isNotBlank()) {
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
