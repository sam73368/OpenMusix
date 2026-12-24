/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * Search of the Podcasts tab: what to start from while nothing is typed, then
 * the categories and publishers the words name, the shows and the episodes.
 * Same as Android's.
 */

package moe.rukamori.archivetune.shared.ui.screens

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.podcast.EpisodeProgress
import moe.rukamori.archivetune.shared.podcast.PodcastEpisodeRef
import moe.rukamori.archivetune.shared.podcast.PodcastLibrary
import moe.rukamori.archivetune.shared.podcast.PodcastResults
import moe.rukamori.archivetune.shared.podcast.PodcastShelves
import moe.rukamori.archivetune.shared.podcast.PodcastShow
import moe.rukamori.archivetune.shared.podcast.PodcastTexts
import moe.rukamori.archivetune.shared.podcast.PodcastTheme
import moe.rukamori.archivetune.shared.ui.AppIcons
import kotlin.time.Clock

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
                    text = "Recherches récentes",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClear) { Text("Effacer") }
            }
        }
        items(searches, key = { "search_$it" }, contentType = { "search_row" }) { text ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .roundedClickable(12.dp) { onSearch(text) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = PagePadding),
            ) {
                Icon(
                    imageVector = AppIcons.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                Text(text, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    item(key = "search_themes_title", contentType = "title") { SectionTitle("Catégories") }
    item(key = "search_themes", contentType = "themes") { ThemeGrid(shows, onTheme) }
}

internal fun LazyListScope.searchResults(
    query: String,
    results: PodcastResults,
    choice: SearchChoice,
    progress: Map<String, EpisodeProgress>,
    nowPlayingId: String?,
    isPlaying: Boolean,
    followedIds: Set<String>,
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
                else -> NothingFound(query, onEverywhere)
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
                    ThemeShortcut(theme) { actions.openCollection(Collections.of(theme)) }
                }
                items(results.publishers, key = { it.name }) { publisher ->
                    PublisherCard(publisher) { actions.openCollection(Collections.of(publisher)) }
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
                Pill(!episodesShown && theme == null && !books, "${if (bookCount > 0) "Tous" else "Balados"} ${results.shows.size}") {
                    onChoice(SearchChoice(episodes = false))
                }
            }
            item(key = "episodes") {
                Pill(episodesShown, "Épisodes ${results.episodes.size}") { onChoice(SearchChoice(episodes = true)) }
            }
            if (bookCount > 0) {
                item(key = "books") {
                    Pill(!episodesShown && books, "Livres audio $bookCount") {
                        onChoice(SearchChoice(episodes = false, books = episodesShown || !books))
                    }
                }
            }
            if (themes.size > 1) {
                items(themes, key = { it.theme.name }) { entry ->
                    Pill(entry.theme == theme, "${entry.theme.label(french = true)} ${entry.count}") {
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
        item(key = "results_offline", contentType = "message") { Message("Le catalogue ne répond pas. Seuls les balados déjà connus sont montrés.") }
    }

    if (episodesShown) {
        if (results.episodes.isEmpty() && !results.searching) {
            item(key = "results_no_episode", contentType = "message") { Message("Aucun épisode ici.") }
        }
        val now = Clock.System.now().epochSeconds
        val offset = PodcastLibrary.utcOffsetSec()
        items(results.episodes, key = { "found_${it.id}" }, contentType = { "episode" }) { episode ->
            EpisodeRow(
                episode = episode,
                details =
                    listOf(
                        PodcastTexts.date(episode.publishedAt, now, offset, french = true),
                        progress[episode.id]?.takeIf { it.durationMs > 0L }?.let { minutesLeft(it) } ?: PodcastTexts.duration(episode.durationSec),
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                progress = progress[episode.id],
                playing = isPlaying && nowPlayingId == episode.id,
                current = nowPlayingId == episode.id,
                onMore = { onChoose(EpisodeChoice(episode)) },
                onClick = { onPlay(episode) },
            )
        }
        return
    }
    if (results.shows.isEmpty() && !results.searching) {
        item(key = "results_no_show", contentType = "message") { Message("Aucun balado trouvé.") }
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
                onToggleFollow = { actions.toggleFollow(show) },
                onClick = { actions.open(show) },
            )
        }
    }
}

@Composable
private fun NothingFound(
    query: String,
    onEverywhere: (() -> Unit)?,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
    ) {
        Icon(
            imageVector = AppIcons.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Text(
            text = "Aucun résultat pour « ${query.trim()} »",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "Essaie un autre mot, ou passe par une catégorie.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onEverywhere != null) Pill(true, "Chercher partout", icon = AppIcons.Search, onClick = onEverywhere)
    }
}

@Composable
private fun ThemeShortcut(
    theme: PodcastTheme,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier
                .roundedClickable(18.dp, onClick = onClick)
                .background(glass())
                .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(theme.tileColor),
        ) {
            Icon(AppIcons.Podcasts, contentDescription = null, tint = OnTile, modifier = Modifier.size(24.dp))
        }
        Column {
            Text(theme.label(french = true), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(
                text = "Catégorie",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
