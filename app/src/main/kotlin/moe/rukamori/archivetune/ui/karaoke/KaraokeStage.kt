/*
 * OpenMusix (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.karaoke

import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.db.entities.LyricsEntity
import moe.rukamori.archivetune.di.LyricsHelperEntryPoint
import moe.rukamori.archivetune.lyrics.fetchMissingLyrics
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.playback.PlayerConnection
import moe.rukamori.archivetune.playback.karaoke.KaraokeMode
import moe.rukamori.archivetune.ui.tv.rememberTvBackdropColors
import moe.rukamori.archivetune.ui.tv.rememberTvPerformanceMode
import moe.rukamori.archivetune.utils.TvPerformance
import moe.rukamori.archivetune.utils.rememberPersistedLyricsSyncOffset
import kotlin.math.roundToLong

private const val PANEL_HIDE_DELAY_MS = 6_000L

/** The key change holds the sound back by about this much; the lyrics wait for it. */
private const val TRANSPOSITION_DELAY_MS = 130

/** Shows the karaoke screen above everything else while [KaraokeMode.stageOpen] is set. */
@Composable
fun KaraokeStageHost() {
    val open by KaraokeMode.stageOpen.collectAsState()
    if (!open) return
    val playerConnection = LocalPlayerConnection.current
    val metadata = playerConnection?.mediaMetadata?.collectAsState()?.value
    if (metadata == null) {
        LaunchedEffect(Unit) { KaraokeMode.closeStage() }
        return
    }
    Dialog(
        onDismissRequest = KaraokeMode::closeStage,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        FullScreenWindow()
        KaraokeStage(metadata)
    }
}

@Composable
private fun FullScreenWindow() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.parent as? DialogWindowProvider)?.window
        if (window != null) {
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window.setDimAmount(0f)
            WindowCompat.getInsetsController(window, view).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose { }
    }
}

@Composable
private fun KaraokeStage(metadata: MediaMetadata) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val tv = TvPerformance.isTelevision
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val syncOffset = rememberPersistedLyricsSyncOffset(metadata.id)
    val sheet = rememberKaraokeSheet(metadata)
    val position = rememberSingingPosition(playerConnection, syncOffset, isPlaying, tv)

    var panelVisible by remember { mutableStateOf(true) }
    var activity by remember { mutableIntStateOf(0) }
    LaunchedEffect(panelVisible, activity, isPlaying) {
        if (!panelVisible || !isPlaying) return@LaunchedEffect
        delay(PANEL_HIDE_DELAY_MS)
        panelVisible = false
    }
    val showPanel = {
        panelVisible = true
        activity++
    }

    val stageFocus = remember { FocusRequester() }
    if (tv) {
        LaunchedEffect(panelVisible) {
            // The buttons are gone: keep the remote's keys coming here.
            if (!panelVisible) runCatching { stageFocus.requestFocus() }
        }
    }

    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxSize()
                .karaokeBackdrop(metadata.thumbnailUrl)
                .onPreviewKeyEvent { event ->
                    if (!tv) return@onPreviewKeyEvent false
                    val back = event.key == Key.Back || event.key == Key.Escape
                    when {
                        panelVisible -> {
                            activity++
                            false
                        }
                        back || event.key !in RemoteKeys -> false
                        else -> {
                            if (event.type == KeyEventType.KeyUp) showPanel()
                            true
                        }
                    }
                }.then(
                    if (tv) {
                        Modifier.focusRequester(stageFocus).focusable(enabled = !panelVisible)
                    } else {
                        Modifier.clickable(remember { MutableInteractionSource() }, indication = null) {
                            if (panelVisible) panelVisible = false else showPanel()
                        }
                    },
                ),
    ) {
        val wide = maxWidth > maxHeight
        val big = wide && maxHeight >= 480.dp
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(horizontal = if (tv) 48.dp else 24.dp, vertical = if (tv) 24.dp else 12.dp),
        ) {
            AnimatedVisibility(visible = panelVisible, enter = fadeIn(), exit = fadeOut()) {
                KaraokeHeader(metadata = metadata, tv = tv)
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    sheet == null -> CircularProgressIndicator(color = KaraokeCyan)
                    !sheet.timeline.isEmpty ->
                        KaraokeLines(
                            timeline = sheet.timeline,
                            position = position,
                            big = big,
                            animate = !rememberTvPerformanceMode(),
                            onLineClick =
                                if (tv) {
                                    null
                                } else {
                                    { line -> playerConnection.player.seekTo((line.startMs - syncOffset.value).coerceAtLeast(0L)) }
                                },
                        )
                    sheet.plainText != null -> PlainLyrics(sheet.plainText)
                    else -> StageMessage(stringResource(R.string.karaoke_no_lyrics))
                }
            }
            AnimatedVisibility(visible = panelVisible, enter = fadeIn(), exit = fadeOut()) {
                KaraokePanel(
                    tv = tv,
                    compact = wide && !tv,
                    isPlaying = isPlaying,
                    syncOffset = syncOffset,
                    canSync = sheet?.timeline?.isEmpty == false,
                    onActivity = { activity++ },
                )
            }
        }
    }
}

