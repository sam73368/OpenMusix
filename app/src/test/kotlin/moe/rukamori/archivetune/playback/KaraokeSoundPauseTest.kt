package moe.rukamori.archivetune.playback

import androidx.datastore.preferences.core.preferencesOf
import moe.rukamori.archivetune.constants.AudioOffload
import moe.rukamori.archivetune.constants.BitPerfectOutputKey
import moe.rukamori.archivetune.constants.KaraokeModeKey
import moe.rukamori.archivetune.constants.LastwaveAudioProcessingKey
import moe.rukamori.archivetune.constants.SkipSilenceKey
import moe.rukamori.archivetune.constants.TryptifyAudioProcessingKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KaraokeSoundPauseTest {
    private val everythingOn =
        arrayOf(
            TryptifyAudioProcessingKey to true,
            LastwaveAudioProcessingKey to true,
            BitPerfectOutputKey to true,
            AudioOffload to true,
            SkipSilenceKey to true,
        )

    @Test
    fun `karaoke pauses what goes around its filter`() {
        val prefs = preferencesOf(*everythingOn, KaraokeModeKey to true)
        assertFalse(prefs.tryptifyPlaying)
        assertFalse(prefs.lastwavePlaying)
        assertFalse(prefs.offloadPlaying)
        assertFalse(prefs.skipSilencePlaying)
        assertFalse(prefs.bitPerfectPlaying(default = true))
    }

    @Test
    fun `everything saved plays again without karaoke`() {
        val prefs = preferencesOf(*everythingOn, KaraokeModeKey to false)
        assertTrue(prefs.tryptifyPlaying)
        assertTrue(prefs.lastwavePlaying)
        assertTrue(prefs.offloadPlaying)
        assertTrue(prefs.skipSilencePlaying)
        assertTrue(prefs.bitPerfectPlaying(default = false))
    }

    @Test
    fun `equalizer and effects pause but keep their values and the balance`() {
        val settings =
            EqSettings(
                enabled = true,
                bandLevelsMb = listOf(300, -200),
                outputGainEnabled = true,
                outputGainMb = 100,
                bassBoostEnabled = true,
                bassBoostStrength = 500,
                virtualizerEnabled = true,
                virtualizerStrength = 400,
                autoHeadroomEnabled = true,
                reverbEnabled = true,
                balance = 0.3f,
                eightDEnabled = true,
            )
        assertEquals(settings, settings.pausedIf(false))
        val paused = settings.pausedIf(true)
        assertFalse(
            paused.enabled || paused.outputGainEnabled || paused.bassBoostEnabled || paused.virtualizerEnabled ||
                paused.autoHeadroomEnabled || paused.reverbEnabled || paused.eightDEnabled,
        )
        assertEquals(0.3f, paused.balance)
        assertEquals(listOf(300, -200), paused.bandLevelsMb)
    }
}
