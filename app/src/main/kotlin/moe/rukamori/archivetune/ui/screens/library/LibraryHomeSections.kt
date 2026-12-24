/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens.library

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.LibraryFilter
import moe.rukamori.archivetune.db.entities.Playlist
import moe.rukamori.archivetune.ui.component.CreatePlaylistDialog
import moe.rukamori.archivetune.ui.component.ItemThumbnail
import moe.rukamori.archivetune.ui.component.PlaylistThumbnail
import moe.rukamori.archivetune.ui.theme.isAppInDarkTheme
import moe.rukamori.archivetune.ui.tv.tvFocusIndication
import java.text.NumberFormat

internal val LibraryPageGutter = 20.dp
internal val LibraryRowInset = 8.dp
internal val LibraryCardSize = 148.dp
internal val LibrarySmallCardSize = 120.dp

private val ArtistCardSize = 96.dp
internal val LibraryShelfSpacing = 14.dp
private val TileSpacing = 10.dp
internal val LibraryCardShape = RoundedCornerShape(16.dp)
private val TileShape = RoundedCornerShape(18.dp)
private val FavoritesShape = RoundedCornerShape(24.dp)
private val FavoritesBrush = Brush.linearGradient(listOf(Color(0xFFB3264F), Color(0xFF5A1A52), Color(0xFF2A1238)))
private const val WideLayoutMinWidthDp = 600

internal enum class LibraryAccent(
    private val onDark: Color,
    private val onLight: Color,
) {
    Green(Color(0xFF4FD1A5), Color(0xFF0B7A57)),
    Amber(Color(0xFFFFC24B), Color(0xFF8A5A00)),
    Blue(Color(0xFF6DB3FF), Color(0xFF1B62B5)),
    Orange(Color(0xFFFF8A5C), Color(0xFFB0431A)),
    Violet(Color(0xFFB79BFF), Color(0xFF6440C4)),
    Pink(Color(0xFFFF7EB6), Color(0xFFB02A6C)),
    ;

    @Composable
    fun color(): Color = if (isAppInDarkTheme()) onDark else onLight
}

internal class LibraryTile(
    val title: String,
    val subtitle: String,
    val iconRes: Int,
    val accent: LibraryAccent,
    val onClick: () -> Unit,
)

@Composable
internal fun formattedCount(count: Int): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(count, locale) { NumberFormat.getIntegerInstance(locale).format(count) }
}

@Composable
internal fun librarySongsText(count: Int): String = pluralStringResource(R.plurals.library_songs, count, formattedCount(count))

@Composable
internal fun libraryPlaysText(count: Int): String = pluralStringResource(R.plurals.library_plays, count, formattedCount(count))

@Composable
internal fun libraryTileColor(): Color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)

@Composable
internal fun librarySecondaryTextColor(): Color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.libraryPressable(
    shape: Shape,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "LibraryPressScale",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }.clip(shape)
        .combinedClickable(
            interactionSource = interactionSource,
            indication = tvFocusIndication(),
            role = Role.Button,
            onLongClick = onLongClick,
            onClick = onClick,
        )
}

@Composable
internal fun LibraryTopBarActions(
    visible: Boolean,
    titleAlpha: () -> Float,
    onSearch: () -> Unit,
) {
    var showCreatePlaylistDialog by rememberSaveable { mutableStateOf(false) }
    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(onDismiss = { showCreatePlaylistDialog = false })
    }
    if (!visible && titleAlpha() == 0f) return
    Row(
        modifier =
            Modifier
                .padding(end = 12.dp)
                .graphicsLayer { this.alpha = titleAlpha() },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TopBarAction(R.drawable.search, stringResource(R.string.search_library), onSearch)
        TopBarAction(R.drawable.add, stringResource(R.string.create_playlist)) { showCreatePlaylistDialog = true }
    }
}

@Composable
private fun TopBarAction(
    iconRes: Int,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(44.dp)
                .libraryPressable(shape = CircleShape, onClick = onClick)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
internal fun LibraryCategoryChips(
    selected: LibraryFilter?,
    chipToFocus: LibraryFilter?,
    onChipFocused: () -> Unit,
    playlistsCount: Int,
    albumsCount: Int,
    artistsCount: Int,
    spotifyCount: Int?,
    onSelect: (LibraryFilter) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = LibraryPageGutter, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = LibraryFilter.PLAYLISTS) {
            CategoryChip(stringResource(R.string.playlists), playlistsCount, false) { onSelect(LibraryFilter.PLAYLISTS) }
        }
        item(key = LibraryFilter.SONGS) {
            CategoryChip(stringResource(R.string.songs), null, selected == LibraryFilter.SONGS, chipToFocus == LibraryFilter.SONGS, onChipFocused) { onSelect(LibraryFilter.SONGS) }
        }
        item(key = LibraryFilter.ALBUMS) {
            CategoryChip(stringResource(R.string.albums), albumsCount, selected == LibraryFilter.ALBUMS, chipToFocus == LibraryFilter.ALBUMS, onChipFocused) { onSelect(LibraryFilter.ALBUMS) }
        }
        item(key = LibraryFilter.ARTISTS) {
            CategoryChip(stringResource(R.string.artists), artistsCount, false) { onSelect(LibraryFilter.ARTISTS) }
        }
        if (spotifyCount != null) {
            item(key = LibraryFilter.SPOTIFY) {
                CategoryChip(stringResource(R.string.spotify), spotifyCount, false) { onSelect(LibraryFilter.SPOTIFY) }
            }
        }
    }
}

