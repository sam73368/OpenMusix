/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.isSignedIn
import moe.rukamori.archivetune.innertube.likeVideo
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.canvas.CanvasSource
import moe.rukamori.archivetune.shared.covers.albumCover
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.library.Pin
import moe.rukamori.archivetune.shared.library.PlaylistCsv
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.podcast.Ohdio
import moe.rukamori.archivetune.shared.podcast.episodeLink
import moe.rukamori.archivetune.shared.podcast.isPodcastMediaId
import moe.rukamori.archivetune.shared.radio.isRadioMediaId
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.soundcloud.isOutsideYouTube

val LocalSongMenu = staticCompositionLocalOf<((SongItem) -> Unit)?> { null }

/** An entry that only makes sense on the page that opened the menu, such as "remove from this playlist". */
class SongMenuAction(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
)

/** Like [LocalSongMenu], with entries of the page itself at the end. */
val LocalSongMenuWith = staticCompositionLocalOf<((song: SongItem, actions: List<SongMenuAction>, note: String?) -> Unit)?> { null }

val LocalSongPlaying = compositionLocalOf { false }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongMenuSheet(
    song: SongItem,
    player: PlayerController,
    onOpen: (Screen) -> Unit,
    onAddToPlaylist: (List<SongItem>) -> Unit,
    onDetails: (SongItem) -> Unit,
    onSleepTimer: () -> Unit,
    actions: List<SongMenuAction> = emptyList(),
    note: String? = null,
    onDismiss: () -> Unit,
) {
    val library = LocalLibrary.current
    val data by library.data.collectAsState()
    val downloads = LocalDownloads.current
    val downloaded by downloads.songs.collectAsState()
    val queue by player.queue.collectAsState()
    val index by player.currentIndex.collectAsState()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val settingsStore = LocalSettings.current
    val settings by settingsStore.settings.collectAsState()
    val liked = data.likedSongs.any { it.id == song.id }
    val saved = downloaded.any { it.id == song.id }
    val outside = song.id.isOutsideYouTube() || song.id.isRadioMediaId()
    val queued = queue.indexOfLast { it.id == song.id }
    val run: (() -> Unit) -> Unit = {
        onDismiss()
        it()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Thumbnail(albumCover(song.album?.id, song.thumbnail), 56.dp, shape = RoundedCornerShape(10.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        song.artists.joinToString { it.name },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            note?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp))
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            if (!outside) MenuRow(AppIcons.Radio, "Lancer la radio") { run { player.playRadio(song) } }
            MenuRow(AppIcons.Play, "Commencer une nouvelle file d'attente") { run { player.playQueue(listOf(song), 0) } }
            MenuRow(AppIcons.PlaylistPlay, "Lire ensuite") { run { player.playNext(song) } }
            MenuRow(AppIcons.Queue, "Ajouter à la file d'attente") { run { player.addToQueue(listOf(song)) } }
            if (queued >= 0 && queued != index) MenuRow(AppIcons.Delete, "Retirer de la file d'attente") { run { player.removeFromQueue(queued) } }
            if (!song.id.isRadioMediaId()) {
                MenuRow(AppIcons.PlaylistAdd, "Ajouter à une playlist") { run { onAddToPlaylist(listOf(song)) } }
                MenuRow(if (liked) AppIcons.Favorite else AppIcons.FavoriteBorder, if (liked) "Retirer des favoris" else "Ajouter aux favoris") {
                    library.toggleLike(song)
                    if (YouTube.isSignedIn && !outside) scope.launch { YouTube.likeVideo(song.id, !liked) }
                }
            }
            val episode = song.id.isPodcastMediaId()
            if (!outside || episode) {
                // Some episodes only exist as a stream: there is no file to keep.
                if (!Ohdio.isStream(song.id)) {
                    MenuRow(if (saved) AppIcons.Offline else AppIcons.Download, if (saved) "Supprimer le téléchargement" else "Télécharger") {
                        run { if (saved) downloads.delete(song.id) else downloads.download(song) }
                    }
                }
                song.artists.filter { it.id != null }.forEach { artist ->
                    if (song.isPodcast) {
                        MenuRow(AppIcons.Podcasts, "Voir le balado") { run { artist.id?.let { onOpen(Screen.Podcast(it)) } } }
                    } else {
                        MenuRow(AppIcons.Person, "Voir ${artist.name}") { run { artist.id?.let { onOpen(Screen.Artist(it)) } } }
                    }
                }
                song.album?.let { album -> MenuRow(AppIcons.Album, "Voir l'album") { run { onOpen(Screen.Album(album.id)) } } }
                MenuRow(AppIcons.Link, "Copier le lien") { run { clipboard.setText(AnnotatedString(if (episode) episodeLink(song.id) else song.shareLink)) } }
                TextSharing.share?.let { share -> MenuRow(AppIcons.Share, "Partager") { run { share(if (episode) episodeLink(song.id) else song.shareLink) } } }
            }
            if (!outside) {
                val rejected = song.id in data.notRecommended
                MenuRow(AppIcons.Close, if (rejected) "Recommander à nouveau ce titre" else "Ne plus recommander ce titre") { run { library.toggleNotRecommended(song.id) } }
            }
            if (!song.id.isRadioMediaId()) {
                val pinned = data.pins.any { it.id == song.id }
                MenuRow(if (pinned) AppIcons.BookmarkFilled else AppIcons.Bookmark, if (pinned) "Retirer de l'accès rapide" else "Épingler à l'accès rapide") {
                    run { Pin.of(song)?.let(library::togglePin) }
                }
            }
            ImageSharing.share?.let { share ->
                val cover = albumCover(song.album?.id, song.thumbnail).resizedThumbnail(1200)
                if (!cover.isNullOrBlank()) {
                    MenuRow(AppIcons.Image, "Enregistrer la pochette") {
                        scope.launch {
                            GifLoader.still(cover)?.let { share(it, PlaylistCsv.fileName(song.title).removeSuffix(".csv") + ".png") }
                            onDismiss()
                        }
                    }
                }
            }
            if (queue.getOrNull(index)?.id == song.id && !song.id.isRadioMediaId()) {
                val loop by player.abLoop.collectAsState()
                val end = loop?.endMs
                val label =
                    when {
                        loop == null -> "Boucle A-B : définir le début (A)"
                        end == null -> "Boucle A-B : définir la fin (B), A à ${formatDuration(loop?.startMs ?: 0L)}"
                        else -> "Effacer la boucle A-B (${formatDuration(loop?.startMs ?: 0L)} à ${formatDuration(end)})"
                    }
                MenuRow(AppIcons.Repeat, label) { run(player::cycleAbLoop) }
                if (settings.canvas && !outside && !song.isPodcast) {
                    val off = song.id in settings.canvasOffSongs
                    MenuRow(AppIcons.MotionPhotos, if (off) "Activer le canvas" else "Désactiver le canvas") {
                        run { settingsStore.update { it.copy(canvasOffSongs = if (off) it.canvasOffSongs - song.id else it.canvasOffSongs + song.id) } }
                    }
                    if (!off) MenuRow(AppIcons.Refresh, "Récupérer de nouveau le canvas") { run { CanvasSource.forget(song.id) } }
                }
                MenuRow(AppIcons.Equalizer, "Égaliseur") { run { onOpen(Screen.Equalizer) } }
                MenuRow(AppIcons.Mic, if (settings.karaoke) "Mode karaoké activé, touche pour désactiver" else "Mode karaoké : atténuer la voix principale") {
                    run { settingsStore.update { it.copy(karaoke = !it.karaoke) } }
                }
                MenuRow(AppIcons.Car, "Mode voiture") { run { onOpen(Screen.CarMode) } }
            }
            MenuRow(AppIcons.Bedtime, "Minuterie de sommeil") { run(onSleepTimer) }
            if (!song.id.isRadioMediaId()) MenuRow(AppIcons.Info, "Détails") { run { onDetails(song) } }
            LocalSongSelection.current?.let { selection ->
                if (!song.id.isRadioMediaId()) MenuRow(AppIcons.Check, "Sélectionner plusieurs titres") { run { selection.start(song) } }
            }
            actions.forEach { action -> MenuRow(action.icon, action.label) { run(action.onClick) } }
        }
    }
}

@Composable
internal fun MenuRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(18.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
