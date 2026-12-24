/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * How the Podcasts tab arranges a long list of shows: shelves by theme and by
 * publisher, covers of the theme tiles, episodes that fit in the time at hand.
 * Pure Kotlin: the Android and iOS copies only differ by their package name.
 */

package moe.rukamori.archivetune.shared.podcast

data class PublisherShelf(
    val name: String,
    val shows: List<PodcastShow>,
)

data class ThemeShelf(
    val theme: PodcastTheme,
    val shows: List<PodcastShow>,
)

object PodcastShelves {
    private const val MIN_SHELF = 4
    private const val MAX_THEME_SHELVES = 7
    private const val MIN_PUBLISHER = 3
    private const val MAX_PUBLISHERS = 14
    private const val ACCENTED = "àâäáãéèêëíîïóôöõúùûüçñ"
    private const val PLAIN = "aaaaaeeeeiiioooouuuucn"

    /** Themes with enough shows for a shelf, the fullest first. A show stands on its main theme only. */
    fun themes(shows: List<PodcastShow>): List<ThemeShelf> =
        shows
            .groupBy { it.theme }
            .mapNotNull { (theme, group) -> theme?.takeIf { group.size >= MIN_SHELF }?.let { ThemeShelf(it, group) } }
            .sortedByDescending { it.shows.size }
            .take(MAX_THEME_SHELVES)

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
        val where = fold(text)
        return fold(query).split(' ').all { it in where }
    }

    private fun publisherName(
        author: String,
        area: PodcastArea,
    ): String {
        if (area == PodcastArea.QUEBEC) {
            PodcastCatalog.quebecPublishers.firstOrNull { it.owns(author) }?.let { return it.terms.first() }
        }
        return author.trim()
    }

    private fun fold(text: String): String =
        buildString(text.length) {
            text.trim().lowercase().forEach { char ->
                val at = ACCENTED.indexOf(char)
                append(if (at >= 0) PLAIN[at] else char)
            }
        }
}
