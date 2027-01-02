/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import moe.rukamori.archivetune.shared.library.allPlaylists
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.library.PlaylistCsv
import moe.rukamori.archivetune.shared.platform.BackupCallback
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.ui.AppIcons

internal fun exportCsv(
    platform: PlatformServices,
    title: String,
    songs: List<SongItem>,
    report: (String) -> Unit,
) = platform.exportBackup(
    PlaylistCsv.fileName(title),
    PlaylistCsv.content(songs),
    object : BackupCallback {
        override fun onDone(
            content: String?,
            error: String?,
        ) {
            report(if (error == null) "Playlist exportée." else "Export non terminé.")
        }
    },
)

@Composable
internal fun TagDot(color: String) {
    val rgb = color.removePrefix("#").toLongOrNull(16) ?: 0xFF6B6BL
    Box(Modifier.size(12.dp).clip(CircleShape).background(Color(0xFF000000L or rgb)))
}

@Composable
internal fun PlaylistTools(
    playlist: PlaylistItem,
    songs: List<SongItem>,
    platform: PlatformServices,
    locked: Boolean?,
    onLock: () -> Unit,
    error: String?,
) {
    val library = LocalLibrary.current
    val data by library.data.collectAsState()
    val saved = data.allPlaylists().any { it.id == playlist.id }
    val hidden = playlist.id in data.hiddenPlaylists
    var tagging by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (locked != null) {
                IconButton(onClick = onLock) {
                    Icon(
                        if (locked) AppIcons.Lock else AppIcons.LockOpen,
                        contentDescription = if (locked) "Déverrouiller la playlist" else "Verrouiller la playlist",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            if (saved) {
                TextButton(onClick = { tagging = true }) { Text("Étiquettes") }
                TextButton(onClick = { library.setPlaylistHidden(playlist.id, !hidden) }) { Text(if (hidden) "Ne plus masquer" else "Masquer") }
            }
            if (locked != null || saved) {
                TextButton(onClick = { exportCsv(platform, playlist.title, songs) { message = it } }, enabled = songs.isNotEmpty()) { Text("Exporter en CSV") }
            }
        }
        (error ?: message)?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
    if (tagging) TagDialog(playlist.id, onDismiss = { tagging = false })
}

@Composable
private fun TagDialog(
    playlistId: String,
    onDismiss: () -> Unit,
) {
    val library = LocalLibrary.current
    val data by library.data.collectAsState()
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Étiquettes") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                data.playlistTags.forEach { tag ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { library.toggleTag(tag.id, playlistId) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = playlistId in tag.playlistIds, onCheckedChange = { library.toggleTag(tag.id, playlistId) })
                        TagDot(tag.color)
                        Spacer(Modifier.width(8.dp))
                        Text(tag.name, modifier = Modifier.weight(1f))
                        IconButton(onClick = { library.deleteTag(tag.id) }) { Icon(AppIcons.Delete, contentDescription = "Supprimer l'étiquette ${tag.name}") }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text("Nouvelle étiquette") },
                    singleLine = true,
                )
                TextButton(onClick = { if (library.createTag(name)) name = "" }, enabled = name.isNotBlank()) { Text("Créer") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Terminé") } },
    )
}
