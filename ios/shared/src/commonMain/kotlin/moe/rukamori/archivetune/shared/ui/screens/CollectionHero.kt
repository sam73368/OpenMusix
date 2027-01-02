/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.shared.covers.albumCover
import moe.rukamori.archivetune.shared.theme.backdropTone
import moe.rukamori.archivetune.shared.theme.rememberArtworkTone
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.ExplicitBadge
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Thumbnail
import moe.rukamori.archivetune.shared.ui.resizedThumbnail

private val HeroHeight = 560.dp

internal class HeroMenuItem(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
)

@Composable
internal fun rememberPageTone(artwork: String?): Color {
    val background = MaterialTheme.colorScheme.background
    val tone = rememberArtworkTone(artwork)
    val target = if (tone == null || background.luminance() > 0.5f) background else tone.backdropTone(0.24f, 0.46f, saturationScale = 0.45f, saturationCap = 0.30f)
    val color by animateColorAsState(target)
    return color
}

internal fun longDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    return listOfNotNull("${hours}h".takeIf { hours > 0 }, "${minutes}m".takeIf { minutes > 0 }, "${totalSeconds % 60}s").joinToString(" ")
}

@Composable
internal fun HeroCircle(
    icon: ImageVector,
    label: String,
    size: Dp = 44.dp,
    tint: Color = Color.White,
    container: Color = Color.Black.copy(alpha = 0.35f),
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(Modifier.size(size).clip(CircleShape).background(container).clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** True once the names and buttons drawn over the cover reach the top of the page. */
private fun LazyListState.isPastHero(): Boolean {
    if (firstVisibleItemIndex > 0) return true
    val hero = layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 } ?: return false
    return firstVisibleItemScrollOffset > hero.size * 0.42f
}

@Composable
internal fun HeroHeader(
    navigator: Navigator,
    topInset: Dp,
    liked: Boolean? = null,
    onLike: () -> Unit = {},
    menu: List<HeroMenuItem> = emptyList(),
    title: String? = null,
    list: LazyListState? = null,
) {
    val filled by remember(list) { derivedStateOf { list != null && list.isPastHero() } }
    val shade by animateFloatAsState(if (filled) 1f else 0f)
    val background = MaterialTheme.colorScheme.background
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().drawBehind { drawRect(background, alpha = shade) }.padding(top = topInset + 6.dp, start = 12.dp, end = 12.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeroCircle(AppIcons.Back, "Retour", container = Color.Transparent, onClick = navigator::back)
        Text(
            title.orEmpty(),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).graphicsLayer { alpha = shade },
        )
        HeroCircle(AppIcons.Home, "Accueil", container = Color.Transparent, onClick = navigator::goHome)
        if (liked != null) {
            HeroCircle(
                if (liked) AppIcons.Favorite else AppIcons.FavoriteBorder,
                if (liked) "Retirer de la bibliothèque" else "Ajouter à la bibliothèque",
                tint = if (liked) MaterialTheme.colorScheme.primary else Color.White,
                container = Color.Transparent,
                onClick = onLike,
            )
        }
        if (menu.isNotEmpty()) {
            Box {
                HeroCircle(AppIcons.More, "Plus", container = Color.Transparent, onClick = { open = true })
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    menu.forEach { entry ->
                        DropdownMenuItem(
                            text = { Text(entry.label) },
                            leadingIcon = { Icon(entry.icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
                            onClick = {
                                open = false
                                entry.onClick()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroArt(
    artwork: String?,
    tone: Color,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val height = maxOf(HeroHeight, maxWidth * 1.25f).coerceAtMost(720.dp)
        AsyncImage(
            model = artwork.resizedThumbnail(1200),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().height(height),
        )
        Box(
            Modifier.fillMaxWidth().height(height + 1.dp).background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.5f),
                    0.26f to Color.Transparent,
                    0.45f to Color.Transparent,
                    0.72f to tone.copy(alpha = 0.72f),
                    0.9f to tone.copy(alpha = 0.96f),
                    1f to tone,
                ),
            ),
        )
        Box(Modifier.fillMaxWidth().heightIn(min = height), contentAlignment = Alignment.BottomCenter) { content() }
    }
}

@Composable
internal fun CollectionHero(
    artwork: String?,
    tone: Color,
    title: String,
    subtitle: String,
    details: String,
    onSubtitle: (() -> Unit)?,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    downloadedCount: Int,
    totalCount: Int,
    onDownloadAll: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    HeroArt(artwork, tone) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 260.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                title,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = scheme.onBackground,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onBackground.copy(alpha = 0.86f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp).clickable(enabled = onSubtitle != null) { onSubtitle?.invoke() },
                )
            }
            if (details.isNotBlank()) {
                Text(details, style = MaterialTheme.typography.bodyMedium, color = scheme.onBackground.copy(alpha = 0.66f), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
            }
            val glass = scheme.onBackground.copy(alpha = 0.14f)
            val complete = totalCount > 0 && downloadedCount >= totalCount
            Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                HeroCircle(AppIcons.Shuffle, "Lecture aléatoire", 52.dp, scheme.onBackground, glass, onClick = onShuffle)
                Row(
                    Modifier.height(52.dp).clip(CircleShape).background(scheme.onBackground).clickable(onClick = onPlay).padding(horizontal = 32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(AppIcons.Play, contentDescription = null, tint = scheme.background, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Lire", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = scheme.background)
                }
                HeroCircle(
                    if (complete) AppIcons.DownloadDone else AppIcons.Download,
                    if (complete) "Tout est téléchargé" else "Tout télécharger",
                    52.dp,
                    if (complete) scheme.primary else scheme.onBackground,
                    glass,
                    enabled = !complete && totalCount > 0,
                    onClick = onDownloadAll,
                )
            }
            if (downloadedCount in 1 until totalCount) {
                Text("$downloadedCount sur $totalCount téléchargés", style = MaterialTheme.typography.bodySmall, color = scheme.onBackground.copy(alpha = 0.66f), modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
internal fun ArtistHero(
    artist: ArtistItem,
    tone: Color,
    counts: String,
    followed: Boolean,
    onFollow: () -> Unit,
    onShare: (() -> Unit)?,
    onPlay: (() -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    Box {
        HeroArt(artist.thumbnail, tone) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 300.dp, bottom = 12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(artist.title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = scheme.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val audience = listOfNotNull(artist.monthlyListenerCountText, artist.subscriberCountText?.withUnit("abonnés")).filter { it.isNotBlank() }.joinToString(" • ")
                        if (audience.isNotBlank()) Text(audience, style = MaterialTheme.typography.bodyMedium, color = scheme.onBackground.copy(alpha = 0.88f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (counts.isNotBlank()) Text(counts, style = MaterialTheme.typography.bodySmall, color = scheme.onBackground.copy(alpha = 0.76f))
                    }
                    if (onPlay != null) {
                        Spacer(Modifier.width(12.dp))
                        Box(Modifier.size(68.dp).clip(CircleShape).background(lerp(tone, scheme.onBackground, 0.16f)).clickable(onClick = onPlay), contentAlignment = Alignment.Center) {
                            Icon(AppIcons.Play, contentDescription = "Lecture", tint = scheme.onBackground, modifier = Modifier.size(36.dp))
                        }
                    }
                }
            }
        }
        Row(
            Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(top = 58.dp, end = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (onShare != null) HeroCircle(AppIcons.Share, "Partager", onClick = onShare)
            HeroCircle(
                if (followed) AppIcons.Favorite else AppIcons.FavoriteBorder,
                if (followed) "Ne plus suivre" else "Suivre",
                tint = if (followed) scheme.primary else Color.White,
                onClick = onFollow,
            )
        }
    }
}

private fun String.withUnit(unit: String): String = if (any { it.isLetter() && it.isLowerCase() }) this else "$this $unit"

@Composable
internal fun LatestReleaseCard(
    album: AlbumItem,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(albumCover(album.id, album.thumbnail), 112.dp, shape = RoundedCornerShape(14.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text("DERNIÈRE SORTIE", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = scheme.onBackground)
            Text(album.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                if (album.explicit) ExplicitBadge()
                Text(listOfNotNull("Album", album.year?.toString()).joinToString(" • "), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun ToneBackground(
    tone: Color,
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(tone)) { content() }
}
