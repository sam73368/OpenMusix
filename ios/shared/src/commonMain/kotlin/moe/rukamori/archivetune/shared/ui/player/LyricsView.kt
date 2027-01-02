/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.ai.AiException
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.lyrics.LrcParser
import moe.rukamori.archivetune.shared.lyrics.LyricWord
import moe.rukamori.archivetune.shared.lyrics.Lyrics
import moe.rukamori.archivetune.shared.lyrics.LyricsExtras
import moe.rukamori.archivetune.shared.lyrics.LyricsRepository
import moe.rukamori.archivetune.shared.lyrics.LyricsSource
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.ui.TextSharing

object SharedLyrics {
    var storage: KeyValueStorage? = null
    val repository: LyricsRepository by lazy { LyricsRepository(storage = storage) }
}

private sealed interface LyricsUiState {
    data object Loading : LyricsUiState

    data class Loaded(
        val lyrics: Lyrics?,
    ) : LyricsUiState
}

private fun Lyrics.textLines(): List<String> =
    when (this) {
        is Lyrics.Synced -> lines.map { it.text }
        is Lyrics.Plain -> text.lines()
        Lyrics.Instrumental -> emptyList()
    }

@Composable
fun LyricsView(
    song: SongItem?,
    positionMs: Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    showTools: Boolean = true,
) {
    val settingsStore = LocalSettings.current
    val settings by settingsStore.settings.collectAsState()
    var state by remember(song?.id) { mutableStateOf<LyricsUiState>(LyricsUiState.Loading) }
    var attempt by remember(song?.id) { mutableIntStateOf(0) }
    var offset by remember(song?.id) { mutableLongStateOf(song?.let { SharedLyrics.repository.offsetMs(it) } ?: 0L) }
    var dialog by remember(song?.id) { mutableStateOf<LyricsDialog?>(null) }
    LaunchedEffect(song?.id, attempt) {
        SharedLyrics.repository.firstSource = LyricsSource.entries.firstOrNull { it.name == settings.lyricsFirstSource }
        SharedLyrics.repository.offSources = LyricsSource.entries.filterTo(HashSet()) { it.name in settings.lyricsOffSources }
        state = LyricsUiState.Loading
        state = LyricsUiState.Loaded(song?.let { SharedLyrics.repository.lyricsFor(it, settings.lyricsWordByWord) })
    }
    val lyrics = (state as? LyricsUiState.Loaded)?.lyrics
    val lines = remember(lyrics) { lyrics?.textLines().orEmpty() }
    val canRomanize = remember(lines) { lines.any(LyricsExtras::needsRomanization) }
    var romanized by remember(song?.id) { mutableStateOf<List<String?>>(emptyList()) }
    var translated by remember(song?.id) { mutableStateOf<List<String>>(emptyList()) }
    var translating by remember(song?.id) { mutableStateOf(false) }
    var translateError by remember(song?.id) { mutableStateOf<String?>(null) }
    val romanizeOn = settings.lyricsRomanize && canRomanize

    LaunchedEffect(song?.id, lines, romanizeOn, settings.lyricsNotRomanized) {
        romanized = emptyList()
        if (!romanizeOn || song == null) return@LaunchedEffect
        romanized = LyricsExtras.shared.romanize(song.id, lines, settings)
    }
    LaunchedEffect(song?.id, lines, settings.lyricsTranslate, settings.translationLanguage, settings.aiProvider, settings.aiModel) {
        translated = emptyList()
        translateError = null
        translating = false
        if (!settings.lyricsTranslate || song == null || lines.isEmpty()) return@LaunchedEffect
        translating = true
        LyricsExtras.shared
            .translate(song.id, lines, settings)
            .onSuccess { translated = it }
            .onFailure { translateError = (it as? AiException)?.message ?: "La traduction a échoué. Vérifie ta connexion et réessaie." }
        translating = false
    }

    Column(modifier.fillMaxSize()) {
        if (showTools && state is LyricsUiState.Loaded) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                if (canRomanize) {
                    FilterChip(
                        selected = settings.lyricsRomanize,
                        onClick = { settingsStore.update { it.copy(lyricsRomanize = !it.lyricsRomanize) } },
                        label = { Text("Romanisation") },
                    )
                }
                FilterChip(
                    selected = settings.lyricsTranslate,
                    onClick = { settingsStore.update { it.copy(lyricsTranslate = !it.lyricsTranslate) } },
                    label = { Text(if (translating) "Traduction…" else "Traduction") },
                )
                AssistChip(
                    onClick = {
                        song?.let { SharedLyrics.repository.forget(it) }
                        attempt++
                    },
                    label = { Text("Chercher à nouveau") },
                )
                if (song != null && !song.isPodcast) {
                    AssistChip(onClick = { dialog = LyricsDialog.SEARCH }, label = { Text("Recherche manuelle") })
                    AssistChip(onClick = { dialog = LyricsDialog.EDIT }, label = { Text("Modifier") })
                    if (lyrics is Lyrics.Synced) {
                        AssistChip(onClick = { dialog = LyricsDialog.OFFSET }, label = { Text(if (offset == 0L) "Décalage" else "Décalage ${offsetText(offset)}") })
                    }
                    if (lyrics != null && lyrics != Lyrics.Instrumental && TextSharing.share != null) {
                        AssistChip(onClick = { dialog = LyricsDialog.EXPORT }, label = { Text("Exporter") })
                    }
                }
            }
            translateError?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                )
            }
        }
        val origin = remember(song?.id, lyrics) { song?.takeIf { lyrics != null && lyrics != Lyrics.Instrumental }?.let(SharedLyrics.repository::sourceOf) }
        origin?.let {
            Text(
                "Paroles de ${it.label}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                textAlign = if (settings.lyricsCentered) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            when (val current = state) {
                LyricsUiState.Loading -> CircularProgressIndicator()
                is LyricsUiState.Loaded ->
                    when (val loaded = current.lyrics) {
                        null -> CenteredNote(if (song?.isPodcast == true) "Pas de transcription pour cet épisode." else "Aucune parole trouvée pour cette chanson.")
                        Lyrics.Instrumental -> CenteredNote("Instrumental")
                        is Lyrics.Plain -> PlainLyrics(lines, romanized, translated)
                        is Lyrics.Synced -> SyncedLyrics(loaded, romanized, translated, positionMs + offset, isPlaying) { onSeek((it - offset).coerceAtLeast(0L)) }
                    }
            }
        }
    }
    val shown = dialog
    if (shown != null && song != null) {
        LyricsDialogs(
            dialog = shown,
            song = song,
            lyrics = lyrics,
            offsetMs = offset,
            onOffset = { value ->
                offset = value
                SharedLyrics.repository.setOffsetMs(song, value)
            },
            onChosen = { chosen ->
                SharedLyrics.repository.keep(song, chosen)
                dialog = null
                attempt++
            },
            onDismiss = { dialog = null },
        )
    }
}

