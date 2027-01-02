/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import moe.rukamori.archivetune.shared.covers.itemCover
import moe.rukamori.archivetune.shared.covers.albumCover
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.EpisodeItem
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.PodcastItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.views.rememberViewCountText

private val THUMBNAIL_SIZE_REGEX = Regex("=w\\d+-h\\d+")

/** Asks Google's image CDN for a bigger thumbnail than the tiny list-row one. */
fun String?.resizedThumbnail(size: Int): String? {
    if (this == null) return null
    return if (THUMBNAIL_SIZE_REGEX.containsMatchIn(this)) replace(THUMBNAIL_SIZE_REGEX, "=w$size-h$size") else this
}

@Composable
fun Thumbnail(
    url: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
) {
    Box(
        modifier =
            modifier
                .size(size)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        if (url != null) {
            AsyncImage(
                model = url.resizedThumbnail((size.value * 3).toInt().coerceAtMost(1080)),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )
        }
    }
}

fun YTItem.subtitleText(): String =
    when (this) {
        is SongItem -> listOfNotNull(artists.joinToString { it.name }.takeIf { it.isNotBlank() }, album?.name).joinToString(" • ")
        is AlbumItem -> listOfNotNull(artists.orEmpty().joinToString { it.name }.takeIf { it.isNotBlank() }, year?.toString()).joinToString(" • ")
        is PlaylistItem -> listOfNotNull(author?.name, songCountText).joinToString(" • ")
        is ArtistItem -> "Artiste"
        is PodcastItem -> author?.name.orEmpty()
        is EpisodeItem -> listOfNotNull(podcast?.name, dateText, durationText).joinToString(" • ")
        else -> ""
    }

fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    val mm = if (hours > 0) minutes.toString().padStart(2, '0') else minutes.toString()
    val ss = seconds.toString().padStart(2, '0')
    return if (hours > 0) "$hours:$mm:$ss" else "$mm:$ss"
}

@Composable
fun PlayingBars(
    animate: Boolean,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
) {
    val levels =
        if (animate) {
            val transition = rememberInfiniteTransition()
            listOf(420, 560, 490).map { duration ->
                transition.animateFloat(0.25f, 1f, infiniteRepeatable(tween(duration, easing = LinearEasing), RepeatMode.Reverse))
            }
        } else {
            emptyList()
        }
    Canvas(modifier.size(width = 18.dp, height = 18.dp)) {
        val width = 4.dp.toPx()
        val gap = (size.width - width * 3) / 2
        repeat(3) { bar ->
            val height = size.height * (levels.getOrNull(bar)?.value ?: 0.25f)
            drawRoundRect(color, Offset(bar * (width + gap), size.height - height), Size(width, height), CornerRadius(width / 2))
        }
    }
}

/** What the small marks next to a song's artist tell. */
class SongMarks(
    val liked: Set<String> = emptySet(),
    val downloaded: Set<String> = emptySet(),
)

val LocalSongMarks = compositionLocalOf { SongMarks() }

