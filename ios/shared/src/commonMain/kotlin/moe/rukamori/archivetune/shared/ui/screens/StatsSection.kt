/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.stats.LocalStats
import moe.rukamori.archivetune.shared.stats.StatsPeriod
import moe.rukamori.archivetune.shared.stats.StatsStore
import moe.rukamori.archivetune.shared.stats.formatListeningTime
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.SectionTitle
import moe.rukamori.archivetune.shared.ui.Thumbnail
import kotlin.time.Clock

@Composable
fun StatsContent(
    navigator: Navigator,
    player: PlayerController,
) {
    val stats = LocalStats.current
    val data by stats.data.collectAsState()
    val settings by LocalSettings.current.settings.collectAsState()
    var period by rememberSaveable { mutableStateOf(StatsPeriod.MONTH) }
    var confirmClear by remember { mutableStateOf(false) }
    val summary = remember(data, period) { StatsStore.summarize(data, period, Clock.System.now().epochSeconds, 10) }

    Column(Modifier.fillMaxWidth()) {
        FilledTonalButton(
            onClick = { navigator.push(Screen.YearInMusic) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        ) { Text("Mon année en musique") }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatsPeriod.entries.forEach { entry ->
                FilterChip(selected = period == entry, onClick = { period = entry }, label = { Text(entry.label) })
            }
        }
        if (!settings.recordHistory) {
            Text(
                "L'historique d'écoute est désactivé dans les réglages : les nouvelles écoutes ne sont pas comptées.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (summary.plays == 0) {
            Text(
                "Aucune écoute pour cette période. Une chanson compte après 30 secondes d'écoute.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(32.dp),
            )
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatTile("Temps d'écoute", formatListeningTime(summary.totalSeconds), Modifier.weight(1f))
                StatTile("Écoutes", summary.plays.toString(), Modifier.weight(1f))
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatTile("Chansons", summary.distinctSongs.toString(), Modifier.weight(1f))
                StatTile("Artistes", summary.distinctArtists.toString(), Modifier.weight(1f))
            }

            SectionTitle("Chansons les plus écoutées")
            summary.topSongs.forEachIndexed { index, stat ->
                RankRow(
                    rank = index + 1,
                    thumbnail = stat.song.thumbnail,
                    title = stat.song.title,
                    subtitle = listOf(stat.song.artists.joinToString { it.name }, playsText(stat.plays)).filter { it.isNotBlank() }.joinToString(" • "),
                    onClick = { player.playQueue(summary.topSongs.map { it.song.toSongItem() }, index, title = "Les plus écoutées") },
                )
            }

            SectionTitle("Artistes")
            summary.topArtists.forEachIndexed { index, stat ->
                RankRow(
                    rank = index + 1,
                    thumbnail = stat.thumbnail,
                    title = stat.name,
                    subtitle = "${playsText(stat.plays)} • ${formatListeningTime(stat.seconds)}",
                    round = true,
                    onClick = stat.id?.takeIf { it.startsWith("UC") }?.let { id -> { navigator.push(Screen.Artist(id)) } },
                )
            }

            if (summary.topAlbums.isNotEmpty()) {
                SectionTitle("Albums")
                summary.topAlbums.forEachIndexed { index, stat ->
                    RankRow(
                        rank = index + 1,
                        thumbnail = stat.thumbnail,
                        title = stat.name,
                        subtitle = listOfNotNull(stat.artist, playsText(stat.plays)).joinToString(" • "),
                        onClick = stat.id?.takeIf { it.startsWith("MPRE") }?.let { id -> { navigator.push(Screen.Album(id)) } },
                    )
                }
            }

            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.End) {
                OutlinedButton(onClick = { confirmClear = true }) { Text("Effacer les statistiques") }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Effacer les statistiques ?") },
            text = { Text("Toutes les écoutes comptées sur cet iPhone seront oubliées.") },
            confirmButton = {
                TextButton(onClick = {
                    stats.clear()
                    confirmClear = false
                }) { Text("Effacer") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Annuler") } },
        )
    }
}

private fun playsText(plays: Int): String = if (plays > 1) "$plays écoutes" else "1 écoute"

@Composable
private fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = modifier) {
        Column(Modifier.padding(14.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RankRow(
    rank: Int,
    thumbnail: String?,
    title: String,
    subtitle: String,
    round: Boolean = false,
    onClick: (() -> Unit)?,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            rank.toString(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (rank <= 3) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(32.dp),
        )
        Thumbnail(thumbnail, 48.dp, shape = if (round) CircleShape else RoundedCornerShape(8.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
