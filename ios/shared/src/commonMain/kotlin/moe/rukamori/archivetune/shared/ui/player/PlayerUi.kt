/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.player

import moe.rukamori.archivetune.shared.equalizer.EqualizerStore
import moe.rukamori.archivetune.shared.covers.albumCover
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import kotlinx.coroutines.delay
import kotlin.time.Clock
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import moe.rukamori.archivetune.shared.ui.resizedThumbnail
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import moe.rukamori.archivetune.shared.ui.LocalSwipePlayer
import androidx.compose.ui.platform.LocalDensity
import moe.rukamori.archivetune.shared.player.RepeatMode
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.isSignedIn
import moe.rukamori.archivetune.innertube.likeVideo
import moe.rukamori.archivetune.shared.download.DownloadState
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.soundcloud.isOutsideYouTube
import moe.rukamori.archivetune.shared.radio.isRadioMediaId
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.settings.PlayerBackdrop
import moe.rukamori.archivetune.shared.settings.PlayerDesign
import moe.rukamori.archivetune.shared.settings.backdrop
import moe.rukamori.archivetune.shared.settings.design
import moe.rukamori.archivetune.shared.settings.slider
import moe.rukamori.archivetune.shared.theme.ThemeCatalog
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.canvas.CanvasSource
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.LoopingVideo
import moe.rukamori.archivetune.shared.ui.SongRow
import moe.rukamori.archivetune.shared.ui.Thumbnail
import moe.rukamori.archivetune.shared.ui.formatDuration

@Composable
fun MiniPlayer(
    player: PlayerController,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val queue by player.queue.collectAsState()
    val index by player.currentIndex.collectAsState()
    val isPlaying by player.isPlaying.collectAsState()
    val isBuffering by player.isBuffering.collectAsState()
    val position by player.positionMs.collectAsState()
    val duration by player.durationMs.collectAsState()
    val song = queue.getOrNull(index) ?: return

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).clip(RoundedCornerShape(14.dp)),
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onExpand).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Thumbnail(albumCover(song.album?.id, song.thumbnail), 44.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        song.artists.joinToString { it.name },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isBuffering) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp).padding(2.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                } else {
                    IconButton(onClick = player::togglePlayPause) {
                        Icon(if (isPlaying) AppIcons.Pause else AppIcons.Play, contentDescription = "Lecture/Pause")
                    }
                }
                IconButton(onClick = player::next) { Icon(AppIcons.Next, contentDescription = "Suivant") }
            }
            LinearProgressIndicator(
                progress = { if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
            )
        }
    }
}

