/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.playback

/**
 * Decides if playback comes back after a permanent audio focus loss over Android Auto. Some cars that are
 * also connected in Bluetooth audio switch source seconds after playback starts, which takes the focus away.
 * Only losses soon after a start count, with limited tries, so choosing the car's radio still wins.
 */
internal class CarFocusReclaimPolicy {
    private var lastPlayAtMs: Long? = null
    private var attempts = 0
    private var resuming = false

    fun onPlay(nowMs: Long) {
        lastPlayAtMs = nowMs
        if (resuming) resuming = false else attempts = 0
    }

    /** Call just before the play that this policy allowed: it does not earn new tries. */
    fun onResuming() {
        resuming = true
    }

    /** How long to wait before taking the focus back, or null to stay paused. */
    fun onFocusLost(
        nowMs: Long,
        projecting: Boolean,
    ): Long? {
        val playedAt = lastPlayAtMs ?: return null
        if (!projecting || nowMs - playedAt > WINDOW_MS || attempts >= WAITS_MS.size) return null
        return WAITS_MS[attempts++]
    }

    companion object {
        const val WINDOW_MS = 30_000L
        val WAITS_MS = listOf(1_000L, 1_500L, 2_500L, 4_000L, 6_000L)

        /** A sound from another app shorter than this does not end the playback. */
        const val OTHER_SOUND_LIMIT_MS = 10_000L
        const val CHECK_INTERVAL_MS = 500L

        /** A pause this close to the loss comes from the car's source change, not from the driver. */
        const val AUTOMATIC_PAUSE_MS = 500L
    }
}
