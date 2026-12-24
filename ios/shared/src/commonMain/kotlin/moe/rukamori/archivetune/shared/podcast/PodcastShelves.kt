/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * How the Podcasts tab arranges a long list of shows: what stands out, themes
 * and publishers to choose from, orders of a list, episodes that fit in the
 * time at hand.
 * Pure Kotlin: the Android and iOS copies only differ by their package name.
 */

package moe.rukamori.archivetune.shared.podcast

data class PublisherShelf(
    val name: String,
    val shows: List<PodcastShow>,
)

data class ThemeCount(
    val theme: PodcastTheme,
    val count: Int,
)

enum class PodcastSort { POPULAR, RECENT, NAME }

object PodcastShelves {
    /** The first shows have their own section: what stands out is looked for after them. */
    const val TOP_COUNT = 5
    private const val FEATURED_POOL = 60
    private const val RECENT_SECONDS = 7 * 86_400L
    private const val RECENT_PER_PUBLISHER = 2
    private const val MIN_PUBLISHER = 3
    private const val MAX_PUBLISHERS = 14

    /** Shows worth a look under the most popular ones, each from another theme. */
    fun featured(
        shows: List<PodcastShow>,
        count: Int,
    ): List<PodcastShow> {
        val pool = shows.drop(TOP_COUNT).take(FEATURED_POOL).filter { it.artwork.isNotBlank() }
        val varied = pool.distinctBy { it.theme }
        return (varied + (pool - varied.toSet())).take(count)
    }

    /** Shows with an episode of the last days, the last one first, without letting a publisher fill the row. */
    fun recent(
        shows: List<PodcastShow>,
        nowSec: Long,
        count: Int,
    ): List<PodcastShow> {
        val seen = HashMap<String, Int>()
        return shows
            .filter { it.updatedAt >= nowSec - RECENT_SECONDS }
            .sortedByDescending { it.updatedAt }
            .filter { show ->
                val place = seen[show.author] ?: 0
                seen[show.author] = place + 1
                place < RECENT_PER_PUBLISHER
            }.take(count)
    }

    /** Episodes started and not finished, the last one heard first. One taken off the list ([hidden], at what time) comes back once it is played again. */
    fun toResume(
        recents: List<PodcastEpisodeRef>,
        progress: Map<String, EpisodeProgress>,
        hidden: Map<String, Long>,
        count: Int,
    ): List<PodcastEpisodeRef> =
        recents
            .filter { episode -> progress[episode.id]?.let { !it.finished && it.updatedAt > (hidden[episode.id] ?: 0L) } == true }
            .take(count)

    /** Popular shows in the themes the person listens to, one theme after the other. The most popular ones when nothing is known. */
    fun suggestions(
        shows: List<PodcastShow>,
        followed: List<PodcastShow>,
        recents: List<PodcastEpisodeRef>,
        count: Int,
    ): List<PodcastShow> {
        val mine = followed.mapTo(HashSet()) { it.id }.also { ids -> recents.mapTo(ids) { it.showId } }
        val weights = HashMap<String, Int>()
        (shows.filter { it.id in mine } + followed)
            .distinctBy { it.id }
            .forEach { show -> show.themes.forEachIndexed { index, theme -> weights[theme] = (weights[theme] ?: 0) + if (index == 0) 2 else 1 } }
        val others = shows.filter { it.id !in mine && it.artwork.isNotBlank() }
        val liked = weights.entries.sortedByDescending { it.value }.take(3).map { (theme, _) -> others.filter { it.themes.firstOrNull() == theme } }
        val inTurn = (0 until count).flatMap { rank -> liked.mapNotNull { it.getOrNull(rank) } }
        return (inTurn + others).distinctBy { it.id }.take(count)
    }

    /** Every theme found in the list, the fullest first. A show counts in each of its themes. */
    fun themes(shows: List<PodcastShow>): List<ThemeCount> =
        PodcastTheme.entries
            .map { theme -> ThemeCount(theme, shows.count { theme.name in it.themes }) }
            .filter { it.count > 0 }
            .sortedByDescending { it.count }

    /** The line under a title: who makes it, then what it is. */
    fun caption(
        show: PodcastShow,
        french: Boolean,
    ): String =
        if (show.isBook) {
            listOf(show.author, show.genre, PodcastTexts.duration(show.durationSec))
        } else {
            listOf(show.hosts.ifBlank { show.author }, show.theme?.label(french).orEmpty())
        }.filter { it.isNotBlank() }.joinToString(" · ")

    /** Kinds of books, the fullest first. */
    fun genres(books: List<PodcastShow>): List<Pair<String, Int>> =
        books.groupingBy { it.genre }.eachCount().toList().sortedByDescending { it.second }

    fun arranged(
        shows: List<PodcastShow>,
        sort: PodcastSort,
    ): List<PodcastShow> =
        when (sort) {
            PodcastSort.POPULAR -> shows
            PodcastSort.RECENT -> shows.sortedByDescending { it.updatedAt }
            PodcastSort.NAME -> shows.sortedBy { PodcastSearch.fold(it.title) }
        }

    /** Publishers with several shows in the list. The names of Québec's are gathered: "QUB radio" and "QUB" are one. */
    fun publishers(
        shows: List<PodcastShow>,
        area: PodcastArea,
    ): List<PublisherShelf> =
        shows
            .filter { it.author.isNotBlank() }
            .groupBy { publisherName(it.author, area) }
            .filter { it.value.size >= MIN_PUBLISHER }
            .map { (name, group) -> PublisherShelf(name, group) }
            .sortedByDescending { it.shows.size }
            .take(MAX_PUBLISHERS)

    /** A cover for each theme, never twice the same one while there is a choice. */
    fun themeCovers(shows: List<PodcastShow>): Map<PodcastTheme, String> {
        val used = HashSet<String>()
        return PodcastTheme.entries
            .mapNotNull { theme ->
                val candidates = shows.filter { it.artwork.isNotBlank() && theme.name in it.themes }.sortedBy { it.themes.indexOf(theme.name) }
                val cover = (candidates.firstOrNull { it.artwork !in used } ?: candidates.firstOrNull())?.artwork ?: return@mapNotNull null
                used += cover
                theme to cover
            }.toMap()
    }

    /** Episodes that can be heard to the end in [maxMinutes], from where they were left. Null keeps them all. */
    fun fitting(
        episodes: List<PodcastEpisodeRef>,
        maxMinutes: Int?,
        leftMs: (String) -> Long?,
    ): List<PodcastEpisodeRef> =
        if (maxMinutes == null) {
            episodes
        } else {
            episodes.filter { (leftMs(it.id) ?: (it.durationSec * 1000L)) in 1..maxMinutes * 60_000L }
        }

    /** Every word of [query] is somewhere in [text], accents and capitals aside. */
    fun matches(
        query: String,
        text: String,
    ): Boolean {
        val where = PodcastSearch.fold(text)
        return PodcastSearch.fold(query).split(' ').all { it in where }
    }

    /** The name under which [publishers] gathers a show. */
    fun publisherName(
        author: String,
        area: PodcastArea,
    ): String {
        if (area == PodcastArea.QUEBEC) {
            PodcastCatalog.quebecPublishers.firstOrNull { it.owns(author) }?.let { return it.terms.first() }
        }
        return author.trim()
    }
}
