/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.download.DownloadCallback
import moe.rukamori.archivetune.shared.download.DownloadState
import moe.rukamori.archivetune.shared.download.DownloadStore
import moe.rukamori.archivetune.shared.download.SongFiles
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.settings.AppSettings
import moe.rukamori.archivetune.shared.settings.SettingsStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DownloadStoreTest {
    private class FakeFiles : SongFiles {
        val onDisk = mutableSetOf<String>()
        val started = mutableListOf<String>()
        val callbacks = mutableMapOf<String, DownloadCallback>()

        override fun downloadSong(
            videoId: String,
            callback: DownloadCallback,
        ) {
            started += videoId
            callbacks[videoId] = callback
        }

        fun finish(
            id: String,
            error: String? = null,
        ) {
            if (error == null) onDisk += id
            callbacks.getValue(id).onFinished(id, error)
        }

        override fun deleteDownload(videoId: String) {
            onDisk -= videoId
        }

        override fun downloadedSongIds(): List<String> = onDisk.toList()
    }

    private fun song(id: String) = SongItem(id = id, title = "Titre $id", artists = listOf(Artist("Artiste", null)), thumbnail = "")

    @Test
    fun downloadsTwoAtATimeAndKeepsFinishedSongs() {
        val files = FakeFiles()
        val store = DownloadStore(files, InMemoryStorage())
        store.downloadAll(listOf(song("a"), song("b"), song("c")))
        assertEquals(listOf("a", "b"), files.started)
        assertIs<DownloadState.Queued>(store.states.value["c"])
        files.finish("a")
        assertEquals(listOf("a", "b", "c"), files.started)
        assertTrue(store.isDownloaded("a"))
        files.finish("b", error = "HTTP 403")
        assertIs<DownloadState.Failed>(store.states.value["b"])
        assertFalse(store.isDownloaded("b"))
    }

    @Test
    fun survivesRestartOnlyWhenFileStillExists() {
        val files = FakeFiles()
        val storage = InMemoryStorage()
        val store = DownloadStore(files, storage)
        store.download(song("a"))
        store.download(song("b"))
        files.finish("a")
        files.finish("b")
        files.onDisk -= "b"
        val restored = DownloadStore(files, storage)
        assertEquals(listOf("a"), restored.songs.value.map { it.id })
    }

    @Test
    fun deleteRemovesFileAndEntry() {
        val files = FakeFiles()
        val store = DownloadStore(files, InMemoryStorage())
        store.download(song("a"))
        files.finish("a")
        store.delete("a")
        assertFalse(store.isDownloaded("a"))
        assertTrue(files.onDisk.isEmpty())
    }

    @Test
    fun settingsPersist() {
        val storage = InMemoryStorage()
        SettingsStore(storage).update { it.copy(radioWhenQueueEnds = false) }
        assertEquals(SettingsStore(InMemoryStorage()).current.copy(radioWhenQueueEnds = false), SettingsStore(storage).current)
    }

    @Test
    fun queueSurvivesRelaunch() {
        val storage = InMemoryStorage()
        val files = FakeFiles()
        val store = DownloadStore(files, storage)
        store.downloadAll(listOf(song("a"), song("b"), song("c")))
        files.onDisk += "a"
        val relaunched = FakeFiles().also { it.onDisk += "a" }
        val again = DownloadStore(relaunched, storage)
        assertTrue(again.isDownloaded("a"))
        assertEquals(listOf("b", "c"), relaunched.started)
        relaunched.finish("b")
        relaunched.finish("c")
        assertEquals(setOf("a", "b", "c"), DownloadStore(relaunched, storage).songs.value.map { it.id }.toSet())
        assertTrue(store.songs.value.isEmpty())
    }
}
