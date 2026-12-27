/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.search

import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SearchSuggestions
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.innertube.pages.SearchResult
import moe.rukamori.archivetune.innertube.pages.SearchSummaryPage
import timber.log.Timber
import java.io.IOException

/**
 * Every YouTube search of the app goes through here, never through [YouTube] directly: see
 * [SearchTraffic] for why. Give the honest [SearchPriority]; the default is for searches a person
 * (or the song about to play) is waiting for.
 */
object YouTubeSearch {
    val traffic = SearchTraffic(now = SystemClock::elapsedRealtime, isNetworkError = { it is IOException })

    /** Results depend on the pinned region and on whether the account is used. */
    private fun scope(useAccountContext: Boolean): String {
        val locale = YouTube.locale
        return "${locale.gl}|${locale.hl}|${useAccountContext && YouTube.useLoginForBrowse}"
    }

    private fun normalized(query: String): String = query.trim().lowercase()

    suspend fun search(
        query: String,
        filter: YouTube.SearchFilter,
        useAccountContext: Boolean = true,
        priority: SearchPriority = SearchPriority.USER,
    ): Result<SearchResult> =
        traffic.run(
            key = "s|${scope(useAccountContext)}|${filter.value}|${normalized(query)}",
            priority = priority,
            keep = { it.items.isNotEmpty() },
        ) {
            val result = YouTube.search(query, filter, useAccountContext)
            val error = result.exceptionOrNull()
            // An expired session answers 400/401: the search itself works signed out.
            if (error != null && useAccountContext && isRejectedSession(error)) {
                YouTube.search(query, filter, useAccountContext = false)
            } else {
                result
            }
        }

    suspend fun searchSummary(
        query: String,
        priority: SearchPriority = SearchPriority.USER,
    ): Result<SearchSummaryPage> =
        traffic.run(
            key = "t|${scope(true)}|${normalized(query)}",
            priority = priority,
            keep = { it.summaries.isNotEmpty() },
        ) { YouTube.searchSummary(query) }

    suspend fun searchContinuation(
        continuation: String,
        useAccountContext: Boolean = true,
        priority: SearchPriority = SearchPriority.USER,
    ): Result<SearchResult> =
        traffic.run(
            key = "c|${scope(useAccountContext)}|$continuation",
            priority = priority,
            keep = { it.items.isNotEmpty() },
        ) { YouTube.searchContinuation(continuation, useAccountContext) }

    suspend fun searchSuggestions(query: String): Result<SearchSuggestions> =
        traffic.runUnmetered(
            key = "q|${scope(true)}|${normalized(query)}",
            keep = { it.queries.isNotEmpty() || it.recommendedItems.isNotEmpty() },
        ) { YouTube.searchSuggestions(query) }
            .onFailure { error ->
                Timber.tag("Search").w("Suggestions failed (%s): %s", traffic.kindOf(error), describe(error))
            }

    /** What can be shown for [query] while YouTube refuses searches, or null if there is nothing. */
    suspend fun fallback(query: String): SearchFallback.Results? {
        val suggestions = searchSuggestions(query).getOrNull() ?: return null
        val artistId = SearchFallback.artistIdFor(query, suggestions.recommendedItems)
        if (artistId == null) {
            return SearchFallback.assemble(suggestions.recommendedItems + completedItems(query, suggestions), null)
        }
        val page = traffic.runUnmetered("a|${scope(true)}|$artistId", keep = { true }) { YouTube.artist(artistId) }.getOrNull()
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

    /** Songs for [query], from the suggestions when the search itself fails. */
    suspend fun findSongs(
        query: String,
        useAccountContext: Boolean = true,
    ): List<SongItem> {
        val found = search(query, YouTube.SearchFilter.FILTER_SONG, useAccountContext).getOrNull()?.items
        val items = found?.takeIf { it.isNotEmpty() } ?: searchSuggestions(query).getOrNull()?.recommendedItems.orEmpty()
        return items.filterIsInstance<SongItem>().distinctBy { it.id }
    }

    /** One log line: Google's refusal is a whole web page. */
    fun describe(error: Throwable): String {
        val cause = generateSequence(error) { it.cause }.take(6).last()
        return "${cause.javaClass.simpleName}: ${cause.message.orEmpty().replace(Regex("\\s+"), " ").take(220)}"
    }

    private const val COMPLETED_QUERIES = 3

    private fun isRejectedSession(error: Throwable): Boolean {
        if (error is CancellationException || SearchTraffic.isBlock(error)) return false
        val message = error.message.orEmpty()
        return message.contains("invalid: 400") || message.contains("invalid: 401") || message.contains("invalid: 403")
    }
}
