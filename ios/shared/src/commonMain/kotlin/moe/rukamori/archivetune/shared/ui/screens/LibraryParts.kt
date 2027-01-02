/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.material3.OutlinedTextField
import moe.rukamori.archivetune.shared.ui.SongMenuAction
import moe.rukamori.archivetune.shared.ui.LocalSongMenuWith
import moe.rukamori.archivetune.shared.ui.itemClickable
import moe.rukamori.archivetune.innertube.models.YTItem
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.shared.covers.albumCover
import moe.rukamori.archivetune.shared.library.FollowedArtist
import moe.rukamori.archivetune.shared.library.SavedAlbum
import moe.rukamori.archivetune.shared.library.SavedPlaylist
import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.LibrarySection
import moe.rukamori.archivetune.shared.ui.SongRow
import moe.rukamori.archivetune.shared.ui.Thumbnail
import moe.rukamori.archivetune.shared.ui.formatDuration

private val HeroShape = RoundedCornerShape(26.dp)
private val GridSpacing = 14.dp
private const val COVER_CANDIDATES = 12
internal val LibraryGridCell = 148.dp
internal val LibraryArtistCell = 104.dp

internal enum class LibraryHeroStyle(
    val icon: ImageVector,
    private val start: Color,
    private val middle: Color,
    val ink: Color,
) {
    Favorites(AppIcons.Favorite, Color(0xFFB3264F), Color(0xFF5A1A52), Color(0xFF2A1238)),
    Offline(AppIcons.Offline, Color(0xFF0F8060), Color(0xFF0C4B47), Color(0xFF0A2526)),
    Top(AppIcons.TrendingUp, Color(0xFFBC4A21), Color(0xFF702624), Color(0xFF2E131A)),
    History(AppIcons.History, Color(0xFF6F4BCB), Color(0xFF412C88), Color(0xFF1C1539)),
    Smart(AppIcons.AutoAwesome, Color(0xFFB43274), Color(0xFF611F5F), Color(0xFF2A123A)),
    ;

    val brush: Brush
        get() = Brush.linearGradient(listOf(start, middle, ink))
}

internal enum class LibrarySort(
    val label: String,
) {
    RECENT("Ajoutés récemment"),
    TITLE("De A à Z"),
    ARTIST("Artiste"),
    YEAR("Année"),
}

internal class LibraryOrder(
    val sort: LibrarySort,
    val reversed: Boolean,
) {
    fun <T> apply(
        items: List<T>,
        title: (T) -> String,
        artist: (T) -> String = { "" },
        year: (T) -> Int = { 0 },
    ): List<T> {
        val sorted =
            when (sort) {
                LibrarySort.RECENT -> items
                LibrarySort.TITLE -> items.sortedBy { title(it).lowercase() }
                LibrarySort.ARTIST -> items.sortedBy { artist(it).lowercase() }
                LibrarySort.YEAR -> items.sortedByDescending { year(it) }
            }
        return if (reversed) sorted.reversed() else sorted
    }

    fun songs(items: List<SavedSong>): List<SavedSong> = apply(items, title = { it.title }, artist = { song -> song.artists.joinToString { it.name } })

    fun albums(items: List<SavedAlbum>): List<SavedAlbum> =
        apply(items, title = { it.title }, artist = { album -> album.artists.joinToString { it.name } }, year = { it.year ?: 0 })

    fun artists(items: List<FollowedArtist>): List<FollowedArtist> = apply(items, title = { it.name })

    fun playlists(items: List<SavedPlaylist>): List<SavedPlaylist> = apply(items, title = { it.title })
}

@Composable
internal fun rememberLibraryOrder(section: LibrarySection): LibraryOrder {
    val settings by LocalSettings.current.settings.collectAsState()
    val saved = settings.librarySorts[section.name].orEmpty()
    return remember(saved) {
        LibraryOrder(
            sort = LibrarySort.entries.firstOrNull { it.name == saved.removeSuffix("-") } ?: LibrarySort.RECENT,
            reversed = saved.endsWith("-"),
        )
    }
}

