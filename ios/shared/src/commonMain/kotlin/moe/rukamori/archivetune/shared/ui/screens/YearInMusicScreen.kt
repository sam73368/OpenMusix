/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.ui.ImageSharing
import moe.rukamori.archivetune.shared.stats.LocalStats
import moe.rukamori.archivetune.shared.stats.StatsSummary
import moe.rukamori.archivetune.shared.stats.YearInMusic
import moe.rukamori.archivetune.shared.stats.formatListeningTime
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.OpenMusixCyan
import moe.rukamori.archivetune.shared.ui.OpenMusixNavy
import moe.rukamori.archivetune.shared.ui.OpenMusixPink
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.Thumbnail
import kotlin.time.Clock

private enum class RecapCard { INTRO, TOTALS, TOP_SONG, ARTISTS, ALBUMS, SUMMARY }

@Composable
fun YearInMusicScreen(
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val data by LocalStats.current.data.collectAsState()
    val scope = rememberCoroutineScope()
    val now = remember { Clock.System.now().epochSeconds }
    val years = remember(data) { YearInMusic.availableYears(data, now) }
    var year by remember { mutableIntStateOf(YearInMusic.yearOf(now)) }
    val summary = remember(data, year) { YearInMusic.summary(data, year) }
    val cards =
        remember(summary) {
            if (summary.plays == 0) {
                emptyList()
            } else {
                buildList {
                    add(RecapCard.INTRO)
                    add(RecapCard.TOTALS)
                    if (summary.topSongs.isNotEmpty()) add(RecapCard.TOP_SONG)
                    if (summary.topArtists.isNotEmpty()) add(RecapCard.ARTISTS)
                    if (summary.topAlbums.isNotEmpty()) add(RecapCard.ALBUMS)
                    add(RecapCard.SUMMARY)
                }
            }
        }

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        ScreenHeader(title = "Mon année en musique", onBack = navigator::back)
        if (years.size > 1) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                years.forEach { entry ->
                    FilterChip(selected = entry == year, onClick = { year = entry }, label = { Text(entry.toString()) })
                }
            }
        }
        if (cards.isEmpty()) {
            RecapFrame(Modifier.padding(16.dp)) {
                Text(year.toString(), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                Text("Pas encore d'écoutes pour cette année.", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text("Une chanson compte après 30 secondes d'écoute.", color = Color.White.copy(alpha = 0.8f))
            }
            return@Column
        }
        val pagerState = rememberPagerState(pageCount = { cards.size })
        HorizontalPager(
            state = pagerState,
            key = { "$year-${cards[it]}" },
            contentPadding = PaddingValues(horizontal = 24.dp),
            pageSpacing = 12.dp,
            modifier = Modifier.weight(1f, fill = false),
        ) { page ->
            val layer = rememberGraphicsLayer()
            Box {
            RecapFrame(
                Modifier.padding(vertical = 12.dp).drawWithContent {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                },
            ) {
                when (cards[page]) {
                    RecapCard.INTRO -> IntroCard(year, summary)
                    RecapCard.TOTALS -> TotalsCard(summary)
                    RecapCard.TOP_SONG ->
                        TopSongCard(summary) {
                            player.playQueue(summary.topSongs.map { it.song.toSongItem() }, 0, title = "Mon année $year")
                        }
                    RecapCard.ARTISTS ->
                        RankedCard(
                            label = "Tes artistes de l'année",
                            rows = summary.topArtists.map { RankedEntry(it.name, "${it.plays} écoutes • ${formatListeningTime(it.seconds)}", it.thumbnail, round = true, id = it.id?.takeIf { id -> id.startsWith("UC") }) },
                            onOpen = { id -> navigator.push(Screen.Artist(id)) },
                        )
                    RecapCard.ALBUMS ->
                        RankedCard(
                            label = "Tes albums de l'année",
                            rows = summary.topAlbums.map { RankedEntry(it.name, listOfNotNull(it.artist, "${it.plays} écoutes").joinToString(" • "), it.thumbnail, round = false, id = it.id?.takeIf { id -> id.startsWith("MPRE") }) },
                            onOpen = { id -> navigator.push(Screen.Album(id)) },
                        )
                    RecapCard.SUMMARY -> SummaryCard(year, summary)
                }
            }
                ImageSharing.share?.let { share ->
                    TextButton(
                        onClick = { scope.launch { share(layer.toImageBitmap(), "OpenMusix-$year.png") } },
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                        modifier = Modifier.align(Alignment.TopEnd).padding(top = 20.dp, end = 12.dp),
                    ) { Text("Partager") }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.Center) {
            repeat(cards.size) { index ->
                Box(
                    Modifier
                        .padding(3.dp)
                        .size(if (index == pagerState.currentPage) 10.dp else 7.dp)
                        .clip(CircleShape)
                        .background(if (index == pagerState.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                )
            }
        }
    }
}

private data class RankedEntry(
    val title: String,
    val subtitle: String,
    val thumbnail: String?,
    val round: Boolean,
    val id: String?,
)

@Composable
private fun RecapFrame(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .aspectRatio(0.62f)
                .clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(OpenMusixNavy, Color(0xFF1C2A55), OpenMusixPink.copy(alpha = 0.55f))))
                .padding(24.dp),
        content = content,
    )
}

@Composable
private fun BigNumber(
    value: String,
    label: String,
) {
    Text(value, color = OpenMusixCyan, fontSize = 40.sp, fontWeight = FontWeight.Black)
    Text(label, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun ColumnScope.IntroCard(
    year: Int,
    summary: StatsSummary,
) {
    Spacer(Modifier.weight(1f))
    Text("OpenMusix", color = OpenMusixCyan, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(year.toString(), color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Black)
    Text("Ton année en musique", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(16.dp))
    Text(
        "${summary.plays} écoutes, ${summary.distinctSongs} chansons et ${summary.distinctArtists} artistes. Glisse pour voir ton récap.",
        color = Color.White.copy(alpha = 0.85f),
        style = MaterialTheme.typography.bodyLarge,
    )
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.TotalsCard(summary: StatsSummary) {
    Text("Temps d'écoute", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.weight(1f))
    BigNumber("${summary.totalSeconds / 60}", "minutes d'écoute")
    Spacer(Modifier.height(20.dp))
    BigNumber(summary.plays.toString(), "chansons écoutées")
    Spacer(Modifier.height(20.dp))
    summary.topArtists.firstOrNull()?.let { BigNumber(it.name, "ton artiste numéro 1") }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.TopSongCard(
    summary: StatsSummary,
    onPlay: () -> Unit,
) {
    val top = summary.topSongs.first()
    Text("Ta chanson de l'année", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.weight(1f))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Thumbnail(top.song.thumbnail, 200.dp, modifier = Modifier.clickable(onClick = onPlay), shape = RoundedCornerShape(20.dp))
    }
    Spacer(Modifier.height(16.dp))
    Text(top.song.title, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(top.song.artists.joinToString { it.name }, color = OpenMusixCyan, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(8.dp))
    Text("${top.plays} écoutes • ${formatListeningTime(top.seconds)}", color = Color.White.copy(alpha = 0.8f))
    Spacer(Modifier.weight(1f))
    Text("Touche la pochette pour écouter ton top 5.", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ColumnScope.RankedCard(
    label: String,
    rows: List<RankedEntry>,
    onOpen: (String) -> Unit,
) {
    Text(label, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.weight(1f))
    rows.forEachIndexed { index, row ->
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(row.id?.let { id -> Modifier.clickable { onOpen(id) } } ?: Modifier)
                    .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${index + 1}", color = if (index == 0) OpenMusixCyan else Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(36.dp))
            Thumbnail(row.thumbnail, 52.dp, shape = if (row.round) CircleShape else RoundedCornerShape(10.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(row.title, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(row.subtitle, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.SummaryCard(
    year: Int,
    summary: StatsSummary,
) {
    Text("Récap $year", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        SummaryColumn("Chansons", summary.topSongs.map { it.song.title }, Modifier.weight(1f))
        SummaryColumn("Artistes", summary.topArtists.map { it.name }, Modifier.weight(1f))
    }
    Spacer(Modifier.weight(1f))
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Minutes", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
            Text("${summary.totalSeconds / 60}", color = OpenMusixCyan, fontSize = 28.sp, fontWeight = FontWeight.Black)
        }
        Column(Modifier.weight(1f)) {
            Text("Écoutes", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
            Text(summary.plays.toString(), color = OpenMusixCyan, fontSize = 28.sp, fontWeight = FontWeight.Black)
        }
    }
    Spacer(Modifier.height(12.dp))
    Text("OpenMusix", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun SummaryColumn(
    title: String,
    entries: List<String>,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(title, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(6.dp))
        entries.take(5).forEachIndexed { index, entry ->
            Text("${index + 1}. $entry", color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
