/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * Search of the Podcasts tab: what to start from while nothing is typed, then
 * the categories and publishers the words name, the shows and the episodes.
 */

package moe.rukamori.archivetune.ui.screens.podcast

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.podcast.EpisodeProgress
import moe.rukamori.archivetune.podcast.PodcastEpisodeRef
import moe.rukamori.archivetune.podcast.PodcastResults
import moe.rukamori.archivetune.podcast.PodcastShelves
import moe.rukamori.archivetune.podcast.PodcastShow
import moe.rukamori.archivetune.podcast.PodcastTexts
import moe.rukamori.archivetune.podcast.PodcastTheme
import moe.rukamori.archivetune.podcast.utcOffsetSec

private const val MAX_THEME_FILTERS = 8

/** What the person narrowed the results to. */
internal data class SearchChoice(
    /** Null until they choose: the shows, unless only episodes were found. */
    val episodes: Boolean? = null,
    val theme: PodcastTheme? = null,
    /** Only the audiobooks. */
    val books: Boolean = false,
)

/** Shown while the empty field is being typed in. */
internal fun LazyListScope.searchStart(
    searches: List<String>,
    shows: List<PodcastShow>,
    french: Boolean,
    returnTo: MutableState<String?>,
    onSearch: (String) -> Unit,
    onClear: () -> Unit,
    onTheme: (PodcastTheme) -> Unit,
) {
    if (searches.isNotEmpty()) {
        item(key = "searches", contentType = "searches") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = PagePadding, end = 4.dp, top = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.podcasts_searches),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClear) { Text(stringResource(R.string.podcasts_searches_clear)) }
            }
        }
        items(searches, key = { "search_$it" }, contentType = { "search_row" }) { text ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .podcastClickable(false, 12.dp) { onSearch(text) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = PagePadding),
            ) {
                Icon(
                    painter = painterResource(R.drawable.history),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                Text(text, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    item(key = "search_themes_title", contentType = "title") { SectionTitle(stringResource(R.string.podcasts_themes)) }
    item(key = "search_themes", contentType = "themes") { ThemeGrid(shows, french, false, returnTo, onTheme) }
}

/** The last searches under the field on TV, where typing is slow. */
@Composable
internal fun SearchPills(
    searches: List<String>,
    onSearch: (String) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = PagePadding, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(searches, key = { it }) { text -> Pill(false, text, true, icon = R.drawable.history) { onSearch(text) } }
    }
}

internal fun LazyListScope.searchResults(
    query: String,
    results: PodcastResults,
    choice: SearchChoice,
    progress: Map<String, EpisodeProgress>,
    nowPlayingId: String?,
    isPlaying: Boolean,
    followedIds: Set<String>,
    french: Boolean,
    tv: Boolean,
    returnTo: MutableState<String?>,
    onChoice: (SearchChoice) -> Unit,
    onRetry: () -> Unit,
    /** Null when the search already looks everywhere. */
    onEverywhere: (() -> Unit)?,
    onPlay: (PodcastEpisodeRef) -> Unit,
    onChoose: (EpisodeChoice) -> Unit,
    actions: DiscoverActions,
) {
    if (results.isEmpty) {
        item(key = "results_empty", contentType = "message") {
            when {
                results.searching -> RowSkeletons(6)
                results.failed -> LoadFailed(onRetry)
                else -> NothingFound(query, tv, onEverywhere)
            }
        }
        return
    }

    if (results.themes.isNotEmpty() || results.publishers.isNotEmpty()) {
        item(key = "results_named", contentType = "publishers") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = PagePadding, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(results.themes, key = { it.name }) { theme ->
                    ThemeShortcut(theme, french, tv, Modifier.returnFocus(tv, returnTo, "named_${theme.name}")) {
                        actions.openCollection("named_${theme.name}", Collections.of(theme))
                    }
                }
                items(results.publishers, key = { it.name }) { publisher ->
                    PublisherCard(publisher, tv, Modifier.returnFocus(tv, returnTo, "named_${publisher.name}")) {
                        actions.openCollection("named_${publisher.name}", Collections.of(publisher))
                    }
                }
            }
        }
    }

    val episodesShown = choice.episodes ?: (results.shows.isEmpty() && results.episodes.isNotEmpty())
    val themes = if (episodesShown) emptyList() else PodcastShelves.themes(results.shows).take(MAX_THEME_FILTERS)
    // A theme the new letters no longer find would hide every show.
    val theme = choice.theme?.takeIf { wanted -> themes.any { it.theme == wanted } }
    val bookCount = results.shows.count { it.isBook }
    val books = choice.books && bookCount > 0
    item(key = "results_choices", contentType = "choices") {
        LazyRow(
            contentPadding = PaddingValues(horizontal = PagePadding, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "shows") {
                val label = stringResource(if (bookCount > 0) R.string.podcasts_filter_all else R.string.podcasts_tab)
                Pill(!episodesShown && theme == null && !books, "$label ${results.shows.size}", tv) {
                    onChoice(SearchChoice(episodes = false))
                }
            }
            item(key = "episodes") {
                Pill(episodesShown, "${stringResource(R.string.episodes)} ${results.episodes.size}", tv) { onChoice(SearchChoice(episodes = true)) }
            }
            if (bookCount > 0) {
                item(key = "books") {
                    Pill(!episodesShown && books, "${stringResource(R.string.podcasts_books)} $bookCount", tv) {
                        onChoice(SearchChoice(episodes = false, books = episodesShown || !books))
                    }
                }
            }
            if (themes.size > 1) {
                items(themes, key = { it.theme.name }) { entry ->
                    Pill(entry.theme == theme, "${entry.theme.label(french)} ${entry.count}", tv) {
                        onChoice(SearchChoice(episodes = false, theme = entry.theme.takeIf { it != theme }))
                    }
                }
            }
        }
    }
    // Keeps its height once the catalog has answered: the rows under it do not move.
    item(key = "results_progress", contentType = "progress") {
        Box(Modifier.fillMaxWidth().heightIn(min = 4.dp).padding(horizontal = PagePadding)) {
            if (results.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    if (results.failed) {
        item(key = "results_offline", contentType = "message") { Message(R.string.podcasts_search_offline) }
    }

    if (episodesShown) {
        if (results.episodes.isEmpty() && !results.searching) {
            item(key = "results_no_episode", contentType = "message") { Message(R.string.podcasts_filter_empty) }
        }
        val now = System.currentTimeMillis() / 1000L
        val offset = utcOffsetSec(now)
        items(results.episodes, key = { "found_${it.id}" }, contentType = { "episode" }) { episode ->
            EpisodeRow(
                episode = episode,
                details =
                    listOf(
                        PodcastTexts.date(episode.publishedAt, now, offset, french),
                        progress[episode.id]?.takeIf { it.durationMs > 0L }?.let { minutesLeft(it) } ?: PodcastTexts.duration(episode.durationSec),
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                progress = progress[episode.id],
                playing = isPlaying && nowPlayingId == episode.id,
                current = nowPlayingId == episode.id,
                tv = tv,
                onMore = { onChoose(EpisodeChoice(episode)) },
                onClick = { onPlay(episode) },
            )
        }
        return
    }
    if (results.shows.isEmpty() && !results.searching) {
        item(key = "results_no_show", contentType = "message") { Message(R.string.podcasts_nothing_found) }
    }
    val shown =
        when {
            books -> results.shows.filter { it.isBook }
            theme != null -> results.shows.filter { theme.name in it.themes }
            else -> results.shows
        }
    items(shown, key = { "results_${it.id}" }, contentType = { "show" }) { show ->
        Box(Modifier.padding(horizontal = PagePadding - 8.dp)) {
            ShowRow(
                show = show,
                rank = null,
                followed = show.id in followedIds,
                returnTo = returnTo,
                returnKey = "results_${show.id}",
                french = french,
                tv = tv,
                onToggleFollow = { actions.toggleFollow(show) },
                onClick = { actions.open("results", show) },
            )
        }
    }
}

@Composable
private fun NothingFound(
    query: String,
    tv: Boolean,
    onEverywhere: (() -> Unit)?,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.search_off),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Text(
            text = stringResource(R.string.podcasts_nothing_for, query.trim()),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(R.string.podcasts_nothing_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onEverywhere != null) {
            Pill(true, stringResource(R.string.podcasts_search_everywhere), tv, icon = R.drawable.search, onClick = onEverywhere)
        }
    }
}

@Composable
private fun ThemeShortcut(
    theme: PodcastTheme,
    french: Boolean,
    tv: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            modifier
                .podcastClickable(tv, 18.dp, onClick = onClick)
                .background(glass())
                .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(theme.tileColor),
        ) {
            Icon(painterResource(R.drawable.podcasts), contentDescription = null, tint = OnTile, modifier = Modifier.size(24.dp))
        }
        Column {
            Text(theme.label(french), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(
                text = stringResource(R.string.podcasts_theme),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
