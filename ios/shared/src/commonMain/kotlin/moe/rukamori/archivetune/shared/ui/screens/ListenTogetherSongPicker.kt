/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import moe.rukamori.archivetune.innertube.SearchFilter
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.listentogether.TrackInfo
import moe.rukamori.archivetune.shared.listentogether.toTrackInfo

/** Finds a song to suggest to the host or to show in the chat of the room. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SongPickerSheet(
    current: TrackInfo?,
    canSuggest: Boolean,
    canShare: Boolean,
    onSuggest: (TrackInfo) -> Unit,
    onShare: (TrackInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<TrackInfo>?>(null) }
    var chosen by remember { mutableStateOf<TrackInfo?>(null) }
    LaunchedEffect(query) {
        found = null
        if (query.isBlank()) return@LaunchedEffect
        delay(TYPING_PAUSE_MS)
        found =
            YouTube.search(query.trim(), SearchFilter.FILTER_SONG).getOrNull()?.items.orEmpty()
                .filterIsInstance<SongItem>()
                .mapNotNull { it.toTrackInfo() }
                .distinctBy { it.id }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                if (canSuggest) "Suggérer un titre" else "Partager un titre",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    chosen = null
                },
                placeholder = { Text("Rechercher des titres") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            )
            chosen?.let { track ->
                TrackLine(track, "Titre choisi")
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (canSuggest) FilledTonalButton(onClick = { onSuggest(track) }, modifier = Modifier.weight(1f)) { Text("Proposer à l'hôte", maxLines = 1) }
                    if (canShare) OutlinedButton(onClick = { onShare(track) }, modifier = Modifier.weight(1f)) { Text("Discussion", maxLines = 1) }
                }
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                if (query.isBlank()) {
                    current?.let { track -> item { TrackLine(track, "En cours de lecture") { chosen = track } } }
                } else {
                    val results = found
                    when {
                        results == null -> item { EmptyText("Recherche…") }
                        results.isEmpty() -> item { EmptyText("Aucun résultat trouvé") }
                        else -> items(results, key = { it.id }) { track -> TrackLine(track, "Titre") { chosen = track } }
                    }
                }
            }
        }
    }
}

private const val TYPING_PAUSE_MS = 350L
