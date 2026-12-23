/*
 * OpenMusix (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.ui.karaoke

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.karaoke.Karaoke
import moe.rukamori.archivetune.shared.karaoke.KaraokeEngine
import moe.rukamori.archivetune.shared.karaoke.KaraokeTimeline
import moe.rukamori.archivetune.shared.karaoke.toTimeline
import moe.rukamori.archivetune.shared.lyrics.Lyrics
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.player.ArtworkPalette
import moe.rukamori.archivetune.shared.ui.player.GlassCircle
import moe.rukamori.archivetune.shared.ui.player.PlayerFace
import moe.rukamori.archivetune.shared.ui.player.SharedLyrics
import kotlin.math.abs
import kotlin.math.roundToInt

private const val PANEL_HIDE_DELAY_MS = 6_000L
private const val SYNC_STEP_MS = 100

/** How far behind the player the voice remover plays, and what changing the key adds. */
private const val RENDER_DELAY_MS = 95L
private const val TRANSPOSITION_DELAY_MS = 130L

/** The position is reported twice a second; past this the player is waiting for data. */
private const val MAX_AHEAD_MS = 700L

private sealed interface Sheet {
    data object Loading : Sheet

    data class Timed(val timeline: KaraokeTimeline) : Sheet

    data class Plain(val text: String) : Sheet

    data object None : Sheet
}

@Composable
internal fun KaraokeStage(
    face: PlayerFace,
    palette: ArtworkPalette,
) {
    val song = face.song ?: return
    DisposableEffect(Unit) { onDispose { Karaoke.closeStage() } }
    val sheet = rememberSheet(song)
    val sync = remember(song.id) { mutableIntStateOf(0) }
    val position = rememberSingingPosition(face.player, face.isPlaying, sync)

    var panelVisible by remember { mutableStateOf(true) }
    var activity by remember { mutableIntStateOf(0) }
    LaunchedEffect(panelVisible, activity, face.isPlaying) {
        if (!panelVisible || !face.isPlaying) return@LaunchedEffect
        delay(PANEL_HIDE_DELAY_MS)
        panelVisible = false
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF070B18))
            .background(Brush.verticalGradient(listOf(palette.top.copy(alpha = 0.7f), palette.bottom.copy(alpha = 0.6f), Color(0xFF05070F))))
            .clickable(remember { MutableInteractionSource() }, indication = null) {
                panelVisible = !panelVisible
                activity++
            },
    ) {
        val wide = maxWidth > maxHeight
        val big = wide && maxHeight >= 480.dp
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 24.dp, vertical = 12.dp)) {
            AnimatedVisibility(panelVisible, enter = fadeIn(), exit = fadeOut()) { Header(face) }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when (sheet) {
                    Sheet.Loading -> CircularProgressIndicator(color = KaraokeCyan)
                    is Sheet.Timed ->
                        KaraokeLines(
                            timeline = sheet.timeline,
                            position = position,
                            big = big,
                            animate = true,
                            onLineClick = { line -> face.player.seekTo((line.startMs - sync.intValue).coerceAtLeast(0L)) },
                        )
                    is Sheet.Plain -> PlainText(sheet.text)
                    Sheet.None ->
                        Text(
                            "Aucune parole trouvée pour cette chanson. La voix est quand même retirée : tu peux chanter de mémoire !",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 20.sp,
                            textAlign = TextAlign.Center,
                        )
                }
            }
            AnimatedVisibility(panelVisible, enter = fadeIn(), exit = fadeOut()) {
                Panel(face, sync.takeIf { sheet is Sheet.Timed }, compact = wide) { activity++ }
            }
        }
    }
}

@Composable
private fun rememberSheet(song: SongItem): Sheet {
    var sheet by remember(song.id) { mutableStateOf<Sheet>(Sheet.Loading) }
    LaunchedEffect(song.id) {
        sheet =
            when (val lyrics = SharedLyrics.repository.lyricsFor(song, wordByWord = true)) {
                is Lyrics.Synced -> lyrics.toTimeline().let { if (it.isEmpty) Sheet.None else Sheet.Timed(it) }
                is Lyrics.Plain -> Sheet.Plain(lyrics.text)
                else -> Sheet.None
            }
    }
    return sheet
}

/** Position of what is being heard, in the time of the lyrics. */
@Composable
private fun rememberSingingPosition(
    player: PlayerController,
    isPlaying: Boolean,
    sync: State<Int>,
): State<Long> {
    val reported by player.positionMs.collectAsState()
    val speed by player.speed.collectAsState()
    val clock = remember { mutableLongStateOf(reported) }
    LaunchedEffect(reported, isPlaying, sync.value) {
        val status = Karaoke.status.value
        var delayed = if (status.engine == KaraokeEngine.OFF) 0L else RENDER_DELAY_MS
        if (Karaoke.semitones.value != 0) delayed += TRANSPOSITION_DELAY_MS
        val base = reported - delayed + sync.value
        if (!isPlaying) {
            clock.longValue = base
            return@LaunchedEffect
        }
        val rate = speed * Karaoke.tempo.value
        var start = -1L
        while (true) {
            withFrameMillis { now ->
                if (start < 0) start = now
                clock.longValue = base + ((now - start) * rate).toLong().coerceAtMost(MAX_AHEAD_MS)
            }
        }
    }
    return clock
}

