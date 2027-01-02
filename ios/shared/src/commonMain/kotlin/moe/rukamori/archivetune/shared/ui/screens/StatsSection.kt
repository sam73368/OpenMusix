/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.stats.StatsMode
import moe.rukamori.archivetune.shared.podcast.PodcastLibrary
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import moe.rukamori.archivetune.shared.stats.StatsStore
import moe.rukamori.archivetune.shared.stats.formatListeningTime
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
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
    val offset = remember { PodcastLibrary.utcOffsetSec() }
    val now = remember(data) { Clock.System.now().epochSeconds }
    var mode by rememberSaveable { mutableStateOf(StatsMode.CONTINUOUS) }
    var chosen by rememberSaveable { mutableIntStateOf(0) }
    var allSongs by rememberSaveable { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val ranges = remember(data, mode, now) { mode.ranges(data, now, offset) }
    val range = ranges[chosen.coerceIn(ranges.indices)]
    val summary = remember(data, range) { StatsStore.summarizeBetween(data, range.fromSec, range.untilSec, MOST_SONGS, offset) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PeriodCard(mode, onMode = {
            mode = it
            chosen = 0
        }, ranges.map { it.label }, chosen, onChosen = { chosen = it })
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
            TotalsCard(summary)
            val artists = summary.topArtists.take(CHART_ARTISTS)
            StatsTitle("Répartition par artiste", artists.size.toString())
            ArtistChart(artists, summary.totalSeconds)
            summary.topArtists.firstOrNull()?.let { top ->
                HighlightCard(
                    "Votre artiste préféré",
                    top.name,
                    "${top.songs} ${if (top.songs > 1) "titres" else "titre"} • ${formatListeningTime(top.seconds)}",
                    top.thumbnail,
                    round = true,
                    onClick = top.id?.takeIf { it.startsWith("UC") }?.let { id -> { navigator.push(Screen.Artist(id)) } },
                )
            }
            summary.topSongs.firstOrNull()?.let { top ->
                HighlightCard(
                    "Ton titre préféré",
                    top.song.title,
                    "${top.plays} fois • ${formatListeningTime(top.seconds)}",
                    top.song.thumbnail,
                    round = false,
                    onClick = top.song.albumId?.takeIf { it.startsWith("MPRE") }?.let { id -> { navigator.push(Screen.Album(id)) } },
                )
            }
            StatsTitle("Habitudes d'écoute")
            WeekdayChart(summary.byWeekday, StatsStore.weekday(now, offset))
            HourChart(summary.byHour)

            StatsTitle("Meilleurs titres", summary.distinctSongs.toString()) {
                Button(onClick = { player.playQueue(summary.topSongs.map { it.song.toSongItem() }.shuffled(), 0, title = "Meilleurs titres") }, colors = tonalButton()) {
                    Icon(AppIcons.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Lecture aléatoire")
                }
            }
            val shown = if (allSongs) summary.topSongs else summary.topSongs.take(FEW_SONGS)
            RankList(
                shown.size,
            ) { index ->
                val stat = shown[index]
                RankRow(
                    rank = index + 1,
                    thumbnail = stat.song.thumbnail,
                    title = stat.song.title,
                    subtitle = "${stat.plays} fois • ${formatListeningTime(stat.seconds)}",
                    onClick = { player.playQueue(summary.topSongs.map { it.song.toSongItem() }, index, title = "Meilleurs titres") },
                )
            }
            if (summary.topSongs.size > FEW_SONGS) {
                TextButton(onClick = { allSongs = !allSongs }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(if (allSongs) "Afficher seulement les premiers" else "Afficher les ${summary.topSongs.size} titres")
                }
            }

            StatsTitle("Artistes", summary.distinctArtists.toString())
            val topArtists = summary.topArtists.take(FEW_SONGS)
            RankList(topArtists.size) { index ->
                val stat = topArtists[index]
                RankRow(
                    rank = index + 1,
                    thumbnail = stat.thumbnail,
                    title = stat.name,
                    subtitle = "${stat.plays} fois • ${formatListeningTime(stat.seconds)}",
                    round = true,
                    onClick = stat.id?.takeIf { it.startsWith("UC") }?.let { id -> { navigator.push(Screen.Artist(id)) } },
                )
            }

            val albums = summary.topAlbums.take(FEW_SONGS)
            if (albums.isNotEmpty()) {
                StatsTitle("Albums", albums.size.toString())
                RankList(albums.size) { index ->
                    val stat = albums[index]
                    RankRow(
                        rank = index + 1,
                        thumbnail = stat.thumbnail,
                        title = stat.name,
                        subtitle = listOfNotNull(stat.artist, "${stat.plays} fois").joinToString(" • "),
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

private const val MOST_SONGS = 50
private const val FEW_SONGS = 10
private const val CHART_ARTISTS = 5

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
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            rank.toString(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (rank <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(32.dp),
        )
        Thumbnail(thumbnail, 56.dp, shape = if (round) CircleShape else RoundedCornerShape(8.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
