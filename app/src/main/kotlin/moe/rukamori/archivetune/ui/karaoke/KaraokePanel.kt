/*
 * OpenMusix (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.karaoke

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.KaraokeModeKey
import moe.rukamori.archivetune.constants.KaraokeVocalPercentKey
import moe.rukamori.archivetune.extensions.togglePlayPause
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.playback.karaoke.KaraokeEngineState
import moe.rukamori.archivetune.playback.karaoke.KaraokeMode
import moe.rukamori.archivetune.playback.karaoke.KaraokeModel
import moe.rukamori.archivetune.playback.karaoke.KaraokeModelState
import moe.rukamori.archivetune.playback.karaoke.KaraokeModels
import moe.rukamori.archivetune.ui.tv.TvPillButton
import moe.rukamori.archivetune.ui.tv.TvPillStyle
import moe.rukamori.archivetune.utils.rememberPreference
import kotlin.math.roundToInt

private const val VOICE_STEP = 10
private const val SYNC_STEP_MS = 100
private const val TEMPO_STEP = 0.05f

@Composable
internal fun KaraokeHeader(
    metadata: MediaMetadata,
    tv: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Back does this on a remote.
        if (!tv) StageButton(R.drawable.close, stringResource(R.string.close), 44.dp, onClick = KaraokeMode::closeStage)
        Column(Modifier.weight(1f)) {
            Text(
                text = metadata.title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = metadata.artists.joinToString { it.name },
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        EngineChip(tv)
    }
}

/** Says what takes the voice out right now, and offers to try again when a download failed. */
@Composable
private fun EngineChip(tv: Boolean) {
    val engine by KaraokeMode.engineState.collectAsState()
    val fast by KaraokeModels.state(KaraokeModel.FAST).collectAsState()
    val download = fast
    val failed = download == KaraokeModelState.Failed
    val label =
        when {
            engine == KaraokeEngineState.HIGH -> stringResource(R.string.karaoke_engine_high)
            engine == KaraokeEngineState.FAST -> stringResource(R.string.karaoke_engine_fast)
            download is KaraokeModelState.Downloading ->
                stringResource(R.string.karaoke_engine_downloading, (download.progress * 100).roundToInt())
            failed -> stringResource(R.string.karaoke_engine_failed)
            else -> stringResource(R.string.karaoke_engine_filter)
        }
    val retry = { KaraokeModels.ensure(KaraokeMode.quality) }
    if (tv && failed) {
        TvPillButton(onClick = retry, height = 32.dp, horizontalPadding = 14.dp) { color ->
            Text(label, color = color, fontSize = 13.sp, maxLines = 1)
        }
        return
    }
    Text(
        text = label,
        color = if (engine == KaraokeEngineState.HIGH || engine == KaraokeEngineState.FAST) KaraokeCyan else Color.White,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier =
            Modifier
                .widthIn(max = if (tv) 320.dp else 150.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.12f))
                .then(if (failed) Modifier.clickable(onClick = retry) else Modifier)
                .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@Composable
internal fun KaraokePanel(
    tv: Boolean,
    compact: Boolean,
    isPlaying: Boolean,
    syncOffset: MutableState<Int>,
    canSync: Boolean,
    onActivity: () -> Unit,
) {
    var voice by rememberPreference(KaraokeVocalPercentKey, 0)
    val semitones by KaraokeMode.semitones.collectAsState()
    val tempo by KaraokeMode.tempo.collectAsState()

    val steppers: @Composable () -> Unit = {
        KaraokeStepper(
            tv = tv,
            label = stringResource(R.string.karaoke_key),
            value = signed(semitones),
            onLess = { KaraokeMode.setSemitones(semitones - 1) },
            onMore = { KaraokeMode.setSemitones(semitones + 1) },
            onActivity = onActivity,
        )
        KaraokeStepper(
            tv = tv,
            label = stringResource(R.string.karaoke_tempo),
            value = stringResource(R.string.karaoke_percent, (tempo * 100).roundToInt()),
            onLess = { KaraokeMode.setTempo(tempo - TEMPO_STEP) },
            onMore = { KaraokeMode.setTempo(tempo + TEMPO_STEP) },
            onActivity = onActivity,
        )
        if (canSync) {
            KaraokeStepper(
                tv = tv,
                label = stringResource(R.string.karaoke_lyrics_sync),
                value = stringResource(R.string.karaoke_seconds, "%+.1f".format(syncOffset.value / 1000f)),
                onLess = { syncOffset.value -= SYNC_STEP_MS },
                onMore = { syncOffset.value += SYNC_STEP_MS },
                onActivity = onActivity,
            )
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (tv || compact) 10.dp else 16.dp),
    ) {
        if (tv) {
            TvTransport(isPlaying)
            Row(
                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                modifier = Modifier.fillMaxWidth(),
            ) {
                KaraokeStepper(
                    tv = true,
                    label = stringResource(R.string.karaoke_voice),
                    value = stringResource(R.string.karaoke_percent, voice),
                    onLess = { voice = (voice - VOICE_STEP).coerceAtLeast(0) },
                    onMore = { voice = (voice + VOICE_STEP).coerceAtMost(100) },
                    onActivity = onActivity,
                )
                steppers()
            }
            return@Column
        }
        if (compact) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                PhoneTransport(isPlaying, onActivity)
                VoiceSlider(voice, { voice = it }, onActivity, Modifier.weight(1f))
                steppers()
            }
            return@Column
        }
        VoiceSlider(voice, { voice = it }, onActivity, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) { steppers() }
        PhoneTransport(isPlaying, onActivity)
    }
}

