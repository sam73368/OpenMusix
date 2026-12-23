/*
 * OpenMusix (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import android.text.format.Formatter
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.KaraokeQualityKey
import moe.rukamori.archivetune.playback.karaoke.KaraokeModel
import moe.rukamori.archivetune.playback.karaoke.KaraokeModelState
import moe.rukamori.archivetune.playback.karaoke.KaraokeModels
import moe.rukamori.archivetune.playback.karaoke.KaraokeQuality
import moe.rukamori.archivetune.ui.component.EnumListPreference
import moe.rukamori.archivetune.ui.component.PreferenceEntry
import moe.rukamori.archivetune.utils.rememberEnumPreference

@Composable
internal fun KaraokeQualityPreference() {
    val (quality, onQualityChange) = rememberEnumPreference(KaraokeQualityKey, KaraokeQuality.AUTO)
    val unsuited = quality == KaraokeQuality.HIGH && !KaraokeModels.suitsDevice(KaraokeModel.HIGH)
    EnumListPreference(
        title = { Text(stringResource(R.string.karaoke_quality)) },
        description = if (unsuited) stringResource(R.string.karaoke_quality_high_unsuited) else null,
        icon = { Icon(painterResource(R.drawable.tune), null) },
        selectedValue = quality,
        valueText = {
            when (it) {
                KaraokeQuality.AUTO -> stringResource(R.string.karaoke_quality_auto)
                KaraokeQuality.FAST -> stringResource(R.string.karaoke_quality_fast)
                KaraokeQuality.HIGH -> stringResource(R.string.karaoke_quality_high)
            }
        },
        onValueSelected = {
            // Picking a quality by hand gives a network that was judged too slow another chance.
            KaraokeModels.forgetTooSlow()
            onQualityChange(it)
        },
    )
}

@Composable
internal fun rememberKaraokeStorageBytes(): Long {
    val fast by KaraokeModels.state(KaraokeModel.FAST).collectAsState()
    val high by KaraokeModels.state(KaraokeModel.HIGH).collectAsState()
    return (if (fast == KaraokeModelState.Ready) KaraokeModel.FAST.totalBytes else 0L) +
        (if (high == KaraokeModelState.Ready) KaraokeModel.HIGH.totalBytes else 0L)
}

@Composable
internal fun KaraokeStoragePreference() {
    val context = LocalContext.current
    val bytes = rememberKaraokeStorageBytes()
    PreferenceEntry(
        title = { Text(stringResource(R.string.karaoke_storage)) },
        description = stringResource(R.string.karaoke_storage_desc, Formatter.formatShortFileSize(context, bytes)),
        icon = { Icon(painterResource(R.drawable.delete), null) },
        onClick = { KaraokeModel.entries.forEach(KaraokeModels::delete) },
    )
}