@Composable
fun ExplicitBadge(modifier: Modifier = Modifier) {
    Icon(AppIcons.Explicit, contentDescription = "Explicite", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.size(18.dp).padding(end = 2.dp))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    song: SongItem,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int? = null,
    showThumbnail: Boolean = true,
    onMore: (() -> Unit)? = null,
    note: String? = null,
    trailing: (@Composable (tint: Color) -> Unit)? = null,
) = SwipeToQueue(song) {
    val scheme = MaterialTheme.colorScheme
    val menu = LocalSongMenu.current
    val views = rememberViewCountText(song)
    val openMenu = onMore ?: menu?.let { { it(song) } }
    val selection = LocalSongSelection.current
    val selecting = selection?.active == true
    val selected = selecting && selection != null && song in selection
    val rowClick =
        if (selecting) Modifier.clickable { selection?.toggle(song) } else if (openMenu == null) Modifier.clickable(onClick = onClick) else Modifier.combinedClickable(onLongClickLabel = "Plus", onLongClick = openMenu, onClick = onClick)
    val main = if (isCurrent) scheme.onPrimaryContainer else scheme.onSurface
    val second = if (isCurrent) scheme.onPrimaryContainer.copy(alpha = 0.8f) else scheme.onSurfaceVariant
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .clip(RoundedCornerShape(12.dp))
                .then(if (isCurrent) Modifier.background(scheme.primaryContainer) else Modifier)
                .then(rowClick)
                .heightIn(min = 72.dp)
                .padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Checkbox(checked = selected, onCheckedChange = { selection?.toggle(song) })
        }
        if (index != null) {
            Box(Modifier.width(56.dp), contentAlignment = Alignment.Center) {
                if (isCurrent) {
                    PlayingBars(LocalSongPlaying.current, color = main)
                } else {
                    Text(index.toString(), style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
                }
            }
            Spacer(Modifier.width(12.dp))
        }
        if (showThumbnail) {
            Box(contentAlignment = Alignment.Center) {
                Thumbnail(albumCover(song.album?.id, song.thumbnail), 56.dp, shape = RoundedCornerShape(10.dp))
                if (isCurrent && index == null) {
                    Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                        PlayingBars(LocalSongPlaying.current)
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp,
                color = main,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val marks = LocalSongMarks.current
                if (song.id in marks.liked) Icon(AppIcons.Favorite, contentDescription = "Aimé", tint = scheme.primary, modifier = Modifier.padding(end = 4.dp).size(14.dp))
                if (song.id in marks.downloaded) Icon(AppIcons.DownloadDone, contentDescription = "Téléchargé", tint = second, modifier = Modifier.padding(end = 4.dp).size(14.dp))
                if (song.explicit) ExplicitBadge()
                Text(
                    text = listOfNotNull(song.artists.joinToString { it.name }.takeIf { it.isNotBlank() }, views).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = second,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (note != null) {
            Text(note, style = MaterialTheme.typography.bodySmall, color = second, maxLines = 1, modifier = Modifier.padding(start = 10.dp))
        }
        if (openMenu != null) {
            IconButton(onClick = openMenu) { Icon(AppIcons.More, contentDescription = "Plus", tint = main, modifier = Modifier.size(22.dp)) }
        } else {
            Spacer(Modifier.width(12.dp))
        }
        trailing?.invoke(main)
    }
}

/** Square card used in horizontal carousels (albums, playlists, artists, songs). */
@Composable
fun ItemCard(
    item: YTItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 128.dp,
    onPlay: (() -> Unit)? = null,
) {
    val isArtist = item is ArtistItem
    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(12.dp))
                .itemClickable(item, onClick)
                .padding(12.dp)
                .width(size),
        horizontalAlignment = if (isArtist) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Box {
            Thumbnail(
                url = itemCover(item),
                size = size,
                shape = if (isArtist) CircleShape else RoundedCornerShape(8.dp),
            )
            if (onPlay != null) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .clickable(onClick = onPlay),
                    contentAlignment = Alignment.Center,
                ) { Icon(AppIcons.Play, contentDescription = "Lecture", tint = Color.White) }
            }
        }
        Spacer(Modifier.size(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val subtitle = item.subtitleText()
        if (subtitle.isNotBlank() && !isArtist) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.explicit) ExplicitBadge()
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onClick != null) Icon(AppIcons.Forward, contentDescription = "Tout voir", tint = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
fun ErrorBox(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Impossible de charger : $message", color = MaterialTheme.colorScheme.error)
        Button(onClick = onRetry) { Text("Réessayer") }
    }
}

@Composable
fun ScreenHeader(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(AppIcons.Back, contentDescription = "Retour") }
            Spacer(Modifier.width(4.dp))
        } else {
            Spacer(Modifier.width(16.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        actions()
    }
}

val OpenMusixCyan = Color(0xFF4FE3FF)
val OpenMusixPink = Color(0xFFFF5FB4)
val OpenMusixNavy = Color(0xFF0B1428)

/** Id of the song currently loaded in the player, observed as Compose state. */
@Composable
fun PlayerController.currentSongIdState(): String? {
    val queue by queue.collectAsState()
    val index by currentIndex.collectAsState()
    return queue.getOrNull(index)?.id
}