@Composable
internal fun rememberLibraryGrid(section: LibrarySection): Boolean {
    val settings by LocalSettings.current.settings.collectAsState()
    return section.name !in settings.libraryLists
}

internal fun durationText(seconds: Int): String? {
    val minutes = seconds / 60
    val hours = minutes / 60
    return when {
        seconds <= 0 -> null
        hours >= 24 -> "${hours / 24} j ${hours % 24} h"
        hours > 0 -> "$hours h ${minutes % 60} min"
        else -> "${minutes.coerceAtLeast(1)} min"
    }
}

internal fun songsSummary(songs: List<SavedSong>): String =
    listOfNotNull(songsText(songs.size), durationText(songs.sumOf { it.duration ?: 0 })).joinToString("  •  ")

internal fun elapsedText(
    since: Long,
    now: Long,
): String? {
    val minutes = (now - since) / 60_000
    return when {
        since <= 0L || minutes < 0 -> null
        minutes < 1 -> "à l'instant"
        minutes < 60 -> "$minutes min"
        minutes < 1_440 -> "${minutes / 60} h"
        else -> "${minutes / 1_440} j"
    }
}

@Composable
internal fun LibraryBackBar(
    onBack: () -> Unit,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.clip(CircleShape).background(libraryTileColor()).clickable(onClick = onBack).height(48.dp).padding(start = 12.dp, end = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.Back, contentDescription = "Retour", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(24.dp))
            Text("Bibliothèque", color = MaterialTheme.colorScheme.onBackground, fontSize = 16.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
        }
        if (actions != null) {
            Row(Modifier.clip(CircleShape).background(libraryTileColor()).height(48.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    }
}

@Composable
internal fun LibraryBarAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(24.dp))
    }
}

