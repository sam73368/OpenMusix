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
    fun takesFocusBackAFewTimesThenStaysPaused() {
        var now = 0L
        policy.onPlay(now)
        CarFocusReclaimPolicy.WAITS_MS.forEach { wait ->
            now += 5_000
            assertEquals(wait, policy.onFocusLost(now, projecting = true))
            now += wait
            policy.onResuming()
            policy.onPlay(now)
        }
        assertNull(policy.onFocusLost(now + 1_000, projecting = true))
        policy.onPlay(now + 60_000)
        assertEquals(CarFocusReclaimPolicy.WAITS_MS.first(), policy.onFocusLost(now + 62_000, projecting = true))
    }

    @Test
    fun leavesTheFocusOutsideTheCarOrLongAfterTheStart() {
        assertNull(policy.onFocusLost(1_000, projecting = true))
        policy.onPlay(0)
        assertNull(policy.onFocusLost(2_000, projecting = false))
        assertNull(policy.onFocusLost(31_000, projecting = true))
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
