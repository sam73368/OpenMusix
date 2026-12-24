/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens.library

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import dev.chrisbanes.haze.hazeSource
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalStableSystemBarsTopPadding
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.LiquidGlassEnabledKey
import moe.rukamori.archivetune.ui.component.ExpressivePullToRefreshBox
import moe.rukamori.archivetune.ui.component.FrostedHeaderPill
import moe.rukamori.archivetune.ui.component.IconButton
import moe.rukamori.archivetune.ui.component.LiquidGlassActionPill
import moe.rukamori.archivetune.ui.component.glassSource
import moe.rukamori.archivetune.ui.component.liquidGlassContentColor
import moe.rukamori.archivetune.ui.component.rememberThrottledBackdrop
import moe.rukamori.archivetune.ui.player.LocalPlayerLyricsFullScreen
import moe.rukamori.archivetune.ui.screens.ScreenHeaderHaze
import moe.rukamori.archivetune.ui.screens.rememberScreenHeaderHaze
import moe.rukamori.archivetune.ui.tv.LocalTvLayout
import moe.rukamori.archivetune.ui.tv.tvBackButtonFocus
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.utils.makeTimeString
import moe.rukamori.archivetune.utils.rememberPreference

internal val LibraryGridCellMinSize = 148.dp
internal val LibraryArtistCellMinSize = 100.dp
internal val LibraryListRowInset = 4.dp

private val HeroShape = RoundedCornerShape(26.dp)
private val HeaderBarHeight = 82.dp

internal enum class LibrarySectionStyle(
    @DrawableRes val iconRes: Int,
    private val start: Long,
    private val middle: Long,
    private val end: Long,
) {
    Favorites(R.drawable.favorite, 0xFFB3264F, 0xFF5A1A52, 0xFF2A1238),
    Offline(R.drawable.download, 0xFF0F8060, 0xFF0C4B47, 0xFF0A2526),
    Cached(R.drawable.bolt, 0xFFA66A08, 0xFF643A0C, 0xFF2B190A),
    LocalFiles(R.drawable.snippet_folder, 0xFF2467BD, 0xFF1A3E80, 0xFF0F1D3D),
    Top(R.drawable.trending_up, 0xFFBC4A21, 0xFF702624, 0xFF2E131A),
    History(R.drawable.history, 0xFF6F4BCB, 0xFF412C88, 0xFF1C1539),
    Smart(R.drawable.auto_awesome, 0xFFB43274, 0xFF611F5F, 0xFF2A123A),
    ;

    val brush: Brush
        get() = Brush.linearGradient(listOf(Color(start), Color(middle), Color(end)))
    val ink: Color
        get() = Color(end)
}

@Composable
internal fun libraryDurationText(seconds: Int): String? {
    val minutes = seconds / 60
    val hours = minutes / 60
    return when {
        seconds <= 0 -> null
        hours >= 24 -> stringResource(R.string.library_duration_days, hours / 24, hours % 24)
        hours > 0 -> stringResource(R.string.library_duration_hours, hours, minutes % 60)
        else -> stringResource(R.string.library_duration_minutes, minutes.coerceAtLeast(1))
    }
}

@Composable
internal fun librarySongsSummary(
    count: Int,
    durationSeconds: Int,
): String = listOfNotNull(librarySongsText(count), libraryDurationText(durationSeconds)).joinToString("  •  ")

@Composable
internal fun libraryGridColumns(cellMinSize: Dp): Int {
    val available = LocalConfiguration.current.screenWidthDp.dp - LibraryPageGutter * 2 + LibraryShelfSpacing
    return (available / (cellMinSize + LibraryShelfSpacing)).toInt().coerceAtLeast(2)
}

