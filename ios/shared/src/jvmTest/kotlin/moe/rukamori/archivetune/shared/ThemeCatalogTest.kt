/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import androidx.compose.ui.graphics.Color
import moe.rukamori.archivetune.shared.theme.DarkMode
import moe.rukamori.archivetune.shared.theme.ThemeCatalog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThemeCatalogTest {
    @Test
    fun catalogMatchesAndroidPalettes() {
        assertEquals(65, ThemeCatalog.seeds.size)
        assertEquals(ThemeCatalog.seeds.size, ThemeCatalog.seeds.map { it.id }.toSet().size)
        assertEquals("Bleu océan", ThemeCatalog.label("ocean_blue"))
        assertEquals("OpenMusix", ThemeCatalog.label("unknown"))
    }

    @Test
    fun darkModeDefaultsToDark() {
        assertEquals(DarkMode.ON, ThemeCatalog.darkMode("nonsense"))
        assertEquals(DarkMode.AUTO, ThemeCatalog.darkMode("AUTO"))
    }

    @Test
    fun seedSchemesFollowMode() {
        val dark = ThemeCatalog.colorScheme("spotify_green", null, dark = true, pureBlack = true)
        assertEquals(Color.Black, dark.background)
        val light = ThemeCatalog.colorScheme("spotify_green", null, dark = false, pureBlack = true)
        assertTrue(light.background.red > 0.8f)
        val openMusix = ThemeCatalog.colorScheme("openmusix", null, dark = true, pureBlack = false)
        assertEquals(ThemeCatalog.openMusixCyan, openMusix.primary)
    }

    @Test
    fun artworkSeedComesFromPixels() {
        assertNull(ThemeCatalog.seedFromPixels(IntArray(0)))
        val red = 0xFFD01010.toInt()
        val seed = assertNotNull(ThemeCatalog.seedFromPixels(IntArray(400) { if (it % 5 == 0) 0xFF202020.toInt() else red }))
        assertTrue((seed shr 16 and 0xFF) > (seed and 0xFF))
        val scheme = ThemeCatalog.colorScheme(ThemeCatalog.ARTWORK, seed, dark = true, pureBlack = false)
        assertTrue(scheme.primary.red > scheme.primary.blue)
    }
}
