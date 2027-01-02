/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.shared.covers.albumCover
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.settings.LocalSettings

object Bars {
    val NavHeight = 78.dp
    val NavBottom = 6.dp
    val MiniHeight = 70.dp
    val MiniGap = 4.dp
    val CompactHeight = 64.dp
    val SearchHeight = 48.dp
    val SearchGap = 10.dp
}

@Stable
class BarsState {
    var compact by mutableStateOf(false)
    private var travelled = 0f

    fun reset() {
        compact = false
        travelled = 0f
    }

    val connection =
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                val delta = available.y
                if (delta != 0f) {
                    travelled = if (delta * travelled < 0f) delta else travelled + delta
                    if (travelled < -SCROLL_TRAVEL) compact = true
                    if (travelled > SCROLL_TRAVEL) compact = false
                }
                return Offset.Zero
            }
        }

    private companion object {
        const val SCROLL_TRAVEL = 40f
    }
}

val LocalBarsHeight = compositionLocalOf { 0.dp }

val LocalBarsCompact = compositionLocalOf { false }

private data class NavItem(
    val tab: Tab,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val NavLabelMaxSize = 10.5.sp

private val navItems =
    listOf(
        NavItem(Tab.HOME, "Accueil", AppIcons.Home, AppIcons.HomeFilled),
        NavItem(Tab.SEARCH, "Rechercher", AppIcons.Search, AppIcons.SearchFilled),
        NavItem(Tab.LIBRARY, "Bibliothèque", AppIcons.Library, AppIcons.LibraryFilled),
        NavItem(Tab.PODCASTS, "Balados", AppIcons.Podcasts, AppIcons.PodcastsFilled),
        NavItem(Tab.RADIO, "Radio", AppIcons.Radio, AppIcons.RadioFilled),
    )

@Composable
fun BarsFade(
    height: Dp,
    modifier: Modifier = Modifier,
) {
    val color = MaterialTheme.colorScheme.background
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .background(Brush.verticalGradient(0f to color.copy(alpha = 0f), 0.35f to color.copy(alpha = 0.7f), 1f to color.copy(alpha = 0.9f))),
    )
}

@Composable
fun FloatingNavBar(
    navigator: Navigator,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    val color = if (scheme.background == Color.Black) Color.Black else scheme.surfaceContainer
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val width = (maxWidth - 24.dp).coerceAtMost(600.dp)
        val labels = !LocalSettings.current.settings.collectAsState().value.hideNavLabels
        val labelSize = navLabelSize((width - 12.dp) / navItems.size)
        Row(
            modifier =
                Modifier
                    .width(width)
                    .height(Bars.NavHeight)
                    .shadow(8.dp, shape)
                    .clip(shape)
                    .background(color)
                    .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navItems.forEach { item ->
                NavBarItem(item, labelSize.takeIf { labels }, selected = navigator.tab.value == item.tab) { navigator.selectTab(item.tab) }
            }
        }
    }
}

/** One text size for all tabs, small enough for "Bibliothèque" to stay inside its own (same as Android). */
@Composable
private fun navLabelSize(tabWidth: Dp): TextUnit {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = MaterialTheme.typography.labelMedium.copy(fontSize = NavLabelMaxSize, letterSpacing = 0.sp)
    val widest =
        remember(style, measurer, density) {
            navItems.maxOf { measurer.measure(it.label, style, softWrap = false, maxLines = 1).size.width }
        }
    if (widest <= 0) return NavLabelMaxSize
    val room = with(density) { (tabWidth - 4.dp).toPx() }
    return NavLabelMaxSize * (room / widest).coerceIn(0.5f, 1f)
}

@Composable
private fun RowScope.NavBarItem(
    item: NavItem,
    labelSize: TextUnit?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (selected) scheme.primary else scheme.onSurfaceVariant
    val pill by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow))
    Column(
        modifier =
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(width = 60.dp, height = 38.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        alpha = pill.coerceIn(0f, 1f)
                        scaleX = 0.6f + 0.4f * pill
                        scaleY = 0.8f + 0.2f * pill
                    }.clip(CircleShape)
                    .background(scheme.primary.copy(alpha = 0.3f)),
            )
            Icon(if (selected) item.selectedIcon else item.icon, contentDescription = item.label.takeIf { labelSize == null }, tint = tint, modifier = Modifier.size(24.dp))
        }
        if (labelSize == null) return@Column
        Spacer(Modifier.height(2.dp))
        Text(
            item.label,
            style = MaterialTheme.typography.labelMedium,
            fontSize = labelSize,
            letterSpacing = 0.sp,
            color = tint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
        )
    }
}

