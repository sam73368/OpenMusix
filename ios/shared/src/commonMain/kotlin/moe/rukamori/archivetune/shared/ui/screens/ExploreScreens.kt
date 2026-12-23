/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.pages.BrowseResult
import moe.rukamori.archivetune.innertube.pages.MoodAndGenres
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.podcast.playItem
import moe.rukamori.archivetune.shared.ui.ErrorBox
import moe.rukamori.archivetune.shared.ui.ItemCard
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.SectionTitle

object MoodsCache {
    private val mutex = Mutex()
    private var cached: List<MoodAndGenres>? = null

    suspend fun load(): Result<List<MoodAndGenres>> =
        mutex.withLock {
            cached?.let { return@withLock Result.success(it) }
            YouTube.moodAndGenres().onSuccess { if (it.isNotEmpty()) cached = it }
        }
}

private const val EXPLORE_TILE_COUNT = 8

fun Navigator.openMood(item: MoodAndGenres.Item) {
    push(Screen.Browse(item.endpoint.browseId, item.endpoint.params?.takeIf { it.isNotBlank() }, item.title))
}

@Composable
private fun MoodTile(
    item: MoodAndGenres.Item,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .height(52.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(6.dp).fillMaxHeight().background(Color(item.stripeColor)))
        Text(
            item.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
    }
}

@Composable
private fun MoodGrid(
    items: List<MoodAndGenres.Item>,
    onClick: (MoodAndGenres.Item) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { item -> MoodTile(item, onClick = { onClick(item) }, modifier = Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun SearchExplorePanel(navigator: Navigator) {
    var moods by remember { mutableStateOf<List<MoodAndGenres>?>(null) }
    LaunchedEffect(Unit) { moods = MoodsCache.load().getOrNull() }
    val tiles = moods.orEmpty().flatMap { it.items }.take(EXPLORE_TILE_COUNT)
    if (tiles.isEmpty()) return
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Explorer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TextButton(onClick = { navigator.push(Screen.Moods) }) { Text("Tout voir") }
        }
        MoodGrid(tiles, onClick = navigator::openMood)
    }
}

@Composable
fun MoodsScreen(
    navigator: Navigator,
    contentPadding: PaddingValues,
) {
    var reload by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<Result<List<MoodAndGenres>>?>(null) }
    LaunchedEffect(reload) {
        result = null
        result = MoodsCache.load()
    }
    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = "Humeurs et genres", onBack = navigator::back) }
        val current = result
        when {
            current == null -> item { LoadingBox() }
            current.isFailure -> item { ErrorBox(current.exceptionOrNull()?.message.orEmpty(), onRetry = { reload++ }) }
            else ->
                current.getOrThrow().forEachIndexed { index, section ->
                    item(key = "mood-title-$index") { SectionTitle(section.title) }
                    item(key = "mood-grid-$index") { MoodGrid(section.items, onClick = navigator::openMood) }
                }
        }
    }
}

@Composable
fun BrowseScreen(
    screen: Screen.Browse,
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    var reload by remember { mutableIntStateOf(0) }
    var result by remember(screen) { mutableStateOf<Result<BrowseResult>?>(null) }
    LaunchedEffect(screen, reload) {
        result = null
        result = YouTube.browse(screen.browseId, screen.params)
    }
    LazyColumn(contentPadding = contentPadding) {
        val current = result
        item { ScreenHeader(title = current?.getOrNull()?.title ?: screen.title, onBack = navigator::back) }
        when {
            current == null -> item { LoadingBox() }
            current.isFailure -> item { ErrorBox(current.exceptionOrNull()?.message.orEmpty(), onRetry = { reload++ }) }
            else -> {
                val sections = current.getOrThrow().items.filter { it.items.isNotEmpty() }
                if (sections.isEmpty()) item { EmptyText("Rien à afficher pour le moment.") }
                sections.forEachIndexed { index, section ->
                    section.title?.let { title -> item(key = "browse-title-$index") { SectionTitle(title) } }
                    item(key = "browse-row-$index") {
                        LazyRow(contentPadding = PaddingValues(horizontal = 10.dp)) {
                            items(section.items.distinctBy { it.id }, key = { it.id }) { item ->
                                ItemCard(item = item, onClick = { if (!navigator.open(item)) player.playItem(item, section.items) })
                            }
                        }
                    }
                }
            }
        }
    }
}