@Composable
fun FullPlayer(
    player: PlayerController,
    onCollapse: () -> Unit,
    artworkSeed: Int? = null,
    onOpenEqualizer: () -> Unit = {},
    onOpenCarMode: () -> Unit = {},
) {
    val queue by player.queue.collectAsState()
    val index by player.currentIndex.collectAsState()
    val isPlaying by player.isPlaying.collectAsState()
    val isBuffering by player.isBuffering.collectAsState()
    val position by player.positionMs.collectAsState()
    val duration by player.durationMs.collectAsState()
    val error by player.error.collectAsState()
    val queueTitle by player.queueTitle.collectAsState()
    var showQueue by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var seekPosition by remember { mutableStateOf<Float?>(null) }
    val song = queue.getOrNull(index)
    val library = LocalLibrary.current
    val libraryData by library.data.collectAsState()
    val liked = song != null && libraryData.likedSongs.any { it.id == song.id }
    val scope = rememberCoroutineScope()
    val downloads = LocalDownloads.current
    val appSettings by LocalSettings.current.settings.collectAsState()
    val isRadio = song?.id.isRadioMediaId()
    val isPlex = song?.id.isOutsideYouTube()
    val showLyricsButton = appSettings.showLyricsButton && !isRadio
    val downloadedSongs by downloads.songs.collectAsState()
    val downloadStates by downloads.states.collectAsState()

    val repeatMode by player.repeatMode.collectAsState()
    val smartPicks by player.smartPicks.collectAsState()
    val swipeThreshold = with(LocalDensity.current) { 64.dp.toPx() }
    var swiped by remember { mutableFloatStateOf(0f) }
    val swipeState = rememberDraggableState { swiped += it }
    val swipe =
        Modifier.draggable(
            state = swipeState,
            orientation = Orientation.Horizontal,
            enabled = appSettings.swipePlayer,
            onDragStarted = { swiped = 0f },
            onDragStopped = {
                if (swiped <= -swipeThreshold) player.next()
                if (swiped >= swipeThreshold) player.previous()
            },
        )
    val design = appSettings.design
    val backdrop = if (design == PlayerDesign.CINEMATIC) appSettings.backdrop else PlayerBackdrop.THEME
    val immersive = design == PlayerDesign.IMMERSIVE
    val lightOnDark = design.coversScreen || backdrop != PlayerBackdrop.THEME
    val artwork = albumCover(song?.album?.id, song?.thumbnail)
    var canvas by remember { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(song?.id, immersive, appSettings.canvas) {
        canvas = null
        if (song != null && immersive && appSettings.canvas) canvas = CanvasSource.videoFor(song)?.let { song.id to it }
    }
    val canvasUrl = canvas?.takeIf { it.first == song?.id }?.second
    val themeColors = MaterialTheme.colorScheme
    val artworkColors = remember(artworkSeed) { artworkSeed?.let { ThemeCatalog.colorScheme(ThemeCatalog.ARTWORK, it, dark = true, pureBlack = false) } }
    val baseColors = if (design.usesArtworkColors && (design != PlayerDesign.CINEMATIC || lightOnDark)) artworkColors ?: themeColors else themeColors
    val playerColors =
        if (lightOnDark) {
            baseColors.copy(
                background = Color.Transparent,
                onBackground = Color.White,
                onSurface = Color.White,
                onSurfaceVariant = Color.White.copy(alpha = 0.72f),
                primary = Color.White,
                onPrimary = Color.Black,
                surfaceContainerHigh = Color.White.copy(alpha = 0.12f),
                surfaceContainerHighest = Color.White.copy(alpha = 0.24f),
            )
        } else {
            baseColors
        }

    val page =
        when {
            design == PlayerDesign.LOOPER -> Color(0xFF141414)
            lightOnDark -> Color.Black
            design == PlayerDesign.LITTLE || design == PlayerDesign.EDITORIAL -> baseColors.primaryContainer
            else -> baseColors.background
        }
    val ink =
        when {
            lightOnDark -> Color.White
            design == PlayerDesign.LITTLE || design == PlayerDesign.EDITORIAL -> baseColors.onPrimaryContainer
            else -> baseColors.onBackground
        }
    val songActions: @Composable () -> Unit = {
        if (song != null && !isRadio) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isPlex) {
                    DownloadButton(
                        downloaded = downloadedSongs.any { it.id == song.id },
                        state = downloadStates[song.id],
                        onDownload = { downloads.download(song) },
                        onDelete = { downloads.delete(song.id) },
                    )
                }
                IconButton(
                    onClick = {
                        library.toggleLike(song)
                        if (YouTube.isSignedIn && !isPlex) scope.launch { YouTube.likeVideo(song.id, !liked) }
                    },
                ) {
                    Icon(
                        if (liked) AppIcons.Favorite else AppIcons.FavoriteBorder,
                        contentDescription = if (liked) "Retirer des favoris" else "Ajouter aux favoris",
                        tint = if (liked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }

    Surface(color = page, contentColor = ink, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            if (immersive) ImmersiveBackdrop(artwork, dimmed = showQueue || showLyrics, video = canvasUrl, playing = isPlaying)
            if (design == PlayerDesign.APPLE_MUSIC) PlayerBackdropLayer(PlayerBackdrop.BLUR, artwork, baseColors, darken = if (showQueue || showLyrics) 0.55f else 0.35f)
            if (design == PlayerDesign.EXPANDED) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(baseColors.primaryContainer.copy(alpha = 0.7f), baseColors.background))))
            }
            if (backdrop != PlayerBackdrop.THEME) PlayerBackdropLayer(backdrop, artwork, baseColors)
            if (design == PlayerDesign.LITTLE && duration > 0) {
                Box(Modifier.fillMaxWidth().fillMaxHeight((position.toFloat() / duration).coerceIn(0f, 1f)).background(baseColors.primary.copy(alpha = 0.28f)))
            }
            MaterialTheme(colorScheme = playerColors) {
                if (design != PlayerDesign.IMMERSIVE && design != PlayerDesign.CINEMATIC && !showLyrics && !showQueue) {
                    PlayerDesignPage(
                        design,
                        PlayerFace(
                            player = player,
                            song = song,
                            artwork = artwork,
                            isPlaying = isPlaying,
                            isBuffering = isBuffering,
                            positionMs = (seekPosition ?: position.toFloat()).toLong(),
                            durationMs = duration,
                            repeatMode = repeatMode,
                            liked = liked,
                            error = error,
                            swipe = swipe,
                            onSeek = { seekPosition = it.toFloat() },
                            onSeekFinished = {
                                seekPosition?.let { player.seekTo(it.toLong()) }
                                seekPosition = null
                            },
                            onCollapse = onCollapse,
                            onLyrics = { showLyrics = true }.takeIf { showLyricsButton },
                            onQueue = { showQueue = true },
                            songActions = songActions,
                            extras = { PlayerExtrasRow(player, onOpenEqualizer, onOpenCarMode) },
                        ),
                        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
                    )
                } else {
                Column(
                    modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 20.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onCollapse) { Icon(AppIcons.ExpandMore, contentDescription = "Réduire") }
                        Text(
                            text = queueTitle ?: "Lecture en cours",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (showLyricsButton) {
                            IconButton(
                                onClick = {
                                    showLyrics = !showLyrics
                                    if (showLyrics) showQueue = false
                                },
                            ) {
                                Icon(AppIcons.Lyrics, contentDescription = "Paroles", tint = if (showLyrics) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        IconButton(
                            onClick = {
                                showQueue = !showQueue
                                if (showQueue) showLyrics = false
                            },
                        ) {
                            Icon(AppIcons.Queue, contentDescription = "File d'attente", tint = if (showQueue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        }
                    }

                    if (showLyrics && !isRadio) {
                        Text(
                            song?.title.orEmpty(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        LyricsView(
                            song = song,
                            positionMs = position,
                            isPlaying = isPlaying,
                            onSeek = player::seekTo,
                            modifier = Modifier.weight(1f),
                        )
                    } else if (showQueue) {
                        val listState = rememberLazyListState()
                        LaunchedEffect(Unit) { if (index > 0) listState.scrollToItem(index) }
                        LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                            itemsIndexed(queue, key = { i, item -> "$i-${item.id}" }) { i, item ->
                                CompositionLocalProvider(LocalSwipePlayer provides null) {
                                    Column {
                                        SongRow(song = item, isCurrent = i == index, onClick = { player.playIndex(i) })
                                        if (item.id in smartPicks) {
                                            Text(
                                                "✦ Smart Shuffle",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(start = 76.dp, bottom = 4.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        if (immersive) {
                            Spacer(Modifier.weight(1f).fillMaxWidth().then(swipe))
                        } else {
                            Spacer(Modifier.weight(0.1f))
                            Box(Modifier.fillMaxWidth().aspectRatio(1f).then(swipe), contentAlignment = Alignment.Center) {
                                Thumbnail(artwork, 320.dp, shape = RoundedCornerShape(20.dp))
                            }
                            Spacer(Modifier.weight(0.1f))
                        }
                        Text(
                            song?.title.orEmpty(),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                song?.artists?.joinToString { it.name }.orEmpty(),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            songActions()
                        }
                        if (error != null) {
                            Text(
                                "Lecture impossible : $error",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    val sliderMax = duration.coerceAtLeast(1L).toFloat()
                    PlaybackSlider(
                        look = appSettings.slider,
                        fraction = (seekPosition ?: position.toFloat()) / sliderMax,
                        onChange = { seekPosition = it * sliderMax },
                        onFinished = {
                            seekPosition?.let { player.seekTo(it.toLong()) }
                            seekPosition = null
                        },
                        isPlaying = isPlaying,
                    )
                    Row(Modifier.fillMaxWidth()) {
                        Text(formatDuration((seekPosition ?: position.toFloat()).toLong()), style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.weight(1f))
                        Text(formatDuration(duration), style = MaterialTheme.typography.labelSmall)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = player::shuffleUpcoming, enabled = index < queue.size - 2) {
                            Icon(AppIcons.Shuffle, contentDescription = "Mélanger la suite")
                        }
                        IconButton(onClick = player::previous, modifier = Modifier.size(56.dp)) {
                            Icon(AppIcons.Previous, contentDescription = "Précédent", modifier = Modifier.size(36.dp))
                        }
                        FilledIconButton(onClick = player::togglePlayPause, modifier = Modifier.size(76.dp), shape = CircleShape) {
                            if (isBuffering) {
                                CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp, color = MaterialTheme.colorScheme.onPrimary)
                            } else {
                                Icon(if (isPlaying) AppIcons.Pause else AppIcons.Play, contentDescription = "Lecture/Pause", modifier = Modifier.size(40.dp))
                            }
                        }
                        IconButton(onClick = player::next, modifier = Modifier.size(56.dp)) {
                            Icon(AppIcons.Next, contentDescription = "Suivant", modifier = Modifier.size(36.dp))
                        }
                        IconButton(onClick = player::cycleRepeatMode) {
                            Icon(
                                if (repeatMode == RepeatMode.ONE) AppIcons.RepeatOne else AppIcons.Repeat,
                                contentDescription =
                                    when (repeatMode) {
                                        RepeatMode.OFF -> "Répétition désactivée"
                                        RepeatMode.ALL -> "Répéter la file"
                                        RepeatMode.ONE -> "Répéter la chanson"
                                    },
                                tint = if (repeatMode == RepeatMode.OFF) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    PlayerExtrasRow(player, onOpenEqualizer, onOpenCarMode)
                    Spacer(Modifier.height(8.dp))
                }
                }
            }
        }
    }
}

@Composable
private fun ImmersiveBackdrop(
    thumbnail: String?,
    dimmed: Boolean,
    video: String?,
    playing: Boolean,
) {
    val dim by animateFloatAsState(if (dimmed) 0.65f else 0f)
    Crossfade(targetState = thumbnail?.resizedThumbnail(1080), modifier = Modifier.fillMaxSize()) { url ->
        Box(Modifier.fillMaxSize()) {
            if (url != null) {
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.6f,
                    modifier = Modifier.fillMaxSize().blur(48.dp),
                )
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(0.9f).align(Alignment.TopCenter),
                )
            }
        }
    }
    if (video != null) LoopingVideo.content?.invoke(video, playing, Modifier.fillMaxSize())
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.45f),
                0.14f to Color.Transparent,
                0.38f to Color.Transparent,
                0.62f to Color.Black.copy(alpha = 0.82f),
                1f to Color.Black,
            ),
        ),
    )
    if (dim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
}

@Composable
fun DownloadButton(
    downloaded: Boolean,
    state: DownloadState?,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
) {
    when {
        downloaded ->
            IconButton(onClick = onDelete) {
                Icon(AppIcons.DownloadDone, contentDescription = "Supprimer le téléchargement", tint = MaterialTheme.colorScheme.primary)
            }
        state is DownloadState.Running ->
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (state.fraction > 0.0) {
                    CircularProgressIndicator(progress = { state.fraction.toFloat() }, modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                } else {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
        state is DownloadState.Queued ->
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        else ->
            IconButton(onClick = onDownload) {
                Icon(
                    AppIcons.Download,
                    contentDescription = "Télécharger",
                    tint = if (state is DownloadState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
    }
}

@Composable
private fun PlayerExtrasRow(
    player: PlayerController,
    onOpenEqualizer: () -> Unit,
    onOpenCarMode: () -> Unit,
) {
    val equalizer by EqualizerStore.shared.settings.collectAsState()
    val sleepEndsAt by player.sleepEndsAtMs.collectAsState()
    val sleepAtSongEnd by player.sleepAtSongEnd.collectAsState()
    val speed by player.speed.collectAsState()
    var now by remember { mutableStateOf(Clock.System.now().toEpochMilliseconds()) }
    var sleepMenu by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    LaunchedEffect(sleepEndsAt) {
        while (sleepEndsAt != null) {
            now = Clock.System.now().toEpochMilliseconds()
            delay(15_000)
        }
    }
    val sleepLabel =
        when {
            sleepAtSongEnd -> "Fin de la chanson"
            sleepEndsAt != null -> "${(((sleepEndsAt ?: now) - now) / 60_000 + 1).coerceAtLeast(1)} min"
            else -> "Minuterie"
        }
    val active = sleepAtSongEnd || sleepEndsAt != null
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            TextButton(onClick = { sleepMenu = true }) {
                Icon(AppIcons.Timer, contentDescription = null, modifier = Modifier.size(18.dp), tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text(sleepLabel, color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = sleepMenu, onDismissRequest = { sleepMenu = false }) {
                listOf(15, 30, 45, 60, 90).forEach { minutes ->
                    DropdownMenuItem(text = { Text("$minutes minutes") }, onClick = {
                        player.setSleepTimer(minutes)
                        sleepMenu = false
                    })
                }
                DropdownMenuItem(text = { Text("À la fin de la chanson") }, onClick = {
                    player.sleepAtEndOfSong()
                    sleepMenu = false
                })
                if (active) {
                    DropdownMenuItem(text = { Text("Arrêter la minuterie") }, onClick = {
                        player.cancelSleepTimer()
                        sleepMenu = false
                    })
                }
            }
        }
        TextButton(onClick = onOpenCarMode) {
            Text("Voiture", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onOpenEqualizer) {
            Text(
                "Égaliseur",
                color = if (equalizer.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            TextButton(onClick = { speedMenu = true }) {
                Text(
                    "Vitesse ${formatSpeed(speed)}",
                    color = if (speed != 1f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { rate ->
                    DropdownMenuItem(text = { Text(formatSpeed(rate)) }, onClick = {
                        player.setSpeed(rate)
                        speedMenu = false
                    })
                }
            }
        }
    }
}

internal fun formatSpeed(rate: Float): String {
    val hundredths = (rate * 100).toInt()
    val whole = hundredths / 100
    val frac = hundredths % 100
    val text =
        when {
            frac == 0 -> "$whole"
            frac % 10 == 0 -> "$whole,${frac / 10}"
            else -> "$whole,$frac"
        }
    return "${text}×"
}
