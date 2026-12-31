/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.listentogether

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How loud each person of a room hears the music. A volume belongs to one device: changing it never
 * touches the others. The host may change anybody's, a guest only their own.
 *
 * The Android and iPhone copies only differ by their package: change both together.
 */
class RoomVolumes {
    private var roomCode: String? = null

    private val _mine = MutableStateFlow(FULL)
    val mine: StateFlow<Float> = _mine.asStateFlow()

    /** Volumes announced by the other devices. A missing one runs a version without this control. */
    private val _others = MutableStateFlow<Map<String, Float>>(emptyMap())
    val others: StateFlow<Map<String, Float>> = _others.asStateFlow()

    /** Every room starts at full volume, a reconnection to the same room keeps the choice. */
    fun onRoom(code: String?) {
        if (code == roomCode) return
        roomCode = code
        _mine.value = FULL
        _others.value = emptyMap()
    }

    fun setMine(volume: Float) {
        clean(volume)?.let { _mine.value = it }
    }

    /** Volume of somebody else, told by their device or just asked for by the host. */
    fun setOther(
        userId: String,
        volume: Float?,
    ) {
        val value = clean(volume) ?: return
        _others.value = _others.value + (userId to value)
    }

    fun onLeft(userId: String) {
        _others.value = _others.value - userId
    }

    /** Applies a request received from the room. True when it changed this device. */
    fun onRequest(
        fromUserId: String,
        targetUserId: String?,
        volume: Float?,
        myUserId: String?,
        hostId: String?,
    ): Boolean {
        val value = clean(volume) ?: return false
        if (myUserId == null || targetUserId != myUserId) return false
        if (fromUserId != hostId) return false
        _mine.value = value
        return true
    }

    companion object {
        const val FULL = 1f

        /** The ear hears a linear gain as almost no change until the very end of the slider. */
        fun gain(volume: Float): Float = volume.coerceIn(0f, 1f).let { it * it }

        private fun clean(volume: Float?): Float? = volume?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
    }
}
