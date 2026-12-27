/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.search

import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.innertube.pages.ArtistPage
import moe.rukamori.archivetune.utils.AlbumKindCatalog

/**
 * Results for when YouTube refuses searches: the suggestions and the artist pages keep working,
 * and together they hold the songs, albums and playlists people usually look for.
 * On Android, songs of the library complete them.
 */
object SearchFallback {
    data class Results(
        val top: List<YTItem>,
        val songs: List<SongItem>,
        val albums: List<AlbumItem>,
        val artists: List<ArtistItem>,
        val playlists: List<PlaylistItem>,
    )

    /** The artist [query] names, so "mario pelchat noel" finds Mario Pelchat but "mario" does not find Mario Pelchat. */
    fun artistIdFor(
        query: String,
        items: List<YTItem>,
    ): String? {
        val wanted = " ${AlbumKindCatalog.normalizeArtist(query)} "
        if (wanted.isBlank()) return null
        val candidates =
            items.flatMap { item ->
                when (item) {
                    is ArtistItem -> listOf(item.title to item.id)
                    is SongItem -> item.artists.map { it.name to it.id }
                    is AlbumItem -> item.artists.orEmpty().map { it.name to it.id }
                    else -> emptyList()
                }
            }
        return candidates
            .mapNotNull { (name, id) ->
                val key = AlbumKindCatalog.normalizeArtist(name)
                if (key.isEmpty() || id.isNullOrBlank() || !wanted.contains(" $key ")) null else key to id
            }.maxByOrNull { it.first.length }
            ?.second
    }

    fun assemble(
        suggested: List<YTItem>,
        page: ArtistPage?,
    ): Results? {
        val artist = page?.artist
        val fromPage =
            page
                ?.sections
                .orEmpty()
                .flatMap { it.items }
                // The artist page also lists similar artists, which were not searched for.
                .filterNot { it is ArtistItem }
        val all = (suggested + fromPage).distinctBy { it.id }
        val top = (listOfNotNull(artist) + suggested).distinctBy { it.id }
        if (top.isEmpty() && all.isEmpty()) return null
        return Results(
            top = top,
            songs = all.filterIsInstance<SongItem>(),
            albums = all.filterIsInstance<AlbumItem>(),
            artists = (listOfNotNull(artist) + suggested.filterIsInstance<ArtistItem>()).distinctBy { it.id },
            playlists = all.filterIsInstance<PlaylistItem>(),
        )
    }
}
