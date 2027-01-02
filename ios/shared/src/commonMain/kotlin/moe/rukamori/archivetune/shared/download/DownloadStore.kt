/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.download

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.library.toSaved

interface SongFiles {
    fun downloadSong(
        videoId: String,
        callback: DownloadCallback,
    )

    fun deleteDownload(videoId: String)

    fun downloadedSongIds(): List<String>
}

interface DownloadCallback {
    fun onProgress(
        videoId: String,
        fraction: Double,
    )

    fun onFinished(
        videoId: String,
        error: String?,
    )
}

object NoSongFiles : SongFiles {
    override fun downloadSong(
        videoId: String,
        callback: DownloadCallback,
    ) = callback.onFinished(videoId, "Téléchargement indisponible")

    override fun deleteDownload(videoId: String) = Unit

    override fun downloadedSongIds(): List<String> = emptyList()
}

sealed interface DownloadState {
    data object Queued : DownloadState

    data class Running(
        val fraction: Double,
    ) : DownloadState

    data class Failed(
        val message: String,
    ) : DownloadState
}

class DownloadStore(
    private val files: SongFiles,
    private val storage: KeyValueStorage,
    private val maxParallel: Int = 2,
    private val mayStart: () -> Boolean = { true },
) : DownloadCallback {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(SavedSong.serializer())

    private val _songs = MutableStateFlow(loadAndReconcile())
    val songs: StateFlow<List<SavedSong>> = _songs.asStateFlow()

    private val _states = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val states: StateFlow<Map<String, DownloadState>> = _states.asStateFlow()

    private val pending = ArrayDeque<SongItem>()
    private val running = mutableMapOf<String, SongItem>()
    private val failed = mutableMapOf<String, SongItem>()

    init {
        resumeQueue()
    }

    private fun resumeQueue() {
        val queued = storage.get(QUEUE_KEY)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }.orEmpty()
        if (queued.isEmpty()) return
        val onDisk = files.downloadedSongIds().toSet()
        val (finished, unfinished) = queued.partition { it.id in onDisk }
        if (finished.isNotEmpty()) {
            val updated = finished.map { it.copy(addedAt = kotlin.time.Clock.System.now().toEpochMilliseconds()) } + _songs.value.filterNot { song -> finished.any { it.id == song.id } }
            _songs.value = updated
            persist(updated)
        }
        persistQueue(emptyList())
        unfinished.forEach { download(it.toSongItem()) }
    }

    private fun persistQueue(list: List<SavedSong>) {
        storage.set(QUEUE_KEY, json.encodeToString(serializer, list))
    }

    private fun saveQueue() = persistQueue((running.values + pending).map { it.toSaved() })

    private fun loadAndReconcile(): List<SavedSong> {
        val saved =
            storage.get(KEY)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }.orEmpty()
        val onDisk = files.downloadedSongIds().toSet()
        val kept = saved.filter { it.id in onDisk }
        if (kept.size != saved.size) persist(kept)
        return kept
    }

    private fun persist(list: List<SavedSong>) {
        storage.set(KEY, json.encodeToString(serializer, list))
    }

    /** The songs on their way, or that failed, with where each one is at in [states]. */
    fun waiting(states: Map<String, DownloadState>): List<Pair<SongItem, DownloadState>> =
        (running.values + pending + failed.values).distinctBy { it.id }.mapNotNull { song -> states[song.id]?.let { song to it } }

    fun isDownloaded(songId: String): Boolean = _songs.value.any { it.id == songId }

    fun download(song: SongItem) {
        if (isDownloaded(song.id) || song.id in running || pending.any { it.id == song.id }) return
        failed -= song.id
        pending.addLast(song)
        setState(song.id, DownloadState.Queued)
        pump()
        saveQueue()
    }

    fun downloadAll(songs: List<SongItem>) = songs.forEach(::download)

    fun delete(songId: String) {
        pending.removeAll { it.id == songId }
        failed -= songId
        saveQueue()
        setState(songId, null)
        files.deleteDownload(songId)
        val updated = _songs.value.filterNot { it.id == songId }
        if (updated.size != _songs.value.size) {
            _songs.value = updated
            persist(updated)
        }
    }

    fun deleteAll() = _songs.value.map { it.id }.forEach(::delete)

    /** Starts what waited for Wi-Fi. */
    fun retryWaiting() {
        if (pending.isNotEmpty() && running.size < maxParallel) pump()
    }

    private fun pump() {
        if (!mayStart()) return
        while (running.size < maxParallel && pending.isNotEmpty()) {
            val song = pending.removeFirst()
            running[song.id] = song
            setState(song.id, DownloadState.Running(0.0))
            files.downloadSong(song.id, this)
        }
    }

    override fun onProgress(
        videoId: String,
        fraction: Double,
    ) {
        if (videoId in running) setState(videoId, DownloadState.Running(fraction.coerceIn(0.0, 1.0)))
    }

    override fun onFinished(
        videoId: String,
        error: String?,
    ) {
        val song = running.remove(videoId) ?: return
        if (error == null) {
            setState(videoId, null)
            val updated = listOf(song.toSaved().copy(addedAt = kotlin.time.Clock.System.now().toEpochMilliseconds())) + _songs.value.filterNot { it.id == videoId }
            _songs.value = updated
            persist(updated)
        } else {
            failed[videoId] = song
            setState(videoId, DownloadState.Failed(error))
        }
        pump()
        saveQueue()
    }

    private fun setState(
        id: String,
        state: DownloadState?,
    ) {
        _states.value = if (state == null) _states.value - id else _states.value + (id to state)
    }

    companion object {
        const val KEY = "openmusix.downloads.v1"
        const val QUEUE_KEY = "openmusix.downloads.queue.v1"
    }
}

val LocalDownloads = staticCompositionLocalOf { DownloadStore(NoSongFiles, InMemoryStorage()) }
