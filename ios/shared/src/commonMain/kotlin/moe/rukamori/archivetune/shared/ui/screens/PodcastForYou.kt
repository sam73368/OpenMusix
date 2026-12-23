/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * "For you" page of the Podcasts tab: what is started, the followed shows, and
 * their new episodes, all of them or those that fit in the time at hand.
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import moe.rukamori.archivetune.shared.podcast.EpisodeAge
import moe.rukamori.archivetune.shared.podcast.EpisodeProgress
import moe.rukamori.archivetune.shared.podcast.PodcastEpisodeRef
import moe.rukamori.archivetune.shared.podcast.PodcastLibrary
import moe.rukamori.archivetune.shared.podcast.PodcastShelves
import moe.rukamori.archivetune.shared.podcast.PodcastShow
import moe.rukamori.archivetune.shared.podcast.PodcastTexts
import moe.rukamori.archivetune.shared.podcast.utcOffsetSec
import moe.rukamori.archivetune.shared.ui.AppIcons

private val timeChoices = listOf(null, 15, 30, 60)
private val FollowedSize = 80.dp
private const val QUEUE_MAX = 30

internal fun LazyListScope.forYouPage(
    started: List<PodcastEpisodeRef>,
    followed: List<PodcastShow>,
    newEpisodes: List<PodcastEpisodeRef>,
    suggestions: List<PodcastShow>,
    progress: Map<String, EpisodeProgress>,
    nowPlayingId: String?,
    isPlaying: Boolean,
    refreshing: Boolean,
    maxMinutes: Int?,
    onMaxMinutes: (Int?) -> Unit,
    onLight: (String) -> Unit,
    onDiscover: () -> Unit,
    onOpen: (PodcastShow) -> Unit,
    onPlay: (PodcastEpisodeRef, List<PodcastEpisodeRef>) -> Unit,
) {
    if (followed.isEmpty() && started.isEmpty()) {
        item(key = "empty", contentType = "empty") { EmptyForYou(suggestions, onDiscover) }
        return
    }
    if (started.isNotEmpty()) {
        item(key = "continue", contentType = "title") { SectionTitle("Reprendre l'écoute") }
        item(key = "continue_cards", contentType = "continue_cards") {
            ContinueCards(started, progress, nowPlayingId, isPlaying, onLight) { onPlay(it, emptyList()) }
        }
    }
    if (followed.isEmpty()) return

    val unheard = newEpisodes.filter { it.id !in progress }.groupingBy { it.showId }.eachCount()
    item(key = "followed", contentType = "title") { SectionTitle("Mes balados") }
    item(key = "followed_covers", contentType = "covers") {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(followed, key = { it.id }) { show ->
                FollowedShow(show, unheard[show.id] ?: 0) { onOpen(show) }
            }
            item(key = "add") { AddShow(onDiscover) }
        }
    }

    val waiting = newEpisodes.filterNot { progress[it.id]?.finished == true }
    val shown =
        PodcastShelves.fitting(waiting, maxMinutes) { id ->
            progress[id]?.takeIf { it.durationMs > 0L }?.let { it.durationMs - it.positionMs }
        }
    item(key = "new", contentType = "title") {
        SectionTitle(
            text = "Nouveaux épisodes",
            details =
                if (shown.isEmpty()) {
                    null
                } else {
                    listOf(
                        episodeCount(shown.size),
                        PodcastTexts.duration(shown.sumOf { it.durationSec }),
                    ).filter { it.isNotBlank() }.joinToString(" · ")
                },
        )
    }
    if (waiting.isNotEmpty()) {
        item(key = "new_choices", contentType = "choices") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = PagePadding, vertical = 4.dp),
            ) {
                if (shown.isNotEmpty()) {
                    Pill(false, "Tout écouter", icon = AppIcons.Play) {
                        onPlay(shown.first(), shown.drop(1).take(QUEUE_MAX))
                    }
                }
                timeChoices.forEach { minutes ->
                    Pill(
                        selected = minutes == maxMinutes,
                        text =
                            if (minutes == null) {
                                "Tout"
                            } else {
                                "≤ $minutes min"
                            },
                    ) { onMaxMinutes(minutes) }
                }
            }
        }
    }
    if (refreshing) {
        item(key = "new_loading", contentType = "loading_line") {
            if (waiting.isEmpty()) {
                RowSkeletons(4)
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 4.dp))
            }
        }
    }
    if (shown.isEmpty()) {
        if (!refreshing || waiting.isNotEmpty()) {
            item(key = "new_none", contentType = "message") {
                Message(if (waiting.isEmpty()) "Aucun nouvel épisode depuis 30 jours." else "Aucun nouvel épisode aussi court.")
            }
        }
        return
    }

    val now = Clock.System.now().epochSeconds
    val offset = PodcastLibrary.utcOffsetSec()
    shown.groupBy { PodcastTexts.age(it.publishedAt, now, offset) }.forEach { (age, group) ->
        item(key = "age_$age", contentType = "age") {
            Text(
                text =
                    (
                        when (age) {
                            EpisodeAge.TODAY -> "Aujourd'hui"
                            EpisodeAge.WEEK -> "Cette semaine"
                            EpisodeAge.OLDER -> "Plus tôt"
                        },
                    ),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = PagePadding, end = PagePadding, top = 16.dp, bottom = 4.dp),
            )
        }
        items(group, key = { "new_${it.id}" }, contentType = { "episode" }) { episode ->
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
                current = nowPlayingId == episode.id,
                onClick = { onPlay(episode, shown.dropWhile { it.id != episode.id }.take(QUEUE_MAX)) },
            )
        }
    }
}

