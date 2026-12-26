/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.catalog

import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.innertube.models.filterVideo
import moe.rukamori.archivetune.shared.catalog.ExplicitDuplicates.dropCleanTwins
import moe.rukamori.archivetune.shared.catalog.SongVersions.dropSingleTwins

data class SearchSection(
    val title: String,
    val items: List<YTItem>,
)

data class AllResults(
    val hero: YTItem?,
    val artists: List<ArtistItem>,
    val sections: List<SearchSection>,
)

object SearchRanking {
    private fun matchTier(
        name: String,
        wanted: String,
    ): Int {
        if (wanted.isEmpty() || name.isEmpty()) return 4
        return when {
            name == wanted -> 0
            name.startsWith(wanted) -> 1
            name.split(' ').any { it.startsWith(wanted) } || wanted.split(' ').all { word -> name.split(' ').any { it.startsWith(word) } } -> 2
            name.contains(wanted) -> 3
            else -> 4
        }
    }

    fun <T> rankByName(
        items: List<T>,
        query: String,
        nameOf: (T) -> String,
    ): List<T> {
        if (items.size < 2 || query.isBlank()) return items
        val wanted = AlbumKindCatalog.normalizeArtist(query).trim()
        return items
            .mapIndexed { index, item -> Triple(matchTier(AlbumKindCatalog.normalizeArtist(nameOf(item)).trim(), wanted), index, item) }
            .sortedWith(compareBy<Triple<Int, Int, T>>({ it.first }, { it.second }))
            .map { it.third }
    }

    fun canBeHero(item: YTItem): Boolean = item is SongItem || item is AlbumItem || item is ArtistItem || item is PlaylistItem

    fun <T : YTItem> clean(
        items: List<T>,
        showVideos: Boolean,
    ): List<T> = items.filterVideo(!showVideos).dropCleanTwins()

    suspend fun cleanSongs(
        items: List<YTItem>,
        showVideos: Boolean,
    ): List<YTItem> = SongVersions.resolveForDisplay(clean(items, showVideos)).dropSingleTwins()

    /** Only album versions already known: looking them up for every letter typed got searches refused. */
    fun popularSongsFirst(
        items: List<YTItem>,
        query: String,
    ): List<YTItem> {
        if (items.count { it is SongItem } < 2) return SongVersions.withKnownAlbumVersions(items)
        val songs = SongVersions.withKnownAlbumVersions(items.filterIsInstance<SongItem>()).filterIsInstance<SongItem>()
        val ranked = SongVersions.sortByPopularity(SongVersions.mergeSameSongs(songs).dropSingleTwins(), query)
        return items.filterNot { it is SongItem } + ranked
    }

    fun buildAll(
        top: List<YTItem>,
        sections: List<SearchSection>,
        query: String,
    ): AllResults {
        val hero = top.firstOrNull()?.takeIf(::canBeHero)
        val artists =
            rankByName(
                (top + sections.flatMap { it.items }).filterIsInstance<ArtistItem>().distinctBy { it.id }.filterNot { it.id == hero?.id },
                query,
            ) { it.title }
        val artistIds = artists.mapTo(HashSet()) { it.id }
        val seen = HashSet<String>()
        hero?.let { seen += it.id }
        val listed =
            (listOf(SearchSection("Meilleurs résultats", top)) + sections).mapNotNull { section ->
                val items = section.items.filter { it.id !in artistIds && seen.add(it.id) }
                if (items.isEmpty()) null else section.copy(items = items)
            }
        return AllResults(hero, artists, listed)
    }
}
