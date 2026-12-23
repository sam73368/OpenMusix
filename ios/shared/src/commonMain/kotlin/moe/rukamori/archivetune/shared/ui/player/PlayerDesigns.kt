/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.player.RepeatMode
import moe.rukamori.archivetune.shared.settings.PlayerDesign
import moe.rukamori.archivetune.shared.settings.SliderLook
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.formatDuration
import moe.rukamori.archivetune.shared.ui.resizedThumbnail

internal class PlayerFace(
    val player: PlayerController,
    val song: SongItem?,
    val artwork: String?,
    val isPlaying: Boolean,
    val isBuffering: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val repeatMode: RepeatMode,
    val liked: Boolean,
    val error: String?,
    val swipe: Modifier,
    val onSeek: (Long) -> Unit,
    val onSeekFinished: () -> Unit,
    val onCollapse: () -> Unit,
    val onLyrics: (() -> Unit)?,
    val onQueue: () -> Unit,
    val songActions: @Composable () -> Unit,
    val extras: @Composable () -> Unit,
    val onKaraoke: (() -> Unit)? = null,
) {
    val title: String
        get() = song?.title.orEmpty()

    val artists: String
        get() = song?.artists?.joinToString { it.name }.orEmpty()

    val fraction: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    fun seekFraction(value: Float) = onSeek((value * durationMs.coerceAtLeast(0L)).toLong())
}

@Composable
internal fun PlayerDesignPage(
    design: PlayerDesign,
    face: PlayerFace,
    modifier: Modifier,
) {
    when (design) {
        PlayerDesign.APPLE_MUSIC -> AppleMusicPage(face, modifier)
        PlayerDesign.EXPANDED -> ExpandedPage(face, modifier)
        PlayerDesign.EDITORIAL -> EditorialPage(face, modifier)
        PlayerDesign.LOOPER -> LooperPage(face, modifier)
        PlayerDesign.LITTLE -> LittlePage(face, modifier)
        PlayerDesign.IMMERSIVE, PlayerDesign.CINEMATIC -> Unit
    }
}

