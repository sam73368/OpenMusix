/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * What the podcast pages are drawn with: covers, the light a cover throws on
 * the page, progress rings, loading shapes, and the remote's focus on TV.
 */

package moe.rukamori.archivetune.ui.screens.podcast

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import kotlinx.coroutines.delay
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.podcast.EpisodeProgress
import moe.rukamori.archivetune.podcast.PodcastTheme
import moe.rukamori.archivetune.podcast.podcastCover
import moe.rukamori.archivetune.ui.screens.HomeShimmerBox
import moe.rukamori.archivetune.ui.tv.LocalTvLayout
import moe.rukamori.archivetune.ui.tv.rememberTvFocusState
import moe.rukamori.archivetune.ui.tv.tvFocusRing

private const val MELTED_PIXELS = 10

internal val PagePadding = 16.dp

/** Text over a cover's colors or a theme's. */
internal val OnTile = Color.White

/** The rail takes the focus when a page closes: ask after it. */
internal const val RETURN_FOCUS_DELAY_MS = 250L

internal val PodcastTheme.tileColor: Color
    get() = Color(0xFF000000L or color.toLong())

/** A repeat of OK while it is held. Left alone, it moves the focus to a button inside of what was held. */
internal val KeyEvent.isHeldOk: Boolean
    get() = nativeKeyEvent.repeatCount > 0 && (key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter)

/** Clickable with the remote's focus ring on TV, before the clip that would cut it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.podcastClickable(
    tv: Boolean,
    corner: Dp,
    onFocus: (() -> Unit)? = null,
    /** Holding OK too on TV. */
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier {
    val focus = rememberTvFocusState()
    val ringed =
        if (tv) {
            tvFocusRing(focus, corner, 2.dp).onFocusChanged {
                focus.focused = it.isFocused
                if (it.isFocused) onFocus?.invoke()
            }.onKeyEvent { it.isHeldOk }
        } else {
            this
        }
    val rounded = ringed.clip(RoundedCornerShape(corner))
    return if (onLongClick == null) rounded.clickable(onClick = onClick) else rounded.combinedClickable(onLongClick = onLongClick, onClick = onClick)
}

/** Takes the focus once, when the page comes back from what was opened here. */
@Composable
internal fun Modifier.returnFocus(
    tv: Boolean,
    returnTo: MutableState<String?>,
    key: String,
): Modifier {
    if (!tv || returnTo.value != key) return this
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(RETURN_FOCUS_DELAY_MS)
        runCatching { requester.requestFocus() }
        returnTo.value = null
    }
    return focusRequester(requester)
}

/** A see-through surface: the page's light stays visible behind it. */
@Composable
internal fun glass(alpha: Float = 0.08f): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)

@Composable
internal fun PodcastArtwork(
    url: String,
    size: Dp,
    corner: Dp,
    modifier: Modifier = Modifier,
) = PodcastCover(url, corner, if (size > 160.dp) 600 else if (size > 72.dp) 400 else 200, modifier.size(size))

