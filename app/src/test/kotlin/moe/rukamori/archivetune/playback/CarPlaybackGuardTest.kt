/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.playback

import android.view.KeyEvent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarPlaybackGuardTest {
    private val policy = CarFocusReclaimPolicy()

    @After
    fun tearDown() {
        CarPauseGuard.projecting = false
    }

    @Test
    fun takesFocusBackTwiceThenStaysPaused() {
        policy.onPlay(0)
        assertEquals(1_200L, policy.onFocusLost(6_000, projecting = true))
        policy.onResuming()
        policy.onPlay(7_200)
        assertEquals(2_500L, policy.onFocusLost(9_000, projecting = true))
        policy.onResuming()
        policy.onPlay(11_500)
        assertNull(policy.onFocusLost(13_000, projecting = true))
        policy.onPlay(20_000)
        assertEquals(1_200L, policy.onFocusLost(22_000, projecting = true))
    }

    @Test
    fun leavesTheFocusOutsideTheCarOrLongAfterTheStart() {
        assertNull(policy.onFocusLost(1_000, projecting = true))
        policy.onPlay(0)
        assertNull(policy.onFocusLost(2_000, projecting = false))
        assertNull(policy.onFocusLost(16_000, projecting = true))
    }

    @Test
    fun ignoresOnlyTheBluetoothPauseWhileProjecting() {
        val bluetooth = "com.google.android.bluetooth"
        assertFalse(CarPauseGuard.isBluetoothSourcePause(KeyEvent.KEYCODE_MEDIA_PAUSE, bluetooth))
        CarPauseGuard.projecting = true
        assertTrue(CarPauseGuard.isBluetoothSourcePause(KeyEvent.KEYCODE_MEDIA_PAUSE, bluetooth))
        assertFalse(CarPauseGuard.isBluetoothSourcePause(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, bluetooth))
        assertFalse(
            CarPauseGuard.isBluetoothSourcePause(
                KeyEvent.KEYCODE_MEDIA_PAUSE,
                "com.google.android.projection.gearhead",
            ),
        )
    }
}
