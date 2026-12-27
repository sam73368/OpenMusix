/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.search

import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SearchSuggestions
import moe.rukamori.archivetune.innertube.pages.SearchResult
import moe.rukamori.archivetune.innertube.pages.SearchSummaryPage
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

    /** What can be shown for [query] while YouTube refuses searches, or null if there is nothing. */
    suspend fun fallback(query: String): SearchFallback.Results? {
        val suggestions = searchSuggestions(query).getOrNull() ?: return null
        val artistId = SearchFallback.artistIdFor(query, suggestions.recommendedItems)
        val page =
            artistId?.let { id ->
                traffic.runUnmetered("a|${scope(true)}|$id", keep = { true }) { YouTube.artist(id) }.getOrNull()
            }
        return SearchFallback.assemble(suggestions.recommendedItems, page)
    }

    private fun isRejectedSession(error: Throwable): Boolean {
        if (error is CancellationException || SearchTraffic.isBlock(error)) return false
        val message = error.message.orEmpty()
        return message.contains("invalid: 400") || message.contains("invalid: 401") || message.contains("invalid: 403")
    }
}
