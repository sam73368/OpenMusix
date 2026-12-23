/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.podcast.EpisodeAge
import moe.rukamori.archivetune.shared.podcast.EpisodeProgress
import moe.rukamori.archivetune.shared.podcast.PODCAST_FEED_PREFIX
import moe.rukamori.archivetune.shared.podcast.PodcastArea
import moe.rukamori.archivetune.shared.podcast.PodcastCatalog
import moe.rukamori.archivetune.shared.podcast.PodcastEpisodeRef
import moe.rukamori.archivetune.shared.podcast.PodcastLibrary
import moe.rukamori.archivetune.shared.podcast.PodcastShow
import moe.rukamori.archivetune.shared.podcast.PodcastStore
import moe.rukamori.archivetune.shared.podcast.PodcastTexts
import moe.rukamori.archivetune.shared.podcast.PodcastTheme
import moe.rukamori.archivetune.shared.podcast.PodcastsModel
import moe.rukamori.archivetune.shared.podcast.ShowsState
import moe.rukamori.archivetune.shared.podcast.playShow
import moe.rukamori.archivetune.shared.podcast.toSongItem
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.currentSongIdState
import kotlin.time.Clock

private val PagePadding = 16.dp
private const val FEATURED_COUNT = 10
private const val NEW_BADGE_MAX = 9

/** Text over a theme's color. */
private val OnTile = Color.White

