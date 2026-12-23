/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.EpisodeItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.download.DownloadState
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.podcast.EpisodeProgress
import moe.rukamori.archivetune.shared.podcast.PodcastFeed
import moe.rukamori.archivetune.shared.podcast.PodcastLibrary
import moe.rukamori.archivetune.shared.podcast.PodcastShow
import moe.rukamori.archivetune.shared.podcast.PodcastStore
import moe.rukamori.archivetune.shared.podcast.PodcastTexts
import moe.rukamori.archivetune.shared.podcast.isPodcastFeedId
import moe.rukamori.archivetune.shared.podcast.playShow
import moe.rukamori.archivetune.shared.podcast.podcastShowKey
import moe.rukamori.archivetune.shared.podcast.toRef
import moe.rukamori.archivetune.shared.podcast.toSongItem
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.ErrorBox
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.currentSongIdState
import moe.rukamori.archivetune.shared.ui.formatDuration
import moe.rukamori.archivetune.shared.ui.player.formatSpeed
import kotlin.time.Clock

private class ShownEpisode(
    val song: SongItem,
    val description: String,
    val date: String,
    val duration: String,
)

private class ShownShow(
    val title: String,
    val author: String,
    val artwork: String,
    val description: String,
)

private fun EpisodeItem.toShown() =
    ShownEpisode(
        song = toSongItem(),
        description = description.orEmpty(),
        date = dateText.orEmpty(),
        duration = durationText ?: duration?.let { formatDuration(it * 1000L) }.orEmpty(),
    )

private fun PodcastFeed.shownEpisodes(
    showId: String,
    show: PodcastShow?,
): List<ShownEpisode> {
    val now = Clock.System.now().epochSeconds
    val offset = PodcastLibrary.utcOffsetSec()
    return episodes.map { episode ->
        ShownEpisode(
            song = episode.toRef(showId, this, show).toSongItem(),
            description = episode.description,
            date = PodcastTexts.date(episode.publishedAt, now, offset, french = true),
            duration = PodcastTexts.duration(episode.durationSec),
        )
    }
}

private enum class EpisodeFilter(
    val label: String,
) {
    ALL("Tous"),
    UNPLAYED("Non écoutés"),
    STARTED("Commencés"),
}

