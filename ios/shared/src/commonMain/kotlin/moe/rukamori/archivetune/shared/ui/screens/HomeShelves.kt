/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import moe.rukamori.archivetune.shared.ui.itemClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.shared.covers.albumCover
import moe.rukamori.archivetune.shared.covers.itemCover
import moe.rukamori.archivetune.shared.stats.StatsSummary
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.LocalSongPlaying
import moe.rukamori.archivetune.shared.ui.PlayingBars
import moe.rukamori.archivetune.shared.ui.Thumbnail
import moe.rukamori.archivetune.shared.ui.resizedThumbnail
import moe.rukamori.archivetune.shared.ui.subtitleText

private val Gutter = 16.dp
private val CardShape = RoundedCornerShape(12.dp)

private fun shelfText(
    size: Int,
    weight: FontWeight,
    spacing: Double = 0.0,
) = TextStyle(fontFamily = FontFamily.Default, fontSize = size.sp, fontWeight = weight, letterSpacing = spacing.sp)

@Composable
fun HomeAtmosphere(modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val base = MaterialTheme.colorScheme.background
    val glow = if (dark) 0.10f else 0.12f
    Box(
        modifier.fillMaxSize().background(base).drawWithCache {
            val w = size.width
            val h = size.height
            val spots =
                listOf(
                    Triple(Color(0xFF7B4DFF).copy(alpha = glow), Offset(w * 0.10f, h * 0.12f), w * 0.62f),
                    Triple(Color(0xFF00B8A9).copy(alpha = glow * 0.8f), Offset(w * 0.98f, h * 0.32f), w * 0.55f),
                    Triple(Color(0xFF2E6BFF).copy(alpha = glow * 0.85f), Offset(w * 0.15f, h * 0.90f), w * 0.70f),
                ).map { (color, center, radius) -> Brush.radialGradient(listOf(color, Color.Transparent), center, radius.coerceAtLeast(1f)) }
            onDrawBehind { spots.forEach { drawRect(it) } }
        },
    )
}

@Composable
fun HomeWelcome(name: String?) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 16.dp)) {
        Text(
            if (name.isNullOrBlank()) "Salut, content de te revoir 🔥" else "Salut, ${name.trim()} 🔥",
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = scheme.onSurfaceVariant.copy(alpha = 0.75f),
        )
        Spacer(Modifier.height(4.dp))
        listOf("Écoutez votre", "musique préférée").forEach { line ->
            Text(line, fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp, lineHeight = 37.sp, color = scheme.onSurface)
        }
    }
}

@Composable
private fun ShelfHeader(
    title: String,
    trailing: @Composable () -> Unit = {},
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Gutter).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = shelfText(22, FontWeight.Bold, -0.4),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}

@Composable
fun HomeShelf(
    title: String,
    items: List<YTItem>,
    currentId: String?,
    onClick: (YTItem) -> Unit,
) {
    Column(Modifier.padding(bottom = 26.dp)) {
        ShelfHeader(title)
        LazyRow(contentPadding = PaddingValues(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(items, key = { it.id }) { item -> ShelfCard(item, item.id == currentId) { onClick(item) } }
        }
    }
}

@Composable
private fun ShelfCard(
    item: YTItem,
    isCurrent: Boolean,
    onClick: () -> Unit,
) {
    val round = item is ArtistItem
    val shape = if (round) CircleShape else CardShape
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.width(150.dp).itemClickable(item, onClick), horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start) {
        Box {
            Thumbnail(itemCover(item), 150.dp, shape = shape, modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.15f), shape))
            if (isCurrent) NowPlayingBadge(Modifier.align(Alignment.BottomStart).padding(8.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            item.title,
            style = shelfText(16, FontWeight.SemiBold, -0.2),
            color = if (isCurrent) scheme.primary else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val subtitle = item.subtitleText()
        if (subtitle.isNotBlank()) {
            Text(
                subtitle,
                style = shelfText(14, FontWeight.Normal),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun NowPlayingBadge(modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.52f)).padding(5.dp)) {
        PlayingBars(LocalSongPlaying.current, Modifier.size(14.dp))
    }
}

@Composable
fun RecentShelf(
    songs: List<SongItem>,
    currentId: String?,
    onClick: (SongItem) -> Unit,
) {
    var asCards by rememberSaveable { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.padding(bottom = 26.dp)) {
        ShelfHeader("Écoutés récemment") {
            IconButton(onClick = { asCards = !asCards }) {
                Icon(if (asCards) AppIcons.ListView else AppIcons.GridView, contentDescription = "Changer l'affichage", tint = scheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (asCards) {
                val width = (maxWidth * 0.7f).coerceAtMost(320.dp)
                LazyRow(contentPadding = PaddingValues(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(songs, key = { it.id }) { song -> RecentHero(song, song.id == currentId, Modifier.width(width)) { onClick(song) } }
                }
            } else {
                val width = (maxWidth * 0.88f).coerceAtMost(400.dp) - Gutter
                LazyRow(contentPadding = PaddingValues(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(songs.chunked(4), key = { it.first().id }) { column ->
                        Column(Modifier.width(width)) {
                            column.forEach { song -> RecentRow(song, song.id == currentId) { onClick(song) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentRow(
    song: SongItem,
    isCurrent: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(7.dp)
    Row(Modifier.fillMaxWidth().itemClickable(song, onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(contentAlignment = Alignment.Center) {
            Thumbnail(albumCover(song.album?.id, song.thumbnail), 48.dp, shape = shape, modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.15f), shape))
            if (isCurrent) NowPlayingBadge()
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                style = shelfText(16, FontWeight.SemiBold, -0.2),
                color = if (isCurrent) scheme.primary else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.artists.joinToString { it.name },
                style = shelfText(14, FontWeight.Normal),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun RecentHero(
    song: SongItem,
    isCurrent: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Box(modifier.aspectRatio(0.92f).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick)) {
        AsyncImage(albumCover(song.album?.id, song.thumbnail).resizedThumbnail(720), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f))))
        if (isCurrent) NowPlayingBadge(Modifier.align(Alignment.TopEnd).padding(12.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(song.title, style = shelfText(20, FontWeight.Bold, -0.3), color = if (isCurrent) Color(0xFFFB4A62) else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artists.joinToString { it.name }, style = shelfText(14, FontWeight.Normal), color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal fun keepListening(summary: StatsSummary): List<YTItem> {
    val albums =
        summary.topAlbums.mapNotNull { album ->
            val id = album.id?.takeIf { it.startsWith("MPRE") } ?: return@mapNotNull null
            AlbumItem(browseId = id, playlistId = "", title = album.name, artists = album.artist?.let { listOf(Artist(it, null)) }, thumbnail = album.thumbnail ?: return@mapNotNull null)
        }
    val artists =
        summary.topArtists.mapNotNull { artist ->
            val id = artist.id?.takeIf { it.startsWith("UC") } ?: return@mapNotNull null
            ArtistItem(id = id, title = artist.name, thumbnail = artist.thumbnail, shuffleEndpoint = null, radioEndpoint = null)
        }
    return buildList {
        for (i in 0 until maxOf(albums.size, artists.size)) {
            albums.getOrNull(i)?.let(::add)
            artists.getOrNull(i)?.let(::add)
        }
    }.take(12)
}