/** The Podcasts tab, same page as Android's. */
@Composable
fun PodcastsScreen(
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val model = PodcastsModel.shared
    val library = PodcastLibrary.shared
    val query by model.query.collectAsState()
    val results by model.results.collectAsState()
    val featured by model.featured.collectAsState()
    val themed by model.themed.collectAsState()
    val theme by model.theme.collectAsState()
    val newEpisodes by model.newEpisodes.collectAsState()
    val refreshing by model.refreshing.collectAsState()
    val chosenPage by model.forYou.collectAsState()
    val followed by library.followed.collectAsState()
    val recents by library.recents.collectAsState()
    val area by library.area.collectAsState()
    val progress by PodcastStore.shared.progress.collectAsState()
    val isPlaying by player.isPlaying.collectAsState()
    val currentId = player.currentSongIdState()

    val started =
        remember(recents, progress) { recents.filter { episode -> progress[episode.id]?.let { !it.finished } == true }.take(12) }
    val followedIds = remember(followed) { followed.mapTo(HashSet()) { it.id } }
    LaunchedEffect(followedIds) { model.loadEpisodes(followed) }
    LaunchedEffect(area) { model.showArea(area) }
    // A first visit has nothing of its own to show yet.
    val forYou = chosenPage ?: (followed.isNotEmpty() || started.isNotEmpty())

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val openShow: (PodcastShow) -> Unit = {
        model.forYou.value = forYou
        navigator.push(Screen.Podcast(it.id))
    }
    // A first follow must not swap the page under the finger.
    val toggleFollow: (PodcastShow) -> Unit = {
        model.forYou.value = forYou
        library.toggle(it)
    }
    val play: (PodcastEpisodeRef, List<PodcastEpisodeRef>) -> Unit = { episode, following ->
        player.playShow((listOf(episode) + following).distinctBy { it.id }.map { it.toSongItem() }, 0, episode.showTitle)
    }

    LazyColumn(state = listState, contentPadding = contentPadding) {
        item(key = "header") { ScreenHeader(title = "Balados", onBack = null) }
        item(key = "search") { SearchField(query, model::onQueryChange) }

        val feedAddress = PodcastCatalog.typedFeed(query)
        if (feedAddress != null) {
            item(key = "address") { AddressRow(feedAddress) { navigator.push(Screen.Podcast(PODCAST_FEED_PREFIX + feedAddress)) } }
            return@LazyColumn
        }

        val found = results
        if (found != null) {
            title("results", "Résultats")
            shows("results", found, ranked = false, followedIds, onRetry = { model.onQueryChange(query) }, openShow, toggleFollow)
            return@LazyColumn
        }

        item(key = "pages") { PageSwitch(forYou) { model.forYou.value = it } }

        if (forYou) {
            if (followed.isEmpty() && started.isEmpty()) {
                item(key = "empty") { EmptyForYou { model.forYou.value = false } }
                return@LazyColumn
            }
            if (started.isNotEmpty()) {
                title("continue", "Reprendre l'écoute")
                item(key = "continue_cards") {
                    CardRow(12.dp) {
                        items(started, key = { it.id }) { episode ->
                            ContinueCard(
                                episode = episode,
                                progress = progress[episode.id],
                                playing = isPlaying && currentId == episode.id,
                                onClick = { play(episode, emptyList()) },
                            )
                        }
                    }
                }
            }
            if (followed.isNotEmpty()) {
                val waiting = newEpisodes.filter { it.id !in progress }.groupingBy { it.showId }.eachCount()
                title("followed", "Mes balados")
                item(key = "followed_covers") {
                    CardRow(12.dp) {
                        items(followed, key = { it.id }) { show ->
                            CoverCard(show, 92.dp, badge = newBadge(waiting[show.id] ?: 0)) { openShow(show) }
                        }
                    }
                }
                title("new", "Nouveaux épisodes")
                if (refreshing) {
                    item(key = "new_loading") {
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 4.dp))
                    }
                }
                episodes(newEpisodes, progress, currentId, isPlaying, refreshing, play)
            }
            return@LazyColumn
        }

        item(key = "areas") {
            LazyRow(contentPadding = PaddingValues(horizontal = PagePadding), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(PodcastArea.entries) { entry ->
                    FilterChip(selected = entry == area, onClick = { library.chooseArea(entry) }, label = { Text(entry.label(french = true)) })
                }
            }
        }

        val top = (featured as? ShowsState.Loaded)?.shows.orEmpty()
        if (top.isNotEmpty()) {
            title("featured", "À la une")
            item(key = "featured_covers") {
                CardRow(16.dp) {
                    items(top.take(FEATURED_COUNT), key = { it.id }) { show -> CoverCard(show, 152.dp) { openShow(show) } }
                }
            }
        }
        title("themes", "Thèmes")
        item(key = "theme_tiles") {
            ThemeTiles(selected = theme) { picked ->
                val next = picked.takeIf { it != theme }
                model.showTheme(next)
                if (next != null) {
                    // The list changes below the tiles: bring it into view.
                    val index = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "themes" || it.key == "theme_tiles" }?.index
                    if (index != null) scope.launch { listState.animateScrollToItem(index) }
                }
            }
        }
        title("list_title", theme?.label(french = true) ?: if (area == PodcastArea.QUEBEC) "Balados du Québec" else "Les plus écoutés")
        shows(
            key = "list",
            state = if (theme == null) featured else themed,
            // Québec has no chart: a rank there would be invented.
            ranked = area != PodcastArea.QUEBEC,
            followedIds = followedIds,
            onRetry = { if (theme == null) model.showArea(area) else model.showTheme(theme) },
            onOpen = openShow,
            onToggleFollow = toggleFollow,
        )
    }
}

private fun newBadge(count: Int): String? =
    when {
        count <= 0 -> null
        count > NEW_BADGE_MAX -> "$NEW_BADGE_MAX+"
        else -> count.toString()
    }

private fun LazyListScope.title(
    key: String,
    text: String,
) {
    item(key = key) {
        Text(
            text,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = PagePadding, end = PagePadding, top = 24.dp, bottom = 8.dp),
        )
    }
}

private fun Modifier.roundedClickable(
    corner: Dp,
    onClick: () -> Unit,
): Modifier = clip(RoundedCornerShape(corner)).clickable(onClick = onClick)

@Composable
private fun CardRow(
    gap: Dp,
    content: LazyListScope.() -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = PagePadding, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(gap),
        content = content,
    )
}

