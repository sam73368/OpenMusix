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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
import moe.rukamori.archivetune.shared.podcast.EpisodeAge
import moe.rukamori.archivetune.shared.podcast.EpisodeProgress
import moe.rukamori.archivetune.shared.podcast.PodcastEpisodeRef
import moe.rukamori.archivetune.shared.podcast.PodcastLibrary
import moe.rukamori.archivetune.shared.podcast.PodcastShelves
import moe.rukamori.archivetune.shared.podcast.PodcastShow
import moe.rukamori.archivetune.shared.podcast.PodcastTexts
import moe.rukamori.archivetune.shared.ui.AppIcons
import kotlin.time.Clock

private val timeChoices = listOf(null, 15, 30, 60)
private val FollowedSize = 80.dp
private const val QUEUE_MAX = 30
private const val NEW_SHOWN = 8
private const val HISTORY_SHOWN = 5

/** What "For you" shows. */
@Immutable
internal class ForYouLists(
    val started: List<PodcastEpisodeRef>,
    /** Kept for later and not heard yet. */
    val later: List<PodcastEpisodeRef>,
    val followed: List<PodcastShow>,
    val newEpisodes: List<PodcastEpisodeRef>,
    val suggestions: List<PodcastShow>,
    val history: List<PodcastEpisodeRef>,
) {
    val isEmpty: Boolean
        get() = started.isEmpty() && later.isEmpty() && followed.isEmpty() && history.isEmpty()
}

internal class ForYouActions(
    val onMaxMinutes: (Int?) -> Unit,
    /** The cover that lights the page. */
    val onLight: (String) -> Unit,
    val onDiscover: () -> Unit,
    val onOpen: (PodcastShow) -> Unit,
    val onPlay: (PodcastEpisodeRef, List<PodcastEpisodeRef>) -> Unit,
    val onChoose: (EpisodeChoice) -> Unit,
    val onShowAllNew: () -> Unit,
    val onShowAllHistory: () -> Unit,
    val onClearHistory: () -> Unit,
)

internal fun LazyListScope.forYouPage(
    lists: ForYouLists,
    progress: Map<String, EpisodeProgress>,
    nowPlayingId: String?,
    isPlaying: Boolean,
    refreshing: Boolean,
    maxMinutes: Int?,
    allNew: Boolean,
    allHistory: Boolean,
    actions: ForYouActions,
) {
    if (lists.isEmpty) {
        item(key = "empty", contentType = "empty") { EmptyForYou(lists.suggestions, actions.onDiscover) }
        return
    }
    val now = Clock.System.now().epochSeconds
    val offset = PodcastLibrary.utcOffsetSec()

    fun rows(
        key: String,
        episodes: List<PodcastEpisodeRef>,
        list: EpisodeList,
        dated: Boolean,
        following: (PodcastEpisodeRef) -> List<PodcastEpisodeRef>,
    ) = items(episodes, key = { "${key}_${it.id}" }, contentType = { "episode" }) { episode ->
        val heard = progress[episode.id]
        EpisodeRow(
            episode = episode,
            details =
                listOf(
                    if (dated) PodcastTexts.date(episode.publishedAt, now, offset, french = true) else "",
                    when {
                        heard?.finished == true -> "Écouté"
                        heard != null && heard.durationMs > 0L -> minutesLeft(heard)
                        else -> PodcastTexts.duration(episode.durationSec)
                    },
                ).filter { it.isNotBlank() }.joinToString(" · "),
            progress = heard,
            playing = isPlaying && nowPlayingId == episode.id,
            current = nowPlayingId == episode.id,
            onMore = { actions.onChoose(EpisodeChoice(episode, list)) },
            onClick = { actions.onPlay(episode, following(episode)) },
        )
    }

    if (lists.started.isNotEmpty()) {
        item(key = "continue", contentType = "title") {
            SectionTitle("Reprendre l'écoute")
        }
        item(key = "continue_cards", contentType = "continue_cards") {
            ContinueCards(
                episodes = lists.started,
                progress = progress,
                nowPlayingId = nowPlayingId,
                isPlaying = isPlaying,
                onLight = actions.onLight,
                onMore = { actions.onChoose(EpisodeChoice(it, EpisodeList.RESUME)) },
                onPlay = { actions.onPlay(it, emptyList()) },
            )
        }
    }

    val later = lists.later
    if (later.isNotEmpty()) {
        item(key = "later", contentType = "title") { SectionTitle("À écouter plus tard", details = episodesAndLength(later)) }
        if (later.size > 1) {
            item(key = "later_play", contentType = "choices") {
                Box(Modifier.padding(horizontal = PagePadding, vertical = 4.dp)) {
                    Pill(false, "Tout écouter", icon = AppIcons.Play) { actions.onPlay(later.first(), later.drop(1)) }
                }
            }
        }
        rows("later", later, EpisodeList.OTHER, dated = false) { episode -> later.dropWhile { it.id != episode.id }.drop(1) }
    }

    if (lists.followed.isNotEmpty()) {
        followedShows(lists, progress, actions)
        newEpisodes(lists.newEpisodes, progress, refreshing, maxMinutes, allNew, actions, ::rows)
    }

    if (lists.suggestions.isNotEmpty()) {
        item(key = "suggestions", contentType = "title") {
            SectionTitle("Tu pourrais aimer", details = "D'après ce que tu suis et écoutes")
        }
        item(key = "suggestions_covers", contentType = "covers") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = PagePadding, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(lists.suggestions, key = { it.id }) { show ->
                    CoverCard(show, 132.dp) { actions.onOpen(show) }
                }
            }
        }
    }

    val history = lists.history
    if (history.isNotEmpty()) {
        item(key = "history", contentType = "title") { SectionTitle("Historique") }
        rows("history", if (allHistory) history else history.take(HISTORY_SHOWN), EpisodeList.HISTORY, dated = false) { emptyList() }
        item(key = "history_more", contentType = "choices") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = PagePadding, vertical = 8.dp)) {
                if (!allHistory && history.size > HISTORY_SHOWN) {
                    Pill(false, "Tout voir (${history.size})", onClick = actions.onShowAllHistory)
                }
                Pill(false, "Effacer l'historique", icon = AppIcons.Delete, onClick = actions.onClearHistory)
            }
        }
    }
}

