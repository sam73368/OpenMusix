/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.plex.LocalPlex
import moe.rukamori.archivetune.shared.plex.PlexSync
import moe.rukamori.archivetune.shared.plex.PlexSyncState
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.SongRow
import moe.rukamori.archivetune.shared.ui.currentSongIdState

private const val QUEUE_LIMIT = 500

@Composable
internal fun PlexSyncRow(navigator: Navigator) {
    val sync = PlexSync.shared ?: return
    val index by sync.index.collectAsState()
    val state by sync.state.collectAsState()
    ActionRow("Toutes les chansons", syncStatus(state, index.tracks.size)) { navigator.push(Screen.PlexSongs) }
}

private fun syncStatus(
    state: PlexSyncState,
    count: Int,
): String =
    when (state) {
        PlexSyncState.Idle -> "$count chansons"
        is PlexSyncState.Running -> if (state.total > 0) "Synchronisation : ${state.done} sur ${state.total}" else "Synchronisation…"
        is PlexSyncState.Failed -> "$count chansons. Dernière synchronisation ratée : ${state.message}"
    }

@Composable
fun PlexSongsScreen(
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val sync = PlexSync.shared ?: return
    val plex = LocalPlex.current
    val index by sync.index.collectAsState()
    val state by sync.state.collectAsState()
    val currentId = player.currentSongIdState()
    var query by rememberSaveable { mutableStateOf("") }
    val tracks = remember(index, query) { PlexSync.filter(index.tracks, query) }

    LazyColumn(contentPadding = contentPadding) {
        item {
            ScreenHeader(title = "Chansons Plex", onBack = navigator::back) {
                TextButton(onClick = sync::sync, enabled = state !is PlexSyncState.Running) { Text("Synchroniser") }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(syncStatus(state, index.tracks.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                (state as? PlexSyncState.Running)?.takeIf { it.total > 0 }?.let { running ->
                    LinearProgressIndicator(progress = { (running.done.toFloat() / running.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Chanson, artiste ou album") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { player.playQueue(tracks.take(QUEUE_LIMIT).map(plex::toSongItem), 0, title = "Plex", continueWithRadio = false) },
                        enabled = tracks.isNotEmpty(),
                    ) { Text("Lecture") }
                    OutlinedButton(
                        onClick = { player.playQueue(tracks.shuffled().take(QUEUE_LIMIT).map(plex::toSongItem), 0, title = "Plex", continueWithRadio = false) },
                        enabled = tracks.isNotEmpty(),
                    ) { Text("Aléatoire") }
                }
            }
        }
        itemsIndexed(tracks, key = { _, track -> track.ratingKey }) { position, track ->
            val song = remember(track) { plex.toSongItem(track) }
            SongRow(
                song = song,
                isCurrent = currentId == song.id,
                onClick = {
                    val queue = tracks.drop(position).take(QUEUE_LIMIT).map(plex::toSongItem)
                    player.playQueue(queue, 0, title = "Plex", continueWithRadio = false)
                },
            )
        }
    }
}