internal fun <T> LazyListScope.libraryGrid(
    items: List<T>,
    columns: Int,
    key: (T) -> String,
    card: @Composable (T) -> Unit,
) {
    items(
        items = items.chunked(columns),
        key = { row -> "grid_${key(row.first())}" },
        contentType = { "library_grid_row" },
    ) { row ->
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = LibraryPageGutter, end = LibraryPageGutter, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(LibraryShelfSpacing),
        ) {
            row.forEach { item -> Box(Modifier.weight(1f)) { card(item) } }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
internal fun LibraryTitleFollowsListOnTv(listState: LazyListState) {
    if (!LocalTvLayout.current) return
    val titleReveal = LocalLibraryTitleReveal.current
    LaunchedEffect(listState, titleReveal) {
        snapshotFlow { !listState.canScrollBackward }.collect { atTop -> titleReveal.value = atTop }
    }
}

@Composable
internal fun LibrarySectionHero(
    style: LibrarySectionStyle,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    artworkUrls: List<String> = emptyList(),
    onPlay: (() -> Unit)? = null,
    onShuffle: (() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Column(
        modifier =
            modifier
                .then(RevealWholeOnFocusElement)
                .padding(horizontal = LibraryPageGutter)
                .fillMaxWidth()
                .clip(HeroShape)
                .background(style.brush)
                .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.18f)),
                ) {
                    Icon(
                        painter = painterResource(style.iconRes),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 25.sp,
                    lineHeight = 31.sp,
                    letterSpacing = (-0.4).sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    letterSpacing = 0.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (artworkUrls.isNotEmpty()) {
                LibraryTiltedCovers(artworkUrls = artworkUrls)
            }
        }
        if (onPlay != null || onShuffle != null || actions != null) {
            Row(
                modifier =
                    Modifier
                        .padding(top = 16.dp)
                        .widthIn(max = 460.dp)
                        .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onPlay != null) {
                    HeroButton(
                        iconRes = R.drawable.play,
                        label = stringResource(R.string.play),
                        containerColor = Color.White,
                        contentColor = style.ink,
                        onClick = onPlay,
                        modifier = Modifier.weight(1f).takeFirstFocusOnTv(),
                    )
                }
                if (onShuffle != null) {
                    HeroButton(
                        iconRes = R.drawable.shuffle,
                        label = stringResource(R.string.library_shuffle),
                        containerColor = Color.Black.copy(alpha = 0.28f),
                        contentColor = Color.White,
                        onClick = onShuffle,
                        modifier = Modifier.weight(1f),
                    )
                }
                actions?.invoke(this)
            }
        }
    }
}

private data object RevealWholeOnFocusElement : ModifierNodeElement<RevealWholeOnFocusNode>() {
    override fun create() = RevealWholeOnFocusNode()

    override fun update(node: RevealWholeOnFocusNode) = Unit
}

private class RevealWholeOnFocusNode :
    Modifier.Node(),
    BringIntoViewModifierNode {
    override suspend fun bringIntoView(
        childCoordinates: LayoutCoordinates,
        boundsProvider: () -> Rect?,
    ) {
        bringIntoView()
    }
}

@Composable
private fun Modifier.takeFirstFocusOnTv(): Modifier {
    if (!LocalTvLayout.current) return this
    val focusRequester = remember { FocusRequester() }
    var hasTakenFocus by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!hasTakenFocus) {
            withFrameNanos { }
            runCatching { focusRequester.requestFocus() }
            hasTakenFocus = true
        }
    }
    return focusRequester(focusRequester)
}

