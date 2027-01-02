/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.player.RepeatMode
import moe.rukamori.archivetune.shared.radio.isRadioMediaId
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.theme.backdropTone
import moe.rukamori.archivetune.shared.theme.rememberArtworkTone
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.ExplicitBadge
import moe.rukamori.archivetune.shared.ui.LocalSongMenu
import moe.rukamori.archivetune.shared.ui.LocalSongSelection
import moe.rukamori.archivetune.shared.ui.LocalSwipePlayer
import moe.rukamori.archivetune.shared.ui.LoopingVideo
import moe.rukamori.archivetune.shared.ui.SelectionBar
import moe.rukamori.archivetune.shared.ui.SongMenuAction
import moe.rukamori.archivetune.shared.ui.SongRow
import moe.rukamori.archivetune.shared.ui.SongSelection
import moe.rukamori.archivetune.shared.ui.Thumbnail
import moe.rukamori.archivetune.shared.ui.formatDuration
import moe.rukamori.archivetune.shared.ui.resizedThumbnail
import moe.rukamori.archivetune.shared.ui.screens.longDuration

internal class ArtworkPalette(
    val top: Color,
    val middle: Color,
    val bottom: Color,
)

@Composable
internal fun rememberArtworkPalette(artwork: String?): ArtworkPalette {
    val tone = rememberArtworkTone(artwork)
    val base = tone ?: Color(0xFF2A2A2E)
    val top by animateColorAsState(if (tone == null) base.backdropTone(0.12f, 0.38f) else base.backdropTone(0.20f, 0.72f))
    val middle by animateColorAsState(if (tone == null) base.backdropTone(0.10f, 0.28f) else base.backdropTone(0.13f, 0.48f))
    val bottom by animateColorAsState(if (tone == null) base.backdropTone(0.08f, 0.20f) else base.backdropTone(0.08f, 0.32f))
    return ArtworkPalette(top, middle, bottom)
}

@Composable
internal fun ImmersiveBackdrop(
    artwork: String?,
    palette: ArtworkPalette,
    video: String?,
    playing: Boolean,
) {
    Box(Modifier.fillMaxSize().background(palette.bottom)) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.62f)) {
            Crossfade(targetState = artwork?.resizedThumbnail(1080), modifier = Modifier.fillMaxSize()) { url ->
                if (url != null) AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            if (video != null) LoopingVideo.content?.invoke(video, playing, Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.45f),
                        0.18f to Color.Transparent,
                        0.40f to palette.bottom.copy(alpha = 0f),
                        0.60f to palette.bottom.copy(alpha = 0.18f),
                        0.76f to palette.bottom.copy(alpha = 0.52f),
                        0.88f to palette.bottom.copy(alpha = 0.82f),
                        1f to palette.bottom,
                    ),
                ),
            )
        }
    }
}

@Composable
internal fun FlatSlider(
    fraction: Float,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    thickness: Dp = 9.dp,
    color: Color = Color.White,
) {
    val value = fraction.coerceIn(0f, 1f)
    val change by rememberUpdatedState(onChange)
    val finish by rememberUpdatedState(onFinished)
    Canvas(
        modifier.fillMaxWidth().height(32.dp).progressSemantics(value).pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                change((down.position.x / size.width).coerceIn(0f, 1f))
                horizontalDrag(down.id) { pointer ->
                    pointer.consume()
                    change((pointer.position.x / size.width).coerceIn(0f, 1f))
                }
                finish()
            }
        },
    ) {
        val stroke = thickness.toPx()
        val left = stroke / 2
        val right = size.width - stroke / 2
        val middle = size.height / 2
        drawLine(color.copy(alpha = 0.32f), Offset(left, middle), Offset(right, middle), stroke, StrokeCap.Round)
        if (value > 0f) drawLine(color.copy(alpha = 0.88f), Offset(left, middle), Offset(left + (right - left) * value, middle), stroke, StrokeCap.Round)
    }
}

