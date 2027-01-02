/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.LibraryStore
import moe.rukamori.archivetune.shared.library.Pin
import moe.rukamori.archivetune.shared.library.PlaylistCsv
import moe.rukamori.archivetune.shared.library.PlaylistImport
import moe.rukamori.archivetune.shared.library.isOwnPlaylistId
import moe.rukamori.archivetune.shared.library.visiblePlaylists
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OwnPlaylistTest {
    private fun song(
        id: String,
        title: String = id,
    ) = SongItem(id = id, title = title, artists = listOf(Artist("Someone", null)), thumbnail = "https://example.com/$id.jpg")

    private fun LibraryStore.ids(id: String) = ownPlaylist(id)?.songs?.map { it.id }

    @Test
    fun aPlaylistIsMadeChangedAndKept() {
        val storage = InMemoryStorage()
        val library = LibraryStore(storage)
        val id = assertNotNull(library.createOwnPlaylist("  Route  ", listOf(song("a"), song("b"))))
        assertTrue(id.isOwnPlaylistId())
        library.addToOwnPlaylist(id, listOf(song("c")))
        library.moveInOwnPlaylist(id, 2, 0)
        assertEquals(listOf("c", "a", "b"), library.ids(id))
        library.removeFromOwnPlaylist(id, 1, "b")
        assertEquals(listOf("c", "a", "b"), library.ids(id), "the song at this place is another one")
        library.removeFromOwnPlaylist(id, 1, "a")
        library.renameOwnPlaylist(id, "Auto")

        val reopened = LibraryStore(storage)
        assertEquals("Auto", reopened.ownPlaylist(id)?.name)
        assertEquals(listOf("c", "b"), reopened.ids(id))
        assertEquals(listOf(id), visiblePlaylists(reopened.data.value, null, false).map { it.id })
    }

    @Test
    fun twoPlaylistsMadeAtOnceHaveTheirOwnIds() {
        val library = LibraryStore(InMemoryStorage())
        assertEquals(3, List(3) { library.createOwnPlaylist("Liste $it") }.distinct().size)
        assertNull(library.createOwnPlaylist("   "))
    }

    @Test
    fun deletingAPlaylistAlsoForgetsItsPin() {
        val library = LibraryStore(InMemoryStorage())
        val id = assertNotNull(library.createOwnPlaylist("Route"))
        library.togglePin(Pin(Pin.PLAYLIST, id, "Route"))
        library.setPlaylistHidden(id, true)
        library.deleteOwnPlaylist(id)
        assertTrue(library.data.value.pins.isEmpty())
        assertTrue(library.data.value.hiddenPlaylists.isEmpty())
    }

    @Test
    fun aPinnedSongComesBackWhole() {
        val pin = assertNotNull(Pin.of(song("a", "Titre")))
        assertEquals("Titre", (pin.toItem() as SongItem).title)
    }

    @Test
    fun theExportCanBeImportedAgain() {
        val lines = PlaylistImport.parse(PlaylistCsv.content(listOf(song("dQw4w9WgXcQ", "Say \"hi\", twice"), song("abcdefghij-", "+ Plus"))))
        assertEquals(listOf("Say \"hi\", twice", "+ Plus"), lines.map { it.title })
        assertEquals(listOf("dQw4w9WgXcQ", "abcdefghij-"), lines.map { it.id })
        assertEquals("Someone", lines.first().artist)
    }

    @Test
    fun aM3uFileGivesArtistsAndTitles() {
        val lines = PlaylistImport.parse("#EXTM3U\r\n#EXTINF:210,Daft Punk - One More Time\r\nhttps://youtu.be/FGBhQbmPwH8\r\n/music/Solo.mp3\r\n")
        assertEquals(PlaylistImport.Line("One More Time", "Daft Punk", "FGBhQbmPwH8"), lines[0])
        assertEquals(PlaylistImport.Line("Solo"), lines[1])
    }

    @Test
    fun playlistLinksAreUnderstood() {
        assertEquals("PLabc_12-3", PlaylistImport.playlistId("https://music.youtube.com/playlist?list=PLabc_12-3&si=x"))
        assertEquals("PLabcdefghij", PlaylistImport.playlistId("PLabcdefghij"))
        assertNull(PlaylistImport.playlistId("https://example.com"))
    }
}
