/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.search

import moe.rukamori.archivetune.shared.settings.ContentPreferences
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.io.IOException
import moe.rukamori.archivetune.innertube.SearchFilter
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SearchSuggestions
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.innertube.pages.SearchResult
import moe.rukamori.archivetune.innertube.pages.SearchSummaryPage
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** iOS twin of Android's YouTubeSearch: every YouTube search goes through here, see [SearchTraffic]. */
@OptIn(ExperimentalTime::class)
object YouTubeSearch {
    val traffic =
        SearchTraffic(
            now = { Clock.System.now().toEpochMilliseconds() },
            isNetworkError = { it is IOException || it is HttpRequestTimeoutException },
        )

    private fun scope(): String = "${YouTube.innerTube.locale.gl}|${YouTube.innerTube.locale.hl}|${YouTube.innerTube.useLoginForBrowse}"

    private fun normalized(query: String): String = query.trim().lowercase()

    suspend fun search(
        query: String,
        filter: SearchFilter,
        priority: SearchPriority = SearchPriority.USER,
    ): Result<SearchResult> =
        traffic.run("s|${scope()}|${filter.value}|${normalized(query)}", priority, keep = { it.items.isNotEmpty() }) {
            YouTube.search(query, filter)
        }.map { it.copy(items = ContentPreferences.allowed(it.items)) }

    suspend fun searchSummary(query: String): Result<SearchSummaryPage> =
        traffic.run("t|${scope()}|${normalized(query)}", SearchPriority.USER, keep = { it.summaries.isNotEmpty() }) {
            YouTube.searchSummary(query)
        }.map { page -> page.copy(summaries = page.summaries.map { it.copy(items = ContentPreferences.allowed(it.items)) }) }

    suspend fun searchSuggestions(query: String): Result<SearchSuggestions> =
        traffic.runUnmetered(
            "q|${scope()}|${normalized(query)}",
            keep = { it.queries.isNotEmpty() || it.recommendedItems.isNotEmpty() },
        ) { YouTube.searchSuggestions(query) }

    /** What can be shown for [query] while YouTube refuses searches, or null if there is nothing. */
    suspend fun fallback(query: String): SearchFallback.Results? {
        val suggestions = searchSuggestions(query).getOrNull() ?: return null
        val artistId = SearchFallback.artistIdFor(query, suggestions.recommendedItems)
        if (artistId == null) {
            return SearchFallback.assemble(suggestions.recommendedItems + completedItems(query, suggestions), null)
        }
        val page = traffic.runUnmetered("a|${scope()}|$artistId", keep = { true }) { YouTube.artist(artistId) }.getOrNull()
        return SearchFallback.assemble(suggestions.recommendedItems, page)
    }

    /** Without an artist page, the items of the first completed searches make a longer list. */
    private suspend fun completedItems(
        query: String,
        suggestions: SearchSuggestions,
    ): List<YTItem> =
        coroutineScope {
            suggestions.queries
                .filter { normalized(it) != normalized(query) }
                .take(COMPLETED_QUERIES)
                .map { completed -> async { searchSuggestions(completed).getOrNull()?.recommendedItems.orEmpty() } }
                .awaitAll()
                .flatten()
        }

    private const val COMPLETED_QUERIES = 3

    fun messageFor(error: Throwable?): String =
        when (traffic.kindOf(error)) {
            SearchFailureKind.OFFLINE -> "pas de connexion."
            SearchFailureKind.BLOCKED -> "YouTube a mis en pause les recherches de ce réseau pour un moment."
            SearchFailureKind.OTHER -> "la recherche n'a pas fonctionné."
        }
}
