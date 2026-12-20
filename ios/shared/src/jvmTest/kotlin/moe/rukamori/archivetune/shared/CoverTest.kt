/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import moe.rukamori.archivetune.shared.covers.CoverSearch
import moe.rukamori.archivetune.shared.covers.CoverStore
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CoverTest {
    private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test
    fun parsesCatalogues() {
        val itunes = CoverSearch.parseItunes(obj("""{"results":[{"artworkUrl100":"https://a/100x100bb.jpg","collectionName":"Ici","artistName":"Pérusse"}]}"""))
        assertEquals("https://a/1400x1400bb.jpg", itunes.single().url)
        assertEquals("Apple Music · 1400×1400", itunes.single().sourceLabel)
        val deezer = CoverSearch.parseDeezer(obj("""{"data":[{"cover_xl":"https://d/xl","cover_big":"https://d/big","title":"T","artist":{"name":"A"}}]}"""))
        assertEquals("https://d/big", deezer.single().previewUrl)
        assertEquals("A", deezer.single().artist)
        val mb = CoverSearch.parseMusicBrainz(obj("""{"release-groups":[{"id":"x1","title":"T","artist-credit":[{"name":"A","joinphrase":" & "},{"name":"B"}]}]}"""))
        assertEquals("https://coverartarchive.org/release-group/x1/front-1200", mb.single().url)
        assertEquals("A & B", mb.single().artist)
        assertEquals(listOf("1", "a", "2"), CoverSearch.interleave(listOf(listOf(itunes[0].copy(url = "1"), itunes[0].copy(url = "2")), listOf(itunes[0].copy(url = "a")))).map { it.url })
    }

    @Test
    fun storeKeepsFirstOriginalAndPortableLocalFiles() {
        val store = CoverStore(InMemoryStorage())
        store.set("MPREb_1", "https://new/1", "https://old")
        store.set("MPREb_1", "https://new/2", "https://new/1")
        assertEquals("https://new/2", store.coverFor("MPREb_1"))
        assertEquals("https://old", store.clear("MPREb_1"))
        assertNull(store.coverFor("MPREb_1"))
        CoverStore.localBase = "file:///new/container/OpenMusixCovers/"
        store.set("plex:9", "file:///old/container/Library/Application%20Support/OpenMusixCovers/abc.jpg", null)
        assertEquals("local-cover:abc.jpg", store.overrides.value["plex:9"]?.url)
        assertEquals("file:///new/container/OpenMusixCovers/abc.jpg", store.coverFor("plex:9"))
        CoverStore.localBase = null
    }
}
