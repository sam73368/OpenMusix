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
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import moe.rukamori.archivetune.innertube.models.EpisodeItem
import moe.rukamori.archivetune.innertube.pages.BrowseResult
import moe.rukamori.archivetune.innertube.pages.MoodAndGenres
import moe.rukamori.archivetune.innertube.pages.PodcastPage
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.podcast.EpisodeProgress
import moe.rukamori.archivetune.shared.podcast.PodcastStore
import moe.rukamori.archivetune.shared.podcast.playEpisodes
import moe.rukamori.archivetune.shared.podcast.playItem
import moe.rukamori.archivetune.shared.podcast.podcastShowKey
import moe.rukamori.archivetune.shared.podcast.toSongItem
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.ErrorBox
import moe.rukamori.archivetune.shared.ui.ItemCard
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.SectionTitle
import moe.rukamori.archivetune.shared.ui.Thumbnail
import moe.rukamori.archivetune.shared.ui.currentSongIdState
import moe.rukamori.archivetune.shared.ui.formatDuration
import moe.rukamori.archivetune.shared.ui.player.formatSpeed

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

@Composable
fun PodcastScreen(
    screen: Screen.Podcast,
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    var reload by remember { mutableIntStateOf(0) }
    var page by remember(screen) { mutableStateOf<PodcastPage?>(null) }
    var error by remember(screen) { mutableStateOf<String?>(null) }
    var episodes by remember(screen) { mutableStateOf<List<EpisodeItem>>(emptyList()) }
    var continuation by remember(screen) { mutableStateOf<String?>(null) }
    var loadingMore by remember(screen) { mutableStateOf(false) }
    var expanded by remember(screen) { mutableStateOf(false) }
    val currentId = player.currentSongIdState()
    val progress by PodcastStore.shared.progress.collectAsState()
    val speeds by PodcastStore.shared.speeds.collectAsState()
    val appSpeed by player.speed.collectAsState()

    LaunchedEffect(screen, reload) {
        error = null
        YouTube
            .podcast(screen.browseId)
            .onSuccess {
                page = it
                episodes = it.episodes
                continuation = it.continuation
            }.onFailure { error = it.message ?: it.toString() }
    }
    LaunchedEffect(continuation, loadingMore) {
        val token = continuation ?: return@LaunchedEffect
        if (!loadingMore) return@LaunchedEffect
        YouTube
            .podcastContinuation(token)
            .onSuccess { next ->
                episodes = (episodes + next.episodes).distinctBy { it.id }
                continuation = next.continuation
            }.onFailure { continuation = null }
        loadingMore = false
    }

    LazyColumn(contentPadding = contentPadding) {
        val current = page
        item { ScreenHeader(title = current?.podcast?.title ?: "Podcast", onBack = navigator::back) }
        when {
            error != null -> item { ErrorBox(error.orEmpty(), onRetry = { reload++ }) }
            current == null -> item { LoadingBox() }
            else -> {
                item {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Thumbnail(current.podcast.thumbnail, 200.dp, shape = RoundedCornerShape(16.dp))
                        Spacer(Modifier.height(12.dp))
                        Text(current.podcast.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        current.podcast.author?.name?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                        current.description?.takeIf { it.isNotBlank() }?.let { description ->
                            Spacer(Modifier.height(8.dp))
                            Text(
                                description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (expanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable { expanded = !expanded },
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { player.playEpisodes(episodes, 0, current.podcast.title) }, enabled = episodes.isNotEmpty()) {
                                Icon(AppIcons.Play, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Dernier épisode")
                            }
                            OutlinedButton(onClick = { player.playEpisodes(episodes.reversed(), 0, current.podcast.title) }, enabled = episodes.isNotEmpty()) {
                                Text("Depuis le début")
                            }
                        }
                    }
                }
                episodes.firstOrNull()?.toSongItem()?.podcastShowKey()?.let { show ->
                    item {
                        val playingShow = player.currentSong?.podcastShowKey() == show
                        ChoiceChips(
                            title = "Vitesse de cette émission",
                            choices = PodcastStore.speedOptions.map { it to formatSpeed(it) },
                            selected = speeds[show] ?: if (playingShow) appSpeed else 1f,
                        ) { speed ->
                            PodcastStore.shared.setSpeed(show, speed)
                            player.refreshSpeed()
                        }
                    }
                }
                item { SectionTitle("Épisodes") }
                if (episodes.isEmpty()) item { EmptyText("Ce podcast n'a pas encore d'épisode.") }
                items(episodes, key = { "ep-${it.id}" }) { episode ->
                    EpisodeRow(
                        episode = episode,
                        isCurrent = currentId == episode.id,
                        progress = progress[episode.id],
                        onClick = { player.playEpisodes(episodes, episodes.indexOf(episode), current.podcast.title) },
                    )
                }
                if (continuation != null) {
                    item(key = "more") {
                        LaunchedEffect(continuation) { loadingMore = true }
                        LoadingBox()
                    }
                }
            }
        }
    }
}

private fun progressText(progress: EpisodeProgress): String {
    if (progress.finished) return "Écouté"
    if (progress.durationMs <= 0L) return "Commencé"
    val minutes = ((progress.durationMs - progress.positionMs + 59_999L) / 60_000L).coerceAtLeast(1L)
    return if (minutes > 1L) "$minutes min restantes" else "1 min restante"
}

@Composable
private fun EpisodeRow(
    episode: EpisodeItem,
    isCurrent: Boolean,
    progress: EpisodeProgress?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Thumbnail(episode.thumbnail, 64.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                episode.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(episode.dateText, episode.durationText ?: episode.duration?.let { formatDuration(it * 1000L) }).joinToString(" • ")
            if (meta.isNotBlank()) {
                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            progress?.let {
                Text(progressText(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                if (!it.finished && it.durationMs > 0L) {
                    LinearProgressIndicator(progress = { it.fraction }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                }
            }
            episode.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