@Composable
private fun Artwork(
    face: PlayerFace,
    shape: Shape,
    modifier: Modifier,
) {
    Box(modifier.then(face.swipe).aspectRatio(1f).clip(shape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))) {
        AsyncImage(
            model = face.artwork?.resizedThumbnail(1080),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun ColumnScope.ArtworkArea(content: @Composable (Dp) -> Unit) {
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        content(minOf(maxWidth, maxHeight))
    }
}

@Composable
private fun ErrorLine(face: PlayerFace) {
    if (face.error != null) {
        Text("Lecture impossible : ${face.error}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 2)
    }
}

@Composable
private fun PillButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    container: Color,
    tint: Color,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    iconSize: Dp = 22.dp,
) {
    Box(modifier.clip(shape).background(container).clickable(onClickLabel = description, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun PlayPauseIcon(
    face: PlayerFace,
    tint: Color,
    size: Dp,
) {
    if (face.isBuffering) {
        CircularProgressIndicator(Modifier.size(size), color = tint, strokeWidth = 3.dp)
    } else {
        Icon(if (face.isPlaying) AppIcons.Pause else AppIcons.Play, contentDescription = "Lecture/Pause", tint = tint, modifier = Modifier.size(size))
    }
}

@Composable
private fun Times(
    face: PlayerFace,
    color: Color,
) {
    Row(Modifier.fillMaxWidth()) {
        Text(formatDuration(face.positionMs), style = MaterialTheme.typography.labelMedium, color = color)
        Spacer(Modifier.weight(1f))
        Text(formatDuration(face.durationMs), style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
private fun AppleMusicPage(
    face: PlayerFace,
    modifier: Modifier,
) {
    val scale by animateFloatAsState(if (face.isPlaying) 1f else 0.8f)
    Column(modifier.padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.padding(vertical = 10.dp).size(width = 80.dp, height = 24.dp).clickable(onClickLabel = "Réduire", onClick = face.onCollapse),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(width = 40.dp, height = 5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.4f)))
        }
        ArtworkArea { side -> Artwork(face, RoundedCornerShape(12.dp), Modifier.size(side).scale(scale)) }
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(face.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(face.artists, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.64f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            face.songActions()
        }
        ErrorLine(face)
        Spacer(Modifier.height(12.dp))
        PlaybackSlider(SliderLook.THICK, face.fraction, face::seekFraction, face.onSeekFinished, face.isPlaying, color = Color.White.copy(alpha = 0.85f))
        Times(face, Color.White.copy(alpha = 0.6f))
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            IconButton(onClick = face.player::previous, modifier = Modifier.size(64.dp)) {
                Icon(AppIcons.Previous, contentDescription = "Précédent", tint = Color.White, modifier = Modifier.size(48.dp))
            }
            Box(Modifier.size(92.dp).clip(CircleShape).clickable(onClick = face.player::togglePlayPause), contentAlignment = Alignment.Center) {
                PlayPauseIcon(face, Color.White, 72.dp)
            }
            IconButton(onClick = face.player::next, modifier = Modifier.size(64.dp)) {
                Icon(AppIcons.Next, contentDescription = "Suivant", tint = Color.White, modifier = Modifier.size(48.dp))
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            face.onLyrics?.let { IconButton(onClick = it) { Icon(AppIcons.Lyrics, contentDescription = "Paroles", tint = Color.White.copy(alpha = 0.85f)) } }
            ShuffleRepeat(face, Color.White)
            IconButton(onClick = face.onQueue) { Icon(AppIcons.Queue, contentDescription = "File d'attente", tint = Color.White.copy(alpha = 0.85f)) }
        }
        face.extras()
    }
}

@Composable
private fun ShuffleRepeat(
    face: PlayerFace,
    color: Color,
) {
    IconButton(onClick = face.player::shuffleUpcoming) { Icon(AppIcons.Shuffle, contentDescription = "Mélanger la suite", tint = color.copy(alpha = 0.85f)) }
    IconButton(onClick = face.player::cycleRepeatMode) {
        Icon(
            if (face.repeatMode == RepeatMode.ONE) AppIcons.RepeatOne else AppIcons.Repeat,
            contentDescription = "Répétition",
            tint = color.copy(alpha = if (face.repeatMode == RepeatMode.OFF) 0.4f else 1f),
        )
    }
}

@Composable
private fun ExpandedPage(
    face: PlayerFace,
    modifier: Modifier,
) {
    val color = MaterialTheme.colorScheme.onBackground
    val soft = color.copy(alpha = 0.08f)
    val playCorner by animateDpAsState(if (face.isPlaying) 26.dp else 40.dp)
    Column(modifier.padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton(AppIcons.ExpandMore, "Réduire", face.onCollapse, soft, color, Modifier.size(44.dp))
            Spacer(Modifier.weight(1f))
            face.onLyrics?.let {
                PillButton(AppIcons.Lyrics, "Paroles", it, soft, color, Modifier.size(width = 56.dp, height = 44.dp))
                Spacer(Modifier.width(6.dp))
            }
            PillButton(AppIcons.Queue, "File d'attente", face.onQueue, soft, color, Modifier.size(width = 56.dp, height = 44.dp))
        }
        Spacer(Modifier.height(18.dp))
        ArtworkArea { side -> Artwork(face, RoundedCornerShape(28.dp), Modifier.size(side)) }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(face.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(face.artists, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = color.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                face.song?.album?.let { Text(it.name, style = MaterialTheme.typography.bodyMedium, color = color.copy(alpha = 0.55f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            face.songActions()
        }
        ErrorLine(face)
        Spacer(Modifier.height(14.dp))
        PlaybackSlider(SliderLook.WAVY, face.fraction, face::seekFraction, face.onSeekFinished, face.isPlaying, color = color)
        Times(face, color.copy(alpha = 0.78f))
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp).height(80.dp), Arrangement.spacedBy(8.dp)) {
            PillButton(AppIcons.Previous, "Précédent", face.player::previous, soft, color, Modifier.weight(1f).fillMaxHeight(), RoundedCornerShape(40.dp), 32.dp)
            Box(
                Modifier.weight(1.4f).fillMaxHeight().clip(RoundedCornerShape(playCorner)).background(color).clickable(onClick = face.player::togglePlayPause),
                contentAlignment = Alignment.Center,
            ) { PlayPauseIcon(face, MaterialTheme.colorScheme.background, 38.dp) }
            PillButton(AppIcons.Next, "Suivant", face.player::next, soft, color, Modifier.weight(1f).fillMaxHeight(), RoundedCornerShape(40.dp), 32.dp)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.Center) { ShuffleRepeat(face, color) }
        face.extras()
    }
}

@Composable
private fun EditorialPage(
    face: PlayerFace,
    modifier: Modifier,
) {
    val field = MaterialTheme.colorScheme.primaryContainer
    val accent = MaterialTheme.colorScheme.onPrimaryContainer
    val titleStyle =
        when {
            face.title.length <= 12 -> MaterialTheme.typography.displayLarge
            face.title.length <= 24 -> MaterialTheme.typography.displayMedium
            else -> MaterialTheme.typography.displaySmall
        }
    Column(modifier.padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton(AppIcons.ExpandMore, "Réduire", face.onCollapse, accent, field, Modifier.size(44.dp))
            Spacer(Modifier.weight(1f))
            face.onLyrics?.let {
                PillButton(AppIcons.Lyrics, "Paroles", it, accent, field, Modifier.size(44.dp))
                Spacer(Modifier.width(8.dp))
            }
            PillButton(AppIcons.Queue, "File d'attente", face.onQueue, accent, field, Modifier.size(44.dp))
        }
        Spacer(Modifier.height(16.dp))
        ArtworkArea { side ->
            Artwork(face, RoundedCornerShape(topStartPercent = 50, topEndPercent = 50, bottomEndPercent = 50, bottomStartPercent = 8), Modifier.size(side * 0.94f))
        }
        Spacer(Modifier.height(12.dp))
        Text(
            face.title,
            style = titleStyle.copy(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold),
            color = accent,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                face.artists,
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 2.sp),
                color = accent.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            face.songActions()
        }
        ErrorLine(face)
        Row(Modifier.fillMaxWidth().height(76.dp), Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(CircleShape).background(accent).clickable(onClickLabel = "Lecture/Pause", onClick = face.player::togglePlayPause),
                contentAlignment = Alignment.Center,
            ) {
                if (face.isBuffering) {
                    CircularProgressIndicator(Modifier.size(32.dp), color = field, strokeWidth = 3.dp)
                } else {
                    Text(if (face.isPlaying) "PAUSE" else "LECTURE", style = MaterialTheme.typography.headlineSmall.copy(letterSpacing = 3.sp), color = field)
                }
            }
            PillButton(AppIcons.Next, "Suivant", face.player::next, accent, field, Modifier.size(76.dp), iconSize = 34.dp)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            PillButton(AppIcons.Previous, "Précédent", face.player::previous, accent, field, Modifier.size(76.dp), iconSize = 34.dp)
            Column(Modifier.weight(1f)) {
                PlaybackSlider(SliderLook.WAVY, face.fraction, face::seekFraction, face.onSeekFinished, face.isPlaying, color = accent)
                Times(face, accent.copy(alpha = 0.8f))
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.Center) { ShuffleRepeat(face, accent) }
        face.extras()
    }
}

@Composable
private fun LooperPage(
    face: PlayerFace,
    modifier: Modifier,
) {
    val accent = MaterialTheme.colorScheme.tertiary
    val faint = Color.White.copy(alpha = 0.04f)
    Column(modifier.padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = face.onCollapse) { Icon(AppIcons.Close, contentDescription = "Réduire", tint = Color.White) }
            Spacer(Modifier.weight(1f))
            face.songActions()
        }
        Spacer(Modifier.height(12.dp))
        ArtworkArea { side ->
            Artwork(face, RoundedCornerShape(12.dp), Modifier.size(side).border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp)))
        }
        Spacer(Modifier.height(20.dp))
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(face.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(face.artists, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            ErrorLine(face)
        }
        Spacer(Modifier.height(16.dp))
        Column(Modifier.padding(horizontal = 12.dp)) {
            PlaybackSlider(SliderLook.WAVY, face.fraction, face::seekFraction, face.onSeekFinished, face.isPlaying, color = accent)
            Times(face, Color.White.copy(alpha = 0.5f))
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(80.dp), Arrangement.spacedBy(6.dp)) {
            PillButton(AppIcons.Previous, "Précédent", face.player::previous, faint, Color.White, Modifier.weight(1f).fillMaxHeight(), RoundedCornerShape(40.dp, 12.dp, 12.dp, 40.dp), 28.dp)
            Box(
                Modifier
                    .width(96.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (face.isPlaying) faint else accent)
                    .clickable(onClick = face.player::togglePlayPause),
                contentAlignment = Alignment.Center,
            ) { PlayPauseIcon(face, if (face.isPlaying) Color.White else Color.Black, 28.dp) }
            PillButton(AppIcons.Next, "Suivant", face.player::next, faint, Color.White, Modifier.weight(1f).fillMaxHeight(), RoundedCornerShape(12.dp, 40.dp, 40.dp, 12.dp), 28.dp)
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(Modifier.clip(RoundedCornerShape(32.dp)).background(faint)) { ShuffleRepeat(face, Color.White) }
            Row(Modifier.clip(RoundedCornerShape(32.dp)).background(faint).padding(6.dp), Arrangement.spacedBy(4.dp)) {
                LabelPill("À suivre", face.onQueue)
                face.onLyrics?.let { LabelPill("Paroles", it) }
            }
        }
        face.extras()
    }
}

@Composable
private fun LabelPill(
    label: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier.height(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.06f)).clickable(onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = Color.White) }
}

