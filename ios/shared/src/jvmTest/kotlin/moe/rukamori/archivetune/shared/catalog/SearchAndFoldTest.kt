/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.catalog

import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import java.text.Normalizer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SearchAndFoldTest {
    @Test
    fun foldMatchesJavaNormalizer() {
        val samples = listOf("Coup De Grâce", "Françoise Hardy", "Ñandú", "Ça va", "Œuvre", "Śląsk", "naïve", "Mötley Crüe")
        samples.forEach { text ->
            val java = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()
            assertEquals(java, TextFold.fold(text), text)
        }
        assertEquals("the death of slim shady coup de grace ", TextFold.spaceNonWord(TextFold.fold("THE DEATH OF SLIM SHADY (Coup De Grâce)")))
    }

    private fun artist(
        id: String,
        name: String,
    ) = ArtistItem(id = id, title = name, thumbnail = "", shuffleEndpoint = null, radioEndpoint = null)

    @Test
    fun allResultsPutArtistsInTheRowAndDeduplicate() {
        val song = SongItem(id = "s1", title = "Lose Yourself", artists = listOf(Artist("Eminem", "UCem")), thumbnail = "")
        val eminem = artist("UCem", "Eminem")
        val other = artist("UCx", "Eminem Tribute")
        val album = AlbumItem(browseId = "MPREb1", playlistId = "p", title = "Curtain Call", artists = null, thumbnail = "")
        val results =
            SearchRanking.buildAll(
                top = listOf(song, other, eminem),
                sections =
                    listOf(
                        SearchSection("Chansons", listOf(song, SongItem(id = "s2", title = "Mockingbird", artists = emptyList(), thumbnail = ""))),
                        SearchSection("Albums", listOf(album)),
                        SearchSection("Artistes", listOf(eminem)),
                    ),
                query = "eminem",
            )
        assertEquals("s1", results.hero?.id)
        assertEquals(listOf("UCem", "UCx"), results.artists.map { it.id })
        assertEquals(listOf("Chansons", "Albums"), results.sections.map { it.title })
        assertEquals(listOf("s2"), results.sections.first().items.map { it.id })
    }

    @Test
    fun editionServiceReplacesBaseWithBiggerEdition() {
        val service = AlbumEditionService(InMemoryStorage())
        val base = AlbumItem(browseId = "tdoss", playlistId = "p1", title = "The Death of Slim Shady", artists = listOf(Artist("Eminem", "UCem")), year = 2024, thumbnail = "")
        val cdg = AlbumItem(browseId = "cdg", playlistId = "p2", title = "The Death of Slim Shady (Coup De Grâce)", artists = listOf(Artist("Eminem", "UCem")), year = 2024, thumbnail = "")
        val tracks = (1..19).map { "Track $it" }
        service.record(AlbumEditionService.StoredInfo(1L, 0L, tracks, AlbumEditionService.toStored(base), listOf(AlbumEditionService.toStored(cdg))))
        service.record(AlbumEditionService.StoredInfo(1L, 0L, tracks + listOf("Bonus 1", "Bonus 2"), AlbumEditionService.toStored(cdg)))
        val result = service.quick(listOf(base))
        assertEquals(listOf("cdg"), result.display.map { it.id })
        assertEquals("cdg", result.replacements["tdoss"]?.id)
        assertEquals("tdoss", result.baseOf["cdg"]?.id)
        assertNull(result.replacements["cdg"])
    }
}