@Composable
private fun PlainText(text: String) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Ces paroles ne sont pas minutées : fais-les défiler en chantant.", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, textAlign = TextAlign.Center)
        Text(text, color = Color.White, fontSize = 22.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Header(face: PlayerFace) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCircle(AppIcons.Close, "Fermer le karaoké", 44.dp, 20.dp, onClick = Karaoke::closeStage)
        Column(Modifier.weight(1f)) {
            Text(face.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(face.artists, color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        EngineChip()
    }
}

@Composable
private fun EngineChip() {
    val status by Karaoke.status.collectAsState()
    val withAi = status.engine == KaraokeEngine.HIGH || status.engine == KaraokeEngine.FAST
    val percent = status.downloadPercent
    val failed = !withAi && percent == null && status.downloadFailed
    Text(
        text =
            when {
                status.engine == KaraokeEngine.HIGH -> "IA, qualité maximale"
                withAi -> "IA"
                percent != null -> "Téléchargement de l'IA : $percent %"
                failed -> "Téléchargement raté. Réessayer"
                else -> "Filtre simple"
            },
        color = if (withAi) KaraokeCyan else Color.White,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier =
            Modifier
                .widthIn(max = 150.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.12f))
                .then(if (failed) Modifier.clickable(onClick = Karaoke::retryDownload) else Modifier)
                .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@Composable
private fun Panel(
    face: PlayerFace,
    sync: MutableIntState?,
    compact: Boolean,
    onActivity: () -> Unit,
) {
    val semitones by Karaoke.semitones.collectAsState()
    val tempo by Karaoke.tempo.collectAsState()
    val steppers: @Composable () -> Unit = {
        Stepper("Tonalité", signed(semitones), { Karaoke.setSemitones(semitones - 1) }, { Karaoke.setSemitones(semitones + 1) }, onActivity)
        Stepper("Tempo", "${(tempo * 100).roundToInt()} %", { Karaoke.setTempo(tempo - 0.05f) }, { Karaoke.setTempo(tempo + 0.05f) }, onActivity)
        if (sync != null) {
            Stepper("Paroles", seconds(sync.intValue), { sync.intValue -= SYNC_STEP_MS }, { sync.intValue += SYNC_STEP_MS }, onActivity)
        }
    }
    if (compact) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Transport(face, onActivity)
            VoiceSlider(onActivity, Modifier.weight(1f))
            steppers()
        }
        return
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        VoiceSlider(onActivity, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { steppers() }
        Transport(face, onActivity)
    }
}

@Composable
private fun VoiceSlider(
    onActivity: () -> Unit,
    modifier: Modifier,
) {
    val store = LocalSettings.current
    val settings by store.settings.collectAsState()
    var dragged by remember(settings.karaokeVoice) { mutableFloatStateOf(settings.karaokeVoice.toFloat()) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Voix", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
            Text(if (dragged < 1f) "Retirée" else "${dragged.roundToInt()} %", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = dragged,
            valueRange = 0f..100f,
            onValueChange = {
                dragged = it
                onActivity()
            },
            onValueChangeFinished = { store.update { it.copy(karaokeVoice = dragged.roundToInt()) } },
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = KaraokePink, inactiveTrackColor = Color.White.copy(alpha = 0.22f)),
            modifier = Modifier.semantics { contentDescription = "Niveau de la voix" },
        )
    }
}

@Composable
private fun Stepper(
    label: String,
    value: String,
    onLess: () -> Unit,
    onMore: () -> Unit,
    onActivity: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1)
        // Three of these must fit side by side on a phone held upright.
        Text(value, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 52.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StepButton("−", "$label : moins") {
                onLess()
                onActivity()
            }
            StepButton("+", "$label : plus") {
                onMore()
                onActivity()
            }
        }
    }
}

@Composable
private fun StepButton(
    sign: String,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Text(sign, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun Transport(
    face: PlayerFace,
    onActivity: () -> Unit,
) {
    val store = LocalSettings.current
    val settings by store.settings.collectAsState()

    fun act(block: () -> Unit): () -> Unit =
        {
            block()
            onActivity()
        }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCircle(AppIcons.Refresh, "Recommencer", 44.dp, 22.dp, onClick = act { face.player.seekTo(0L) })
        GlassCircle(AppIcons.PlayerPrevious, "Précédent", 48.dp, 26.dp, onClick = act(face.player::previous))
        GlassCircle(if (face.isPlaying) AppIcons.PlayerPause else AppIcons.PlayerPlay, "Lecture/Pause", 60.dp, 32.dp, active = true, onClick = act(face.player::togglePlayPause))
        GlassCircle(AppIcons.PlayerNext, "Suivant", 48.dp, 26.dp, onClick = act(face.player::next))
        GlassCircle(
            AppIcons.Mic,
            "Garder activé",
            44.dp,
            22.dp,
            tint = if (settings.karaoke) KaraokeCyan else Color.White,
            active = settings.karaoke,
            onClick = act { store.update { it.copy(karaoke = !it.karaoke) } },
        )
    }
}

private fun signed(value: Int): String =
    when {
        value > 0 -> "+$value"
        value < 0 -> "−${-value}"
        else -> "0"
    }

private fun seconds(ms: Int): String {
    val tenths = abs(ms) / 100
    val sign = if (ms > 0) "+" else if (ms < 0) "−" else ""
    return "$sign${tenths / 10},${tenths % 10} s"
}
