/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.LIBRARY_PLAYLISTS_BROWSE_ID
import moe.rukamori.archivetune.innertube.LIKED_SONGS_PLAYLIST_ID
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.addSongsToPlaylist
import moe.rukamori.archivetune.innertube.createPlaylist
import moe.rukamori.archivetune.innertube.isSignedIn
import moe.rukamori.archivetune.innertube.libraryAll
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.library.isOwnPlaylistId
import moe.rukamori.archivetune.shared.soundcloud.isOutsideYouTube

/** Opens the "add to a playlist" sheet for these songs, from anywhere in the app. */
val LocalAddToPlaylist = staticCompositionLocalOf<((List<SongItem>) -> Unit)?> { null }

/** Name of a new playlist, kept on the phone or made in the YouTube Music account. */
@Composable
fun CreatePlaylistDialog(
    songs: List<SongItem> = emptyList(),
    onCreated: (id: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val library = LocalLibrary.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var online by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Créer une playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nom de la playlist") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Synchroniser avec YouTube Music", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (YouTube.isSignedIn) "La playlist est créée dans ton compte." else "Connecte ton compte YouTube Music pour l'utiliser.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = online, onCheckedChange = { online = it }, enabled = YouTube.isSignedIn && !busy)
                }
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && !busy,
                onClick = {
                    if (!online) {
                        library.createOwnPlaylist(name, songs)?.let(onCreated)
                        return@TextButton
                    }
                    busy = true
                    error = null
                    scope.launch {
                        YouTube
                            .createPlaylist(name.trim(), songs.map { it.id }.filterNot { it.isOutsideYouTube() })
                            .onSuccess { id ->
                                library.togglePlaylist(PlaylistItem(id, name.trim(), null, null, songs.firstOrNull()?.thumbnail, null, null, null, isEditable = true))
                                onCreated(id)
                            }.onFailure { error = "YouTube Music n'a pas créé la playlist. Réessaie." }
                        busy = false
                    }
                },
            ) { Text("Créer") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Annuler") } },
    )
}

private class Target(
    val id: String,
    val title: String,
    val subtitle: String,
    val cover: String?,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    songs: List<SongItem>,
    onDismiss: () -> Unit,
) {
    val library = LocalLibrary.current
    val data by library.data.collectAsState()
    val scope = rememberCoroutineScope()
    val onlineSongs = remember(songs) { songs.filterNot { it.id.isOutsideYouTube() } }
    var online by remember { mutableStateOf<List<PlaylistItem>>(emptyList()) }
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    var query by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var duplicates by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(Unit) {
        if (!YouTube.isSignedIn || onlineSongs.isEmpty()) return@LaunchedEffect
        online =
            YouTube
                .libraryAll(LIBRARY_PLAYLISTS_BROWSE_ID)
                .getOrNull()
                .orEmpty()
                .filterIsInstance<PlaylistItem>()
                .filter { it.isEditable && it.id != LIKED_SONGS_PLAYLIST_ID }
    }

    val targets =
        remember(data.ownPlaylists, online, query) {
            val own = data.ownPlaylists.sortedByDescending { it.updatedAt }.map { it.toSaved() }.map { Target(it.id, it.title, "Sur l'iPhone • ${it.songCountText}", it.thumbnail) }
            val account = online.map { Target(it.id, it.title, listOfNotNull("YouTube Music", it.songCountText).joinToString(" • "), it.thumbnail) }
            (own + account).filter { it.title.contains(query.trim(), ignoreCase = true) }
        }

    fun add(skipDuplicates: Boolean) {
        duplicates = null
        busy = true
        error = null
        scope.launch {
            var failed = 0
            chosen.forEach { id ->
                if (id.isOwnPlaylistId()) {
                    val known = library.ownPlaylist(id)?.songs.orEmpty().mapTo(HashSet()) { it.id }
                    library.addToOwnPlaylist(id, if (skipDuplicates) songs.filterNot { it.id in known } else songs)
                } else if (YouTube.addSongsToPlaylist(id, onlineSongs.map { it.id }).isFailure) {
                    failed++
                }
            }
            busy = false
            if (failed == 0) onDismiss() else error = "YouTube Music a refusé l'ajout. Réessaie."
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Text("Ajouter à une playlist", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp))
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp).clickable { creating = true }.padding(horizontal = 24.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(AppIcons.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Spacer(Modifier.width(14.dp))
                Text("Créer une playlist", style = MaterialTheme.typography.bodyLarge)
            }
            if (data.ownPlaylists.size + online.size > SEARCH_FROM) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Rechercher") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
                )
            }
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                if (targets.isEmpty()) {
                    item {
                        Text(
                            if (query.isBlank()) "Aucune playlist pour le moment." else "Aucune playlist correspondante.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }
                items(targets, key = { it.id }) { target ->
                    val checked = target.id in chosen
                    val toggle = { chosen = if (checked) chosen - target.id else chosen + target.id }
                    Row(Modifier.fillMaxWidth().clickable(enabled = !busy, onClick = toggle).padding(start = 24.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Thumbnail(target.cover, 52.dp, shape = RoundedCornerShape(10.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(target.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(target.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Checkbox(checked = checked, onCheckedChange = { toggle() }, enabled = !busy)
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) }
            Button(
                onClick = {
                    val repeated =
                        chosen.filter { it.isOwnPlaylistId() }.sumOf { id ->
                            val known = library.ownPlaylist(id)?.songs.orEmpty().mapTo(HashSet()) { it.id }
                            songs.count { it.id in known }
                        }
                    if (repeated > 0) duplicates = repeated else add(skipDuplicates = false)
                },
                enabled = chosen.isNotEmpty() && !busy,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            ) { Text(if (chosen.size < 2) "Ajouter" else "Ajouter à ${chosen.size} playlists") }
        }
    }
    if (creating) {
        CreatePlaylistDialog(songs = songs, onCreated = { onDismiss() }, onDismiss = { creating = false })
    }
    duplicates?.let { count ->
        AlertDialog(
            onDismissRequest = { duplicates = null },
            title = { Text("Doublons") },
            text = { Text(if (count == 1) "Ce titre est déjà dans ta playlist." else "$count titres sont déjà dans ta playlist.") },
            confirmButton = { TextButton(onClick = { add(skipDuplicates = true) }) { Text("Ignorer les doublons") } },
            dismissButton = { TextButton(onClick = { add(skipDuplicates = false) }) { Text("Ajouter quand même") } },
        )
    }
}

private const val SEARCH_FROM = 6