/** [modifier] gives the size. */
@Composable
internal fun PodcastCover(
    url: String,
    corner: Dp,
    pixels: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        // Under the cover: seen while it loads, or when there is none.
        Icon(
            painter = painterResource(R.drawable.podcasts),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxSize(0.34f),
        )
        if (url.isNotBlank()) {
            AsyncImage(
                model = remember(url, pixels) { podcastCover(url, pixels) },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * The colors of a cover without its drawing. The picture is read tiny and stretched, which melts
 * it for free: a real blur would be computed again at every frame of a scroll.
 */
@Composable
internal fun MeltedCover(
    url: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val request =
        remember(url) {
            ImageRequest
                .Builder(context)
                .data(podcastCover(url, 100))
                .size(MELTED_PIXELS)
                // Else the cache may answer with the full cover, already read for the page.
                .precision(Precision.EXACT)
                .memoryCacheKey("melted:$url")
                .build()
        }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        filterQuality = FilterQuality.High,
        modifier = modifier,
    )
}

/** Light at the top of a page, from the cover in the spotlight or from a theme's color. */
@Composable
internal fun AmbientBackdrop(
    artwork: String?,
    tint: Color?,
    height: Dp,
    strength: () -> Float,
    modifier: Modifier = Modifier,
) {
    val tv = LocalTvLayout.current
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .graphicsLayer {
                    alpha = strength()
                    compositingStrategy = CompositingStrategy.Offscreen
                    clip = true
                }.drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.72f),
                            0.45f to Color.Black.copy(alpha = 0.42f),
                            1f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                    // The page stops at the TV's safe margin: the light fades before it.
                    if (tv) {
                        drawRect(
                            Brush.horizontalGradient(0.8f to Color.Black, 1f to Color.Transparent),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                },
    ) {
        Crossfade(targetState = artwork to tint, animationSpec = tween(700), label = "podcastBackdrop") { (cover, color) ->
            when {
                color != null -> Box(Modifier.fillMaxSize().background(color))
                !cover.isNullOrBlank() -> MeltedCover(cover, Modifier.fillMaxSize())
                else -> Box(Modifier.fillMaxSize())
            }
        }
    }
}

/** Up to three covers held like cards, the first one in front. */
@Composable
internal fun FannedCovers(
    covers: List<String>,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Box(contentAlignment = Alignment.Center, modifier = modifier.width(size * 1.9f).height(size * 1.16f)) {
        covers.take(3).forEachIndexed { index, cover ->
            val side = if (index == 0) 0f else if (index == 1) -1f else 1f
            val scale = if (index == 0) 1f else 0.82f
            PodcastArtwork(
                url = cover,
                size = size * scale,
                corner = size * 0.14f,
                modifier =
                    Modifier
                        .zIndex(if (index == 0) 1f else 0f)
                        .offset(x = size * 0.44f * side, y = if (index == 0) 0.dp else size * 0.05f)
                        .rotate(9f * side)
                        .shadow(if (index == 0) 12.dp else 4.dp, RoundedCornerShape(size * 0.14f)),
            )
        }
    }
}

/** Play button of an episode, circled by what was already heard. */
@Composable
internal fun PlayRing(
    playing: Boolean,
    size: Dp,
    strong: Boolean,
    fraction: Float? = null,
) {
    val colors = MaterialTheme.colorScheme
    val track = glass(0.12f)
    val fill = colors.primary
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(size)
                .drawBehind {
                    if (fraction == null || fraction <= 0f) return@drawBehind
                    val width = 3.dp.toPx()
                    val area = Size(this.size.width - width, this.size.height - width)
                    val start = Offset(width / 2, width / 2)
                    drawArc(track, 0f, 360f, false, start, area, style = Stroke(width))
                    drawArc(fill, -90f, 360f * fraction, false, start, area, style = Stroke(width, cap = StrokeCap.Round))
                }.padding(if (fraction != null && fraction > 0f) 5.dp else 0.dp)
                .clip(CircleShape)
                .background(if (strong) fill else glass(0.1f)),
    ) {
        Icon(
            painter = painterResource(if (playing) R.drawable.pause else R.drawable.play),
            contentDescription = null,
            tint = if (strong) colors.onPrimary else colors.onSurface,
            modifier = Modifier.size(size * 0.46f),
        )
    }
}

@Composable
internal fun CountBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onPrimary,
        maxLines = 1,
        modifier =
            modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
                .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
internal fun minutesLeft(progress: EpisodeProgress): String {
    val minutes = ((progress.durationMs - progress.positionMs) / 60_000L).toInt().coerceAtLeast(1)
    return pluralStringResource(R.plurals.podcast_minutes_left, minutes, minutes)
}

/** Shapes of the rows to come: the page does not jump when they arrive. */
@Composable
internal fun RowSkeletons(count: Int) {
    Column(Modifier.fillMaxWidth().padding(horizontal = PagePadding), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        repeat(count) { index ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeShimmerBox(Modifier.size(64.dp), RoundedCornerShape(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HomeShimmerBox(Modifier.fillMaxWidth(if (index % 2 == 0) 0.8f else 0.62f).height(16.dp))
                    HomeShimmerBox(Modifier.fillMaxWidth(if (index % 2 == 0) 0.45f else 0.56f).height(12.dp))
                }
            }
        }
    }
}
