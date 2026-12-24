/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.EpisodeItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.download.DownloadState
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.podcast.EpisodeProgress
import moe.rukamori.archivetune.shared.podcast.Ohdio
import moe.rukamori.archivetune.shared.podcast.PodcastFeed
import moe.rukamori.archivetune.shared.podcast.PodcastLibrary
import moe.rukamori.archivetune.shared.podcast.PodcastSeason
import moe.rukamori.archivetune.shared.podcast.PodcastSeasons
import moe.rukamori.archivetune.shared.podcast.PodcastShelves
import moe.rukamori.archivetune.shared.podcast.PodcastShow
import moe.rukamori.archivetune.shared.podcast.PodcastStore
import moe.rukamori.archivetune.shared.podcast.PodcastTexts
import moe.rukamori.archivetune.shared.podcast.SearchPlace
import moe.rukamori.archivetune.shared.podcast.isPodcastFeedId
import moe.rukamori.archivetune.shared.podcast.playShow
import moe.rukamori.archivetune.shared.podcast.podcastShowKey
import moe.rukamori.archivetune.shared.podcast.toEpisodeRef
import moe.rukamori.archivetune.shared.podcast.toRef
import moe.rukamori.archivetune.shared.podcast.toSongItem
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.ErrorBox
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.currentSongIdState
import moe.rukamori.archivetune.shared.ui.formatDuration
import moe.rukamori.archivetune.shared.ui.player.formatSpeed
import kotlin.time.Clock

private class ShownEpisode(
    val song: SongItem,
    val description: String,
    val date: String,
    val duration: String,
    val season: Int = 0,
)

private class ShownShow(
    val title: String,
    val author: String,
    val artwork: String,
    val description: String,
    /** Last one first; empty when the show is not cut in seasons. */
    val seasons: List<PodcastSeason> = emptyList(),
    /** Told from its first episode: that is where the list and the play button start. */
    val serial: Boolean = false,
    /** Length of the whole book, null for a show. */
    val bookLength: String? = null,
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
            season = episode.season,
        )
    }
}

/** Under this many episodes, looking is faster than typing. */
private const val SEARCHABLE_EPISODES = 12

