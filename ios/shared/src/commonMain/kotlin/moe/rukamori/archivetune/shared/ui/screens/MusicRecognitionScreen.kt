/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.PI
import androidx.compose.foundation.shape.GenericShape
import moe.rukamori.archivetune.shared.search.YouTubeSearch
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.SearchFilter
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.shazam.MusicRecognitionStore
import moe.rukamori.archivetune.shared.shazam.RecognitionState
import moe.rukamori.archivetune.shared.shazam.RecognizedSong
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.SectionTitle
import moe.rukamori.archivetune.shared.ui.Thumbnail

@Composable
fun MusicRecognitionScreen(
    navigator: Navigator,
    player: PlayerController,
    platform: PlatformServices,
    contentPadding: PaddingValues,
) {
    val store = MusicRecognitionStore.shared
    val state by store.state.collectAsState()
    val history by store.history.collectAsState()
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf("") }
    var playing by remember { mutableStateOf<String?>(null) }
    var playError by remember { mutableStateOf<String?>(null) }
    val uriHandler = LocalUriHandler.current

    fun playSong(song: RecognizedSong) {
        if (playing != null) return
        playing = song.stableKey
        playError = null
        scope.launch {
            val match =
                YouTubeSearch
                    .search(song.searchQuery, SearchFilter.FILTER_SONG)
                    .getOrNull()
                    ?.items
                    ?.filterIsInstance<SongItem>()
                    ?.firstOrNull()
            playing = null
            if (match == null) {
                playError = "Cette chanson n'a pas été trouvée sur YouTube Music."
            } else {
                player.playRadio(match)
            }
        }
    }

    val visibleHistory =
        remember(history, filter) {
            val needle = filter.trim().lowercase()
            if (needle.isEmpty()) {
                history
            } else {
                history.filter { song -> listOfNotNull(song.title, song.artist, song.album).any { it.lowercase().contains(needle) } }
            }
        }

    LazyColumn(contentPadding = contentPadding) {
        item {
            ScreenHeader(
                title = "Reconnaissance musicale",
                onBack = {
                    if (state is RecognitionState.Listening) store.cancel(platform)
                    navigator.back()
                },
            )
        }
        item {
            when (val current = state) {
                RecognitionState.Idle -> ListenPanel(onListen = { store.listen(platform, scope) })
                RecognitionState.Listening -> ProgressPanel("J'écoute…", "Garde ton téléphone près de la musique.", animated = true) { store.cancel(platform) }
                RecognitionState.Processing -> ProgressPanel("Recherche en cours…", "Comparaison avec des millions de chansons.", animated = false) { store.cancel(platform) }
                is RecognitionState.Failed ->
                    FailedPanel(current.message, onRetry = {
                        store.reset()
                        store.listen(platform, scope)
                    })
                is RecognitionState.Found ->
                    ResultPanel(
                        song = current.song,
                        loading = playing == current.song.stableKey,
                        error = playError,
                        onPlay = { playSong(current.song) },
                        onSearch = { navigator.search(current.song.searchQuery) },
                        onOpenShazam = current.song.shazamUrl?.let { url -> { runCatching { uriHandler.openUri(url) } } },
                        onAgain = {
                            store.reset()
                            store.listen(platform, scope)
                        },
                    )
            }
        }
        if (history.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Historique", Modifier.weight(1f))
                    TextButton(onClick = store::clearHistory) { Text("Tout effacer") }
                }
            }
            if (history.size > 5) {
                item {
                    OutlinedTextField(
                        value = filter,
                        onValueChange = { filter = it },
                        singleLine = true,
                        leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                        placeholder = { Text("Rechercher dans l'historique") },
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            items(visibleHistory, key = { "rec-" + it.stableKey }) { song ->
                HistoryRow(
                    song = song,
                    onOpen = { store.show(song) },
                    onPlay = { playSong(song) },
                    onRemove = { store.remove(song) },
                )
            }
            if (visibleHistory.isEmpty()) {
                item { EmptyText("Aucune chanson ne correspond.") }
            }
        }
    }
}

/** The soft nine-sided cookie of Android's page. */
private val CookieShape =
    GenericShape { size, _ ->
        val steps = 180
        for (step in 0..steps) {
            val angle = 2 * PI * step / steps
            val radius = (0.93 + 0.07 * cos(9 * angle)) / 2
            val x = size.width * (0.5 + radius * cos(angle)).toFloat()
            val y = size.height * (0.5 + radius * sin(angle)).toFloat()
            if (step == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

@Composable
private fun ListenPanel(onListen: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier.size(168.dp).clip(CookieShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onListen),
            contentAlignment = Alignment.Center,
        ) {
            Icon(AppIcons.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(56.dp))
        }
        Button(onClick = onListen, contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp)) {
            Icon(AppIcons.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text("Appuyez pour écouter")
        }
        Text(
            "OpenMusix écoute environ 8 secondes avec le micro, puis te dit quelle chanson joue autour de toi.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ProgressPanel(
    title: String,
    subtitle: String,
    animated: Boolean,
    onCancel: () -> Unit,
) {
    val transition = rememberInfiniteTransition()
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (animated) 1.12f else 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
    )
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(168.dp)
                    .scale(pulse)
                    .clip(CookieShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (animated) {
                Icon(AppIcons.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(56.dp))
            } else {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(64.dp))
            }
        }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        OutlinedButton(onClick = onCancel) { Text("Annuler") }
    }
}

@Composable
private fun FailedPanel(
    message: String,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier.size(120.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(AppIcons.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(56.dp))
        }
        Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Button(onClick = onRetry) { Text("Réessayer") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultPanel(
    song: RecognizedSong,
    loading: Boolean,
    error: String?,
    onPlay: () -> Unit,
    onSearch: () -> Unit,
    onOpenShazam: (() -> Unit)?,
    onAgain: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Thumbnail(song.coverArtHqUrl ?: song.coverArtUrl, 220.dp, shape = RoundedCornerShape(20.dp))
        Text(song.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(song.artist, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
        val pills = listOfNotNull(song.album, song.genre, song.releaseDate, song.label).filter { it.isNotBlank() }
        if (pills.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pills.forEach { pill ->
                    Text(
                        pill,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onPlay, enabled = !loading) {
                if (loading) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Icon(AppIcons.Play, contentDescription = null)
                }
                Spacer(Modifier.width(8.dp))
                Text("Écouter")
            }
            FilledTonalButton(onClick = onSearch) {
                Icon(AppIcons.Search, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Rechercher")
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onAgain) {
                Icon(AppIcons.Mic, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Écouter à nouveau")
            }
            onOpenShazam?.let { open -> TextButton(onClick = open) { Text("Ouvrir dans Shazam") } }
        }
        if (song.lyrics.isNotEmpty()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("Paroles", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                song.lyrics.filter { it.isNotBlank() }.take(8).forEach { line ->
                    Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(
    song: RecognizedSong,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(song.coverArtUrl ?: song.coverArtHqUrl, 52.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onPlay) { Icon(AppIcons.Play, contentDescription = "Écouter") }
        IconButton(onClick = onRemove) { Icon(AppIcons.Delete, contentDescription = "Retirer") }
    }
}