@Composable
private fun ExtraLine(
    text: String?,
    alpha: Float,
) {
    if (text.isNullOrBlank()) return
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun PlainLyrics(
    lines: List<String>,
    romanized: List<String?>,
    translated: List<String>,
) {
    // The text of a whole episode is too long for one piece.
    if (romanized.isEmpty() && translated.isEmpty() && lines.size <= MAX_LINES_AT_ONCE) {
        Text(
            lines.joinToString("\n").trim(),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
        )
        return
    }
    LazyColumn(contentPadding = PaddingValues(vertical = 16.dp), modifier = Modifier.fillMaxSize()) {
        itemsIndexed(lines) { i, line ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(line, style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
                ExtraLine(romanized.getOrNull(i), 0.85f)
                ExtraLine(translated.getOrNull(i), 0.7f)
            }
        }
    }
}

@Composable
private fun SyncedLyrics(
    lyrics: Lyrics.Synced,
    romanized: List<String?>,
    translated: List<String>,
    positionMs: Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
) {
    val settings by LocalSettings.current.settings.collectAsState()
    val base = MaterialTheme.typography.headlineSmall
    val style =
        base.copy(
            fontFamily = FontFamily.Default,
            fontSize = 28.sp * settings.lyricsTextScale,
            lineHeight = 36.sp * settings.lyricsTextScale,
            letterSpacing = (-0.3).sp,
            textAlign = if (settings.lyricsCentered) TextAlign.Center else TextAlign.Start,
        )
    val wordByWord = settings.lyricsWordByWord && lyrics.hasWords
    val clock = remember { mutableLongStateOf(positionMs) }
    LaunchedEffect(positionMs, isPlaying, wordByWord) {
        clock.longValue = positionMs
        if (!isPlaying || !wordByWord) return@LaunchedEffect
        var start = -1L
        while (true) {
            withFrameMillis { now ->
                if (start < 0) start = now
                clock.longValue = positionMs + (now - start).coerceAtMost(MAX_AHEAD_MS)
            }
        }
    }
    val listState = rememberLazyListState()
    val currentIndex = LrcParser.currentLineIndex(lyrics.lines, positionMs + 250)
    LaunchedEffect(currentIndex, settings.lyricsAutoScroll) {
        if (currentIndex >= 0 && settings.lyricsAutoScroll) listState.animateScrollToItem((currentIndex - 2).coerceAtLeast(0))
    }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 24.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(lyrics.lines, key = { i, line -> "$i-${line.timeMs}" }) { i, line ->
            val active = i == currentIndex
            val distance = abs(i - currentIndex.coerceAtLeast(0))
            val alpha =
                when {
                    active -> 1f
                    currentIndex < 0 && i == 0 -> 0.7f
                    else -> (0.42f - 0.05f * distance).coerceAtLeast(0.14f)
                }
            val color by animateColorAsState(MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = settings.lyricsTapToSeek) { onSeek(line.timeMs) }
                    .then(if (settings.lyricsBlur && !active && currentIndex >= 0 && !listState.isScrollInProgress) Modifier.blur((distance * 1.2f).coerceAtMost(5f).dp, BlurredEdgeTreatment.Unbounded) else Modifier)
                    .padding(vertical = 10.dp * settings.lyricsSpacing),
            ) {
                val words = line.words
                if (active && wordByWord && words != null) {
                    WordLine(words, clock, style)
                } else {
                    Text(
                        text = line.text.ifBlank { "♪" },
                        style = style,
                        fontWeight = FontWeight.Bold,
                        color = color,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                ExtraLine(romanized.getOrNull(i), if (active) 0.95f else 0.6f)
                ExtraLine(translated.getOrNull(i), if (active) 0.85f else 0.5f)
            }
        }
    }
}

private const val MAX_AHEAD_MS = 700L
private const val MAX_LINES_AT_ONCE = 200

@Composable
private fun WordLine(
    words: List<LyricWord>,
    clock: LongState,
    style: TextStyle,
) {
    val sung = MaterialTheme.colorScheme.onSurface
    val waiting = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)
    val now = clock.longValue
    Text(
        text =
            buildAnnotatedString {
                words.forEach { word ->
                    val length = (word.endMs - word.startMs).coerceAtLeast(1L)
                    val progress = ((now - word.startMs).toFloat() / length).coerceIn(0f, 1f)
                    withStyle(SpanStyle(color = lerp(waiting, sung, progress))) { append(word.text) }
                }
            },
        style = style,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CenteredNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}