/** How far the page scrolls before the show's name passes under the bar. */
private val TitleOffset = 256.dp
private val SeasonCover = 112.dp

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
    var search by remember(screen) { mutableStateOf("") }
    var season by remember(screen) { mutableStateOf<Int?>(null) }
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
            if (show == null) oldestFirst = feed.serial
            show =
                ShownShow(
                    feed.title,
                    feed.author,
                    feed.artwork,
                    feed.description,
                    PodcastSeasons.of(feed),
                    feed.serial,
                    if (Ohdio.isBook(screen.browseId)) PodcastTexts.duration(feed.episodes.sumOf { it.durationSec }) else null,
                )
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
        remember(episodes, filter, oldestFirst, search, season, if (filter == EpisodeFilter.ALL) null else progress) {
            val kept =
                episodes.filter { episode ->
                    val listed =
                        when (filter) {
                            EpisodeFilter.ALL -> true
                            EpisodeFilter.UNPLAYED -> progress[episode.song.id]?.finished != true
                            EpisodeFilter.STARTED -> progress[episode.song.id]?.finished == false
                        }
                    listed && (season == null || episode.season == season) && (search.isBlank() || PodcastShelves.matches(search, "${episode.song.title} ${episode.description}"))
                }
            if (oldestFirst) kept.asReversed() else kept
        }

    fun play(
        list: List<ShownEpisode>,
        index: Int,
    ) = player.playShow(list.map { it.song }, index, show?.title.orEmpty())

    // Play goes back to what was started last, else to the newest episode, or to the next one of a story.
    val started =
        remember(episodes, progress) {
            episodes.filter { progress[it.song.id]?.finished == false }.maxByOrNull { progress[it.song.id]?.updatedAt ?: 0L }
        }
    val next =
        remember(episodes, progress, show) {
            if (show?.serial == true) episodes.lastOrNull { progress[it.song.id]?.finished != true } ?: episodes.lastOrNull() else episodes.firstOrNull()
        }
    val playingHere = isPlaying && episodes.any { it.song.id == currentId }

    fun playOrResume() {
        val list = if (oldestFirst) episodes.asReversed() else episodes
        val wanted = if (playingHere) episodes.firstOrNull { it.song.id == currentId } else started ?: next
        // Playing the episode already on stops it, like its row does.
        wanted?.let { play(list, list.indexOf(it)) }
    }

    val later by library.later.collectAsState()
    var chosenEpisode by remember { mutableStateOf<EpisodeChoice?>(null) }
    chosenEpisode?.let { EpisodeMenu(it, onOpenShow = null) { chosenEpisode = null } }

    val listState = rememberLazyListState()
    val titleAt = with(LocalDensity.current) { TitleOffset.roundToPx() }
    val scrolled by remember(titleAt) {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > titleAt }
    }
    val strength = animateFloatAsState(if (scrolled) 0.45f else 1f, tween(400))
    // The newest episode stands out while the list starts with it.
    val newestShown = show?.serial != true && filter == EpisodeFilter.ALL && !oldestFirst && search.isBlank()
    val current = show
    Box(Modifier.fillMaxSize()) {
        AmbientBackdrop(current?.artwork, null, 560.dp, { strength.value })
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()), modifier = Modifier.fillMaxSize()) {
            if (error != null || current == null) {
                item(key = "waiting") {
                    Box(Modifier.padding(top = contentPadding.calculateTopPadding() + 64.dp)) {
                        if (error != null) ErrorBox(error.orEmpty(), onRetry = { reload++ }) else ShowSkeleton()
                    }
                }
                return@LazyColumn
            }
            val key = episodes.firstOrNull()?.song?.podcastShowKey()
            item(key = "hero") {
                val playingShow = key != null && player.currentSong?.podcastShowKey() == key
                ShowHeader(
                    show = current,
                    details =
                        listOf(
                            when {
                                continuation != null || episodes.isEmpty() -> ""
                                current.bookLength != null -> "${episodes.size} partie${if (episodes.size > 1) "s" else ""}"
                                else -> episodeCount(episodes.size)
                            },
                            current.bookLength.orEmpty(),
                            episodes.firstOrNull()?.date.orEmpty(),
                        ).filter { it.isNotBlank() }.joinToString(" · "),
                    topPadding = contentPadding.calculateTopPadding(),
                    playLabel =
                        when {
                            playingHere -> "En lecture"
                            started != null ->
                                progress[started.song.id]?.takeIf { it.durationMs > 0L }?.let { "Reprendre · ${minutesLeft(it)}" } ?: "Reprendre l'écoute"
                            !current.serial -> "Écouter le plus récent"
                            next?.song?.id == episodes.lastOrNull()?.song?.id -> "Commencer"
                            else -> "Épisode suivant"
                        },
                    playing = playingHere,
                    followed = followed.any { it.id == screen.browseId },
                    speed = key?.let { speeds[it] ?: if (playingShow) appSpeed else 1f },
                    onPlay = ::playOrResume,
                    onSpeed = { speed ->
                        if (key != null) {
                            PodcastStore.shared.setSpeed(key, speed)
                            player.refreshSpeed()
                        }
                    },
                    onToggleFollow = {
                        // The lists know more of it than its page.
                        library.toggle(
                            PodcastLibrary.directory.known.value[SearchPlace.ALL]?.firstOrNull { it.id == screen.browseId }
                                ?: PodcastShow(screen.browseId, current.title, current.author, current.artwork),
                        )
                    },
                )
            }
            if (current.description.isNotBlank()) item(key = "description") { ShowDescription(current.description) }
            if (episodes.size >= SEARCHABLE_EPISODES) {
                item(key = "search") {
                    GlassTextField(search, "Chercher un épisode", Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 8.dp)) { search = it }
                }
            }
            if (current.seasons.isNotEmpty()) {
                item(key = "seasons") { SeasonCards(current.seasons, season) { season = it } }
            }
            item(key = "filters") {
                LazyRow(contentPadding = PaddingValues(horizontal = PagePadding, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(EpisodeFilter.entries) { entry -> Pill(entry == filter, entry.label) { filter = entry } }
                    item {
                        Pill(false, if (oldestFirst) "Plus anciens" else "Plus récents", icon = AppIcons.Filter) { oldestFirst = !oldestFirst }
                    }
                }
            }
            if (shown.isEmpty()) {
                item(key = "empty") { EmptyText(if (episodes.isEmpty()) "Ce balado n'a pas encore d'épisode." else "Aucun épisode ici.") }
            }
            val newestId = episodes.firstOrNull()?.song?.id

            fun episodeRows(list: List<ShownEpisode>) =
                items(list, key = { "ep-${it.song.id}" }) { episode ->
                    EpisodeRow(
                        episode = episode,
                        current = currentId == episode.song.id,
                        playing = isPlaying && currentId == episode.song.id,
                        highlighted = newestShown && episode.song.id == newestId,
                        progress = progress[episode.song.id],
                        later = later.any { it.id == episode.song.id },
                        onLater = { library.toggleLater(episode.song.toEpisodeRef()) },
                        onMore = { chosenEpisode = EpisodeChoice(episode.song.toEpisodeRef()) },
                        onClick = { play(shown, shown.indexOf(episode)) },
                    )
                }
            if (current.seasons.isEmpty()) {
                episodeRows(shown)
            } else {
                val bySeason = shown.groupBy { it.season }
                val seasons = if (oldestFirst) current.seasons.sortedBy { if (it.number == 0) Int.MAX_VALUE else it.number } else current.seasons
                seasons.forEach { entry ->
                    val list = bySeason[entry.number] ?: return@forEach
                    item(key = "season-${entry.number}") {
                        SeasonHeader(entry, list.size) {
                            // From its first episode, then the following ones.
                            play(if (oldestFirst) list else list.asReversed(), 0)
                        }
                    }
                    episodeRows(list)
                }
            }
            if (continuation != null) {
                item(key = "more") {
                    LaunchedEffect(continuation) { loadingMore = true }
                    LoadingBox()
                }
            }
        }
        ShowTopBar(current?.title.orEmpty(), scrolled, contentPadding, navigator::back)
    }
}

