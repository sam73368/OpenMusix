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
 * Guests to whom the host lent the host's powers. The server only obeys the host, so a co-host sends
 * a command to the host's device, which carries it out. Only the host names and removes co-hosts.
 *
 * The Android and iPhone copies only differ by their package: change both together.
 */
class RoomCoHosts {
    private var roomCode: String? = null

    private val _members = MutableStateFlow<Set<String>>(emptySet())
    val members: StateFlow<Set<String>> = _members.asStateFlow()

    operator fun contains(userId: String?): Boolean = userId != null && userId in _members.value

    fun onRoom(code: String?) {
        if (code == roomCode) return
        roomCode = code
        _members.value = emptySet()
    }

    /** The list told by the host replaces ours. Anybody else is ignored. */
    fun onList(
        fromUserId: String,
        hostId: String?,
        userIds: List<String>?,
    ) {
        if (hostId == null || fromUserId != hostId) return
        _members.value = userIds.orEmpty().filterTo(mutableSetOf()) { it != hostId }
    }

    fun set(
        userId: String,
        coHost: Boolean,
    ) {
        _members.value = if (coHost) _members.value + userId else _members.value - userId
    }

    /** Somebody who left, or became the host, is no longer a co-host. */
    fun remove(userId: String) = set(userId, false)

    /** A co-host cannot remove the host nor another co-host. */
    fun canRemove(
        byUserId: String?,
        targetUserId: String,
        hostId: String?,
    ): Boolean =
        when {
            byUserId == null || targetUserId == hostId || targetUserId == byUserId -> false
            byUserId == hostId -> true
            else -> byUserId in this && targetUserId !in this
        }

    companion object {
        const val PLAY = "play"
        const val PAUSE = "pause"
        const val SEEK = "seek"
        const val TRACK = "track"
        const val QUEUE_NEXT = "queue_next"
        const val QUEUE_END = "queue_end"
        const val ACCEPT_JOIN = "accept_join"
        const val REFUSE_JOIN = "refuse_join"
        const val ACCEPT_SONG = "accept_song"
        const val REFUSE_SONG = "refuse_song"
        const val KICK = "kick"
        const val BLOCK = "block"

        private const val BEFORE = 10
        private const val MAX_SONGS = 60

        /** The songs around [index]: a whole playlist does not fit in one message. */
        fun <T> window(
            queue: List<T>,
            index: Int,
        ): List<T> = queue.drop((index - BEFORE).coerceAtLeast(0)).take(MAX_SONGS)

        /** Where [part] starts in [queue], or -1: tells a skip in the same queue from a new queue. */
        fun locate(
            queue: List<String>,
            part: List<String>,
        ): Int {
            if (part.isEmpty()) return -1
            return (0..queue.size - part.size).firstOrNull { start -> part.indices.all { queue[start + it] == part[it] } } ?: -1
        }
    }
}
