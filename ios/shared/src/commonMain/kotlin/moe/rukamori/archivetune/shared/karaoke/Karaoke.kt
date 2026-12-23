/*
 * OpenMusix (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.karaoke

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.shared.lyrics.Lyrics
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.player.AudioEngine
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.radio.isRadioMediaId
import moe.rukamori.archivetune.shared.settings.SettingsStore
import kotlin.math.pow
import kotlin.math.roundToInt

/** What removes the voice from the audio being heard. */
enum class KaraokeEngine { OFF, FILTER, FAST, HIGH }

data class KaraokeStatus(
    val engine: KaraokeEngine = KaraokeEngine.OFF,
    /** Null when nothing is being downloaded. */
    val downloadPercent: Int? = null,
    val downloadFailed: Boolean = false,
    val storedBytes: Long = 0,
    val highSuited: Boolean = false,
)

/** The singing session, and what the Swift engine reports about it. */
object Karaoke {
    const val AUTO = "AUTO"
    const val FAST = "FAST"
    const val HIGH = "HIGH"
    const val MAX_SEMITONES = 6
    const val MIN_TEMPO = 0.7f
    const val MAX_TEMPO = 1.2f

    private var engine: AudioEngine? = null

    private val _stageOpen = MutableStateFlow(false)

    /** The karaoke screen is showing: the voice goes away for as long as it does. */
    val stageOpen: StateFlow<Boolean> = _stageOpen.asStateFlow()

    private val _semitones = MutableStateFlow(0)
    val semitones: StateFlow<Int> = _semitones.asStateFlow()

    private val _tempo = MutableStateFlow(1f)
    val tempo: StateFlow<Float> = _tempo.asStateFlow()

    private val _status = MutableStateFlow(KaraokeStatus())
    val status: StateFlow<KaraokeStatus> = _status.asStateFlow()

    fun openStage() {
        _stageOpen.value = true
    }

    fun closeStage() {
        _stageOpen.value = false
    }

    fun setSemitones(value: Int) {
        _semitones.value = value.coerceIn(-MAX_SEMITONES, MAX_SEMITONES)
    }

    fun setTempo(value: Float) {
        _tempo.value = ((value * 20).roundToInt() / 20f).coerceIn(MIN_TEMPO, MAX_TEMPO)
    }

    /** Same curve as Android: the lower half of the slider covers the quiet guide levels. */
    fun gainForPercent(percent: Int): Float = (percent.coerceIn(0, 100) / 100f).pow(1.6f)

    fun retryDownload() {
        engine?.downloadKaraokeModels()
    }

    fun deleteModels() {
        engine?.deleteKaraokeModels()
    }

    /** Called by the Swift engine, on the main thread. [downloadPercent] is negative when idle. */
    fun report(
        engine: String,
        downloadPercent: Int,
        downloadFailed: Boolean,
        storedBytes: Long,
        highSuited: Boolean,
    ) {
        _status.value =
            KaraokeStatus(
                engine = KaraokeEngine.entries.firstOrNull { it.name == engine } ?: KaraokeEngine.OFF,
                downloadPercent = downloadPercent.takeIf { it >= 0 },
                downloadFailed = downloadFailed,
                storedBytes = storedBytes,
                highSuited = highSuited,
            )
    }

    private data class Wanted(
        val enabled: Boolean,
        val voice: Int,
        val quality: String,
        val semitones: Int,
    )

    fun start(
        scope: CoroutineScope,
        player: PlayerController,
        settings: SettingsStore,
        engine: AudioEngine,
        platform: PlatformServices,
    ) {
        this.engine = engine
        val singable =
            combine(player.queue, player.currentIndex) { queue, index ->
                queue.getOrNull(index)?.let { !it.isPodcast && !it.id.isRadioMediaId() } ?: false
            }
        val active = combine(settings.settings.map { it.karaoke }, stageOpen) { on, stage -> on || stage }
        scope.launch {
            combine(active, singable, settings.settings, semitones) { on, song, current, key ->
                Wanted(on && song, current.karaokeVoice, current.karaokeQuality, key)
            }.distinctUntilChanged().collect {
                engine.setKaraoke(it.enabled, gainForPercent(it.voice), it.quality, it.semitones)
            }
        }
        scope.launch { combine(tempo, singable) { value, song -> if (song) value else 1f }.distinctUntilChanged().collect(player::setTempo) }
        scope.launch {
            active.distinctUntilChanged().collect { on ->
                if (!on) {
                    setSemitones(0)
                    setTempo(1f)
                }
            }
        }
        scope.launch { stageOpen.collect(platform::keepScreenAwake) }
    }
}

internal fun Lyrics.Synced.toTimeline(): KaraokeTimeline =
    KaraokeTimeline(
        lines.map { line ->
            val words = line.words.orEmpty()
            SungLine(
                // The letters counted by the sweep are the ones on screen.
                text = if (words.isEmpty()) line.text.trim() else words.joinToString("") { it.text }.trimEnd(),
                startMs = line.timeMs,
                endMs = 0,
                words = words.map { SungWord(it.text, it.startMs, it.endMs) },
            )
        },
    )
