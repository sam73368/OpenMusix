/*
 * OpenMusix (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback.karaoke

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.pow

enum class KaraokeQuality {
    /** The best model the device can run. */
    AUTO,
    FAST,
    HIGH,
}

/** What removes the voice from the audio being heard. */
enum class KaraokeEngineState { OFF, FILTER, FAST, HIGH }

/**
 * Karaoke settings read by the audio thread. Process-wide so every player (the crossfade one too)
 * follows the same switch. [semitones] and [tempo] belong to the singing session and are not saved.
 */
object KaraokeMode {
    const val MAX_SEMITONES = 6
    const val MIN_TEMPO = 0.7f
    const val MAX_TEMPO = 1.2f

    @Volatile
    var enabled: Boolean = false

    /** 0 removes the lead vocal, 1 keeps the song as recorded. */
    @Volatile
    var vocalLevel: Float = 0f

    @Volatile
    var quality: KaraokeQuality = KaraokeQuality.AUTO

    private val stageOpenState = MutableStateFlow(false)

    /** The karaoke screen is showing: the voice goes away for as long as it does. */
    val stageOpen: StateFlow<Boolean> = stageOpenState.asStateFlow()

    private val semitonesState = MutableStateFlow(0)
    val semitones: StateFlow<Int> = semitonesState.asStateFlow()

    private val tempoState = MutableStateFlow(1f)
    val tempo: StateFlow<Float> = tempoState.asStateFlow()

    private val engineStateFlow = MutableStateFlow(KaraokeEngineState.OFF)
    val engineState: StateFlow<KaraokeEngineState> = engineStateFlow.asStateFlow()

    fun openStage() {
        stageOpenState.value = true
    }

    fun closeStage() {
        stageOpenState.value = false
    }

    fun setSemitones(value: Int) {
        semitonesState.value = value.coerceIn(-MAX_SEMITONES, MAX_SEMITONES)
    }

    fun setTempo(value: Float) {
        tempoState.value = (value * 20).let(Math::round).div(20f).coerceIn(MIN_TEMPO, MAX_TEMPO)
    }

    fun resetTransposition() {
        semitonesState.value = 0
        tempoState.value = 1f
    }

    internal fun publish(state: KaraokeEngineState) {
        engineStateFlow.value = state
    }

    /**
     * Gain of the voice for a slider position. The ear hears loudness as a ratio, so the lower half of
     * the slider covers the quiet guide levels people actually use.
     */
    fun gainForPercent(percent: Int): Float = (percent.coerceIn(0, 100) / 100f).pow(1.6f)
}