@Composable
private fun CategoryChip(
    label: String,
    count: Int?,
    isSelected: Boolean,
    takesFocus: Boolean = false,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(takesFocus) {
        if (takesFocus) {
            withFrameNanos { }
            runCatching { focusRequester.requestFocus() }
            onFocused()
        }
    }
    val contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground
    Row(
        modifier =
            Modifier
                .focusRequester(focusRequester)
                .libraryPressable(shape = CircleShape, onClick = onClick)
                .background(if (isSelected) MaterialTheme.colorScheme.primary else libraryTileColor())
                .heightIn(min = 44.dp)
                .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, color = contentColor, fontSize = 15.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        if (count != null && count > 0) {
            Text(text = formattedCount(count), color = contentColor.copy(alpha = 0.6f), fontSize = 15.sp, letterSpacing = 0.sp, maxLines = 1)
        }
        if (isSelected) {
            Icon(
                painter = painterResource(R.drawable.close),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
internal fun LibraryFavoritesCard(
    count: Int,
    artworkUrls: List<String>,
    showActions: Boolean,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .padding(horizontal = LibraryPageGutter, vertical = 6.dp)
                .fillMaxWidth()
                .height(136.dp)
                .libraryPressable(shape = FavoritesShape, onClick = onClick)
                .background(FavoritesBrush),
    ) {
        LibraryTiltedCovers(
            artworkUrls = artworkUrls,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = if (showActions) 62.dp else 24.dp),
        )
        Column(modifier = Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 14.dp)) {
            Text(
                text = stringResource(R.string.favorites),
                color = Color.White,
                fontSize = 22.sp,
                letterSpacing = 0.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Text(
                text = librarySongsText(count),
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 14.sp,
                letterSpacing = 0.sp,
                lineHeight = 20.sp,
                maxLines = 1,
            )
        }
        if (showActions) {
            Row(
                modifier =
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 14.dp, bottom = 12.dp)
                        .libraryPressable(shape = CircleShape, onClick = onShuffle)
                        .background(Color.Black.copy(alpha = 0.28f))
                        .height(42.dp)
                        .padding(start = 12.dp, end = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.shuffle),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.library_shuffle),
                    color = Color.White,
                    fontSize = 14.sp,
                    letterSpacing = 0.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
            LibraryPlayBadge(
                size = 50.dp,
                containerColor = Color.White,
                contentColor = Color(0xFF2A1238),
                onClick = onPlay,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 14.dp),
            )
        }
    }
}

@Composable
internal fun LibraryTiltedCovers(
    artworkUrls: List<String>,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.size(width = 142.dp, height = 104.dp)) {
        artworkUrls.getOrNull(1)?.let { url ->
            ItemThumbnail(
                thumbnailUrl = url,
                isActive = false,
                isPlaying = false,
                shape = RoundedCornerShape(12.dp),
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .align(Alignment.CenterStart)
                        .size(80.dp)
                        .graphicsLayer {
                            rotationZ = -9f
                            this.alpha = 0.85f
                        },
            )
        }
        artworkUrls.firstOrNull()?.let { url ->
            ItemThumbnail(
                thumbnailUrl = url,
                isActive = false,
                isPlaying = false,
                shape = RoundedCornerShape(14.dp),
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .align(Alignment.CenterEnd)
                        .size(94.dp)
                        .graphicsLayer { rotationZ = 4f },
            )
        }
    }
}

@Composable
internal fun LibraryPlayBadge(
    size: Dp,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(size)
                .libraryPressable(shape = CircleShape, onClick = onClick)
                .background(containerColor),
    ) {
        Icon(
            painter = painterResource(R.drawable.play),
            contentDescription = stringResource(R.string.play),
            tint = contentColor,
            modifier = Modifier.size(size * 0.46f),
        )
    }
}

