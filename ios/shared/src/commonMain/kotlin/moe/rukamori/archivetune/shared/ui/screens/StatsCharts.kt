/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.stats.ArtistStat
import moe.rukamori.archivetune.shared.stats.StatsMode
import moe.rukamori.archivetune.shared.stats.StatsSummary
import moe.rukamori.archivetune.shared.stats.formatListeningTime
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.Thumbnail

@Composable
internal fun tonalButton() =
    ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )

@Composable
private fun StatsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) = Column(
    modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(20.dp),
    content = content,
)

@Composable
internal fun StatsTitle(
    title: String,
    count: String? = null,
    action: (@Composable () -> Unit)? = null,
) = Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (action != null && count != null) Text(count, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (action != null) action() else if (count != null) Text(count, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PeriodChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    arrow: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) scheme.onPrimaryContainer else scheme.onSurface)
        if (arrow) Icon(AppIcons.ExpandMore, contentDescription = null, modifier = Modifier.padding(start = 6.dp).size(16.dp))
    }
}

@Composable
internal fun PeriodCard(
    mode: StatsMode,
    onMode: (StatsMode) -> Unit,
    labels: List<String>,
    chosen: Int,
    onChosen: (Int) -> Unit,
) = StatsCard {
    var open by remember { mutableStateOf(false) }
    Text("Période", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(12.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            PeriodChip(mode.label, selected = false, onClick = { open = true }, arrow = true)
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                StatsMode.entries.forEach { entry ->
                    DropdownMenuItem(text = { Text(entry.label) }, onClick = {
                        open = false
                        onMode(entry)
                    })
                }
            }
        }
        labels.forEachIndexed { index, label -> PeriodChip(label, index == chosen, onClick = { onChosen(index) }) }
    }
}

@Composable
internal fun TotalsCard(summary: StatsSummary) =
    StatsCard {
        val scheme = MaterialTheme.colorScheme
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(scheme.primaryContainer).padding(24.dp)) {
            Text("Durée totale d'écoute", style = MaterialTheme.typography.labelLarge, color = scheme.onPrimaryContainer)
            Spacer(Modifier.height(6.dp))
            Text(formatListeningTime(summary.totalSeconds), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = scheme.onPrimaryContainer)
        }
        HorizontalDivider(Modifier.padding(vertical = 16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf("Nombre total d'écoutes" to summary.plays, "Titres différents" to summary.distinctSongs, "Artistes différents" to summary.distinctArtists).forEach { (label, value) ->
                Column(Modifier.weight(1f)) {
                    Text(value.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = scheme.primary)
                    Text(label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                }
            }
        }
    }

@Composable
internal fun ArtistChart(
    artists: List<ArtistStat>,
    totalSeconds: Long,
) {
    val heard = artists.sumOf { it.seconds }
    if (heard <= 0L) return
    val scheme = MaterialTheme.colorScheme
    val colors = List(artists.size) { Color.hsv((5f + 360f / artists.size * it) % 360f, 0.62f, 0.88f) }
    StatsCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Canvas(Modifier.size(136.dp)) {
                val stroke = size.width * 0.18f
                val gap = if (artists.size > 1) 2f else 0f
                var start = -90f
                artists.forEachIndexed { index, artist ->
                    val sweep = artist.seconds.toFloat() / heard * 360f
                    drawArc(
                        color = colors[index],
                        startAngle = start + gap / 2,
                        sweepAngle = (sweep - gap).coerceAtLeast(0f),
                        useCenter = false,
                        topLeft = Offset(stroke / 2, stroke / 2),
                        size = Size(size.width - stroke, size.height - stroke),
                        style = Stroke(stroke),
                    )
                    start += sweep
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                artists.forEachIndexed { index, artist ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(colors[index]))
                        Text(artist.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("${artist.seconds * 100 / heard} %", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(formatListeningTime(totalSeconds), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = scheme.primary)
                Text("Durée totale d'écoute", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun HighlightCard(
    title: String,
    main: String,
    detail: String,
    thumbnail: String?,
    round: Boolean,
    onClick: (() -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.surfaceContainerLow)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Thumbnail(thumbnail, 80.dp, shape = if (round) CircleShape else RoundedCornerShape(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = scheme.primary)
            Text(main, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Bar(
    share: Float,
    height: Dp,
    color: Color,
    modifier: Modifier,
) = Box(modifier.height(height), contentAlignment = Alignment.BottomCenter) {
    Box(Modifier.fillMaxWidth().height((height * share).coerceAtLeast(2.dp)).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(color))
}

@Composable
internal fun WeekdayChart(
    seconds: List<Long>,
    today: Int,
) = StatsCard {
    val scheme = MaterialTheme.colorScheme
    val most = (seconds.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Text("Écoute par jour", style = MaterialTheme.typography.labelLarge, color = scheme.secondary)
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth()) {
        listOf("Dim", "Lun", "Mar", "Mer", "Jeu", "Ven", "Sam").forEachIndexed { day, label ->
            val color = if (day == today) scheme.primary else scheme.secondaryContainer
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Bar(seconds[day].toFloat() / most, 80.dp, color, Modifier.width(24.dp))
                Spacer(Modifier.height(4.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (day == today) scheme.primary else scheme.onSurfaceVariant,
                    fontWeight = if (day == today) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
internal fun HourChart(seconds: List<Long>) =
    StatsCard {
        val scheme = MaterialTheme.colorScheme
        val most = (seconds.maxOrNull() ?: 0L).coerceAtLeast(1L)
        val peak = seconds.indexOf(most)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Écoute par heure", style = MaterialTheme.typography.labelLarge, color = scheme.secondary)
            if (peak >= 0) Text("Les plus actifs : $peak h", style = MaterialTheme.typography.labelSmall, color = scheme.primary)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            seconds.forEachIndexed { hour, heard ->
                val share = heard.toFloat() / most
                Bar(share, 48.dp, if (hour == peak) scheme.primary else scheme.primaryContainer.copy(alpha = 0.6f + share * 0.4f), Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(0, 6, 12, 18, 24).forEach { Text("${it % 24} h", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant) }
        }
    }

/** Rows that read as one card, with a thin gap between them. */
@Composable
internal fun RankList(
    count: Int,
    row: @Composable (Int) -> Unit,
) = Column(Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    repeat(count) { index -> Box(Modifier.clip(RoundedCornerShape(4.dp))) { row(index) } }
}
