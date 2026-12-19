/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.innertube.models.Album
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.LibraryStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryStoreTest {
    private fun song(id: String) =
        SongItem(
            id = id,
            title = "Song $id",
            artists = listOf(Artist("Artist", "UC1")),
            album = Album("Album", "MPRE1"),
            duration = 180,
            thumbnail = "https://example.com/$id.jpg",
            explicit = true,
        )

    @Test
    fun likesSurviveARestart() {
        val storage = InMemoryStorage()
        val first = LibraryStore(storage)
        first.toggleLike(song("a"))
        first.toggleLike(song("b"))

        val reopened = LibraryStore(storage)
        assertEquals(listOf("b", "a"), reopened.data.value.likedSongs.map { it.id })
        val restored = reopened.data.value.likedSongs.last().toSongItem()
        assertEquals(song("a"), restored)
    }

    @Test
    fun toggleLikeTwiceRemovesTheSong() {
        val store = LibraryStore(InMemoryStorage())
        store.toggleLike(song("a"))
        assertTrue(store.isLiked("a"))
        store.toggleLike(song("a"))
        assertFalse(store.isLiked("a"))
    }

    @Test
    fun historyKeepsEachSongOnceNewestFirstAndIsCapped() {
        val store = LibraryStore(InMemoryStorage())
        store.recordPlay(song("a"))
        store.recordPlay(song("b"))
        store.recordPlay(song("a"))
        assertEquals(listOf("a", "b"), store.data.value.history.map { it.id })

        repeat(LibraryStore.HISTORY_LIMIT + 10) { store.recordPlay(song("s$it")) }
        assertEquals(LibraryStore.HISTORY_LIMIT, store.data.value.history.size)
        assertEquals("s${LibraryStore.HISTORY_LIMIT + 9}", store.data.value.history.first().id)
    }

    @Test
    fun savedAlbumsToggle() {
        val store = LibraryStore(InMemoryStorage())
        val album = AlbumItem(browseId = "MPRE1", playlistId = "OLAK1", title = "Album", artists = listOf(Artist("Artist", "UC1")), year = 2020, thumbnail = "")
        store.toggleAlbum(album)
        assertTrue(store.isAlbumSaved("MPRE1"))
        store.toggleAlbum(album)
        assertFalse(store.isAlbumSaved("MPRE1"))
    }

    @Test
    fun corruptStorageStartsEmpty() {
        val storage = InMemoryStorage()
        storage.set(LibraryStore.KEY, "not json")
        assertTrue(LibraryStore(storage).data.value.likedSongs.isEmpty())
    }
}