@Composable
private fun LittlePage(
    face: PlayerFace,
    modifier: Modifier,
) {
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    Column(modifier.then(face.swipe).padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = face.onCollapse) { Icon(AppIcons.ExpandMore, contentDescription = "Réduire", tint = color) }
            Spacer(Modifier.weight(1f))
            face.songActions()
            face.onLyrics?.let { IconButton(onClick = it) { Icon(AppIcons.Lyrics, contentDescription = "Paroles", tint = color) } }
            IconButton(onClick = face.onQueue) { Icon(AppIcons.Queue, contentDescription = "File d'attente", tint = color) }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().clickable(onClickLabel = "Lecture/Pause", onClick = face.player::togglePlayPause),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(face.title, fontSize = 56.sp, lineHeight = 60.sp, fontWeight = FontWeight.Black, color = color.copy(alpha = 0.95f), maxLines = 4, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Text(face.artists, style = MaterialTheme.typography.headlineSmall, color = color.copy(alpha = 0.6f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            ErrorLine(face)
        }
        Text(
            "${formatDuration(face.positionMs)}/${formatDuration(face.durationMs)}",
            fontSize = 40.sp,
            fontWeight = FontWeight.Black,
            color = color.copy(alpha = 0.85f),
            maxLines = 1,
        )
        PlaybackSlider(SliderLook.SIMPLE, face.fraction, face::seekFraction, face.onSeekFinished, face.isPlaying, color = color)
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            IconButton(onClick = face.player::previous) { Icon(AppIcons.Previous, contentDescription = "Précédent", tint = color, modifier = Modifier.size(32.dp)) }
            IconButton(onClick = face.player::togglePlayPause, modifier = Modifier.size(56.dp)) { PlayPauseIcon(face, color, 40.dp) }
            IconButton(onClick = face.player::next) { Icon(AppIcons.Next, contentDescription = "Suivant", tint = color, modifier = Modifier.size(32.dp)) }
        }
        face.extras()
    }
}
