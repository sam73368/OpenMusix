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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.pages.BrowseResult
import moe.rukamori.archivetune.innertube.pages.MoodAndGenres
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.podcast.playItem
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.ErrorBox
import moe.rukamori.archivetune.shared.ui.ItemCard
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.SectionTitle
import moe.rukamori.archivetune.shared.ui.Thumbnail

object MoodsCache {
    private val mutex = Mutex()
    private var cached: List<MoodAndGenres>? = null

    suspend fun load(): Result<List<MoodAndGenres>> =
        mutex.withLock {
            cached?.let { return@withLock Result.success(it) }
            YouTube.moodAndGenres().onSuccess { if (it.isNotEmpty()) cached = it }
        }
}

private object MoodCovers {
    private val covers = mutableMapOf<String, String>()
    private val turns = Semaphore(3)

    private fun key(item: MoodAndGenres.Item) = "${item.endpoint.browseId}:${item.endpoint.params}"

    fun known(item: MoodAndGenres.Item): String? = covers[key(item)]

    suspend fun load(item: MoodAndGenres.Item): String? =
        known(item) ?: turns.withPermit {
            val page = YouTube.browse(item.endpoint.browseId, item.endpoint.params?.takeIf { it.isNotBlank() }).getOrNull()
            (page?.thumbnail ?: page?.items?.firstNotNullOfOrNull { shelf -> shelf.items.firstNotNullOfOrNull { it.thumbnail } })?.also { covers[key(item)] = it }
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
                .background(Color(item.stripeColor).copy(alpha = 0.35f).compositeOver(MaterialTheme.colorScheme.surfaceVariant))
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

/** Big card with a cover of the mood, as on Android's page. */
@Composable
private fun MoodCard(
    item: MoodAndGenres.Item,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val base = Color(item.stripeColor)
    val cover by produceState(MoodCovers.known(item), item) { value = MoodCovers.load(item) }
    Box(
        modifier
            .height(100.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(lerp(base, scheme.primaryContainer, 0.18f), lerp(base, scheme.surfaceContainerHighest, 0.34f))))
            .clickable(onClick = onClick),
    ) {
        Box(Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 12.dp)) { Thumbnail(cover, 80.dp, shape = RoundedCornerShape(16.dp)) }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.38f), Color.Black.copy(alpha = 0.18f), Color.Transparent))))
        Text(
            item.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Black,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 92.dp, bottom = 16.dp),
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
            TextButton(onClick = { navigator.push(Screen.Moods) }) { Text("Tout afficher") }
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
        item { ScreenHeader(title = "Ambiance et genres", onBack = navigator::back) { IconButton(onClick = navigator::goHome) { Icon(AppIcons.Home, contentDescription = "Accueil") } } }
        val current = result
        when {
            current == null -> item { LoadingBox() }
            current.isFailure -> item { ErrorBox(current.exceptionOrNull()?.message.orEmpty(), onRetry = { reload++ }) }
            else ->
                current.getOrThrow().forEachIndexed { index, section ->
                    item(key = "mood-title-$index") { SectionTitle(section.title) }
                    items(section.items.chunked(2), key = { pair -> "mood-$index-${pair.first().title}" }) { pair ->
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pair.forEach { item -> MoodCard(item, onClick = { navigator.openMood(item) }, modifier = Modifier.weight(1f)) }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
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
