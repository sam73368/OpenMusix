/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.player.PlayerController

/** The songs ticked in a list, to act on all of them at once. */
class SongSelection {
    private val chosen = mutableStateListOf<SongItem>()

    val songs: List<SongItem>
        get() = chosen.toList()

    val active: Boolean
        get() = chosen.isNotEmpty()

    operator fun contains(song: SongItem): Boolean = chosen.any { it.id == song.id }

    fun start(song: SongItem) {
        if (song !in this) chosen += song
    }

    fun toggle(song: SongItem) {
        if (song in this) chosen.removeAll { it.id == song.id } else chosen += song
    }

    fun clear() = chosen.clear()
}

val LocalSongSelection = staticCompositionLocalOf<SongSelection?> { null }

@Composable
internal fun SelectionBar(
    selection: SongSelection,
    player: PlayerController,
    onAddToPlaylist: (List<SongItem>) -> Unit,
    modifier: Modifier = Modifier,
    onRemove: ((List<SongItem>) -> Unit)? = null,
) {
    val library = LocalLibrary.current
    val downloads = LocalDownloads.current
    val scheme = MaterialTheme.colorScheme

    @Composable
    fun action(
        icon: ImageVector,
        label: String,
        use: (List<SongItem>) -> Unit,
    ) = IconButton(
        onClick = {
            val songs = selection.songs
            selection.clear()
            use(songs)
        },
        modifier = Modifier.size(42.dp),
    ) { Icon(icon, contentDescription = label, tint = scheme.onSecondaryContainer, modifier = Modifier.size(22.dp)) }

    Row(
        modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(scheme.secondaryContainer).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        action(AppIcons.Close, "Annuler la sélection") {}
        Text(selection.songs.size.toString(), style = MaterialTheme.typography.titleMedium, color = scheme.onSecondaryContainer, modifier = Modifier.weight(1f).padding(start = 4.dp))
        action(AppIcons.Play, "Lire") { player.playQueue(it, 0, title = "Sélection") }
        action(AppIcons.PlaylistPlay, "Lire ensuite", player::playAllNext)
        action(AppIcons.Queue, "Ajouter à la file d'attente", player::addToQueue)
        action(AppIcons.PlaylistAdd, "Ajouter à une playlist", onAddToPlaylist)
        action(AppIcons.Favorite, "Ajouter aux favoris") { songs -> songs.filterNot { library.isLiked(it.id) }.forEach(library::toggleLike) }
        action(AppIcons.Download, "Télécharger", downloads::downloadAll)
        onRemove?.let { action(AppIcons.Delete, "Retirer de la file d'attente", it) }
    }
}