@Composable
private fun EmptyForYou(
    suggestions: List<PodcastShow>,
    onDiscover: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 32.dp),
    ) {
        if (suggestions.isEmpty()) {
            Icon(
                imageVector = AppIcons.Podcasts,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp),
            )
        } else {
            FannedCovers(suggestions.take(3).map { it.artwork }, 136.dp)
        }
        Text(
            text = "Tes balados seront ici",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 24.dp),
        )
        Text(
            text = "Suis un balado pour voir ses nouveaux épisodes et reprendre là où tu étais rendu.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        Button(
            onClick = onDiscover,
            modifier = Modifier.height(48.dp),
        ) { Text("Découvrir") }
    }
}

/** Episodes to pick up again, the last one heard first. */
@Composable
private fun ContinueCards(
    episodes: List<PodcastEpisodeRef>,
    progress: Map<String, EpisodeProgress>,
    nowPlayingId: String?,
    isPlaying: Boolean,
    onLight: (String) -> Unit,
    onPlay: (PodcastEpisodeRef) -> Unit,
) {
    val pagerState = rememberPagerState { episodes.size }
    val shown by rememberUpdatedState(episodes)
    val light by rememberUpdatedState(onLight)
    LaunchedEffect(pagerState) {
        snapshotFlow { shown.getOrNull(pagerState.settledPage)?.artwork }.collect { artwork -> artwork?.let { light(it) } }
    }
    HorizontalPager(
        state = pagerState,
        // The next card shows its edge.
        contentPadding = PaddingValues(start = PagePadding, end = if (episodes.size > 1) 40.dp else PagePadding, top = 4.dp, bottom = 4.dp),
        pageSpacing = 12.dp,
        key = { episodes[it].id },
        modifier = Modifier.fillMaxWidth(),
    ) { page ->
        val episode = episodes[page]
        ContinueCard(episode, progress[episode.id], isPlaying && nowPlayingId == episode.id) { onPlay(episode) }
    }
}

/** The card takes the colors of its cover, so its texts are always light on dark. */
@Composable
private fun ContinueCard(
    episode: PodcastEpisodeRef,
    progress: EpisodeProgress?,
    playing: Boolean,
    onClick: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().roundedClickable(28.dp, onClick).background(Color(0xFF1B1D24))) {
        if (episode.artwork.isNotBlank()) MeltedCover(episode.artwork, Modifier.matchParentSize())
        Box(
            Modifier
                .matchParentSize()
                .background(Brush.linearGradient(listOf(Color.Black.copy(alpha = 0.38f), Color.Black.copy(alpha = 0.72f)))),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) {
            PodcastArtwork(episode.artwork, 116.dp, 18.dp, Modifier.shadow(12.dp, RoundedCornerShape(18.dp)))
            Column(Modifier.weight(1f)) {
                Text(
                    text = episode.showTitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = OnTile.copy(alpha = 0.76f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = episode.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = OnTile,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (progress != null && progress.durationMs > 0L) {
                            Text(
                                text = minutesLeft(progress),
                                style = MaterialTheme.typography.labelMedium,
                                color = OnTile.copy(alpha = 0.76f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(OnTile.copy(alpha = 0.26f))) {
                                Box(Modifier.fillMaxWidth(progress.fraction).height(4.dp).clip(CircleShape).background(OnTile))
                            }
                        }
                    }
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp).clip(CircleShape).background(OnTile)) {
                        Icon(
                            imageVector = if (playing) AppIcons.Pause else AppIcons.Play,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
        }
    }
}

/** A ring of light and a count when the show has episodes not started yet. */
@Composable
private fun FollowedShow(
    show: PodcastShow,
    unheard: Int,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val ring = if (unheard > 0) Brush.linearGradient(listOf(colors.primary, colors.tertiary)) else Brush.linearGradient(listOf(glass(0.12f), glass(0.12f)))
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .width(FollowedSize + 16.dp)
                .roundedClickable(24.dp, onClick = onClick)
                .padding(4.dp),
    ) {
        Box {
            PodcastArtwork(
                url = show.artwork,
                size = FollowedSize,
                corner = 20.dp,
                modifier = Modifier.border(if (unheard > 0) 2.5.dp else 1.dp, ring, RoundedCornerShape(24.dp)).padding(4.dp),
            )
            newBadge(unheard)?.let { CountBadge(it, Modifier.align(Alignment.TopEnd)) }
        }
        Text(
            text = show.title,
            style = MaterialTheme.typography.labelMedium,
            color = if (unheard > 0) colors.onSurface else colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun AddShow(onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(FollowedSize + 16.dp).roundedClickable(24.dp, onClick = onClick).padding(4.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(FollowedSize).clip(RoundedCornerShape(24.dp)).background(glass(0.08f)),
        ) {
            Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(28.dp))
        }
        Text(
            text = "Découvrir",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun EpisodeRow(
    episode: PodcastEpisodeRef,
    details: String,
    progress: EpisodeProgress?,
    playing: Boolean,
    current: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .roundedClickable(18.dp, onClick = onClick)
                .background(if (current) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        PodcastArtwork(episode.artwork, 68.dp, 14.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = episode.showTitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = episode.title,
                style = MaterialTheme.typography.titleSmall,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (details.isNotBlank()) {
                Text(
                    text = details,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (progress != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        PlayRing(playing, 44.dp, strong = current, fraction = progress?.fraction)
    }
}
