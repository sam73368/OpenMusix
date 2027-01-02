/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.lyrics.FoundLyrics
import moe.rukamori.archivetune.shared.lyrics.LrcParser
import moe.rukamori.archivetune.shared.lyrics.Lyrics
import moe.rukamori.archivetune.shared.lyrics.LyricsRepository
import moe.rukamori.archivetune.shared.lyrics.asLrc
import moe.rukamori.archivetune.shared.lyrics.asText
import moe.rukamori.archivetune.shared.ui.TextSharing
import moe.rukamori.archivetune.shared.ui.screens.SwitchRow

internal enum class LyricsDialog { SEARCH, EDIT, OFFSET, EXPORT }

/** « +0,5 s » */
internal fun offsetText(ms: Long): String {
    val tenths = abs(ms) / 100
    return "${if (ms < 0) "-" else "+"}${tenths / 10},${tenths % 10} s"
}

@Composable
internal fun LyricsDialogs(
    dialog: LyricsDialog,
    song: SongItem,
    lyrics: Lyrics?,
    offsetMs: Long,
    onOffset: (Long) -> Unit,
    onChosen: (Lyrics) -> Unit,
    onDismiss: () -> Unit,
) {
    when (dialog) {
        LyricsDialog.SEARCH -> SearchDialog(song, onChosen, onDismiss)
        LyricsDialog.EDIT -> EditDialog(lyrics, onChosen, onDismiss)
        LyricsDialog.OFFSET -> OffsetDialog(offsetMs, onOffset, onDismiss)
        LyricsDialog.EXPORT -> ExportDialog(song, lyrics, onDismiss)
    }
}

@Composable
private fun SearchDialog(
    song: SongItem,
    onChosen: (Lyrics) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(LyricsRepository.cleanTitle(song.title)) }
    var artist by remember { mutableStateOf(song.artists.firstOrNull()?.name.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<FoundLyrics>?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rechercher des paroles") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Titre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(artist, { artist = it }, label = { Text("Artiste") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (busy) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                found?.let { results ->
                    if (results.isEmpty()) Text("Aucune parole trouvée.")
                    LazyColumn(Modifier.heightIn(max = 260.dp)) {
                        items(results, key = { it.source }) { result ->
                            Column(Modifier.fillMaxWidth().clickable { onChosen(result.lyrics) }.padding(vertical = 8.dp)) {
                                val kind =
                                    when (val content = result.lyrics) {
                                        is Lyrics.Synced -> if (content.hasWords) "mot à mot" else "synchronisées"
                                        else -> "texte simple"
                                    }
                                Text("${result.source.label} • $kind", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    result.lyrics.asText().lines().filter { it.isNotBlank() }.take(3).joinToString("\n"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && !busy,
                onClick = {
                    busy = true
                    found = null
                    scope.launch {
                        found = SharedLyrics.repository.findAll(song, title.trim(), artist.trim())
                        busy = false
                    }
                },
            ) { Text("Rechercher") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun EditDialog(
    lyrics: Lyrics?,
    onChosen: (Lyrics) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(lyrics?.asLrc().orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Modifier les paroles") },
        text = { OutlinedTextField(text, { text = it }, label = { Text("Texte ou format LRC") }, modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 360.dp)) },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = {
                    val lines = LrcParser.parse(text)
                    onChosen(if (lines.isEmpty()) Lyrics.Plain(text.trim()) else Lyrics.Synced(lines))
                },
            ) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun ExportDialog(
    song: SongItem,
    lyrics: Lyrics?,
    onDismiss: () -> Unit,
) {
    val timed = lyrics is Lyrics.Synced
    var clean by remember { mutableStateOf(false) }
    val text = remember(lyrics, clean) { if (clean) lyrics?.asText().orEmpty() else lyrics?.asLrc().orEmpty() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exporter les paroles") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Source : ${SharedLyrics.repository.sourceOf(song)?.label ?: "inconnue"}", style = MaterialTheme.typography.bodyMedium)
                SwitchRow(
                    "Mise en forme propre",
                    if (timed) "Retire les temps, garde seulement le texte." else "Disponible seulement pour les paroles synchronisées.",
                    clean && timed,
                ) { if (timed) clean = it }
                Text("Aperçu", style = MaterialTheme.typography.labelLarge)
                Text(text.lineSequence().take(PREVIEW_LINES).joinToString("\n"), style = MaterialTheme.typography.bodySmall, maxLines = PREVIEW_LINES)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    TextSharing.share?.invoke(text)
                    onDismiss()
                },
                enabled = text.isNotBlank(),
            ) { Text("Exporter") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

private const val PREVIEW_LINES = 8

@Composable
private fun OffsetDialog(
    offsetMs: Long,
    onOffset: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Décalage des paroles") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Text(offsetText(offsetMs), style = MaterialTheme.typography.headlineSmall)
                Text("Plus : les paroles arrivent plus tôt. Moins : plus tard.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(-500L to "-0,5", -100L to "-0,1", 100L to "+0,1", 500L to "+0,5").forEach { (step, label) ->
                        TextButton(onClick = { onOffset((offsetMs + step).coerceIn(-10_000L, 10_000L)) }) { Text(label) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Terminé") } },
        dismissButton = { TextButton(onClick = { onOffset(0L) }) { Text("Remettre à zéro") } },
    )
}
