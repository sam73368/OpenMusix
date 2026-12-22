/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.radio.RadioDirectory
import moe.rukamori.archivetune.shared.radio.RadioFavoritesStore
import moe.rukamori.archivetune.shared.radio.RadioSearch
import moe.rukamori.archivetune.shared.radio.RadioStations
import moe.rukamori.archivetune.shared.radio.isRadioMediaId
import moe.rukamori.archivetune.shared.radio.toFavorite
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RadioTest {
    @Test
    fun curatedStationsHaveUniqueIdsAndAWayToPlay() {
        val ids = RadioStations.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        RadioStations.all.forEach { station ->
            assertTrue(station.streamUrls.isNotEmpty() || station.directoryQuery != null, station.id)
            assertTrue(station.mediaId.isRadioMediaId())
            assertEquals(station, RadioStations.forMediaId(station.mediaId))
        }
    }

    @Test
    fun foldsAccentsAndPunctuation() {
        assertEquals("energie 94.3", RadioSearch.fold("Énergie 94,3"))
        assertEquals("ici premiere", RadioSearch.fold("ICI Première!"))
    }

    @Test
    fun parsesDirectoryResults() {
        val stations =
            RadioDirectory.parse(
                """
                [
                  {"stationuuid":"u1","name":" CIBL ","url":"http://a/stream","url_resolved":"https://b/stream.m3u8","state":"Quebec","tags":"community,news","bitrate":128,"hls":0},
                  {"stationuuid":"","name":"No id","url":"http://x"},
                  {"stationuuid":"u3","name":"Bad url","url":"rtsp://x"}
                ]
                """.trimIndent(),
            )
        assertEquals(1, stations.size)
        val cibl = stations.single()
        assertEquals("CIBL", cibl.name)
        assertEquals("https://b/stream.m3u8", cibl.url)
        assertTrue(cibl.hls)
        assertEquals("omradio:rb:h:u1", cibl.mediaId)
        assertEquals("u1", RadioStations.directoryUuid(cibl.mediaId))
    }

    @Test
    fun favoritesToggleAndPersist() {
        val storage = InMemoryStorage()
        val station = RadioStations.all.first().toFavorite()
        RadioFavoritesStore(storage).toggle(station)
        assertTrue(RadioFavoritesStore(storage).isFavorite(station.mediaId))
        RadioFavoritesStore(storage).toggle(station)
        assertFalse(RadioFavoritesStore(storage).isFavorite(station.mediaId))
    }
}