@Composable
private fun VoiceSlider(
    percent: Int,
    onChange: (Int) -> Unit,
    onActivity: () -> Unit,
    modifier: Modifier,
) {
    // The setting is written to disk, so the thumb follows the finger on its own.
    var dragged by remember(percent) { mutableFloatStateOf(percent.toFloat()) }
    val label = stringResource(R.string.karaoke_voice)
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
            Text(
                text =
                    if (dragged < 1f) {
                        stringResource(R.string.karaoke_voice_removed)
                    } else {
                        stringResource(R.string.karaoke_percent, dragged.roundToInt())
                    },
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Slider(
            value = dragged,
            valueRange = 0f..100f,
            onValueChange = {
                dragged = it
                KaraokeMode.vocalLevel = KaraokeMode.gainForPercent(it.roundToInt())
                onActivity()
            },
            onValueChangeFinished = { onChange(dragged.roundToInt()) },
            colors =
                SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = KaraokePink,
                    inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                ),
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}

@Composable
private fun KaraokeStepper(
    tv: Boolean,
    label: String,
    value: String,
    onLess: () -> Unit,
    onMore: () -> Unit,
    onActivity: () -> Unit,
) {
    val amount: @Composable () -> Unit = {
        Text(
            text = value,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.widthIn(min = 54.dp),
        )
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1)
        // Three of these must fit side by side on a phone held upright.
        if (!tv) amount()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (tv) 0.dp else 8.dp),
        ) {
            StepButton(tv, "−", stringResource(R.string.karaoke_less, label)) {
                onLess()
                onActivity()
            }
            if (tv) amount()
            StepButton(tv, "+", stringResource(R.string.karaoke_more, label)) {
                onMore()
                onActivity()
            }
        }
    }
}

@Composable
private fun StepButton(
    tv: Boolean,
    sign: String,
    description: String,
    onClick: () -> Unit,
) {
    if (tv) {
        TvPillButton(
            onClick = onClick,
            height = 34.dp,
            horizontalPadding = 13.dp,
            modifier = Modifier.semantics { contentDescription = description },
        ) { color ->
            Text(sign, color = color, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        return
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f))
                .clickable(onClick = onClick)
                .semantics { contentDescription = description },
    ) {
        Text(sign, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PhoneTransport(
    isPlaying: Boolean,
    onActivity: () -> Unit,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    var keep by rememberPreference(KaraokeModeKey, false)

    fun act(block: () -> Unit): () -> Unit =
        {
            block()
            onActivity()
        }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StageButton(R.drawable.replay, stringResource(R.string.karaoke_restart), 44.dp, act { playerConnection.player.seekTo(0L) })
        StageButton(R.drawable.skip_previous, stringResource(R.string.karaoke_previous), 48.dp, act(playerConnection::seekToPrevious))
        StageButton(
            icon = if (isPlaying) R.drawable.pause else R.drawable.play,
            description = stringResource(if (isPlaying) R.string.tv_pause else R.string.tv_resume),
            size = 60.dp,
            onClick = act { playerConnection.player.togglePlayPause() },
            filled = true,
        )
        StageButton(R.drawable.skip_next, stringResource(R.string.karaoke_next), 48.dp, act(playerConnection::seekToNext))
        StageButton(
            icon = R.drawable.mic,
            description = stringResource(R.string.karaoke_keep_on),
            size = 44.dp,
            onClick = act { keep = !keep },
            filled = keep,
        )
    }
}

@Composable
private fun TvTransport(isPlaying: Boolean) {
    val playerConnection = LocalPlayerConnection.current ?: return
    var keep by rememberPreference(KaraokeModeKey, false)
    val playFocus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // The panel fades in: its buttons can take the focus a few frames later.
        repeat(20) {
            if (focused) return@LaunchedEffect
            runCatching { playFocus.requestFocus() }
            delay(50)
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.onFocusChanged { if (it.hasFocus) focused = true },
    ) {
        TvAction(R.drawable.replay, stringResource(R.string.karaoke_restart)) { playerConnection.player.seekTo(0L) }
        TvAction(R.drawable.skip_previous, stringResource(R.string.karaoke_previous), onClick = playerConnection::seekToPrevious)
        TvAction(
            icon = if (isPlaying) R.drawable.pause else R.drawable.play,
            label = stringResource(if (isPlaying) R.string.tv_pause else R.string.tv_resume),
            modifier = Modifier.focusRequester(playFocus),
        ) { playerConnection.player.togglePlayPause() }
        TvAction(R.drawable.skip_next, stringResource(R.string.karaoke_next), onClick = playerConnection::seekToNext)
        TvAction(
            icon = R.drawable.mic,
            label = stringResource(R.string.karaoke_keep_on),
            style = if (keep) TvPillStyle.Primary else TvPillStyle.Tonal,
        ) { keep = !keep }
    }
}

@Composable
private fun TvAction(
    icon: Int,
    label: String,
    modifier: Modifier = Modifier,
    style: TvPillStyle = TvPillStyle.Tonal,
    onClick: () -> Unit,
) {
    TvPillButton(onClick = onClick, modifier = modifier, style = style, height = 36.dp, horizontalPadding = 14.dp) { color ->
        Icon(painterResource(icon), null, tint = color, modifier = Modifier.size(18.dp))
        Text(label, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun StageButton(
    icon: Int,
    description: String,
    size: Dp,
    onClick: () -> Unit,
    filled: Boolean = false,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(if (filled) Color.White else Color.White.copy(alpha = 0.1f))
                .clickable(onClick = onClick),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            tint = if (filled) Color(0xFF0B1428) else Color.White,
            modifier = Modifier.size(size * 0.5f),
        )
    }
}

private fun signed(value: Int): String = if (value > 0) "+$value" else value.toString().replace('-', '−')
