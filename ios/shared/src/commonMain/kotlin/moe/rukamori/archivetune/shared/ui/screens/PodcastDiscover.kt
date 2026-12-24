/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * "Discover" page of the Podcasts tab, one section for each way to look: what
 * stands out, categories, popular shows, publishers, new episodes. Each opens
 * the full list of its shows, which can be filtered and sorted. Same as Android's.
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.shared.podcast.PodcastArea
import moe.rukamori.archivetune.shared.podcast.PodcastShelves
import moe.rukamori.archivetune.shared.podcast.PodcastShow
import moe.rukamori.archivetune.shared.podcast.PodcastSort
import moe.rukamori.archivetune.shared.podcast.PodcastTheme
import moe.rukamori.archivetune.shared.podcast.PodcastsModel
import moe.rukamori.archivetune.shared.podcast.PublisherShelf
import moe.rukamori.archivetune.shared.podcast.ShowsState
import moe.rukamori.archivetune.shared.podcast.ShowsView
import moe.rukamori.archivetune.shared.ui.AppIcons
import kotlin.time.Clock

private const val FEATURED_COUNT = 6
private const val RECENT_COUNT = 12
private const val BOOK_COUNT = 15
private const val THEME_ROWS = 4
private val ThemeTileWidth = 164.dp

/** What the shelves need from the page. */
@Immutable
internal class DiscoverActions(
    val open: (PodcastShow) -> Unit,
    val openCollection: (String) -> Unit,
    val toggleFollow: (PodcastShow) -> Unit,
    val playLatest: (PodcastShow) -> Unit,
    /** The cover that lights the page. */
    val spotlight: (PodcastShow) -> Unit,
)

/** A page opened from "Discover", as the name kept while the app is away. */
internal object Collections {
    const val ALL = "all"

    /** Every show too, the last updated first. */
    const val RECENT = "recent"
    const val BOOKS = "books"
    private const val THEME = "theme:"
    private const val PUBLISHER = "publisher:"

    fun of(theme: PodcastTheme): String = THEME + theme.name

    fun of(publisher: PublisherShelf): String = PUBLISHER + publisher.name

    fun theme(collection: String?): PodcastTheme? =
        collection?.takeIf { it.startsWith(THEME) }?.let { name -> PodcastTheme.entries.firstOrNull { it.name == name.removePrefix(THEME) } }

    fun publisher(collection: String?): String? = collection?.takeIf { it.startsWith(PUBLISHER) }?.removePrefix(PUBLISHER)
}

internal fun LazyListScope.discover(
    state: ShowsState,
    books: List<PodcastShow>,
    area: PodcastArea,
    followedIds: Set<String>,
    fetching: String?,
    actions: DiscoverActions,
    onRetry: () -> Unit,
) {
    val shows =
        when (state) {
            ShowsState.Loading -> {
                item(key = "discover_loading", contentType = "loading") { DiscoverSkeleton() }
                return
            }

            ShowsState.Failed -> {
                item(key = "discover_failed", contentType = "failed") { LoadFailed(onRetry) }
                return
            }

            is ShowsState.Loaded -> state.shows
        }
    val now = Clock.System.now().epochSeconds

    val featured = PodcastShelves.featured(shows, FEATURED_COUNT)
    if (featured.isNotEmpty()) {
        item(key = "spotlight_${area.name}", contentType = "spotlight") {
            FeaturedCards(featured, followedIds, fetching, actions)
        }
    }

    item(key = "themes_title", contentType = "title") { SectionTitle("Catégories") }
    item(key = "themes", contentType = "themes") {
        ThemeGrid(shows) { actions.openCollection(Collections.of(it)) }
    }

    item(key = "chart_title", contentType = "title") {
        val quebec = area == PodcastArea.QUEBEC
        SectionTitle(
            text = if (quebec) "Populaires au Québec" else "Les plus écoutés",
            onSeeAll = { actions.openCollection(Collections.ALL) },
        )
    }
    itemsIndexed(shows.take(PodcastShelves.TOP_COUNT), key = { _, show -> "chart_${show.id}" }, contentType = { _, _ -> "show" }) { index, show ->
        // The row has its own 8 dp around it.
        Box(Modifier.padding(horizontal = PagePadding - 8.dp)) {
            ShowRow(
                show = show,
                rank = if (show.charted) index + 1 else null,
                followed = show.id in followedIds,
                onToggleFollow = { actions.toggleFollow(show) },
                onClick = { actions.open(show) },
            )
        }
    }

    if (books.isNotEmpty()) {
        item(key = "books_title", contentType = "title") {
            SectionTitle("Livres audio", details = "Gratuits sur OHdio", onSeeAll = { actions.openCollection(Collections.BOOKS) })
        }
        item(key = "books", contentType = "covers") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = PagePadding, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(books.take(BOOK_COUNT), key = { it.id }) { show ->
                    CoverCard(show, 132.dp) { actions.open(show) }
                }
            }
        }
    }

    val publishers = PodcastShelves.publishers(shows, area)
    if (publishers.size > 1) {
        item(key = "publishers_title", contentType = "title") { SectionTitle("Diffuseurs") }
        item(key = "publishers", contentType = "publishers") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = PagePadding, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(publishers, key = { it.name }) { publisher ->
                    PublisherCard(publisher) { actions.openCollection(Collections.of(publisher)) }
                }
            }
        }
    }

    val recent = PodcastShelves.recent(shows, now, RECENT_COUNT)
    if (recent.isNotEmpty()) {
        item(key = "recent_title", contentType = "title") {
            SectionTitle(
                text = "Mis à jour récemment",
                onSeeAll = { actions.openCollection(Collections.RECENT) },
            )
        }
        item(key = "recent", contentType = "covers") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = PagePadding, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(recent, key = { it.id }) { show ->
                    CoverCard(show, 132.dp) { actions.open(show) }
                }
            }
        }
    }
}

