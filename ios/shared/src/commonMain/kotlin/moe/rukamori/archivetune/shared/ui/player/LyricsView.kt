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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.ai.AiException
import moe.rukamori.archivetune.shared.lyrics.LrcParser
import moe.rukamori.archivetune.shared.lyrics.Lyrics
import moe.rukamori.archivetune.shared.lyrics.LyricsExtras
import moe.rukamori.archivetune.shared.lyrics.LyricsRepository
import moe.rukamori.archivetune.shared.settings.LocalSettings

object SharedLyrics {
    val repository: LyricsRepository by lazy { LyricsRepository() }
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
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val settingsStore = LocalSettings.current
    val settings by settingsStore.settings.collectAsState()
    var state by remember(song?.id) { mutableStateOf<LyricsUiState>(LyricsUiState.Loading) }
    LaunchedEffect(song?.id) {
        state = LyricsUiState.Loaded(song?.let { SharedLyrics.repository.lyricsFor(it) })
    }
    val lyrics = (state as? LyricsUiState.Loaded)?.lyrics
    val lines = remember(lyrics) { lyrics?.textLines().orEmpty() }
    val canRomanize = remember(lines) { lines.any(LyricsExtras::needsRomanization) }
    var romanized by remember(song?.id) { mutableStateOf<List<String?>>(emptyList()) }
    var translated by remember(song?.id) { mutableStateOf<List<String>>(emptyList()) }
    var translating by remember(song?.id) { mutableStateOf(false) }
    var translateError by remember(song?.id) { mutableStateOf<String?>(null) }
    val romanizeOn = settings.lyricsRomanize && canRomanize

    LaunchedEffect(song?.id, lines, romanizeOn) {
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
        if (lines.isNotEmpty()) {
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
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            when (val current = state) {
                LyricsUiState.Loading -> CircularProgressIndicator()
                is LyricsUiState.Loaded ->
                    when (val loaded = current.lyrics) {
                        null -> CenteredNote("Aucune parole trouvée pour cette chanson.")
                        Lyrics.Instrumental -> CenteredNote("Instrumental")
                        is Lyrics.Plain -> PlainLyrics(lines, romanized, translated)
                        is Lyrics.Synced -> SyncedLyrics(loaded, romanized, translated, positionMs, onSeek)
                    }
            }
        }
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
    if (romanized.isEmpty() && translated.isEmpty()) {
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
    onSeek: (Long) -> Unit,
) {
    val listState = rememberLazyListState()
    val currentIndex = LrcParser.currentLineIndex(lyrics.lines, positionMs + 250)
    LaunchedEffect(currentIndex) {
        if (currentIndex >= 0) listState.animateScrollToItem((currentIndex - 2).coerceAtLeast(0))
    }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 24.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(lyrics.lines, key = { i, line -> "$i-${line.timeMs}" }) { i, line ->
            val active = i == currentIndex
            val color by animateColorAsState(
                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable { onSeek(line.timeMs) }
                    .padding(vertical = 8.dp),
            ) {
                Text(
                    text = line.text.ifBlank { "♪" },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                    color = color,
                    modifier = Modifier.fillMaxWidth(),
                )
                ExtraLine(romanized.getOrNull(i), if (active) 0.95f else 0.6f)
                ExtraLine(translated.getOrNull(i), if (active) 0.85f else 0.5f)
            }
        }
    }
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
