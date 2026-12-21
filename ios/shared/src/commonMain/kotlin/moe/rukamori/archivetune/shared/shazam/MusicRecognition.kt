/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.shazam

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.platform.MicrophoneCallback
import moe.rukamori.archivetune.shared.platform.PlatformServices
import kotlin.time.Clock

@Serializable
data class RecognizedSong(
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val coverArtUrl: String? = null,
    val coverArtHqUrl: String? = null,
    val genre: String? = null,
    val releaseDate: String? = null,
    val label: String? = null,
    val lyrics: List<String> = emptyList(),
    val shazamUrl: String? = null,
    val isrc: String? = null,
    val recognizedAt: Long = 0L,
) {
    val searchQuery: String
        get() = "$title $artist".trim()

    val stableKey: String
        get() = trackId.takeIf { it.isNotBlank() } ?: listOf(title, artist, isrc.orEmpty()).joinToString("|") { it.trim().lowercase() }
}

fun RecognitionResult.toRecognizedSong(at: Long): RecognizedSong =
    RecognizedSong(
        trackId = trackId,
        title = title,
        artist = artist,
        album = album,
        coverArtUrl = coverArtUrl,
        coverArtHqUrl = coverArtHqUrl,
        genre = genre,
        releaseDate = releaseDate,
        label = label,
        lyrics = lyrics.orEmpty(),
        shazamUrl = shazamUrl,
        isrc = isrc,
        recognizedAt = at,
    )

sealed interface RecognitionState {
    data object Idle : RecognitionState

    data object Listening : RecognitionState

    data object Processing : RecognitionState

    data class Found(
        val song: RecognizedSong,
    ) : RecognitionState

    data class Failed(
        val message: String,
        val noMatch: Boolean,
    ) : RecognitionState
}

class MusicRecognitionStore(
    private val storage: KeyValueStorage = InMemoryStorage(),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(RecognizedSong.serializer())

    private val _history = MutableStateFlow(storage.get(KEY)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }.orEmpty())
    val history: StateFlow<List<RecognizedSong>> = _history.asStateFlow()

    private val _state = MutableStateFlow<RecognitionState>(RecognitionState.Idle)
    val state: StateFlow<RecognitionState> = _state.asStateFlow()

    private var job: Job? = null

    fun add(song: RecognizedSong) = persist(listOf(song) + _history.value.filterNot { it.stableKey == song.stableKey })

    fun remove(song: RecognizedSong) = persist(_history.value.filterNot { it.stableKey == song.stableKey })

    fun clearHistory() = persist(emptyList())

    private fun persist(next: List<RecognizedSong>) {
        val capped = next.take(HISTORY_LIMIT)
        _history.value = capped
        storage.set(KEY, json.encodeToString(serializer, capped))
    }

    fun reset() {
        job?.cancel()
        _state.value = RecognitionState.Idle
    }

    fun show(song: RecognizedSong) {
        _state.value = RecognitionState.Found(song)
    }

    fun listen(
        platform: PlatformServices,
        scope: CoroutineScope,
    ) {
        if (_state.value == RecognitionState.Listening || _state.value == RecognitionState.Processing) return
        job?.cancel()
        _state.value = RecognitionState.Listening
        platform.recordMicrophone(
            RECORDING_MS,
            object : MicrophoneCallback {
                override fun onRecorded(
                    samples: ShortArray?,
                    error: String?,
                ) {
                    if (_state.value != RecognitionState.Listening) return
                    if (samples == null) {
                        _state.value = RecognitionState.Failed(error ?: "Enregistrement impossible.", noMatch = false)
                        return
                    }
                    _state.value = RecognitionState.Processing
                    job = scope.launch { recognize(samples) }
                }
            },
        )
    }

    fun cancel(platform: PlatformServices) {
        platform.cancelMicrophone()
        reset()
    }

    private suspend fun recognize(samples: ShortArray) {
        val signature =
            withContext(Dispatchers.Default) {
                ShazamSignatureGenerator().apply { feedPcm16Mono(samples) }.nextSignatureOrNull()
            }
        if (signature == null) {
            _state.value = RecognitionState.Failed("Le son enregistré est trop faible pour être reconnu.", noMatch = false)
            return
        }
        Shazam
            .recognize(signature.uri, signature.sampleDurationMs)
            .onSuccess { result ->
                val song = result.toRecognizedSong(Clock.System.now().toEpochMilliseconds())
                add(song)
                _state.value = RecognitionState.Found(song)
            }.onFailure { error ->
                val noMatch = (error as? ShazamException)?.noMatch == true
                _state.value =
                    RecognitionState.Failed(
                        if (noMatch) "Aucune chanson reconnue. Rapproche-toi de la musique et réessaie." else "La reconnaissance a échoué. Vérifie ta connexion et réessaie.",
                        noMatch,
                    )
            }
    }

    companion object {
        const val KEY = "openmusix.recognition.history.v1"
        const val HISTORY_LIMIT = 50
        const val RECORDING_MS = 8_400L

        var shared: MusicRecognitionStore = MusicRecognitionStore()
    }
}
