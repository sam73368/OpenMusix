/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.Thumbnail

internal val LibraryGutter = 20.dp
internal val LibraryCardSize = 148.dp
internal val LibrarySmallCardSize = 120.dp

private val ArtistCardSize = 96.dp
private val CardShape = RoundedCornerShape(16.dp)
private val TileShape = RoundedCornerShape(18.dp)
private val FavoritesShape = RoundedCornerShape(24.dp)
private val FavoritesInk = Color(0xFF2A1238)
private val FavoritesBrush = Brush.linearGradient(listOf(Color(0xFFB3264F), Color(0xFF5A1A52), FavoritesInk))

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
    fun color(): Color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) onDark else onLight
}

internal class LibraryTile(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: LibraryAccent,
    val onClick: () -> Unit,
)

internal fun groupedCount(count: Int): String = count.toString().reversed().chunked(3).joinToString("\u00A0").reversed()

internal fun songsText(count: Int): String = "${groupedCount(count)} ${if (count < 2) "titre" else "titres"}"

@Composable
internal fun libraryTileColor(): Color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)

@Composable
private fun secondaryTextColor(): Color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)

@Composable
internal fun LibraryFavoritesCard(
    count: Int,
    covers: List<String?>,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
) {
    Box(
        Modifier
            .padding(horizontal = LibraryGutter, vertical = 6.dp)
            .fillMaxWidth()
            .height(136.dp)
            .clip(FavoritesShape)
            .background(FavoritesBrush)
            .clickable(onClick = onClick),
    ) {
        Box(Modifier.align(Alignment.CenterEnd).padding(end = 62.dp).size(width = 142.dp, height = 104.dp)) {
            covers.getOrNull(1)?.let { Thumbnail(it, 76.dp, Modifier.align(Alignment.CenterStart).offset(x = 6.dp).rotate(-9f), RoundedCornerShape(12.dp)) }
            covers.getOrNull(0)?.let { Thumbnail(it, 88.dp, Modifier.align(Alignment.CenterEnd).offset(x = (-8).dp).rotate(6f), RoundedCornerShape(12.dp)) }
        }
        Column(Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 14.dp)) {
            Text("Favoris", color = Color.White, fontSize = 22.sp, letterSpacing = 0.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
            Text(songsText(count), color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, letterSpacing = 0.sp, lineHeight = 20.sp)
        }
        if (count > 0) {
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 14.dp, bottom = 12.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.28f))
                    .clickable(onClick = onShuffle)
                    .height(42.dp)
                    .padding(start = 12.dp, end = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AppIcons.Shuffle, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Text("Aléatoire", color = Color.White, fontSize = 14.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium)
            }
            PlayBadge(50.dp, Color.White, FavoritesInk, onPlay, Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 14.dp))
        }
    }
}

@Composable
private fun PlayBadge(
    size: Dp,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.size(size).clip(CircleShape).background(container).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(AppIcons.Play, contentDescription = "Lecture", tint = content, modifier = Modifier.size(size * 0.46f))
    }
}

@Composable
internal fun LibraryTileGrid(tiles: List<LibraryTile>) {
    Column(Modifier.padding(horizontal = LibraryGutter, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { TileCard(it, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TileCard(
    tile: LibraryTile,
    modifier: Modifier,
) {
    val accent = tile.accent.color()
    Row(
        modifier
            .clip(TileShape)
            .background(libraryTileColor())
            .clickable(onClick = tile.onClick)
            .heightIn(min = 68.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(tile.icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                tile.title,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 14.5.sp,
                lineHeight = 20.sp,
                letterSpacing = (-0.2).sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(tile.subtitle, color = secondaryTextColor(), fontSize = 12.5.sp, letterSpacing = 0.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun LibrarySectionHeader(
    title: String,
    onSeeAll: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = LibraryGutter, end = LibraryGutter - 10.dp, top = 22.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 21.sp,
            letterSpacing = (-0.4).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            "Tout voir",
            color = MaterialTheme.colorScheme.primary,
            fontSize = 14.sp,
            letterSpacing = 0.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.clip(CircleShape).clickable(onClick = onSeeAll).padding(10.dp),
        )
    }
}

@Composable
internal fun LibraryShelf(content: LazyListScope.() -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = LibraryGutter),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

@Composable
internal fun LibraryCard(
    title: String,
    subtitle: String,
    cover: String?,
    size: Dp,
    isActive: Boolean = false,
    onPlay: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.width(size).clip(CardShape).clickable(onClick = onClick)) {
        Box {
            Thumbnail(cover, size, shape = CardShape)
            if (onPlay != null) PlayBadge(40.dp, scheme.primary, scheme.onPrimary, onPlay, Modifier.align(Alignment.BottomEnd).padding(8.dp))
        }
        Text(
            title,
            color = if (isActive) scheme.primary else scheme.onBackground,
            fontSize = 15.sp,
            letterSpacing = 0.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 8.dp),
        )
        Text(
            subtitle,
            color = secondaryTextColor(),
            fontSize = 13.sp,
            letterSpacing = 0.sp,
            lineHeight = 18.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 4.dp),
        )
    }
}

@Composable
internal fun LibraryArtistCard(
    name: String,
    cover: String?,
    onClick: () -> Unit,
) {
    Column(Modifier.width(ArtistCardSize).clip(CardShape).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Thumbnail(cover, ArtistCardSize, shape = CircleShape)
        Text(
            name,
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
    cover: String?,
    isActive: Boolean,
    onMenu: (() -> Unit)?,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .padding(horizontal = LibraryGutter - 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(cover, 54.dp, shape = RoundedCornerShape(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = if (isActive) scheme.primary else scheme.onBackground,
                fontSize = 15.5.sp,
                letterSpacing = 0.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(subtitle, color = secondaryTextColor(), fontSize = 13.sp, letterSpacing = 0.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onMenu != null) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onMenu), contentAlignment = Alignment.Center) {
                Icon(AppIcons.More, contentDescription = "Plus", tint = secondaryTextColor(), modifier = Modifier.size(22.dp))
            }
        }
    }
}