@Composable
private fun SearchField(
    query: String,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        placeholder = { Text("Balado, sujet ou adresse RSS", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
        trailingIcon =
            if (query.isNotEmpty()) {
                { IconButton(onClick = { onChange("") }) { Icon(AppIcons.Close, contentDescription = "Effacer") } }
            } else {
                null
            },
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 4.dp),
    )
}

@Composable
private fun AddressRow(
    address: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().padding(8.dp).roundedClickable(16.dp, onClick).padding(8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
        ) {
            Icon(AppIcons.Podcasts, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text("Ouvrir cette adresse RSS", style = MaterialTheme.typography.titleMedium)
            Text(
                text = address,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PageSwitch(
    forYou: Boolean,
    onSelect: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = PagePadding, vertical = 8.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(4.dp),
    ) {
        listOf(true to "Pour toi", false to "Découvrir").forEach { (page, label) ->
            val selected = page == forYou
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                        .roundedClickable(20.dp) { onSelect(page) }
                        .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun EmptyForYou(onDiscover: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
    ) {
        Icon(
            imageVector = AppIcons.Podcasts,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        )
        Text(
            text = "Tes balados seront ici",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            text = "Suis un balado pour voir ses nouveaux épisodes et reprendre là où tu étais rendu.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        Button(onClick = onDiscover) { Text("Découvrir") }
    }
}

/** An episode to pick up again: what is left matters more than its date. */
@Composable
private fun ContinueCard(
    episode: PodcastEpisodeRef,
    progress: EpisodeProgress?,
    playing: Boolean,
    onClick: () -> Unit,
) {
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val tint = MaterialTheme.colorScheme.primaryContainer
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier
                .width(320.dp)
                .roundedClickable(24.dp, onClick)
                .background(remember(base, tint) { Brush.linearGradient(listOf(lerp(base, tint, 0.6f), base)) })
                .padding(12.dp),
    ) {
        PodcastArtwork(episode.artwork, 96.dp, 16.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = episode.showTitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = episode.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    if (progress != null && progress.durationMs > 0L) {
                        LinearProgressIndicator(
                            progress = { progress.fraction },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                        )
                        Text(
                            text = minutesLeft(progress),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                PlayCircle(playing, 40.dp, strong = true)
            }
        }
    }
}

@Composable
private fun CoverCard(
    show: PodcastShow,
    size: Dp,
    badge: String? = null,
    onClick: () -> Unit,
) {
    Column(Modifier.width(size).roundedClickable(16.dp, onClick)) {
        Box {
            PodcastArtwork(show.artwork, size, 16.dp)
            if (badge != null) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            text = show.title,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
        )
        Text(
            text = show.author,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
        )
    }
}

@Composable
private fun ThemeTiles(
    selected: PodcastTheme?,
    onSelect: (PodcastTheme) -> Unit,
) {
    // Two rows: twice the themes in view for the same height.
    val columns = remember { PodcastTheme.entries.chunked(2) }
    LazyRow(
        contentPadding = PaddingValues(horizontal = PagePadding, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(columns, key = { it.first().name }) { pair ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { theme ->
                    val color = Color(0xFF000000L or theme.color.toLong())
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier
                                .width(144.dp)
                                .height(56.dp)
                                .roundedClickable(16.dp) { onSelect(theme) }
                                .background(Brush.linearGradient(listOf(color, lerp(color, Color.Black, 0.35f))))
                                .then(
                                    if (theme == selected) {
                                        Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(16.dp))
                                    } else {
                                        Modifier
                                    },
                                ).padding(horizontal = 12.dp),
                    ) {
                        Text(
                            text = theme.label(french = true),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = OnTile,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (theme == selected) {
                            Icon(
                                imageVector = AppIcons.Check,
                                contentDescription = null,
                                tint = OnTile,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.shows(
    key: String,
    state: ShowsState,
    ranked: Boolean,
    followedIds: Set<String>,
    onRetry: () -> Unit,
    onOpen: (PodcastShow) -> Unit,
    onToggleFollow: (PodcastShow) -> Unit,
) {
    when (state) {
        ShowsState.Loading ->
            item(key = "${key}_loading") { LoadingBox() }

        ShowsState.Failed ->
            item(key = "${key}_failed") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 8.dp),
                ) {
                    Text(
                        text = "Les balados n'ont pas pu être chargés.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetry) { Text("Réessayer") }
                }
            }

        is ShowsState.Loaded -> {
            if (state.shows.isEmpty()) {
                item(key = "${key}_none") { Message("Aucun balado trouvé.") }
            }
            itemsIndexed(state.shows, key = { _, show -> "${key}_${show.id}" }) { index, show ->
                ShowRow(
                    show = show,
                    rank = if (ranked) index + 1 else null,
                    followed = show.id in followedIds,
                    onToggleFollow = { onToggleFollow(show) },
                    onClick = { onOpen(show) },
                )
            }
        }
    }
}

@Composable
private fun Message(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = PagePadding, vertical = 8.dp),
    )
}

@Composable
private fun ShowRow(
    show: PodcastShow,
    rank: Int?,
    followed: Boolean,
    onToggleFollow: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .roundedClickable(16.dp, onClick)
                .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        if (rank != null) {
            Text(
                text = rank.toString(),
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = if (rank <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.width(32.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        PodcastArtwork(show.artwork, 64.dp, 12.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(show.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                text = listOf(show.author, show.theme?.label(french = true).orEmpty()).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onToggleFollow) {
            Icon(
                imageVector = if (followed) AppIcons.Check else AppIcons.Add,
                contentDescription = if (followed) "Ne plus suivre" else "Suivre",
                tint = if (followed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun LazyListScope.episodes(
    episodes: List<PodcastEpisodeRef>,
    progress: Map<String, EpisodeProgress>,
    nowPlayingId: String?,
    isPlaying: Boolean,
    loading: Boolean,
    onPlay: (PodcastEpisodeRef, List<PodcastEpisodeRef>) -> Unit,
) {
    val waiting = episodes.filterNot { progress[it.id]?.finished == true }
    if (waiting.isEmpty()) {
        if (!loading) item(key = "new_none") { Message("Aucun nouvel épisode depuis 30 jours.") }
        return
    }
    val now = Clock.System.now().epochSeconds
    val offset = PodcastLibrary.utcOffsetSec()
    waiting.groupBy { PodcastTexts.age(it.publishedAt, now, offset) }.forEach { (age, group) ->
        item(key = "age_$age") {
            Text(
                text =
                    when (age) {
                        EpisodeAge.TODAY -> "Aujourd'hui"
                        EpisodeAge.WEEK -> "Cette semaine"
                        EpisodeAge.OLDER -> "Plus tôt"
                    },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = PagePadding, vertical = 8.dp),
            )
        }
        items(group, key = { "new_${it.id}" }) { episode ->
            EpisodeRow(
                episode = episode,
                details =
                    listOf(
                        if (age == EpisodeAge.TODAY) "" else PodcastTexts.date(episode.publishedAt, now, offset, french = true),
                        progress[episode.id]?.takeIf { it.durationMs > 0L }?.let { minutesLeft(it) }
                            ?: PodcastTexts.duration(episode.durationSec),
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                progress = progress[episode.id],
                playing = isPlaying && nowPlayingId == episode.id,
                onClick = { onPlay(episode, waiting.dropWhile { it.id != episode.id }.take(30)) },
            )
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: PodcastEpisodeRef,
    details: String,
    progress: EpisodeProgress?,
    playing: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .roundedClickable(16.dp, onClick)
                .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        PodcastArtwork(episode.artwork, 64.dp, 12.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = episode.showTitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(episode.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (details.isNotBlank()) {
                Text(
                    text = details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (progress != null && progress.durationMs > 0L) {
                LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
            }
        }
        PlayCircle(playing, 40.dp, strong = playing)
    }
}