@Composable
fun MiniPlayer(
    player: PlayerController,
    compact: Boolean,
    swipeEnabled: Boolean,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val queue by player.queue.collectAsState()
    val index by player.currentIndex.collectAsState()
    val isPlaying by player.isPlaying.collectAsState()
    val isBuffering by player.isBuffering.collectAsState()
    val error by player.error.collectAsState()
    val song = queue.getOrNull(index) ?: return
    val scheme = MaterialTheme.colorScheme
    val threshold = with(LocalDensity.current) { 56.dp.toPx() }
    var swiped by remember { mutableFloatStateOf(0f) }
    val swipe = rememberDraggableState { swiped += it }
    val height by animateDpAsState(if (compact) Bars.CompactHeight else Bars.MiniHeight)
    val shape = RoundedCornerShape(32.dp)
    Row(
        modifier =
            modifier
                .height(height)
                .shadow(6.dp, shape)
                .clip(shape)
                .background(scheme.surfaceContainerHigh)
                .draggable(
                    state = swipe,
                    orientation = Orientation.Horizontal,
                    enabled = swipeEnabled,
                    onDragStarted = { swiped = 0f },
                    onDragStopped = {
                        if (swiped <= -threshold) player.next()
                        if (swiped >= threshold) player.previous()
                    },
                ).clickable(onClick = onExpand)
                .padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(
            albumCover(song.album?.id, song.thumbnail),
            48.dp,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.border(1.dp, scheme.outline.copy(alpha = 0.2f), RoundedCornerShape(10.dp)),
        )
        Spacer(Modifier.width(12.dp))
        AnimatedContent(
            targetState = song,
            transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(250)) },
            contentKey = { it.id },
            modifier = Modifier.weight(1f),
        ) { shown ->
            Column {
                Text(shown.title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface, maxLines = 1, modifier = Modifier.basicMarquee())
                Text(
                    if (error != null && shown.id == song.id) "Lecture impossible" else shown.artists.joinToString { it.name },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (error != null && shown.id == song.id) scheme.error else scheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(),
                )
            }
        }
        if (!compact) TransportButton(AppIcons.PreviousLarge, "Précédent", 31.dp, onClick = player::previous)
        if (isBuffering) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = scheme.onSurface)
            }
        } else {
            TransportButton(
                if (isPlaying) AppIcons.PauseLarge else AppIcons.PlayLarge,
                "Lecture/Pause",
                if (compact) 32.dp else 38.dp,
                onClick = player::togglePlayPause,
            )
        }
        if (!compact) TransportButton(AppIcons.NextLarge, "Suivant", 31.dp, onClick = player::next)
    }
}

@Composable
private fun TransportButton(
    icon: ImageVector,
    label: String,
    size: Dp,
    onClick: () -> Unit,
) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(size))
    }
}

@Composable
private fun CompactCircle(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(56.dp)
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(26.dp)) }
}

@Composable
fun BottomBars(
    navigator: Navigator,
    player: PlayerController,
    showNav: Boolean,
    compact: Boolean,
    hasSong: Boolean,
    swipeEnabled: Boolean,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val side by animateDpAsState(if (compact) 24.dp else 12.dp)
    Column(modifier.fillMaxWidth()) {
        if (hasSong) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = side),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (compact) CompactCircle(AppIcons.HomeFilled, "Accueil", MaterialTheme.colorScheme.primary) { navigator.goHome() }
                MiniPlayer(player, compact, swipeEnabled, onExpand, Modifier.weight(1f))
                if (compact) CompactCircle(AppIcons.Search, "Recherche", MaterialTheme.colorScheme.onSurface) { navigator.selectTab(Tab.SEARCH) }
            }
            Spacer(Modifier.height(Bars.MiniGap))
        }
        AnimatedVisibility(
            visible = showNav && !compact,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) { FloatingNavBar(navigator) }
        Spacer(Modifier.height(Bars.NavBottom))
    }
}
