/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * Time labels for live radio. A live HLS stream exposes a sliding window
 * (about one hour for Radio-Canada): the player position is measured from the
 * start of that window, so at the live edge it sits near the window length
 * and jumps back each time the window slides ("59:30" forever). For a live
 * item the labels instead show how far behind live the listener is
 * ("EN DIRECT", or "−2:15" after rewinding); the slider still covers the whole
 * window, so rewinding keeps working.
 */

package moe.rukamori.archivetune.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.media3.common.C
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.radio.isRadioMediaId
import moe.rukamori.archivetune.utils.makeTimeString

/** Behind the live edge by less than this counts as "live" (HLS keeps a few segments of margin). */
private const val LIVE_EDGE_TOLERANCE_MS = 60_000L

@Composable
fun isLiveRadioPlayback(): Boolean {
    val playerConnection = LocalPlayerConnection.current ?: return false
    val metadata by playerConnection.mediaMetadata.collectAsState()
    return metadata?.id.isRadioMediaId()
}

/** Left label: elapsed time for a song, distance from the live edge for a radio station. */
@Composable
fun playerPositionText(
    position: Long,
    duration: Long,
): String {
    if (!isLiveRadioPlayback()) return makeTimeString(position)
    return liveOffsetText(position, duration, stringResource(R.string.radio_live))
}

/** Right label: hidden for a radio station (a live stream has no end). */
@Composable
fun playerEndTimeText(normal: String): String = if (isLiveRadioPlayback()) "" else normal

fun liveOffsetText(
    position: Long,
    duration: Long,
    liveLabel: String,
): String {
    if (duration <= 0L || duration == C.TIME_UNSET) return liveLabel
    val behind = (duration - position).coerceAtLeast(0L)
    return if (behind < LIVE_EDGE_TOLERANCE_MS) liveLabel else "−" + makeTimeString(behind)
}
