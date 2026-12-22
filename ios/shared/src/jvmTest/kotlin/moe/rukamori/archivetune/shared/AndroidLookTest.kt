/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.shared.settings.AppSettings
import moe.rukamori.archivetune.shared.settings.withAndroidLook
import moe.rukamori.archivetune.shared.ui.screens.longDuration
import moe.rukamori.archivetune.shared.ui.screens.withoutRepeats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AndroidLookTest {
    private fun album(
        id: String,
        title: String,
        year: Int? = null,
        explicit: Boolean = false,
    ) = AlbumItem(browseId = id, playlistId = "", title = title, artists = null, year = year, thumbnail = "", explicit = explicit)

    @Test
    fun oldDefaultThemeMovesToTheAndroidLookOnce() {
        val moved = AppSettings(themeId = "openmusix", pureBlack = false).withAndroidLook()
        assertEquals("ocean_blue", moved.themeId)
        assertTrue(moved.pureBlack)
        assertEquals("openmusix", moved.copy(themeId = "openmusix").withAndroidLook().themeId)
        assertEquals("spotify_green", AppSettings(themeId = "spotify_green").withAndroidLook().themeId)
    }

    @Test
    fun repeatedVersionsAreShownOnce() {
        val main = album("m", "Music To Be Murdered By", 2020)
        val side = album("1", "Music To Be Murdered By - Side B", 2020, explicit = true)
        val twin = album("2", "Music to Be Murdered By – Side B")
        val other = album("3", "Music To Be Murdered By (Deluxe)", 2020)
        assertEquals(listOf("1", "3"), withoutRepeats(listOf(twin, side, other), main).map { it.id })
    }

    @Test
    fun longDurationsReadLikeAndroid() {
        assertEquals("1h 18m 4s", longDuration(4_684))
        assertEquals("4m 5s", longDuration(245))
    }
}