private fun seasonName(number: Int): String =
    if (number == 0) "Hors saison" else "Saison $number"

/** The seasons by their covers: one press keeps only its episodes, another brings them all back. */
@Composable
private fun SeasonCards(
    seasons: List<PodcastSeason>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column {
        SectionTitle("Saisons", onSeeAll = { onSelect(null) }.takeIf { selected != null })
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(seasons, key = { it.number }) { season ->
                val chosen = season.number == selected
                Column(
                    Modifier
                        .width(SeasonCover + 8.dp)
                        .roundedClickable(20.dp) { onSelect(season.number.takeIf { !chosen }) }
                        .alpha(if (selected == null || chosen) 1f else 0.6f)
                        .padding(4.dp),
                ) {
                    PodcastArtwork(
                        url = season.artwork,
                        size = SeasonCover,
                        corner = 16.dp,
                        modifier = if (chosen) Modifier.border(3.dp, colors.primary, RoundedCornerShape(16.dp)) else Modifier,
                    )
                    Text(
                        text = seasonName(season.number),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (chosen) colors.primary else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
                    )
                    Text(
                        text = episodeCount(season.episodeCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                    )
                }
            }
        }
    }
}

/** Opens a season in the list, and plays it from its first episode. */
@Composable
private fun SeasonHeader(
    season: PodcastSeason,
    count: Int,
    onPlay: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, top = 24.dp, bottom = 8.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(glass(0.08f))
                .padding(12.dp),
    ) {
        PodcastArtwork(season.artwork, 72.dp, 14.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = seasonName(season.number),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = episodeCount(count),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        val label = "Écouter la saison depuis le début"
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClickLabel = label, onClick = onPlay)
                    .semantics { contentDescription = label },
        ) { PlayRing(playing = false, size = 44.dp, strong = true) }
    }
}

