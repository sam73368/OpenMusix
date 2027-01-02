/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.viewCount
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.radio.isRadioMediaId
import moe.rukamori.archivetune.shared.soundcloud.isOutsideYouTube
import moe.rukamori.archivetune.shared.ui.screens.groupedCount

/** What is known of a song, like the "Details" page of Android. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongDetailsSheet(
    song: SongItem,
    onDismiss: () -> Unit,
) {
    val downloaded by LocalDownloads.current.songs.collectAsState()
    var views by remember(song.id) { mutableStateOf<Long?>(null) }
    LaunchedEffect(song.id) {
        if (!song.id.isOutsideYouTube() && !song.id.isRadioMediaId()) views = YouTube.viewCount(song.id).getOrNull()
    }
    val lines =
        listOfNotNull(
            "Titre" to song.title,
            song.artists.joinToString { it.name }.takeIf { it.isNotBlank() }?.let { "Artistes" to it },
            song.album?.let { "Album" to it.name },
            song.duration?.let { "Durée" to formatDuration(it * 1000L) },
            views?.let { "Vues" to groupedCount(it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()) },
            "Contenu explicite" to if (song.explicit) "Oui" else "Non",
            "Téléchargé" to if (downloaded.any { it.id == song.id }) "Oui" else "Non",
            "Identifiant" to song.id,
        )
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        SelectionContainer {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
                Text("Détails", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
                lines.forEach { (label, value) ->
                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
                    Text(value, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
fun SleepTimerDialog(
    player: PlayerController,
    onDismiss: () -> Unit,
) {
    val endsAt by player.sleepEndsAtMs.collectAsState()
    val atSongEnd by player.sleepAtSongEnd.collectAsState()

    @Composable
    fun choice(
        label: String,
        onClick: () -> Unit,
    ) = Text(
        label,
        style = MaterialTheme.typography.bodyLarge,
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable {
                    onClick()
                    onDismiss()
                }.padding(vertical = 12.dp),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Minuterie de sommeil") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                listOf(15, 30, 45, 60, 90).forEach { minutes -> choice("$minutes minutes") { player.setSleepTimer(minutes) } }
                choice("À la fin de la chanson") { player.sleepAtEndOfSong() }
                if (atSongEnd || endsAt != null) choice("Arrêter la minuterie") { player.cancelSleepTimer() }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