@Composable
private fun episodesAndLength(episodes: List<PodcastEpisodeRef>): String =
    listOf(
        episodeCount(episodes.size),
        PodcastTexts.duration(episodes.sumOf { it.durationSec }),
    ).filter { it.isNotBlank() }.joinToString(" · ")

private fun LazyListScope.followedShows(
    lists: ForYouLists,
    progress: Map<String, EpisodeProgress>,
    actions: ForYouActions,
) {
    val unheard = lists.newEpisodes.filter { it.id !in progress }.groupingBy { it.showId }.eachCount()
    item(key = "followed", contentType = "title") { SectionTitle("Mes balados") }
    item(key = "followed_covers", contentType = "covers") {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(lists.followed, key = { it.id }) { show ->
                FollowedShow(show, unheard[show.id] ?: 0) { actions.onOpen(show) }
            }
            item(key = "add") { AddShow(actions.onDiscover) }
        }
    }
}

private fun LazyListScope.newEpisodes(
    episodes: List<PodcastEpisodeRef>,
    progress: Map<String, EpisodeProgress>,
    refreshing: Boolean,
    maxMinutes: Int?,
    all: Boolean,
    actions: ForYouActions,
    rows: (String, List<PodcastEpisodeRef>, EpisodeList, Boolean, (PodcastEpisodeRef) -> List<PodcastEpisodeRef>) -> Unit,
) {
    val waiting = episodes.filterNot { progress[it.id]?.finished == true }
    val fitting =
        PodcastShelves.fitting(waiting, maxMinutes) { id ->
            progress[id]?.takeIf { it.durationMs > 0L }?.let { it.durationMs - it.positionMs }
        }
    item(key = "new", contentType = "title") {
        SectionTitle("Nouveaux épisodes", details = if (fitting.isEmpty()) null else episodesAndLength(fitting))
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
                if (fitting.isNotEmpty()) {
                    Pill(false, "Tout écouter", icon = AppIcons.Play) {
                        actions.onPlay(fitting.first(), fitting.drop(1).take(QUEUE_MAX))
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
                    ) { actions.onMaxMinutes(minutes) }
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
    if (fitting.isEmpty()) {
        if (!refreshing || waiting.isNotEmpty()) {
            item(key = "new_none", contentType = "message") {
                Message(if (waiting.isEmpty()) "Aucun nouvel épisode depuis 30 jours." else "Aucun nouvel épisode aussi court.")
            }
        }
        return
    }

    val now = Clock.System.now().epochSeconds
    val offset = PodcastLibrary.utcOffsetSec()
    val shown = if (all) fitting else fitting.take(NEW_SHOWN)
    shown.groupBy { PodcastTexts.age(it.publishedAt, now, offset) }.forEach { (age, group) ->
        item(key = "age_$age", contentType = "age") {
            Text(
                text =
                    when (age) {
                        EpisodeAge.TODAY -> "Aujourd'hui"
                        EpisodeAge.WEEK -> "Cette semaine"
                        EpisodeAge.OLDER -> "Plus tôt"
                    },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = PagePadding, end = PagePadding, top = 16.dp, bottom = 4.dp),
            )
        }
        rows("new", group, EpisodeList.OTHER, age != EpisodeAge.TODAY) { episode -> fitting.dropWhile { it.id != episode.id }.drop(1).take(QUEUE_MAX) }
    }
    // The rest of the page stays within reach.
    if (shown.size < fitting.size) {
        item(key = "new_more", contentType = "choices") {
            Box(Modifier.padding(horizontal = PagePadding, vertical = 8.dp)) {
                Pill(false, "Tout voir (${fitting.size})", onClick = actions.onShowAllNew)
            }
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
    onMore: (PodcastEpisodeRef) -> Unit,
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
        ContinueCard(episode, progress[episode.id], isPlaying && nowPlayingId == episode.id, onMore = { onMore(episode) }) { onPlay(episode) }
    }
}

/** The card takes the colors of its cover, so its texts are always light on dark. */
@Composable
private fun ContinueCard(
    episode: PodcastEpisodeRef,
    progress: EpisodeProgress?,
    playing: Boolean,
    onMore: () -> Unit,
    onClick: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().roundedClickable(28.dp, onMore, onClick).background(Color(0xFF1B1D24))) {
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = episode.showTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = OnTile.copy(alpha = 0.76f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    MoreButton(OnTile, Modifier.offset(x = 12.dp, y = (-8).dp).size(40.dp), onMore)
                }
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
internal fun EpisodeRow(
    episode: PodcastEpisodeRef,
    details: String,
    progress: EpisodeProgress?,
    playing: Boolean,
    current: Boolean,
    onMore: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .roundedClickable(18.dp, onLongClick = onMore, onClick = onClick)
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
        // Close to the ring, and as wide as a finger.
        MoreButton(MaterialTheme.colorScheme.onSurfaceVariant, Modifier.offset(x = 4.dp).width(36.dp), onMore)
    }
}

@Composable
internal fun MoreButton(
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(AppIcons.More, contentDescription = "Plus d'options", tint = tint, modifier = Modifier.size(20.dp))
    }
}