/** Filters the page's songs while the list stays in place. */
@Composable
internal fun LibrarySearchField(
    query: String,
    onQuery: (String) -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        placeholder = { Text("Rechercher ici") },
        leadingIcon = { Icon(AppIcons.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
        shape = CircleShape,
        modifier = Modifier.fillMaxWidth().padding(horizontal = LibraryGutter, vertical = 4.dp),
    )
}

internal fun List<SavedSong>.matching(query: String): List<SavedSong> {
    val wanted = query.trim()
    if (wanted.isEmpty()) return this
    return filter { song -> song.title.contains(wanted, ignoreCase = true) || song.artists.any { it.name.contains(wanted, ignoreCase = true) } || song.albumName?.contains(wanted, ignoreCase = true) == true }
}

@Composable
internal fun LibraryHeading(
    title: String,
    subtitle: String? = null,
) {
    Column(Modifier.fillMaxWidth().padding(start = LibraryGutter, end = LibraryGutter, top = 4.dp, bottom = 10.dp)) {
        Text(
            title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 30.sp,
            lineHeight = 38.sp,
            letterSpacing = (-0.6).sp,
            fontWeight = FontWeight.Bold,
        )
        if (subtitle != null) Text(subtitle, color = librarySecondaryTextColor(), fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp)
    }
}

@Composable
internal fun LibraryHero(
    style: LibraryHeroStyle,
    title: String,
    subtitle: String,
    covers: List<String>,
    onPlay: (() -> Unit)?,
    onShuffle: (() -> Unit)?,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Column(
        Modifier
            .padding(horizontal = LibraryGutter, vertical = 4.dp)
            .fillMaxWidth()
            .clip(HeroShape)
            .background(style.brush)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    Icon(style.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Text(
                    title,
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
                    subtitle,
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    letterSpacing = 0.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (covers.isNotEmpty()) TiltedCovers(covers)
        }
        if (onPlay != null || onShuffle != null || actions != null) {
            Row(
                Modifier.padding(top = 16.dp).widthIn(max = 460.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                onPlay?.let { HeroButton(AppIcons.Play, "Lire", Color.White, style.ink, Modifier.weight(1f), it) }
                onShuffle?.let { HeroButton(AppIcons.Shuffle, "Aléatoire", Color.Black.copy(alpha = 0.28f), Color.White, Modifier.weight(1f), it) }
                actions?.invoke(this)
            }
        }
    }
}

@Composable
internal fun TiltedCovers(
    covers: List<String>,
    modifier: Modifier = Modifier,
) {
    Box(modifier.size(width = 142.dp, height = 104.dp)) {
        covers.getOrNull(1)?.let { Thumbnail(it, 76.dp, Modifier.align(Alignment.CenterStart).offset(x = 6.dp).rotate(-9f), RoundedCornerShape(12.dp)) }
        covers.getOrNull(0)?.let { Thumbnail(it, 88.dp, Modifier.align(Alignment.CenterEnd).offset(x = (-8).dp).rotate(6f), RoundedCornerShape(12.dp)) }
    }
}

@Composable
private fun HeroButton(
    icon: ImageVector,
    label: String,
    container: Color,
    content: Color,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier.height(46.dp).clip(CircleShape).background(container).clickable(onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Text(label, color = content, fontSize = 15.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
internal fun LibraryHeroAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Box(Modifier.size(46.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.28f)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

@Composable
internal fun <T> LibraryPills(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = LibraryGutter, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(options) { (value, label) -> LibraryPill(label, value == selected) { onSelect(value) } }
    }
}

@Composable
internal fun LibraryPill(
    label: String,
    selected: Boolean,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (selected) scheme.primaryContainer else libraryTileColor())
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Text(
            label,
            color = if (selected) scheme.onPrimaryContainer else scheme.onBackground,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
internal fun LibraryControls(
    section: LibrarySection,
    sorts: List<LibrarySort>,
    canChangeView: Boolean = false,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val settings = LocalSettings.current
    val order = rememberLibraryOrder(section)
    val isGrid = rememberLibraryGrid(section)
    val primary = MaterialTheme.colorScheme.primary
    var expanded by remember { mutableStateOf(false) }
    val choose: (LibrarySort, Boolean) -> Unit = { sort, reversed ->
        settings.update { it.copy(librarySorts = it.librarySorts + (section.name to sort.name + if (reversed) "-" else "")) }
    }
    Row(
        Modifier.fillMaxWidth().padding(start = LibraryGutter - 10.dp, end = LibraryGutter - 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Row(
                Modifier.padding(start = 10.dp, end = 4.dp).clip(CircleShape).background(libraryTileColor()).clickable { expanded = true }.height(42.dp).padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val ink = MaterialTheme.colorScheme.onBackground
                Icon(AppIcons.Sort, contentDescription = null, tint = primary, modifier = Modifier.size(18.dp))
                Text(order.sort.label, color = ink, fontSize = 14.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium)
                Icon(AppIcons.ExpandMore, contentDescription = "Trier", tint = ink, modifier = Modifier.size(20.dp))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                sorts.forEach { sort ->
                    DropdownMenuItem(
                        text = { Text(sort.label) },
                        trailingIcon = { if (sort == order.sort) Icon(AppIcons.Check, contentDescription = null, tint = primary, modifier = Modifier.size(20.dp)) },
                        onClick = {
                            expanded = false
                            choose(sort, false)
                        },
                    )
                }
            }
        }
        LibraryRoundButton(if (order.reversed) AppIcons.ArrowUp else AppIcons.ArrowDown, "Inverser l'ordre") { choose(order.sort, !order.reversed) }
        Box(Modifier.weight(1f))
        trailing()
        if (canChangeView) {
            LibraryRoundButton(if (isGrid) AppIcons.ListView else AppIcons.GridView, if (isGrid) "Afficher en liste" else "Afficher en grille") {
                settings.update { it.copy(libraryLists = if (isGrid) it.libraryLists + section.name else it.libraryLists - section.name) }
            }
        }
    }
}

@Composable
internal fun LibraryRoundButton(
    icon: ImageVector,
    label: String,
    filled: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .padding(horizontal = 4.dp)
            .size(42.dp)
            .clip(CircleShape)
            .background(if (filled) scheme.primary else libraryTileColor())
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = if (filled) scheme.onPrimary else scheme.onBackground, modifier = Modifier.size(21.dp))
    }
}

internal class LibraryGridSize(
    val columns: Int,
    val cell: Dp,
)

@Composable
internal fun rememberLibraryGridSize(minCell: Dp): LibraryGridSize {
    val pixels = LocalWindowInfo.current.containerSize.width
    val available = with(LocalDensity.current) { pixels.toDp() } - LibraryGutter * 2
    val columns = ((available + GridSpacing) / (minCell + GridSpacing)).toInt().coerceAtLeast(2)
    return LibraryGridSize(columns, (available - GridSpacing * (columns - 1)) / columns)
}

internal fun <T> LazyListScope.libraryGrid(
    items: List<T>,
    columns: Int,
    key: (T) -> String,
    card: @Composable (T) -> Unit,
) {
    items(items.chunked(columns), key = { row -> "grid-${key(row.first())}" }) { row ->
        Row(
            Modifier.fillMaxWidth().padding(start = LibraryGutter, end = LibraryGutter, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(GridSpacing),
        ) { row.forEach { card(it) } }
    }
}

@Composable
internal fun LibraryCollectionRow(
    title: String,
    subtitle: String,
    cover: String?,
    shape: Shape = RoundedCornerShape(12.dp),
    onPlay: (() -> Unit)? = null,
    item: YTItem? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .padding(horizontal = LibraryGutter - 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .itemClickable(item, onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(cover, 60.dp, shape = shape)
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 15.5.sp,
                lineHeight = 21.sp,
                letterSpacing = 0.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(subtitle, color = librarySecondaryTextColor(), fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onPlay != null) {
            val primary = MaterialTheme.colorScheme.primary
            PlayBadge(38.dp, primary.copy(alpha = 0.16f), primary, onPlay)
        }
    }
}

@Composable
internal fun LibraryEmpty(
    icon: ImageVector,
    text: String,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(libraryTileColor()), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        }
        Text(text, color = librarySecondaryTextColor(), fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = 0.sp, textAlign = TextAlign.Center)
    }
}

internal fun LazyListScope.libraryHeroItem(
    style: LibraryHeroStyle,
    title: String,
    songs: List<SavedSong>,
    player: PlayerController,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    item(key = "hero") {
        val covers = songs.take(COVER_CANDIDATES).mapNotNull { albumCover(it.albumId, it.thumbnail) }.filter { it.isNotBlank() }.distinct().take(2)
        val play: (List<SavedSong>) -> Unit = { list -> player.playQueue(list.map { it.toSongItem() }, 0, title = title) }
        LibraryHero(
            style = style,
            title = title,
            subtitle = songsSummary(songs),
            covers = covers,
            onPlay = if (songs.isEmpty()) null else ({ play(songs) }),
            onShuffle = if (songs.isEmpty()) null else ({ play(songs.shuffled()) }),
            actions = actions,
        )
    }
}

internal fun LazyListScope.librarySongs(
    songs: List<SavedSong>,
    currentId: String?,
    title: String,
    player: PlayerController,
    numbered: Boolean = false,
    actions: ((SavedSong) -> List<SongMenuAction>)? = null,
    note: (SavedSong) -> String? = { song -> song.duration?.takeIf { it > 0 }?.let { formatDuration(it * 1000L) } },
) {
    itemsIndexed(songs, key = { _, song -> "$title-${song.id}" }) { index, song ->
        val menu = LocalSongMenuWith.current
        SongRow(
            song = song.toSongItem(),
            onMore = if (actions != null && menu != null) ({ menu(song.toSongItem(), actions(song), null) }) else null,
            isCurrent = currentId == song.id,
            onClick = { player.playQueue(songs.map { it.toSongItem() }, index, title = title) },
            modifier = Modifier.padding(horizontal = 4.dp),
            note = note(song),
            index = if (numbered) index + 1 else null,
        )
    }
}
