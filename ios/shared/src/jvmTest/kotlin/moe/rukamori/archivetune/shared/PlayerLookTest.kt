/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.settings.AppSettings
import moe.rukamori.archivetune.shared.settings.PlayerBackdrop
import moe.rukamori.archivetune.shared.settings.PlayerDesign
import moe.rukamori.archivetune.shared.settings.SliderLook
import moe.rukamori.archivetune.shared.settings.backdrop
import moe.rukamori.archivetune.shared.settings.design
import moe.rukamori.archivetune.shared.settings.slider
import kotlin.test.Test
import kotlin.test.assertEquals

class PlayerLookTest {
    @Test
    fun olderSettingsKeepThePlayerTheyHad() {
        assertEquals(PlayerDesign.IMMERSIVE, AppSettings(immersivePlayer = true).design)
        assertEquals(PlayerDesign.CINEMATIC, AppSettings(immersivePlayer = false).design)
    }

    @Test
    fun aChosenDesignWinsAndUnknownValuesFallBack() {
        assertEquals(PlayerDesign.LOOPER, AppSettings(immersivePlayer = true, playerDesign = "LOOPER").design)
        val unknown = AppSettings(playerDesign = "?", playerBackdrop = "?", sliderLook = "?")
        assertEquals(PlayerDesign.IMMERSIVE, unknown.design)
        assertEquals(PlayerBackdrop.THEME, unknown.backdrop)
        assertEquals(SliderLook.STANDARD, unknown.slider)
    }
}
