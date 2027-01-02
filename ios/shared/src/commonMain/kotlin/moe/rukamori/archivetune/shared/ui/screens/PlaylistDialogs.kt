/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.library.PlaylistImport
import moe.rukamori.archivetune.shared.platform.BackupCallback
import moe.rukamori.archivetune.shared.platform.PlatformServices

/** Makes a playlist of the phone from a YouTube Music link, or from a CSV or M3U file. */
@Composable
internal fun ImportPlaylistDialog(
    platform: PlatformServices,
    onDone: (id: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val library = LocalLibrary.current
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun finish(
        name: String,
        songs: List<SongItem>,
    ) {
        busy = false
        if (songs.isEmpty()) {
            message = "Aucune chanson trouvée."
        } else {
            library.createOwnPlaylist(name, songs)?.let(onDone)
        }
    }

    fun importLink() {
        val id = PlaylistImport.playlistId(link)
        if (id == null) {
            message = "Ce lien n'est pas celui d'une playlist YouTube Music."
            return
        }
        busy = true
        message = "Chargement de la playlist…"
        scope.launch {
            val loaded = YouTube.playlistAllSongs(id).getOrNull()
            finish(loaded?.first?.playlist?.title ?: "Playlist importée", loaded?.second.orEmpty())
        }
    }

    fun importFile(content: String) {
        val lines = PlaylistImport.parse(content)
        busy = true
        scope.launch {
            val songs = mutableListOf<SongItem>()
            lines.forEachIndexed { index, line ->
                message = "Recherche des chansons : ${index + 1} sur ${lines.size}"
                PlaylistImport.find(line)?.let { songs += it }
            }
            finish("Playlist importée", songs)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Importer une playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it },
                    label = { Text("Lien YouTube Music") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    enabled = !busy,
                    onClick = {
                        platform.importBackup(
                            object : BackupCallback {
                                override fun onDone(
                                    content: String?,
                                    error: String?,
                                ) {
                                    if (content != null) importFile(content) else message = error
                                }
                            },
                        )
                    },
                ) { Text("Choisir un fichier CSV ou M3U") }
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        },
        confirmButton = { TextButton(onClick = ::importLink, enabled = link.isNotBlank() && !busy) { Text("Importer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
internal fun RenamePlaylistDialog(
    name: String,
    onRename: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Modifier la playlist") },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Nom de la playlist") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = {
                    onDismiss()
                    onRename(text.trim())
                },
            ) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
internal fun DeletePlaylistDialog(
    name: String,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Supprimer la playlist ?") },
        text = { Text("« $name » sera supprimée. Les chansons téléchargées restent sur l'iPhone.") },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onDelete()
            }) { Text("Supprimer", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
