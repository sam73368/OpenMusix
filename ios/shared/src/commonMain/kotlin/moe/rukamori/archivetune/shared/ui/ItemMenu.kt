/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.shared.covers.itemCover
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.library.FollowedArtist
import moe.rukamori.archivetune.shared.library.LibraryStore
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.library.Pin
import moe.rukamori.archivetune.shared.library.isOwnPlaylistId
import moe.rukamori.archivetune.shared.player.PlayerController

/** Opens the menu of an album, an artist or a playlist (long press on its card, like Android). */
val LocalItemMenu = staticCompositionLocalOf<((YTItem) -> Unit)?> { null }

/** A tap opens the item, a long press its menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.itemClickable(
    item: YTItem?,
    onClick: () -> Unit,
): Modifier {
    val itemMenu = LocalItemMenu.current
    val songMenu = LocalSongMenu.current
    val open: (() -> Unit)? =
        when (item) {
            is SongItem -> songMenu?.let { { it(item) } }
            is AlbumItem, is ArtistItem, is PlaylistItem -> itemMenu?.let { { it(item) } }
            else -> null
        }
    return if (open == null) clickable(onClick = onClick) else combinedClickable(onLongClickLabel = "Plus", onLongClick = open, onClick = onClick)
}

suspend fun songsOf(
    item: YTItem,
    library: LibraryStore,
): List<SongItem> =
    when (item) {
        is AlbumItem -> YouTube.album(item.browseId).getOrNull()?.songs.orEmpty()
        is PlaylistItem ->
            if (item.id.isOwnPlaylistId()) {
                library.ownPlaylist(item.id)?.songs.orEmpty().map { it.toSongItem() }
            } else {
                YouTube.playlistAllSongs(item.id).getOrNull()?.second.orEmpty()
            }
        is ArtistItem ->
            YouTube
                .artist(item.id)
                .getOrNull()
                ?.sections
                ?.firstOrNull { section -> section.items.isNotEmpty() && section.items.all { it is SongItem } }
                ?.items
                .orEmpty()
                .filterIsInstance<SongItem>()
        is SongItem -> listOf(item)
        else -> emptyList()
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemMenuSheet(
    item: YTItem,
    player: PlayerController,
    onOpen: (Screen) -> Unit,
    onAddToPlaylist: (List<SongItem>) -> Unit,
    onDismiss: () -> Unit,
) {
    val library = LocalLibrary.current
    val data by library.data.collectAsState()
    val downloads = LocalDownloads.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val own = item is PlaylistItem && item.id.isOwnPlaylistId()

    fun withSongs(use: (List<SongItem>) -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            val songs = songsOf(item, library)
            busy = false
            if (songs.isEmpty()) {
                error = "Aucune chanson à lire ici."
            } else {
                onDismiss()
                use(songs)
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Thumbnail(itemCover(item), 56.dp, shape = if (item is ArtistItem) CircleShape else RoundedCornerShape(10.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        error ?: if (busy) "Chargement…" else item.subtitleText(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (error == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            MenuRow(AppIcons.Play, "Lire") { withSongs { player.playQueue(it, 0, title = item.title) } }
            MenuRow(AppIcons.Shuffle, "Lecture aléatoire") { withSongs { player.playQueue(it.shuffled(), 0, title = item.title) } }
            if (item !is ArtistItem) {
                MenuRow(AppIcons.PlaylistPlay, "Lire ensuite") { withSongs(player::playAllNext) }
                MenuRow(AppIcons.Queue, "Ajouter à la file d'attente") { withSongs(player::addToQueue) }
                MenuRow(AppIcons.PlaylistAdd, "Ajouter à une playlist") { withSongs(onAddToPlaylist) }
                MenuRow(AppIcons.Download, "Télécharger") { withSongs(downloads::downloadAll) }
            } else {
                MenuRow(AppIcons.Radio, "Lancer la radio") { withSongs { songs -> player.playRadio(songs.random()) } }
            }
            when {
                item is ArtistItem -> {
                    val followed = data.artists.any { it.id == item.id }
                    MenuRow(if (followed) AppIcons.Favorite else AppIcons.FavoriteBorder, if (followed) "Ne plus suivre" else "Suivre") {
                        library.toggleArtist(FollowedArtist(item.id, item.title, item.thumbnail))
                    }
                }
                item is AlbumItem -> {
                    val saved = data.albums.any { it.browseId == item.browseId }
                    MenuRow(if (saved) AppIcons.LibraryAddCheck else AppIcons.LibraryAdd, if (saved) "Retirer de la bibliothèque" else "Ajouter à la bibliothèque") { library.toggleAlbum(item) }
                    item.artists?.firstOrNull { it.id != null }?.let { artist ->
                        MenuRow(AppIcons.Person, "Voir ${artist.name}") {
                            onDismiss()
                            artist.id?.let { onOpen(Screen.Artist(it)) }
                        }
                    }
                    MenuRow(AppIcons.Image, "Changer la pochette") {
                        onDismiss()
                        onOpen(
                            Screen.CoverPicker(
                                albumId = item.id,
                                title = item.title,
                                query = (item.artists.orEmpty().map { it.name } + item.title).joinToString(" "),
                                currentThumbnail = item.thumbnail,
                            ),
                        )
                    }
                }
                item is PlaylistItem && !own -> {
                    val saved = data.playlists.any { it.id == item.id }
                    MenuRow(if (saved) AppIcons.LibraryAddCheck else AppIcons.LibraryAdd, if (saved) "Retirer de la bibliothèque" else "Ajouter à la bibliothèque") { library.togglePlaylist(item) }
                }
            }
            if (item is PlaylistItem && (own || data.playlists.any { it.id == item.id })) {
                val hidden = item.id in data.hiddenPlaylists
                MenuRow(AppIcons.Filter, if (hidden) "Ne plus masquer" else "Masquer dans la bibliothèque") {
                    onDismiss()
                    library.setPlaylistHidden(item.id, !hidden)
                }
            }
            Pin.of(item)?.let { pin ->
                val pinned = data.pins.any { it.id == pin.id }
                MenuRow(if (pinned) AppIcons.BookmarkFilled else AppIcons.Bookmark, if (pinned) "Retirer de l'accès rapide" else "Épingler à l'accès rapide") { library.togglePin(pin) }
            }
            val link = item.shareLink.takeUnless { own || it.endsWith("=") }
            TextSharing.share?.let { share ->
                if (link != null) {
                    MenuRow(AppIcons.Share, "Partager") {
                        onDismiss()
                        share(link)
                    }
                }
            }
        }
    }
}
