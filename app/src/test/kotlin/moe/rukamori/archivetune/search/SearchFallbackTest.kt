/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 License Section 4 & Section 5
 */

package moe.rukamori.archivetune.search

import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.pages.ArtistPage
import moe.rukamori.archivetune.innertube.pages.ArtistSection
import moe.rukamori.archivetune.innertube.pages.ArtistSectionLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchFallbackTest {
    private fun song(
        id: String,
        artist: String,
        artistId: String?,
    ) = SongItem(id = id, title = "Titre $id", artists = listOf(Artist(artist, artistId)), thumbnail = "")

    private fun artist(
        id: String,
        name: String,
    ) = ArtistItem(id = id, title = name, thumbnail = null, shuffleEndpoint = null, radioEndpoint = null)

    private val suggestions = listOf(song("s1", "Mario Pelchat", "UCmario"), song("s2", "Taylor Swift", "UCtaylor"))

    @Test
    fun findsTheArtistNamedInTheSearch() {
        assertEquals("UCmario", SearchFallback.artistIdFor("mario pelchat", suggestions))
        assertEquals("UCmario", SearchFallback.artistIdFor("Mario Pelchat noël", suggestions))
        assertNull(SearchFallback.artistIdFor("marjo", suggestions))
        assertNull(SearchFallback.artistIdFor("", suggestions))
    }

    @Test
    fun completesTheSuggestionsWithTheArtistPage() {
        val album = AlbumItem(browseId = "MPREb_1", playlistId = "OLAK", title = "Album", artists = null, thumbnail = "")
        val page =
            ArtistPage(
                artist = artist("UCmario", "Mario Pelchat"),
                sections =
                    listOf(
                        ArtistSection("Titres", listOf(suggestions[0], song("s3", "Mario Pelchat", "UCmario")), null, ArtistSectionLayout.LIST),
                        ArtistSection("Albums", listOf(album), null, ArtistSectionLayout.GRID),
                        ArtistSection("Artistes similaires", listOf(artist("UCother", "Autre")), null, ArtistSectionLayout.GRID),
                    ),
                description = null,
            )
        val results = SearchFallback.assemble(suggestions, page)!!
        assertEquals("UCmario", results.top.first().id)
        assertEquals(listOf("s1", "s2", "s3"), results.songs.map { it.id })
        assertEquals(listOf("MPREb_1"), results.albums.map { it.id })
        assertEquals(listOf("UCmario"), results.artists.map { it.id })
    }

    @Test
    fun nothingFoundIsNull() {
        assertNull(SearchFallback.assemble(emptyList(), null))
    }
}
