/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.playback

import android.os.SystemClock
import android.view.KeyEvent

internal object CarPauseGuard {
    const val WINDOW_MS = 2_500L

    /** True while the phone shows Android Auto on a car screen. */
    @Volatile
    var projecting = false

    @Volatile
    private var lastAppPlayAtMs = 0L

    fun onAppPlay() {
        lastAppPlayAtMs = SystemClock.elapsedRealtime()
    }

    fun msSinceAppPlay(): Long =
        if (lastAppPlayAtMs == 0L) Long.MAX_VALUE else SystemClock.elapsedRealtime() - lastAppPlayAtMs

    fun shouldIgnorePause(): Boolean = msSinceAppPlay() < WINDOW_MS

    /**
     * A car connected through both Android Auto and Bluetooth audio pauses its Bluetooth source each
     * time the phone starts playing. The driver's own pause comes from Android Auto, not from Bluetooth.
     */
    fun isBluetoothSourcePause(
        keyCode: Int,
        controllerPackage: String,
    ): Boolean =
        projecting &&
            keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE &&
            controllerPackage in BLUETOOTH_PACKAGES

    private val BLUETOOTH_PACKAGES = setOf("com.google.android.bluetooth", "com.android.bluetooth")
}