/** Transparent over the cover, then with the show's name once it has scrolled away. */
@Composable
private fun ShowTopBar(
    title: String,
    scrolled: Boolean,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
) {
    val shade = animateFloatAsState(if (scrolled) 0.94f else 0f, tween(200))
    val background = MaterialTheme.colorScheme.background
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .drawBehind { drawRect(background, alpha = shade.value) }
                .padding(top = contentPadding.calculateTopPadding(), start = 4.dp, end = 16.dp)
                .height(52.dp),
    ) {
        IconButton(onClick = onBack) { Icon(AppIcons.Back, contentDescription = "Retour") }
        if (scrolled) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ShowSkeleton() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        SkeletonBox(Modifier.size(224.dp), RoundedCornerShape(28.dp))
        SkeletonBox(Modifier.padding(top = 24.dp, bottom = 40.dp).width(200.dp).height(24.dp))
        RowSkeletons(4)
    }
}

/** Cover, name, and what to do with the show, over the light of its cover. */
@Composable
private fun ShowHeader(
    show: ShownShow,
    details: String,
    topPadding: Dp,
    playLabel: String,
    playing: Boolean,
    followed: Boolean,
    speed: Float?,
    onPlay: () -> Unit,
    onSpeed: (Float) -> Unit,
    onToggleFollow: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = topPadding + 56.dp, bottom = 8.dp),
    ) {
        PodcastArtwork(show.artwork, 224.dp, 28.dp, Modifier.shadow(24.dp, RoundedCornerShape(28.dp)))
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 20.dp)) {
            ShowTexts(show, details)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(top = 20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable(onClick = onPlay)
                        .padding(horizontal = 16.dp),
            ) {
                Icon(
                    imageVector = if (playing) AppIcons.Pause else AppIcons.Play,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = playLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FollowButton(followed, 52.dp, onClick = onToggleFollow)
            if (speed != null) SpeedButton(speed, onSpeed)
        }
    }
}

@Composable
private fun ShowTexts(
    show: ShownShow,
    details: String,
) {
    Text(
        text = show.title,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    show.author.takeIf(String::isNotBlank)?.let { author ->
        Text(
            text = author,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    if (details.isNotBlank()) {
        Text(
            text = details,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun SpeedButton(
    speed: Float,
    onSpeed: (Float) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val changed = speed != 1f
    Box {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(if (changed) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else glass(0.12f))
                    .clickable(onClickLabel = "Vitesse de cette émission") { expanded = true },
        ) {
            Text(
                text = formatSpeed(speed),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (changed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Text(
                text = "Vitesse de cette émission",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            PodcastStore.speedOptions.forEach { option ->
                DropdownMenuItem(
                    text = { Text(formatSpeed(option), fontWeight = if (option == speed) FontWeight.Bold else null) },
                    onClick = {
                        expanded = false
                        onSpeed(option)
                    },
                )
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
    highlighted: Boolean,
    progress: EpisodeProgress?,
    /** Kept for later. */
    later: Boolean,
    onLater: () -> Unit,
    onMore: () -> Unit,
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
            .roundedClickable(24.dp, onLongClick = onMore, onClick = onClick)
            .background(
                when {
                    current -> colors.primary.copy(alpha = 0.12f)
                    highlighted -> glass(0.08f)
                    else -> Color.Transparent
                },
            ).padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
    ) {
        if (highlighted) {
            Text(
                "DERNIER ÉPISODE",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = colors.primary,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PodcastArtwork(episode.song.thumbnail, 68.dp, 14.dp)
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
                        maxLines = if (highlighted) 3 else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PlayRing(playing, 40.dp, strong = current || highlighted, fraction = progress?.takeIf { !finished }?.fraction)
            Text(
                details,
                style = MaterialTheme.typography.labelMedium,
                color = if (progress != null && !finished) colors.primary else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onLater) {
                Icon(
                    if (later) AppIcons.BookmarkFilled else AppIcons.Bookmark,
                    contentDescription = if (later) "Retirer de « À écouter plus tard »" else "Écouter plus tard",
                    tint = if (later) colors.primary else colors.onSurfaceVariant,
                )
            }
            // Some only exist as a stream: there is no file to keep.
            if (!Ohdio.isStream(episode.song.id)) EpisodeDownload(episode.song)
        }
        if (!highlighted && !current) HorizontalDivider(Modifier.padding(top = 4.dp), color = glass(0.08f))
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