@Composable
internal fun SectionTitle(
    text: String,
    details: String? = null,
    onSeeAll: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = PagePadding, end = 4.dp, top = 16.dp, bottom = 4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!details.isNullOrBlank()) {
                Text(
                    text = details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onSeeAll != null) {
            TextButton(onClick = onSeeAll) {
                Text("Tout voir", maxLines = 1)
                Icon(AppIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
internal fun LoadFailed(onRetry: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 24.dp),
    ) {
        Text(
            text = "Les balados n'ont pas pu être chargés.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry) { Text("Réessayer") }
    }
}

@Composable
private fun DiscoverSkeleton() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
        SkeletonBox(
            Modifier.padding(start = PagePadding, end = PagePadding, bottom = 24.dp).fillMaxWidth().height(148.dp),
            RoundedCornerShape(28.dp),
        )
        RowSkeletons(5)
    }
}

/** What to try first, in cards of the height of a few rows: the categories stay in view under them. */
@Composable
private fun FeaturedCards(
    shows: List<PodcastShow>,
    followedIds: Set<String>,
    fetching: String?,
    actions: DiscoverActions,
) {
    val pagerState = rememberPagerState { shows.size }
    val latest by rememberUpdatedState(actions)
    LaunchedEffect(pagerState, shows) {
        snapshotFlow { pagerState.settledPage }.collect { page -> shows.getOrNull(page)?.let { latest.spotlight(it) } }
    }
    HorizontalPager(
        state = pagerState,
        // The next card shows its edge.
        contentPadding = PaddingValues(start = PagePadding, end = if (shows.size > 1) 40.dp else PagePadding, top = 8.dp, bottom = 4.dp),
        pageSpacing = 12.dp,
        key = { shows[it].id },
        modifier = Modifier.fillMaxWidth(),
    ) { page ->
        val show = shows[page]
        FeaturedCard(
            show = show,
            kicker = show.theme?.label(french = true) ?: "À la une",
            followed = show.id in followedIds,
            loading = fetching == show.id,
            onPlay = { actions.playLatest(show) },
            onToggleFollow = { actions.toggleFollow(show) },
            onClick = { actions.open(show) },
        )
    }
}

/** The card takes the colors of its cover, so its texts are always light on dark. */
@Composable
private fun FeaturedCard(
    show: PodcastShow,
    kicker: String,
    followed: Boolean,
    loading: Boolean,
    onPlay: () -> Unit,
    onToggleFollow: () -> Unit,
    onClick: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().roundedClickable(28.dp, onClick = onClick).background(Color(0xFF1B1D24))) {
        MeltedCover(show.artwork, Modifier.matchParentSize())
        Box(
            Modifier
                .matchParentSize()
                .background(Brush.linearGradient(listOf(Color.Black.copy(alpha = 0.38f), Color.Black.copy(alpha = 0.72f)))),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) {
            PodcastArtwork(show.artwork, 124.dp, 18.dp, Modifier.shadow(12.dp, RoundedCornerShape(18.dp)))
            Column(Modifier.weight(1f)) {
                Text(
                    text = kicker.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    color = OnTile.copy(alpha = 0.76f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = show.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = OnTile,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    text = show.hosts.ifBlank { show.author },
                    style = MaterialTheme.typography.bodySmall,
                    color = OnTile.copy(alpha = 0.76f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    CardButton("Écouter", OnTile, onPlay) {
                        if (loading) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = Color.Black, strokeWidth = 2.dp)
                        } else {
                            Icon(AppIcons.Play, contentDescription = null, tint = Color.Black, modifier = Modifier.size(20.dp))
                        }
                    }
                    CardButton(
                        label = if (followed) "Ne plus suivre" else "Suivre",
                        color = OnTile.copy(alpha = 0.2f),
                        onClick = onToggleFollow,
                    ) {
                        Icon(
                            imageVector = if (followed) AppIcons.Check else AppIcons.Add,
                            contentDescription = null,
                            tint = OnTile,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CardButton(
    label: String,
    color: Color,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(width = 56.dp, height = 40.dp)
                .clip(CircleShape)
                .background(color)
                .clickable(onClick = onClick)
                .semantics { contentDescription = label },
    ) { icon() }
}

@Composable
internal fun FollowButton(
    followed: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(size)
                .clip(CircleShape)
                .background(if (followed) colors.primary.copy(alpha = 0.2f) else glass(0.12f))
                .clickable(onClick = onClick),
    ) {
        Icon(
            imageVector = if (followed) AppIcons.Check else AppIcons.Add,
            contentDescription = if (followed) "Ne plus suivre" else "Suivre",
            tint = if (followed) colors.primary else colors.onSurface,
            modifier = Modifier.size(size * 0.46f),
        )
    }
}

/** Every theme at a glance: its name over its color, with the cover of one of its shows in the corner. */
@Composable
internal fun ThemeGrid(
    shows: List<PodcastShow>,
    onSelect: (PodcastTheme) -> Unit,
) {
    val covers = remember(shows) { PodcastShelves.themeCovers(shows) }
    val themes =
        remember(shows) {
            val counted = PodcastShelves.themes(shows).map { it.theme }
            counted + (PodcastTheme.entries - counted.toSet())
        }
    // Kept by the model: the page is drawn again when the theme closes.
    val expanded by PodcastsModel.shared.themesExpanded.collectAsState()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 4.dp)) {
        val columns = (maxWidth / ThemeTileWidth).toInt().coerceIn(2, 6)
        // The last tile opens the others.
        val shown = if (expanded) themes else themes.take(columns * THEME_ROWS - 1)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (shown + null).chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { theme ->
                        if (theme == null) {
                            MoreTile(expanded, Modifier.weight(1f)) { PodcastsModel.shared.themesExpanded.value = !expanded }
                        } else {
                            ThemeTile(
                                name = theme.label(french = true),
                                color = theme.tileColor,
                                cover = covers[theme],
                                modifier = Modifier.weight(1f),
                            ) { onSelect(theme) }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun ThemeTile(
    name: String,
    color: Color,
    cover: String?,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .height(64.dp)
            .roundedClickable(16.dp, onClick = onClick)
            .background(Brush.linearGradient(listOf(lerp(color, Color.White, 0.08f), lerp(color, Color.Black, 0.45f)))),
    ) {
        if (cover != null) {
            PodcastArtwork(
                url = cover,
                size = 56.dp,
                corner = 10.dp,
                modifier =
                    Modifier
                        .align(Alignment.CenterEnd)
                        .offset(x = 12.dp, y = 10.dp)
                        .rotate(18f)
                        .shadow(8.dp, RoundedCornerShape(10.dp)),
            )
        }
        Text(
            text = name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = OnTile,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp, end = 52.dp),
        )
    }
}

@Composable
private fun MoreTile(
    expanded: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.height(64.dp).roundedClickable(16.dp, onClick = onClick).background(glass()).padding(horizontal = 12.dp),
    ) {
        Text(
            text = if (expanded) "Réduire" else "Toutes les catégories",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(AppIcons.ExpandMore, contentDescription = null, modifier = Modifier.rotate(if (expanded) 180f else 0f))
    }
}

@Composable
internal fun PublisherCard(
    publisher: PublisherShelf,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            modifier
                .roundedClickable(18.dp, onClick = onClick)
                .background(glass())
                .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
    ) {
        PodcastArtwork(publisher.shows.first().artwork, 52.dp, 12.dp)
        Column(Modifier.widthIn(max = 200.dp)) {
            Text(
                text = publisher.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = showCount(publisher.shows.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

private class ShowFilter(
    val key: String,
    val label: String,
    val count: Int,
)

/** Every show of a theme, of a publisher or of the country, in rows that say what each one is. */
@Composable
internal fun CollectionPage(
    collection: String,
    title: String,
    state: ShowsState,
    area: PodcastArea,
    followedIds: Set<String>,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    actions: DiscoverActions,
) {
    val shows = (state as? ShowsState.Loaded)?.shows.orEmpty()
    // A theme is cut by publisher, books by kind, everything else by theme.
    val byPublisher = Collections.theme(collection) != null
    val books = collection == Collections.BOOKS
    val filters =
        remember(shows, byPublisher) {
            if (books) {
                PodcastShelves.genres(shows).map { (genre, count) -> ShowFilter(genre, genre, count) }
            } else if (byPublisher) {
                PodcastShelves.publishers(shows, area).map { ShowFilter(it.name, it.name, it.shows.size) }
            } else {
                PodcastShelves.themes(shows).map { ShowFilter(it.theme.name, it.theme.label(french = true), it.count) }
            }
        }
    // Kept by the model: the page is drawn again when one of its shows closes.
    val view =
        remember(collection) {
            val model = PodcastsModel.shared
            model.showsView?.takeIf { it.collection == collection }
                ?: ShowsView(collection, if (collection == Collections.RECENT) PodcastSort.RECENT else PodcastSort.POPULAR).also { model.showsView = it }
        }
    val filter by view.filter.collectAsState()
    val sort by view.sort.collectAsState()
    val shown =
        remember(shows, filter, sort, byPublisher) {
            val kept =
                when (val wanted = filter) {
                    null -> shows
                    else ->
                        shows.filter {
                            when {
                                books -> it.genre == wanted
                                byPublisher -> PodcastShelves.publisherName(it.author, area) == wanted
                                else -> wanted in it.themes
                            }
                        }
                }
            PodcastShelves.arranged(kept, sort)
        }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(320.dp),
        state = view.gridState,
        contentPadding = contentPadding,
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
            CollectionHeader(title, shows, books, onBack)
        }
        if (shows.size > 1) {
            item(key = "filters", span = { GridItemSpan(maxLineSpan) }, contentType = "filters") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "sort") { SortPill(sort) { view.sort.value = it } }
                    if (filters.size > 1) {
                        item(key = "all") { Pill(filter == null, "Tous") { view.filter.value = null } }
                        items(filters, key = { "filter_${it.key}" }) { entry ->
                            Pill(filter == entry.key, "${entry.label} ${entry.count}") { view.filter.value = entry.key.takeIf { it != filter } }
                        }
                    }
                }
            }
        }
        when (state) {
            ShowsState.Loading -> item(key = "loading", span = { GridItemSpan(maxLineSpan) }) { RowSkeletons(8) }

            ShowsState.Failed -> item(key = "failed", span = { GridItemSpan(maxLineSpan) }) { LoadFailed(onRetry) }

            is ShowsState.Loaded -> {
                if (shows.isEmpty()) {
                    item(key = "none", span = { GridItemSpan(maxLineSpan) }) { Message("Aucun balado trouvé.") }
                }
                itemsIndexed(shown, key = { _, show -> show.id }, contentType = { _, _ -> "show" }) { index, show ->
                    ShowRow(
                        show = show,
                        rank = (index + 1).takeIf { show.charted && sort == PodcastSort.POPULAR && filter == null && !byPublisherPage(collection) },
                        followed = show.id in followedIds,
                        dated = sort == PodcastSort.RECENT,
                        onToggleFollow = { actions.toggleFollow(show) },
                        onClick = { actions.open(show) },
                    )
                }
            }
        }
    }
}

/** A publisher's shows have places in the country's list, not in one of their own. */
private fun byPublisherPage(collection: String): Boolean = Collections.publisher(collection) != null

@Composable
private fun SortPill(
    sort: PodcastSort,
    onSelect: (PodcastSort) -> Unit,
) {
    fun label(entry: PodcastSort) =
        when (entry) {
            PodcastSort.POPULAR -> "Populaires"
            PodcastSort.RECENT -> "Plus récents"
            PodcastSort.NAME -> "De A à Z"
        }
    var expanded by remember { mutableStateOf(false) }
    Box {
        Pill(false, label(sort), icon = AppIcons.Filter) { expanded = true }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            PodcastSort.entries.forEach { entry ->
                DropdownMenuItem(
                    text = { Text(label(entry), fontWeight = if (entry == sort) FontWeight.Bold else null) },
                    onClick = {
                        expanded = false
                        onSelect(entry)
                    },
                )
            }
        }
    }
}

@Composable
private fun CollectionHeader(
    title: String,
    shows: List<PodcastShow>,
    books: Boolean,
    onBack: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth()) {
            IconButton(onClick = onBack) { Icon(AppIcons.Back, contentDescription = "Retour") }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
        ) {
            FannedCovers(remember(shows) { shows.map { it.artwork }.filter { it.isNotBlank() }.take(3) }, 72.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (shows.isNotEmpty()) {
                    Text(
                        text = if (books) "${shows.size} livre${if (shows.size > 1) "s" else ""} audio" else showCount(shows.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}