/** A show: from its RSS feed, or from YouTube Music. */
@Composable
fun PodcastScreen(
    screen: Screen.Podcast,
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val library = PodcastLibrary.shared
    var reload by remember { mutableIntStateOf(0) }
    var show by remember(screen) { mutableStateOf<ShownShow?>(null) }
    var error by remember(screen) { mutableStateOf<String?>(null) }
    var episodes by remember(screen) { mutableStateOf<List<ShownEpisode>>(emptyList()) }
    var continuation by remember(screen) { mutableStateOf<String?>(null) }
    var loadingMore by remember(screen) { mutableStateOf(false) }
    var filter by remember(screen) { mutableStateOf(EpisodeFilter.ALL) }
    var oldestFirst by remember(screen) { mutableStateOf(false) }
    val currentId = player.currentSongIdState()
    val isPlaying by player.isPlaying.collectAsState()
    val followed by library.followed.collectAsState()
    val progress by PodcastStore.shared.progress.collectAsState()
    val speeds by PodcastStore.shared.speeds.collectAsState()
    val appSpeed by player.speed.collectAsState()

    LaunchedEffect(screen, reload) {
        error = null
        if (screen.browseId.isPodcastFeedId()) {
            val feed = PodcastLibrary.directory.feed(screen.browseId)
            if (feed == null) {
                error = "le flux de ce balado n'a pas pu être lu"
                return@LaunchedEffect
            }
            val known = followed.firstOrNull { it.id == screen.browseId }
            episodes = feed.shownEpisodes(screen.browseId, known)
            show = ShownShow(feed.title, feed.author, feed.artwork, feed.description)
            return@LaunchedEffect
        }
        YouTube
            .podcast(screen.browseId)
            .onSuccess { page ->
                episodes = page.episodes.map { it.toShown() }
                continuation = page.continuation
                show = ShownShow(page.podcast.title, page.podcast.author?.name.orEmpty(), page.podcast.thumbnail.orEmpty(), page.description.orEmpty())
            }.onFailure { error = it.message ?: it.toString() }
    }
    LaunchedEffect(continuation, loadingMore) {
        val token = continuation ?: return@LaunchedEffect
        if (!loadingMore) return@LaunchedEffect
        YouTube
            .podcastContinuation(token)
            .onSuccess { next ->
                episodes = (episodes + next.episodes.map { it.toShown() }).distinctBy { it.song.id }
                continuation = next.continuation
            }.onFailure { continuation = null }
        loadingMore = false
    }

    val shown =
        remember(episodes, filter, oldestFirst, if (filter == EpisodeFilter.ALL) null else progress) {
            val kept =
                episodes.filter { episode ->
                    when (filter) {
                        EpisodeFilter.ALL -> true
                        EpisodeFilter.UNPLAYED -> progress[episode.song.id]?.finished != true
                        EpisodeFilter.STARTED -> progress[episode.song.id]?.finished == false
                    }
                }
            if (oldestFirst) kept.asReversed() else kept
        }

    fun play(
        list: List<ShownEpisode>,
        index: Int,
    ) = player.playShow(list.map { it.song }, index, show?.title.orEmpty())

    // Play goes back to what was started last, else to the first episode shown.
    fun resume() {
        val started =
            episodes
                .filter { progress[it.song.id]?.finished == false }
                .maxByOrNull { progress[it.song.id]?.updatedAt ?: 0L }
        val list = if (oldestFirst) episodes.asReversed() else episodes
        val first = started ?: shown.firstOrNull() ?: list.firstOrNull() ?: return
        play(list, list.indexOf(first))
    }

    LazyColumn(contentPadding = contentPadding) {
        val current = show
        item(key = "header") { ScreenHeader(title = current?.title ?: "Balado", onBack = navigator::back) }
        if (error != null) {
            item(key = "error") { ErrorBox(error.orEmpty(), onRetry = { reload++ }) }
            return@LazyColumn
        }
        if (current == null) {
            item(key = "loading") { LoadingBox() }
            return@LazyColumn
        }
        item(key = "hero") {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                PodcastArtwork(current.artwork, 200.dp, 24.dp)
                Spacer(Modifier.height(16.dp))
                Text(current.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                if (current.author.isNotBlank()) {
                    Text(current.author, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                }
                if (continuation == null && episodes.isNotEmpty()) {
                    Text(
                        if (episodes.size > 1) "${episodes.size} épisodes" else "1 épisode",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = ::resume, enabled = episodes.isNotEmpty()) {
                        Icon(AppIcons.Play, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Écouter")
                    }
                    val isFollowed = followed.any { it.id == screen.browseId }
                    OutlinedButton(onClick = { library.toggle(PodcastShow(screen.browseId, current.title, current.author, current.artwork)) }) {
                        Icon(if (isFollowed) AppIcons.Check else AppIcons.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (isFollowed) "Suivi" else "Suivre")
                    }
                }
            }
        }
        if (current.description.isNotBlank()) item(key = "description") { ShowDescription(current.description) }
        episodes.firstOrNull()?.song?.podcastShowKey()?.let { key ->
            item(key = "speed") {
                val playingShow = player.currentSong?.podcastShowKey() == key
                ChoiceChips(
                    title = "Vitesse de cette émission",
                    choices = PodcastStore.speedOptions.map { it to formatSpeed(it) },
                    selected = speeds[key] ?: if (playingShow) appSpeed else 1f,
                ) { speed ->
                    PodcastStore.shared.setSpeed(key, speed)
                    player.refreshSpeed()
                }
            }
        }
        item(key = "filters") {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EpisodeFilter.entries) { entry ->
                    FilterChip(selected = entry == filter, onClick = { filter = entry }, label = { Text(entry.label) })
                }
                item {
                    FilterChip(
                        selected = oldestFirst,
                        onClick = { oldestFirst = !oldestFirst },
                        label = { Text(if (oldestFirst) "Plus anciens" else "Plus récents") },
                    )
                }
            }
        }
        if (shown.isEmpty()) {
            item(key = "empty") { EmptyText(if (episodes.isEmpty()) "Ce balado n'a pas encore d'épisode." else "Aucun épisode ici.") }
        }
        itemsIndexed(shown, key = { _, episode -> "ep-${episode.song.id}" }) { index, episode ->
            EpisodeRow(
                episode = episode,
                current = currentId == episode.song.id,
                playing = isPlaying && currentId == episode.song.id,
                progress = progress[episode.song.id],
                onClick = { play(shown, index) },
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

/** Three lines, the rest on a tap: the episodes stay close. */
@Composable
private fun ShowDescription(text: String) {
    var expanded by remember { mutableStateOf(false) }
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = if (expanded) Int.MAX_VALUE else 3,
        overflow = TextOverflow.Ellipsis,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { expanded = !expanded }
                .padding(8.dp),
    )
}

@Composable
private fun EpisodeRow(
    episode: ShownEpisode,
    current: Boolean,
    playing: Boolean,
    progress: EpisodeProgress?,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val finished = progress?.finished == true
    val details =
        listOf(
            episode.date,
            when {
                finished -> "Écouté"
                progress != null && progress.durationMs > 0L -> minutesLeft(progress)
                progress != null -> "Commencé"
                else -> episode.duration
            },
        ).filter { it.isNotBlank() }.joinToString("  •  ")
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PodcastArtwork(episode.song.thumbnail, 64.dp, 12.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    episode.song.title,
                    style = MaterialTheme.typography.titleSmall,
                    color =
                        when {
                            current -> colors.primary
                            finished -> colors.onSurfaceVariant
                            else -> colors.onSurface
                        },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (episode.description.isNotBlank()) {
                    Text(
                        remember(episode) { episode.description.replace('\n', ' ') },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PlayCircle(playing, 32.dp, strong = current)
            Column(Modifier.weight(1f)) {
                Text(
                    details,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (progress != null && !finished) colors.primary else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (progress != null && !finished && progress.durationMs > 0L) {
                    LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.width(120.dp).padding(top = 4.dp))
                }
            }
            EpisodeDownload(episode.song)
        }
        HorizontalDivider(Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun EpisodeDownload(song: SongItem) {
    val downloads = LocalDownloads.current
    val songs by downloads.songs.collectAsState()
    val states by downloads.states.collectAsState()
    val saved = songs.any { it.id == song.id }
    val state = states[song.id]
    val running = state is DownloadState.Queued || state is DownloadState.Running
    IconButton(onClick = { if (saved || running) downloads.delete(song.id) else downloads.download(song) }) {
        when {
            state is DownloadState.Running && state.fraction > 0.0 ->
                CircularProgressIndicator(progress = { state.fraction.toFloat() }, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            running -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else ->
                Box {
                    Icon(
                        if (saved) AppIcons.Offline else AppIcons.Download,
                        contentDescription = if (saved) "Téléchargé. Supprimer le téléchargement" else "Télécharger l'épisode",
                        tint =
                            when {
                                saved -> MaterialTheme.colorScheme.primary
                                state is DownloadState.Failed -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        modifier = Modifier.size(22.dp),
                    )
                }
        }
    }
}
