/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.equalizer.Equalizer
import moe.rukamori.archivetune.shared.equalizer.EqualizerSettings
import moe.rukamori.archivetune.shared.equalizer.EqualizerStore
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EqualizerTest {
    @Test
    fun flatOrDisabledIsBypassed() {
        assertFalse(Equalizer.toEngine(EqualizerSettings(enabled = true)).enabled)
        assertFalse(Equalizer.toEngine(EqualizerSettings(enabled = false, gainsDb = List(10) { 3f })).enabled)
        assertTrue(Equalizer.presets.all { it.gainsDb.size == 10 })
    }

    @Test
    fun headroomLowersPreamp() {
        val boosted = EqualizerSettings(enabled = true, gainsDb = listOf(6f) + List(9) { 0f }, bassBoost = 50)
        val engine = Equalizer.toEngine(boosted)
        assertTrue(engine.enabled)
        assertEquals(-(6f + 6f * 0.6f), engine.preampDb, 0.001f)
        assertEquals(0f, Equalizer.toEngine(boosted.copy(autoHeadroom = false)).preampDb, 0.001f)
        assertEquals(12f, Equalizer.toEngine(EqualizerSettings(enabled = true, gainsDb = List(10) { 40f })).gainsDb.max())
    }

    @Test
    fun storeHandlesPresetsAndProfiles() {
        val storage = InMemoryStorage()
        val store = EqualizerStore(storage)
        store.applyPreset("rock")
        assertTrue(store.settings.value.enabled)
        store.setBand(2, 9f)
        assertEquals(Equalizer.MANUAL, store.settings.value.presetId)
        store.saveProfile("profile:1", "Auto")
        val reloaded = EqualizerStore(storage)
        assertEquals("profile:1", reloaded.settings.value.presetId)
        assertEquals(9f, reloaded.profiles.value.single().gainsDb[2])
        reloaded.applyPreset(Equalizer.FLAT)
        reloaded.applyPreset("profile:1")
        assertEquals(9f, reloaded.settings.value.gainsDb[2])
        reloaded.deleteProfile("profile:1")
        assertEquals(Equalizer.MANUAL, reloaded.settings.value.presetId)
    }
}