@Composable
private fun HeroButton(
    @DrawableRes iconRes: Int,
    label: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .libraryPressable(shape = CircleShape, onClick = onClick)
                .background(containerColor)
                .height(46.dp)
                .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painter = painterResource(iconRes), contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
        Text(
            text = label,
            color = contentColor,
            fontSize = 14.sp,
            letterSpacing = 0.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun LibraryHeroAction(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(46.dp)
                .libraryPressable(shape = CircleShape, onClick = onClick)
                .background(Color.Black.copy(alpha = 0.28f)),
    ) { content() }
}

@Composable
internal fun LibraryHeroAction(
    @DrawableRes iconRes: Int,
    description: String,
    onClick: () -> Unit,
) {
    LibraryHeroAction(onClick = onClick) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = description,
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
internal fun LibraryPageHeading(
    title: String,
    subtitle: String?,
) {
    Column(modifier = Modifier.padding(horizontal = LibraryPageGutter).padding(bottom = 10.dp)) {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 32.sp,
            lineHeight = 40.sp,
            letterSpacing = (-0.6).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) LibraryCaption(subtitle)
    }
}

@Composable
internal fun LibraryCaption(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        color = librarySecondaryTextColor(),
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
internal fun <T> LibraryFilterPills(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = LibraryPageGutter, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            val primary = MaterialTheme.colorScheme.primary
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .libraryPressable(shape = CircleShape) { onSelect(value) }
                        .background(if (isSelected) primary.copy(alpha = 0.2f) else libraryTileColor())
                        .height(38.dp)
                        .padding(horizontal = 14.dp),
            ) {
                Text(
                    text = label,
                    color = if (isSelected) primary else MaterialTheme.colorScheme.onBackground,
                    fontSize = 14.sp,
                    letterSpacing = 0.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun LibraryControlRow(
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
    leading: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = LibraryPageGutter, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = leading,
        )
        trailing()
    }
}

@Composable
internal fun <T> RowScope.LibrarySortControls(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    descending: Boolean? = null,
    onDescendingChange: (Boolean) -> Unit = {},
    extraItems: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.weight(1f, fill = false)) {
        Row(
            modifier =
                Modifier
                    .libraryPressable(shape = CircleShape) { expanded = true }
                    .background(libraryTileColor())
                    .height(42.dp)
                    .padding(start = 14.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.sort_alt),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = options.firstOrNull { it.first == selected }?.second.orEmpty(),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 14.sp,
                letterSpacing = 0.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                painter = painterResource(R.drawable.expand_more),
                contentDescription = null,
                tint = librarySecondaryTextColor(),
                modifier = Modifier.size(18.dp),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(18.dp),
        ) {
            options.forEach { (value, label) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = label,
                            color = if (value == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    trailingIcon = {
                        if (value == selected) {
                            Icon(
                                painter = painterResource(R.drawable.check),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    },
                )
            }
            extraItems { expanded = false }
        }
    }
    if (descending != null) {
        LibraryRoundButton(
            iconRes = if (descending) R.drawable.arrow_downward else R.drawable.arrow_upward,
            description = stringResource(if (descending) R.string.sort_order_descending else R.string.sort_order_ascending),
            onClick = { onDescendingChange(!descending) },
        )
    }
}

@Composable
internal fun LibraryRoundButton(
    @DrawableRes iconRes: Int,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(42.dp)
                .libraryPressable(shape = CircleShape, onClick = onClick)
                .background(libraryTileColor()),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
internal fun LibraryViewToggle(
    isGrid: Boolean,
    onChange: (Boolean) -> Unit,
) {
    LibraryRoundButton(
        iconRes = if (isGrid) R.drawable.list else R.drawable.grid_view,
        description = stringResource(if (isGrid) R.string.list_view else R.string.grid_view),
        onClick = { onChange(!isGrid) },
    )
}

@Composable
internal fun LibraryPlayControls(
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
) {
    LibraryRoundButton(R.drawable.shuffle, stringResource(R.string.library_shuffle), onShuffle)
    LibraryPlayBadge(
        size = 48.dp,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        onClick = onPlay,
    )
}

@Composable
internal fun LibrarySongTrailing(
    durationSeconds: Int,
    onMenu: () -> Unit,
) {
    LibrarySongTrailing(
        label = durationSeconds.takeIf { it > 0 }?.let { makeTimeString(it * 1000L) },
        onMenu = onMenu,
    )
}

@Composable
internal fun LibrarySongTrailing(
    label: String?,
    onMenu: () -> Unit,
) {
    if (label != null) {
        Text(
            text = label,
            color = librarySecondaryTextColor(),
            fontSize = 12.5.sp,
            letterSpacing = 0.sp,
            maxLines = 1,
        )
    }
    androidx.compose.material3.IconButton(onClick = onMenu) {
        Icon(
            painter = painterResource(R.drawable.more_vert),
            contentDescription = stringResource(R.string.menu),
            tint = librarySecondaryTextColor(),
        )
    }
}

@Composable
internal fun LibraryGridCard(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    onPlay: (() -> Unit)? = null,
    centered: Boolean = false,
    artwork: @Composable (Dp) -> Unit,
) {
    val isTv = LocalTvLayout.current
    Column(
        modifier = modifier.fillMaxWidth().libraryPressable(shape = LibraryCardShape, onLongClick = onLongClick, onClick = onClick),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            artwork(maxWidth)
            if (onPlay != null && !isTv) {
                LibraryPlayBadge(
                    size = 40.dp,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    onClick = onPlay,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                )
            }
        }
        if (centered) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                letterSpacing = 0.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = librarySecondaryTextColor(),
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    letterSpacing = 0.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        } else {
            LibraryCardTexts(title = title, subtitle = subtitle.orEmpty())
        }
    }
}

@Composable
internal fun LibraryCollectionRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
    onPlay: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
    artwork: @Composable (Dp) -> Unit,
) {
    val isTv = LocalTvLayout.current
    Row(
        modifier =
            modifier
                .padding(start = LibraryPageGutter - LibraryRowInset, end = LibraryPageGutter - LibraryRowInset)
                .fillMaxWidth()
                .libraryPressable(shape = RoundedCornerShape(16.dp), onLongClick = onMenu, onClick = onClick)
                .padding(start = LibraryRowInset, top = 7.dp, bottom = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        artwork(60.dp)
        Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 15.5.sp,
                lineHeight = 21.sp,
                letterSpacing = 0.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = librarySecondaryTextColor(),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                letterSpacing = 0.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onPlay != null && !isTv) {
            LibraryPlayBadge(
                size = 38.dp,
                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                contentColor = MaterialTheme.colorScheme.primary,
                onClick = onPlay,
            )
        }
        trailing()
        if (!isTv) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(42.dp).libraryPressable(shape = CircleShape, onClick = onMenu),
            ) {
                Icon(
                    painter = painterResource(R.drawable.more_vert),
                    contentDescription = stringResource(R.string.menu),
                    tint = librarySecondaryTextColor(),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
internal fun LibraryEmptyState(
    @DrawableRes iconRes: Int,
    text: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(72.dp).clip(CircleShape).background(libraryTileColor()),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp),
            )
        }
        Text(
            text = text,
            color = librarySecondaryTextColor(),
            fontSize = 15.sp,
            lineHeight = 21.sp,
            letterSpacing = 0.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun LibraryBarAction(
    @DrawableRes iconRes: Int,
    description: String,
    onClick: () -> Unit,
) {
    androidx.compose.material3.IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = description,
            tint = liquidGlassContentColor(),
        )
    }
}

@Composable
internal fun LibrarySubpage(
    navController: NavController,
    listState: LazyListState,
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
    searchBar: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val liquidGlassEnabled by rememberPreference(LiquidGlassEnabledKey, defaultValue = true)
    val glassSupported = liquidGlassEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val glassActive = glassSupported && !LocalPlayerLyricsFullScreen.current
    val surfaceColor = MaterialTheme.colorScheme.surface
    val backdrop = rememberThrottledBackdrop(surfaceColor)
    val headerHaze = rememberScreenHeaderHaze()
    val topInset = LocalStableSystemBarsTopPadding.current
    val pagePadding =
        PaddingValues(
            top = topInset + HeaderBarHeight,
            bottom =
                LocalPlayerAwareWindowInsets.current
                    .only(WindowInsetsSides.Bottom)
                    .asPaddingValues()
                    .calculateBottomPadding() + 24.dp,
        )
    val goBack: () -> Unit = {
        if (!navController.navigateUp()) {
            navController.navigate("library") { launchSingleTop = true }
        }
    }

    if (navController.previousBackStackEntry == null) {
        BackHandler(onBack = goBack)
    }

    Box(modifier = Modifier.fillMaxSize().background(surfaceColor)) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .then(if (glassSupported) Modifier.glassSource(backdrop) else Modifier)
                    .hazeSource(headerHaze)
                    .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal)),
        ) {
            if (onRefresh != null) {
                ExpressivePullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) { content(pagePadding) }
            } else {
                content(pagePadding)
            }
        }

        if (glassSupported) {
            ScreenHeaderHaze(
                hazeState = headerHaze,
                systemBarsTopPadding = topInset,
                scrolled = listState.canScrollBackward,
            )
        } else if (listState.canScrollBackward) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(topInset + HeaderBarHeight + 8.dp)
                        .background(Brush.verticalGradient(0f to surfaceColor, 0.8f to surfaceColor, 1f to surfaceColor.copy(alpha = 0f))),
            )
        }

        if (searchBar != null) {
            Box(modifier = Modifier.fillMaxWidth().background(surfaceColor)) { searchBar() }
        } else {
            val backContent: @Composable () -> Unit = {
                IconButton(
                    onClick = goBack,
                    onLongClick = { navController.backToMain() },
                    modifier = Modifier.size(48.dp).tvBackButtonFocus(),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.arrow_back),
                        contentDescription = stringResource(R.string.back_button_desc),
                        tint = liquidGlassContentColor(),
                    )
                }
                Text(
                    text = stringResource(R.string.library),
                    color = liquidGlassContentColor(),
                    fontSize = 16.sp,
                    letterSpacing = 0.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.padding(end = 14.dp),
                )
            }
            val backModifier = Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = topInset + 12.dp)
            val actionsModifier = Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = topInset + 12.dp)
            if (glassActive) {
                LiquidGlassActionPill(backdrop = backdrop, interactive = true, modifier = backModifier) { backContent() }
                if (actions != null) {
                    LiquidGlassActionPill(backdrop = backdrop, modifier = actionsModifier) { actions() }
                }
            } else {
                FrostedHeaderPill(modifier = backModifier) { backContent() }
                if (actions != null) {
                    FrostedHeaderPill(modifier = actionsModifier) { actions() }
                }
            }
        }
    }
}
