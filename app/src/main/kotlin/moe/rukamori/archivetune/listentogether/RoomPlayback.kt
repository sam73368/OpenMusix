/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.listentogether

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * What the room asks of this device's player. Read by `MusicService` directly, so it still holds when
 * the activity, and the player connection with it, is gone.
 */
object RoomPlayback {
    /** Gain of this device in the room, on top of the phone's own volume. 1 outside a room. */
    val gain = MutableStateFlow(1f)

    /** In a room, a device turned down to zero keeps playing: a pause of the host pauses everybody. */
    val inRoom = MutableStateFlow(false)

    /** A guest plays the host's queue: this device must not add songs of its own to it. */
    val followsHost = MutableStateFlow(false)
}
