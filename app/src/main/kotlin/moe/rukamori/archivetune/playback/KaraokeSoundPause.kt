package moe.rukamori.archivetune.playback

import androidx.datastore.preferences.core.Preferences
import moe.rukamori.archivetune.constants.AudioOffload
import moe.rukamori.archivetune.constants.BitPerfectOutputKey
import moe.rukamori.archivetune.constants.KaraokeModeKey
import moe.rukamori.archivetune.constants.LastwaveAudioProcessingKey
import moe.rukamori.archivetune.constants.SkipSilenceKey
import moe.rukamori.archivetune.constants.TryptifyAudioProcessingKey

/*
 * Karaoke mode pauses every equalizer, and the outputs that go around the karaoke filter (Tryptify,
 * LastWave, bit-perfect, offload) or misread what it leaves (skip silence). Only what the player applies changes: the saved settings stay as
 * they are, so everything comes back when karaoke is switched off, even after the app was killed.
 */

internal val Preferences.karaokeOn: Boolean
    get() = this[KaraokeModeKey] ?: false

internal val Preferences.tryptifyPlaying: Boolean
    get() = !karaokeOn && this[TryptifyAudioProcessingKey] ?: false

internal val Preferences.lastwavePlaying: Boolean
    get() = !karaokeOn && this[LastwaveAudioProcessingKey] ?: false

internal val Preferences.offloadPlaying: Boolean
    get() = !karaokeOn && this[AudioOffload] ?: false

/** It looks for silence after the karaoke filter: a passage left almost empty without the voice would be cut out. */
internal val Preferences.skipSilencePlaying: Boolean
    get() = !karaokeOn && this[SkipSilenceKey] ?: false

internal fun Preferences.bitPerfectPlaying(default: Boolean): Boolean = !karaokeOn && this[BitPerfectOutputKey] ?: default

/** Balance stays: it makes up for the listener's ears or speakers and does not colour the sound. */
internal fun EqSettings.pausedIf(karaoke: Boolean): EqSettings =
    if (!karaoke) {
        this
    } else {
        copy(
            enabled = false,
            outputGainEnabled = false,
            bassBoostEnabled = false,
            virtualizerEnabled = false,
            autoHeadroomEnabled = false,
            reverbEnabled = false,
            eightDEnabled = false,
        )
    }
