/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.listentogether.UserInfo
import moe.rukamori.archivetune.ui.tv.LocalTvLayout
import moe.rukamori.archivetune.ui.tv.rememberTvFocusState
import moe.rukamori.archivetune.ui.tv.tvFocusRing
import moe.rukamori.archivetune.ui.tv.tvFocusTracker
import kotlin.math.roundToInt

private const val TvVolumeStep = 0.1f

/** One volume per person: the host sees everybody, a guest only themselves. */
@Composable
internal fun RoomVolumesSection(
    users: List<UserInfo>,
    isHost: Boolean,
    currentUserId: String,
    myVolume: Float,
    memberVolumes: Map<String, Float>,
    canControlOthers: Boolean,
    onVolumeChange: (userId: String, volume: Float) -> Unit,
) {
    val me = users.filter { it.userId == currentUserId }
    val others = if (isHost) users.filter { it.userId != currentUserId } else emptyList()
    if (me.isEmpty() && others.isEmpty()) return

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Text(
                    text = stringResource(R.string.room_volume_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(if (isHost) R.string.room_volume_desc_host else R.string.room_volume_desc_guest),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            (me + others).forEach { user ->
                val isMe = user.userId == currentUserId
                val name = if (isMe) stringResource(R.string.room_volume_me, user.cleanUsername) else user.cleanUsername
                val volume = if (isMe) myVolume else memberVolumes[user.userId]
                when {
                    !isMe && !canControlOthers -> UnavailableVolume(name, stringResource(R.string.room_volume_server_unsupported))
                    volume == null -> UnavailableVolume(name, stringResource(R.string.room_volume_needs_update))
                    else -> MemberVolume(name, volume, live = isMe) { onVolumeChange(user.userId, it) }
                }
            }
        }
    }
}

@Composable
private fun UnavailableVolume(
    name: String,
    reason: String,
) {
    Column {
        Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MemberVolume(
    name: String,
    volume: Float,
    live: Boolean,
    onChange: (Float) -> Unit,
) {
    // While a finger is on the slider its own position wins over what the room reports.
    var dragged by remember { mutableStateOf<Float?>(null) }
    var beforeMute by remember { mutableFloatStateOf(1f) }
    val shown = dragged ?: volume
    val description = stringResource(R.string.room_volume_of, name)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${(shown * 100).roundToInt()} %",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.width(56.dp),
            )
        }
        if (LocalTvLayout.current) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(vertical = 4.dp),
            ) {
                TvStepButton("\u2212", stringResource(R.string.room_volume_lower, name)) {
                    onChange(tvStep(volume, -TvVolumeStep))
                }
                LinearProgressIndicator(
                    progress = { volume },
                    modifier = Modifier.weight(1f).semantics { contentDescription = description },
                )
                TvStepButton("+", stringResource(R.string.room_volume_raise, name)) {
                    onChange(tvStep(volume, TvVolumeStep))
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        if (volume > 0f) {
                            beforeMute = volume
                            onChange(0f)
                        } else {
                            onChange(beforeMute)
                        }
                    },
                ) {
                    Icon(
                        painter = painterResource(if (shown > 0f) R.drawable.volume_up else R.drawable.volume_off),
                        contentDescription =
                            stringResource(if (volume > 0f) R.string.room_volume_mute else R.string.room_volume_unmute, name),
                        modifier = Modifier.size(24.dp),
                    )
                }
                Slider(
                    value = shown,
                    onValueChange = {
                        dragged = it
                        if (live) onChange(it)
                    },
                    onValueChangeFinished = {
                        dragged?.let(onChange)
                        dragged = null
                    },
                    modifier = Modifier.weight(1f).semantics { contentDescription = description },
                )
            }
        }
    }
}

private fun tvStep(
    volume: Float,
    delta: Float,
): Float = (((volume + delta) * 10).roundToInt() / 10f).coerceIn(0f, 1f)

@Composable
private fun TvStepButton(
    sign: String,
    description: String,
    onClick: () -> Unit,
) {
    val focus = rememberTvFocusState()
    FilledTonalIconButton(
        onClick = onClick,
        modifier =
            Modifier
                .size(44.dp)
                .tvFocusRing(focus, 22.dp)
                .tvFocusTracker(focus)
                .semantics { contentDescription = description },
    ) {
        Text(sign, style = MaterialTheme.typography.titleLarge)
    }
}