@Composable
internal fun GlassCircle(
    icon: ImageVector,
    label: String,
    size: Dp = 48.dp,
    iconSize: Dp = 22.dp,
    tint: Color = Color.White,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Color.White.copy(alpha = if (active) 0.34f else 0.16f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(iconSize)) }
}

@Composable
private fun TransportButton(
    icon: ImageVector,
    label: String,
    size: Dp,
    onClick: () -> Unit,
) {
    Box(Modifier.size(72.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(size))
    }
}

@Composable
private fun Transport(face: PlayerFace) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
        TransportButton(AppIcons.PlayerPrevious, "Précédent", 44.dp, face.player::previous)
        if (face.isBuffering) {
            Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(44.dp), color = Color.White, strokeWidth = 3.dp) }
        } else {
            TransportButton(if (face.isPlaying) AppIcons.PlayerPause else AppIcons.PlayerPlay, "Lecture/Pause", 52.dp, face.player::togglePlayPause)
        }
        TransportButton(AppIcons.PlayerNext, "Suivant", 44.dp, face.player::next)
    }
}

@Composable
private fun VolumeRow(player: PlayerController) {
    val volume by player.volume.collectAsState()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(AppIcons.VolumeMin, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
        FlatSlider(volume, player::setVolume, {}, Modifier.weight(1f), thickness = 8.dp)
        Icon(AppIcons.VolumeMax, contentDescription = "Volume", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun Progress(
    face: PlayerFace,
    remaining: Boolean,
) {
    FlatSlider(face.fraction, face::seekFraction, face.onSeekFinished)
    Row(Modifier.fillMaxWidth()) {
        val color = Color.White.copy(alpha = 0.7f)
        Text(formatDuration(face.positionMs), style = MaterialTheme.typography.labelMedium, color = color)
        Spacer(Modifier.weight(1f))
        Text(
            if (remaining) "-" + formatDuration(face.durationMs - face.positionMs) else formatDuration(face.durationMs),
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

@Composable
internal fun ImmersivePage(
    face: PlayerFace,
    onLike: () -> Unit,
    onMenu: () -> Unit,
    onEqualizer: () -> Unit,
    onCarMode: () -> Unit,
    isRadio: Boolean,
    modifier: Modifier,
) {
    val sleepEndsAt by face.player.sleepEndsAtMs.collectAsState()
    val sleepAtSongEnd by face.player.sleepAtSongEnd.collectAsState()
    var sleepMenu by remember { mutableStateOf(false) }
    Column(modifier.padding(horizontal = 24.dp)) {
        Box(Modifier.fillMaxWidth().height(28.dp).clickable(onClickLabel = "Réduire", onClick = face.onCollapse), contentAlignment = Alignment.Center) {
            Box(Modifier.size(width = 38.dp, height = 5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.6f)))
        }
        Spacer(Modifier.weight(1f).fillMaxWidth().then(face.swipe))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        face.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (face.song?.explicit == true) ExplicitBadge(Modifier.padding(start = 6.dp))
                }
                Text(face.artists, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                face.song?.album?.let { album ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                        Icon(AppIcons.Album, contentDescription = null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(album.name, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (!isRadio) {
                Spacer(Modifier.width(12.dp))
                GlassCircle(
                    if (face.liked) AppIcons.PlayerFavorite else AppIcons.PlayerFavoriteBorder,
                    if (face.liked) "Retirer des favoris" else "Ajouter aux favoris",
                    onClick = onLike,
                )
                Spacer(Modifier.width(10.dp))
                GlassCircle(AppIcons.More, "Plus", onClick = onMenu)
            }
        }
        if (face.error != null) {
            Text("Lecture impossible : ${face.error}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(16.dp))
        Progress(face, remaining = false)
        Spacer(Modifier.height(12.dp))
        Transport(face)
        Spacer(Modifier.height(12.dp))
        VolumeRow(face.player)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassCircle(AppIcons.Queue, "File d'attente", 42.dp, 20.dp, onClick = face.onQueue)
            face.onLyrics?.let { GlassCircle(AppIcons.LyricsBubble, "Paroles", 42.dp, 20.dp, onClick = it) }
            Box {
                GlassCircle(AppIcons.Bedtime, "Minuterie", 42.dp, 20.dp, active = sleepAtSongEnd || sleepEndsAt != null) { sleepMenu = true }
                SleepMenu(face.player, sleepMenu) { sleepMenu = false }
            }
            Spacer(Modifier.weight(1f))
            AudioPill(face.player, onEqualizer, onCarMode)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun AudioPill(
    player: PlayerController,
    onEqualizer: () -> Unit,
    onCarMode: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var speedOpen by remember { mutableStateOf(false) }
    val speed by player.speed.collectAsState()
    val output by player.outputName.collectAsState()
    val settingsStore = LocalSettings.current
    val settings by settingsStore.settings.collectAsState()
    Box {
        Row(
            Modifier.height(42.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)).clickable { open = true }.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.Speaker, contentDescription = "Sortie audio", tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                listOfNotNull(output ?: "Audio", formatSpeed(speed).takeIf { speed != 1f }).joinToString(" · "),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 130.dp),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Choisir la sortie audio") }, leadingIcon = { Icon(AppIcons.Speaker, null, Modifier.size(20.dp)) }, onClick = {
                open = false
                player.chooseOutput()
            })
            DropdownMenuItem(text = { Text("Égaliseur") }, leadingIcon = { Icon(AppIcons.Equalizer, null, Modifier.size(20.dp)) }, onClick = {
                open = false
                onEqualizer()
            })
            DropdownMenuItem(text = { Text(if (settings.karaoke) "Karaoké activé, égaliseur en pause" else "Karaoké : baisser la voix") }, leadingIcon = { Icon(AppIcons.Mic, null, Modifier.size(20.dp)) }, onClick = {
                open = false
                settingsStore.update { it.copy(karaoke = !it.karaoke) }
            })
            DropdownMenuItem(text = { Text("Vitesse ${formatSpeed(speed)}") }, leadingIcon = { Icon(AppIcons.Speed, null, Modifier.size(20.dp)) }, onClick = {
                open = false
                speedOpen = true
            })
            DropdownMenuItem(text = { Text("Mode voiture") }, leadingIcon = { Icon(AppIcons.Car, null, Modifier.size(20.dp)) }, onClick = {
                open = false
                onCarMode()
            })
        }
        SpeedMenu(player, speedOpen) { speedOpen = false }
    }
}

@Composable
internal fun LyricsPage(
    face: PlayerFace,
    palette: ArtworkPalette,
    onLike: () -> Unit,
    onClose: () -> Unit,
    contentModifier: Modifier,
) {
    var tools by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(palette.top, palette.middle, palette.bottom)))) {
        Column(contentModifier.padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Thumbnail(face.artwork, 52.dp, shape = RoundedCornerShape(10.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(face.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(face.artists, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                GlassCircle(AppIcons.Close, "Fermer les paroles", 38.dp, 18.dp, onClick = onClose)
                Spacer(Modifier.width(8.dp))
                GlassCircle(if (face.liked) AppIcons.PlayerFavorite else AppIcons.PlayerFavoriteBorder, "Favori", 38.dp, 18.dp, onClick = onLike)
                Spacer(Modifier.width(8.dp))
                GlassCircle(AppIcons.More, "Traduction et romanisation", 38.dp, 18.dp, active = tools) { tools = !tools }
            }
            LyricsView(
                song = face.song,
                positionMs = face.positionMs,
                isPlaying = face.isPlaying,
                onSeek = face.player::seekTo,
                showTools = tools,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.height(8.dp))
            Progress(face, remaining = true)
            Transport(face)
            VolumeRow(face.player)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
internal fun QueuePage(
    face: PlayerFace,
    queue: List<SongItem>,
    index: Int,
    smartPicks: Set<String>,
    onLike: () -> Unit,
    onSongMenu: (SongItem, List<SongMenuAction>) -> Unit,
    onAddToPlaylist: (List<SongItem>) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val selection = remember { SongSelection() }
    var removed by remember { mutableStateOf<Pair<Int, SongItem>?>(null) }
    LaunchedEffect(removed) {
        if (removed != null) {
            delay(UNDO_MS)
            removed = null
        }
    }
    val scheme = MaterialTheme.colorScheme
    val store = LocalSettings.current
    val settings by store.settings.collectAsState()
    val listState = rememberLazyListState()
    val reorder = rememberQueueReorder(listState, queue)
    val songsNow by rememberUpdatedState(queue)
    LaunchedEffect(Unit) { if (index > 0) listState.scrollToItem(index) }
    Column(modifier) {
        Box(Modifier.fillMaxWidth().height(28.dp).clickable(onClickLabel = "Fermer la file", onClick = onClose), contentAlignment = Alignment.Center) {
            Box(Modifier.size(width = 38.dp, height = 5.dp).clip(CircleShape).background(scheme.onSurface.copy(alpha = 0.4f)))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumbnail(face.artwork, 64.dp, shape = RoundedCornerShape(12.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(face.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(face.artists, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onLike), contentAlignment = Alignment.Center) {
                Icon(
                    if (face.liked) AppIcons.Favorite else AppIcons.FavoriteBorder,
                    contentDescription = "Favori",
                    tint = if (face.liked) scheme.primary else scheme.onSurface,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).height(46.dp).clip(CircleShape).background(scheme.onSurface.copy(alpha = 0.06f)).padding(start = 6.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable { store.update { it.copy(queueLocked = !it.queueLocked) } },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (settings.queueLocked) AppIcons.Lock else AppIcons.LockOpen,
                    contentDescription = if (settings.queueLocked) "Déverrouiller la file" else "Verrouiller la file",
                    tint = scheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable(enabled = index < queue.size - 1, onClick = face.player::clearUpcoming),
                contentAlignment = Alignment.Center,
            ) { Icon(AppIcons.Delete, contentDescription = "Vider la suite", tint = scheme.error, modifier = Modifier.size(20.dp)) }
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable(enabled = queue.isNotEmpty()) { onAddToPlaylist(queue.filterNot { it.id.isRadioMediaId() }) },
                contentAlignment = Alignment.Center,
            ) { Icon(AppIcons.PlaylistAdd, contentDescription = "Ajouter la file à une playlist", tint = scheme.onSurface, modifier = Modifier.size(22.dp)) }
            Spacer(Modifier.weight(1f))
            val seconds = queue.sumOf { (it.duration ?: 0).toLong() }
            Text(
                listOfNotNull("${queue.size} titres", longDuration(seconds).takeIf { seconds > 0 }).joinToString(" • "),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val shape = Modifier.weight(1f).height(46.dp)
            QueueButton(AppIcons.Shuffle, "Mélanger la suite", false, shape, face.player::shuffleUpcoming)
            QueueButton(if (face.repeatMode == RepeatMode.ONE) AppIcons.RepeatOne else AppIcons.Repeat, "Répétition", face.repeatMode != RepeatMode.OFF, shape, face.player::cycleRepeatMode)
            QueueButton(AppIcons.Infinite, "Lecture automatique", settings.radioWhenQueueEnds, shape) {
                val enabled = !settings.radioWhenQueueEnds
                store.update { it.copy(radioWhenQueueEnds = enabled) }
                face.player.setContinueWithRadio(enabled)
            }
        }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text("Continuer la lecture", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (settings.radioWhenQueueEnds) Text("Lecture automatique de musique similaire", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(1.dp).background(scheme.onSurface.copy(alpha = 0.08f)))
        LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
            val currentKey = queueRows(queue).getOrNull(index)?.key
            itemsIndexed(reorder.rows, key = { _, row -> row.key }) { _, row ->
                val item = row.song
                val moving = reorder.dragged == row.key
                CompositionLocalProvider(
                    LocalSwipePlayer provides null,
                    LocalSongSelection provides selection,
                    LocalSongMenu provides { song -> onSongMenu(song, listOf(SongMenuAction(AppIcons.Check, "Sélectionner plusieurs titres") { selection.start(song) })) },
                ) {
                    Column(
                        (if (moving) Modifier else Modifier.animateItem())
                            .zIndex(if (moving) 1f else 0f)
                            .graphicsLayer { translationY = reorder.offsetOf(row.key) }
                            .background(if (moving) scheme.surfaceContainerHigh else Color.Transparent),
                    ) {
                        SwipeToRemove(
                            enabled = !settings.queueLocked && row.key != currentKey,
                            onRemove = {
                                val place = queueRows(songsNow).indexOfFirst { it.key == row.key }
                                if (place >= 0) {
                                    face.player.removeFromQueue(place)
                                    removed = place to item
                                }
                            },
                        ) {
                            SongRow(
                                song = item,
                                isCurrent = row.key == currentKey,
                                onClick = {
                                    val place = queueRows(songsNow).indexOfFirst { it.key == row.key }
                                    if (place >= 0) face.player.playIndex(place)
                                },
                                trailing = if (settings.queueLocked) null else ({ tint -> ReorderHandle(reorder, row.key, tint) { reorder.finish(songsNow)?.let { face.player.moveInQueue(it.from, it.to) } } }),
                            )
                        }
                        if (item.id in smartPicks) {
                            Text("✦ Smart Shuffle", style = MaterialTheme.typography.labelSmall, color = scheme.primary, modifier = Modifier.padding(start = 86.dp, bottom = 4.dp))
                        }
                    }
                }
            }
        }
        removed?.let { (place, song) ->
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(scheme.inverseSurface).padding(start = 16.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "« ${song.title} » retiré de la file d'attente",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.inverseOnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = {
                    face.player.insertInQueue(place, song)
                    removed = null
                }) { Text("Annuler", color = scheme.inversePrimary) }
            }
        }
        if (selection.active) {
            SelectionBar(
                selection,
                face.player,
                onAddToPlaylist,
                Modifier.padding(vertical = 8.dp),
                onRemove = { songs ->
                    songs.forEach { song ->
                        val place = face.player.queue.value.indexOfLast { it.id == song.id }
                        if (place >= 0) face.player.removeFromQueue(place)
                    }
                },
            )
        }
    }
}

/** A swipe to the left takes the song out of the queue, as on Android. */
@Composable
private fun SwipeToRemove(
    enabled: Boolean,
    onRemove: () -> Unit,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var width by remember { mutableStateOf(0) }
    val drag = rememberDraggableState { delta -> scope.launch { offset.snapTo((offset.value + delta).coerceAtMost(0f)) } }
    Box(
        Modifier
            .onSizeChanged { width = it.width }
            .draggable(
                state = drag,
                orientation = Orientation.Horizontal,
                enabled = enabled,
                onDragStopped = {
                    if (width > 0 && offset.value < -width * 0.4f) {
                        offset.animateTo(-width.toFloat())
                        onRemove()
                    }
                    offset.animateTo(0f)
                },
            ),
    ) {
        if (offset.value != 0f) {
            Box(Modifier.matchParentSize().background(scheme.errorContainer), contentAlignment = Alignment.CenterEnd) {
                Icon(AppIcons.Delete, contentDescription = null, tint = scheme.onErrorContainer, modifier = Modifier.padding(end = 24.dp).size(22.dp))
            }
        }
        Box(Modifier.graphicsLayer { translationX = offset.value }.background(if (offset.value != 0f) scheme.background else Color.Transparent)) { content() }
    }
}

private const val UNDO_MS = 5_000L

@Composable
private fun QueueButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier.clip(RoundedCornerShape(6.dp)).background(if (active) scheme.primary else scheme.onSurface.copy(alpha = 0.12f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = if (active) scheme.onPrimary else scheme.onSurface, modifier = Modifier.size(20.dp)) }
}
