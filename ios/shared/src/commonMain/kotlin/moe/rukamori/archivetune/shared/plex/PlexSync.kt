/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.plex

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.shared.catalog.TextFold
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import kotlin.time.Clock

@Serializable
data class PlexIndex(
    val server: String = "",
    val syncedAtMs: Long = 0,
    val tracks: List<PlexTrack> = emptyList(),
)

sealed interface PlexSyncState {
    data object Idle : PlexSyncState

    data class Running(
        val done: Int,
        val total: Int,
    ) : PlexSyncState

    data class Failed(
        val message: String,
    ) : PlexSyncState
}

class PlexSync(
    private val plex: PlexStore,
    private val storage: KeyValueStorage,
    private val scope: CoroutineScope,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var job: Job? = null

    private val _index = MutableStateFlow(PlexIndex())
    val index: StateFlow<PlexIndex> = _index.asStateFlow()

    private val _state = MutableStateFlow<PlexSyncState>(PlexSyncState.Idle)
    val state: StateFlow<PlexSyncState> = _state.asStateFlow()

    fun start() {
        scope.launch {
            withContext(Dispatchers.Default) {
                storage.get(KEY)?.let { runCatching { json.decodeFromString(PlexIndex.serializer(), it) }.getOrNull() }
            }?.let { _index.value = it }
            launch {
                plex.state.collect { state ->
                    when (state) {
                        is PlexState.Connected -> if (isDue(_index.value, state.server, now())) sync()
                        PlexState.SignedOut -> clear()
                        else -> Unit
                    }
                }
            }
            while (isActive) {
                delay(CHECK_MS)
                plex.server?.let { if (isDue(_index.value, it, now())) sync() }
            }
        }
    }

    fun sync() {
        val server = plex.server ?: return
        if (job?.isActive == true) return
        job =
            scope.launch {
                _state.value = PlexSyncState.Running(0, 0)
                try {
                    val tracks = plex.api.allTracks(server) { done, total -> _state.value = PlexSyncState.Running(done, total) }
                    val index = PlexIndex(server.name, now(), tracks)
                    withContext(Dispatchers.Default) { storage.set(KEY, json.encodeToString(PlexIndex.serializer(), index)) }
                    _index.value = index
                    _state.value = PlexSyncState.Idle
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    _state.value = PlexSyncState.Failed(error.message ?: "Synchronisation impossible.")
                }
            }
    }

    private fun clear() {
        job?.cancel()
        _state.value = PlexSyncState.Idle
        if (_index.value == PlexIndex()) return
        _index.value = PlexIndex()
        storage.set(KEY, "")
    }

    private fun now(): Long = Clock.System.now().toEpochMilliseconds()

    companion object {
        const val KEY = "openmusix.plex.index.v1"
        private const val SYNC_INTERVAL_MS = 12 * 3_600_000L
        private const val CHECK_MS = 1_800_000L

        var shared: PlexSync? = null

        fun isDue(
            index: PlexIndex,
            server: PlexServerInfo,
            nowMs: Long,
        ): Boolean = index.server != server.name || nowMs - index.syncedAtMs > SYNC_INTERVAL_MS

        fun filter(
            tracks: List<PlexTrack>,
            query: String,
        ): List<PlexTrack> {
            val words = fold(query).split(' ').filter { it.isNotBlank() }
            if (words.isEmpty()) return tracks
            return tracks.filter { track ->
                val text = fold(listOfNotNull(track.title, track.artist, track.album).joinToString(" "))
                words.all { it in text }
            }
        }

        private fun fold(text: String): String = TextFold.stripAccents(text).lowercase()
    }
}