@Composable
internal fun LibraryTileGrid(tiles: List<LibraryTile>) {
    val columns = if (LocalConfiguration.current.screenWidthDp >= WideLayoutMinWidthDp) 3 else 2
    Column(
        modifier = Modifier.padding(horizontal = LibraryPageGutter, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(TileSpacing),
    ) {
        tiles.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(TileSpacing)) {
                row.forEach { tile -> TileCard(tile, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun TileCard(
    tile: LibraryTile,
    modifier: Modifier = Modifier,
) {
    val accent = tile.accent.color()
    Row(
        modifier =
            modifier
                .libraryPressable(shape = TileShape, onClick = tile.onClick)
                .background(libraryTileColor())
                .heightIn(min = 68.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.18f)),
        ) {
            Icon(
                painter = painterResource(tile.iconRes),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tile.title,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 14.5.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = (-0.2).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = tile.subtitle,
                color = librarySecondaryTextColor(),
                fontSize = 12.5.sp,
                letterSpacing = 0.sp,
                lineHeight = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun LibrarySectionHeader(
    title: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = LibraryPageGutter, end = LibraryPageGutter - 10.dp, top = 22.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = actionLabel,
            color = MaterialTheme.colorScheme.primary,
            fontSize = 14.sp,
            letterSpacing = 0.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier =
                Modifier
                    .libraryPressable(shape = CircleShape, onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
        )
    }
}

@Composable
internal fun LibraryShelf(content: LazyListScope.() -> Unit) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = LibraryPageGutter),
        horizontalArrangement = Arrangement.spacedBy(LibraryShelfSpacing),
        content = content,
    )
}

@Composable
internal fun LibraryCardTexts(
    title: String,
    subtitle: String,
    isActive: Boolean = false,
) {
    Text(
        text = title,
        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
        fontSize = 15.sp,
        letterSpacing = 0.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 8.dp),
    )
    Text(
        text = subtitle,
        color = librarySecondaryTextColor(),
        fontSize = 13.sp,
        letterSpacing = 0.sp,
        lineHeight = 18.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 4.dp),
    )
}

@Composable
internal fun LibraryPlaylistCard(
    playlist: Playlist,
    onPlay: (() -> Unit)?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val thumbnails = remember(playlist) { playlist.thumbnails.let { if (it.size < 4) it.take(1) else it } }
    val songCount = playlist.songCount.takeIf { it > 0 } ?: playlist.playlist.remoteSongCount ?: 0
    Column(
        modifier =
            Modifier
                .width(LibraryCardSize)
                .libraryPressable(shape = LibraryCardShape, onLongClick = onLongClick, onClick = onClick),
    ) {
        Box {
            PlaylistThumbnail(
                thumbnails = thumbnails,
                size = LibraryCardSize,
                placeHolder = {
                    Icon(
                        painter = painterResource(R.drawable.queue_music),
                        contentDescription = null,
                        tint = librarySecondaryTextColor(),
                        modifier = Modifier.size(44.dp),
                    )
                },
                shape = LibraryCardShape,
            )
            if (onPlay != null) {
                LibraryPlayBadge(
                    size = 40.dp,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    onClick = onPlay,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                )
            }
        }
        LibraryCardTexts(title = playlist.playlist.name, subtitle = librarySongsText(songCount))
    }
}

@Composable
internal fun LibraryNewPlaylistCard(onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier =
            Modifier
                .size(LibraryCardSize)
                .libraryPressable(shape = LibraryCardShape, onClick = onClick)
                .background(libraryTileColor()),
    ) {
        Icon(
            painter = painterResource(R.drawable.add),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(34.dp),
        )
        Text(
            text = stringResource(R.string.library_new_playlist),
            color = MaterialTheme.colorScheme.primary,
            fontSize = 14.sp,
            letterSpacing = 0.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
internal fun LibraryMediaCard(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    size: Dp,
    isActive: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .width(size)
                .libraryPressable(shape = LibraryCardShape, onLongClick = onLongClick, onClick = onClick),
    ) {
        ItemThumbnail(
            thumbnailUrl = artworkUrl,
            isActive = false,
            isPlaying = false,
            shape = LibraryCardShape,
            placeholderIconRes = R.drawable.music_note,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size),
        )
        LibraryCardTexts(title = title, subtitle = subtitle, isActive = isActive)
    }
}

@Composable
internal fun LibraryArtistCard(
    name: String,
    artworkUrl: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .width(ArtistCardSize)
                .libraryPressable(shape = LibraryCardShape, onLongClick = onLongClick, onClick = onClick),
    ) {
        ItemThumbnail(
            thumbnailUrl = artworkUrl,
            isActive = false,
            isPlaying = false,
            shape = CircleShape,
            placeholderIconRes = R.drawable.person,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(ArtistCardSize),
        )
        Text(
            text = name,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 13.5.sp,
            letterSpacing = 0.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
        )
    }
}

@Composable
internal fun LibrarySongRow(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    isActive: Boolean,
    showMenuButton: Boolean,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .libraryPressable(shape = RoundedCornerShape(14.dp), onLongClick = onMenu, onClick = onClick)
                .padding(start = LibraryRowInset, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ItemThumbnail(
            thumbnailUrl = artworkUrl,
            isActive = false,
            isPlaying = false,
            shape = RoundedCornerShape(10.dp),
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(54.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                fontSize = 15.5.sp,
                letterSpacing = 0.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = librarySecondaryTextColor(),
                fontSize = 13.sp,
                letterSpacing = 0.sp,
                lineHeight = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showMenuButton) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp).libraryPressable(shape = CircleShape, onClick = onMenu),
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