private val RemoteKeys =
    setOf(
        Key.DirectionUp,
        Key.DirectionDown,
        Key.DirectionLeft,
        Key.DirectionRight,
        Key.DirectionCenter,
        Key.Enter,
        Key.NumPadEnter,
        Key.Menu,
    )

@Composable
private fun Modifier.karaokeBackdrop(artworkUrl: String?): Modifier {
    val colors = rememberTvBackdropColors(artworkUrl)
    return background(Color(0xFF070B18)).background(
        remember(colors) {
            Brush.verticalGradient(
                listOf(colors.secondary.copy(alpha = 0.75f), colors.tertiary.copy(alpha = 0.6f), Color(0xFF05070F)),
            )
        },
    )
}

/** Lyrics of the song, null while they are being looked for. */
@Composable
private fun rememberKaraokeSheet(metadata: MediaMetadata): KaraokeSheet? {
    val playerConnection = LocalPlayerConnection.current ?: return null
    val database = LocalDatabase.current
    val context = LocalContext.current
    val stored by playerConnection.currentLyrics.collectAsState()
    val raw = stored?.takeIf { it.id == metadata.id }?.lyrics
    var searched by remember(metadata.id) { mutableStateOf(false) }
    LaunchedEffect(metadata.id) {
        if (!metadata.isPodcast) {
            val helper =
                EntryPointAccessors.fromApplication(context.applicationContext, LyricsHelperEntryPoint::class.java).lyricsHelper()
            fetchMissingLyrics(database, helper, metadata)
            // Let the lyrics that were just stored come back through the database.
            delay(500)
        }
        searched = true
    }
    var sheet by remember(metadata.id) { mutableStateOf<KaraokeSheet?>(null) }
    LaunchedEffect(metadata.id, raw, searched) {
        val found = raw != null && raw != LyricsEntity.LYRICS_NOT_FOUND
        if (found || searched) sheet = withContext(Dispatchers.Default) { KaraokeLyrics.parse(raw) }
    }
    return sheet
}

/** Position of what is being heard, in the time of the lyrics. */
@Composable
private fun rememberSingingPosition(
    playerConnection: PlayerConnection,
    syncOffset: State<Int>,
    isPlaying: Boolean,
    tv: Boolean,
): State<Long> {
    val position = remember { mutableLongStateOf(0L) }
    LaunchedEffect(playerConnection, isPlaying) {
        while (true) {
            // A line only needs a smooth sweep; a television stick cannot redraw it 60 times a second.
            if (tv || !isPlaying) delay(if (isPlaying) 40 else 150) else withFrameNanos { }
            val delayed =
                if (KaraokeMode.semitones.value == 0) 0L else (TRANSPOSITION_DELAY_MS * KaraokeMode.tempo.value).roundToLong()
            // Read again each time: a crossfade or Cast swaps the player.
            position.longValue = playerConnection.player.currentPosition - delayed + syncOffset.value
        }
    }
    return position
}

@Composable
private fun PlainLyrics(text: String) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.karaoke_lyrics_not_synced),
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        Text(
            text = text,
            color = Color.White,
            fontSize = 22.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun StageMessage(text: String) {
    Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
        Text(text = text, color = Color.White.copy(alpha = 0.8f), fontSize = 20.sp, textAlign = TextAlign.Center)
    }
}
