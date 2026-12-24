/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * "Discover" page of the Podcasts tab, one section for each way to look: what
 * stands out, categories, popular shows, publishers, new episodes. Each opens
 * the full list of its shows, which can be filtered and sorted.
 */

package moe.rukamori.archivetune.ui.screens.podcast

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
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.podcast.PodcastArea
import moe.rukamori.archivetune.podcast.PodcastShelves
import moe.rukamori.archivetune.podcast.PodcastShow
import moe.rukamori.archivetune.podcast.PodcastSort
import moe.rukamori.archivetune.podcast.PodcastTheme
import moe.rukamori.archivetune.podcast.PublisherShelf
import moe.rukamori.archivetune.ui.screens.HomeShimmerBox

private const val FEATURED_COUNT = 6
private const val TV_CHART_COUNT = 15
private const val CHART_ROWS = 3
private const val RECENT_COUNT = 12
private const val BOOK_COUNT = 15
private const val THEME_ROWS = 4
private const val TV_THEME_ROWS = 2
private const val TV_THEME_COLUMNS = 5
private val ThemeTileWidth = 164.dp

/** What the shelves need from the page. */
@Immutable
internal class DiscoverActions(
    val open: (from: String, PodcastShow) -> Unit,
    val openCollection: (from: String, collection: String) -> Unit,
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
    french: Boolean,
    tv: Boolean,
    followedIds: Set<String>,
    fetching: String?,
    spotlit: PodcastShow?,
    returnTo: MutableState<String?>,
    actions: DiscoverActions,
    onRetry: () -> Unit,
) {
    val shows =
        when (state) {
            ShowsState.Loading -> {
                item(key = "discover_loading", contentType = "loading") { DiscoverSkeleton(tv) }
                return
            }

            ShowsState.Failed -> {
                item(key = "discover_failed", contentType = "failed") { LoadFailed(onRetry) }
                return
            }

            is ShowsState.Loaded -> state.shows
        }
    val now = System.currentTimeMillis() / 1000L

    val featured = PodcastShelves.featured(shows, FEATURED_COUNT)
    if (featured.isNotEmpty()) {
        item(key = "spotlight_${area.name}", contentType = "spotlight") {
            if (tv) {
                TvSpotlight(featured, spotlit?.takeIf { it in featured } ?: featured.first(), french, returnTo, actions)
            } else {
                FeaturedCards(featured, french, followedIds, fetching, actions)
            }
        }
    }

    item(key = "themes_title", contentType = "title") { SectionTitle(stringResource(R.string.podcasts_themes)) }
    item(key = "themes", contentType = "themes") {
        ThemeGrid(shows, french, tv, returnTo) { actions.openCollection("tile_${it.name}", Collections.of(it)) }
    }

    item(key = "chart_title", contentType = "title") {
        val quebec = area == PodcastArea.QUEBEC
        SectionTitle(
            text = stringResource(if (quebec) R.string.podcasts_top_quebec else R.string.podcasts_top),
            onSeeAll = { actions.openCollection("chart_all", Collections.ALL) }.takeIf { !tv },
        )
    }
    if (tv) {
        item(key = "chart_${area.name}", contentType = "chart") {
            ChartColumns(shows.take(TV_CHART_COUNT), french, followedIds, returnTo, actions)
        }
    } else {
        itemsIndexed(shows.take(PodcastShelves.TOP_COUNT), key = { _, show -> "chart_${show.id}" }, contentType = { _, _ -> "show" }) { index, show ->
            // The row has its own 8 dp around it.
            Box(Modifier.padding(horizontal = PagePadding - 8.dp)) {
                ShowRow(
                    show = show,
                    rank = if (show.charted) index + 1 else null,
                    followed = show.id in followedIds,
                    returnTo = returnTo,
                    returnKey = "chart_${show.id}",
                    french = french,
                    tv = false,
                    onToggleFollow = { actions.toggleFollow(show) },
                    onClick = { actions.open("chart", show) },
                )
            }
        }
    }

    if (books.isNotEmpty()) {
        item(key = "books_title", contentType = "title") {
            SectionTitle(
                text = stringResource(R.string.podcasts_books),
                details = stringResource(R.string.podcasts_books_free),
                onSeeAll = { actions.openCollection("books_all", Collections.BOOKS) }.takeIf { !tv },
            )
        }
        item(key = "books", contentType = "covers") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = PagePadding, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(books.take(BOOK_COUNT), key = { it.id }) { show ->
                    CoverCard(show, 132.dp, tv, returnTo, "book_${show.id}", onFocus = { actions.spotlight(show) }) {
                        actions.open("book", show)
                    }
                }
                if (tv) {
                    item(key = "all") {
                        SeeAllCard(132.dp, returnTo, "books_all") { actions.openCollection("books_all", Collections.BOOKS) }
                    }
                }
            }
        }
    }

    val publishers = PodcastShelves.publishers(shows, area)
    if (publishers.size > 1) {
        item(key = "publishers_title", contentType = "title") { SectionTitle(stringResource(R.string.podcasts_publishers)) }
        item(key = "publishers", contentType = "publishers") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = PagePadding, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(publishers, key = { it.name }) { publisher ->
                    PublisherCard(publisher, tv, Modifier.returnFocus(tv, returnTo, "publisher_${publisher.name}")) {
                        actions.openCollection("publisher_${publisher.name}", Collections.of(publisher))
                    }
                }
            }
        }
    }

    val recent = PodcastShelves.recent(shows, now, RECENT_COUNT)
    if (recent.isNotEmpty()) {
        item(key = "recent_title", contentType = "title") {
            SectionTitle(
                text = stringResource(R.string.podcasts_fresh),
                onSeeAll = { actions.openCollection("recent_all", Collections.RECENT) }.takeIf { !tv },
            )
        }
        item(key = "recent", contentType = "covers") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = PagePadding, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(recent, key = { it.id }) { show ->
                    CoverCard(show, 132.dp, tv, returnTo, "recent_${show.id}", onFocus = { actions.spotlight(show) }) {
                        actions.open("recent", show)
                    }
                }
                if (tv) {
                    item(key = "all") {
                        SeeAllCard(132.dp, returnTo, "recent_all") { actions.openCollection("recent_all", Collections.RECENT) }
                    }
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
                Text(stringResource(R.string.podcasts_see_all), maxLines = 1)
                Icon(painterResource(R.drawable.chevron_right), contentDescription = null, modifier = Modifier.size(20.dp))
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
            text = stringResource(R.string.podcasts_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry) { Text(stringResource(R.string.podcasts_retry)) }
    }
}

@Composable
private fun DiscoverSkeleton(tv: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
        if (!tv) {
            HomeShimmerBox(
                Modifier.padding(start = PagePadding, end = PagePadding, bottom = 24.dp).fillMaxWidth().height(148.dp),
                RoundedCornerShape(28.dp),
            )
        }
        RowSkeletons(5)
    }
}

/** What to try first, in cards of the height of a few rows: the categories stay in view under them. */
@Composable
private fun FeaturedCards(
    shows: List<PodcastShow>,
    french: Boolean,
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
            kicker = show.theme?.label(french) ?: stringResource(R.string.podcasts_featured),
            followed = show.id in followedIds,
            loading = fetching == show.id,
            onPlay = { actions.playLatest(show) },
            onToggleFollow = { actions.toggleFollow(show) },
            onClick = { actions.open("spotlight", show) },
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
    Box(Modifier.fillMaxWidth().podcastClickable(false, 28.dp, onClick = onClick).background(Color(0xFF1B1D24))) {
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
                    CardButton(stringResource(R.string.podcasts_listen), OnTile, onPlay) {
                        if (loading) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = Color.Black, strokeWidth = 2.dp)
                        } else {
                            Icon(painterResource(R.drawable.play), contentDescription = null, tint = Color.Black, modifier = Modifier.size(20.dp))
                        }
                    }
                    CardButton(
                        label = stringResource(if (followed) R.string.podcasts_unfollow else R.string.podcasts_follow),
                        color = OnTile.copy(alpha = 0.2f),
                        onClick = onToggleFollow,
                    ) {
                        Icon(
                            painter = painterResource(if (followed) R.drawable.done else R.drawable.add),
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
            painter = painterResource(if (followed) R.drawable.done else R.drawable.add),
            contentDescription = stringResource(if (followed) R.string.podcasts_unfollow else R.string.podcasts_follow),
            tint = if (followed) colors.primary else colors.onSurface,
            modifier = Modifier.size(size * 0.46f),
        )
    }
}

/** On TV, the cover under the remote is the one told about above, and lights the whole page. */
@Composable
private fun TvSpotlight(
    shows: List<PodcastShow>,
    current: PodcastShow,
    french: Boolean,
    returnTo: MutableState<String?>,
    actions: DiscoverActions,
) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.fillMaxWidth().height(108.dp).padding(horizontal = PagePadding), verticalArrangement = Arrangement.Bottom) {
            Text(
                text = (current.theme?.label(french) ?: stringResource(R.string.podcasts_featured)).uppercase(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
            Text(
                text = current.title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = current.hosts.ifBlank { current.author },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = PagePadding, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(shows, key = { it.id }) { show ->
                Box(
                    Modifier
                        .returnFocus(true, returnTo, "spotlight_${show.id}")
                        .podcastClickable(true, 16.dp, onFocus = { actions.spotlight(show) }) { actions.open("spotlight", show) },
                ) { PodcastArtwork(show.artwork, 148.dp, 16.dp) }
            }
        }
    }
}

/** Every theme at a glance: its name over its color, with the cover of one of its shows in the corner. */
@Composable
internal fun ThemeGrid(
    shows: List<PodcastShow>,
    french: Boolean,
    tv: Boolean,
    returnTo: MutableState<String?>,
    onSelect: (PodcastTheme) -> Unit,
) {
    val covers = remember(shows) { PodcastShelves.themeCovers(shows) }
    val themes =
        remember(shows) {
            val counted = PodcastShelves.themes(shows).map { it.theme }
            counted + (PodcastTheme.entries - counted.toSet())
        }
    var expanded by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 4.dp)) {
        val columns = if (tv) TV_THEME_COLUMNS else (maxWidth / ThemeTileWidth).toInt().coerceIn(2, 6)
        // The last tile opens the others.
        val shown = if (expanded) themes else themes.take(columns * (if (tv) TV_THEME_ROWS else THEME_ROWS) - 1)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (shown + null).chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { theme ->
                        if (theme == null) {
                            MoreTile(expanded, tv, Modifier.weight(1f)) { expanded = !expanded }
                        } else {
                            ThemeTile(
                                name = theme.label(french),
                                color = theme.tileColor,
                                cover = covers[theme],
                                tv = tv,
                                modifier = Modifier.weight(1f).returnFocus(tv, returnTo, "tile_${theme.name}"),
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
    tv: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .height(64.dp)
            .podcastClickable(tv, 16.dp, onClick = onClick)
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
    tv: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.height(64.dp).podcastClickable(tv, 16.dp, onClick = onClick).background(glass()).padding(horizontal = 12.dp),
    ) {
        Text(
            text = stringResource(if (expanded) R.string.podcasts_themes_less else R.string.podcasts_themes_all),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(painterResource(if (expanded) R.drawable.expand_less else R.drawable.expand_more), contentDescription = null)
    }
}

/** On TV, three shows in each column: a long list that takes little height. */
@Composable
private fun ChartColumns(
    shows: List<PodcastShow>,
    french: Boolean,
    followedIds: Set<String>,
    returnTo: MutableState<String?>,
    actions: DiscoverActions,
) {
    val columns = remember(shows) { shows.withIndex().chunked(CHART_ROWS) }
    LazyRow(contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
        items(columns, key = { it.first().value.id }) { column ->
            Column(Modifier.width(340.dp)) {
                column.forEach { (index, show) ->
                    ShowRow(
                        show = show,
                        rank = if (show.charted) index + 1 else null,
                        followed = show.id in followedIds,
                        returnTo = returnTo,
                        returnKey = "chart_${show.id}",
                        french = french,
                        tv = true,
                        onFocus = { actions.spotlight(show) },
                        onToggleFollow = { actions.toggleFollow(show) },
                        onClick = { actions.open("chart", show) },
                    )
                }
            }
        }
        item(key = "all") {
            Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                SeeAllCard(132.dp, returnTo, "chart_all") { actions.openCollection("chart_all", Collections.ALL) }
            }
        }
    }
}

/** Last card of a row on TV, where a button in the title would be out of the remote's way. */
@Composable
private fun SeeAllCard(
    size: Dp,
    returnTo: MutableState<String?>,
    returnKey: String,
    onClick: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.size(size).returnFocus(true, returnTo, returnKey).podcastClickable(true, 16.dp, onClick = onClick).background(glass()),
    ) {
        Icon(painterResource(R.drawable.chevron_right), contentDescription = null, modifier = Modifier.size(32.dp))
        Text(stringResource(R.string.podcasts_see_all), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
internal fun PublisherCard(
    publisher: PublisherShelf,
    tv: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            modifier
                .podcastClickable(tv, 18.dp, onClick = onClick)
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
                text = pluralStringResource(R.plurals.podcasts_count, publisher.shows.size, publisher.shows.size),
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
    french: Boolean,
    tv: Boolean,
    followedIds: Set<String>,
    returnTo: MutableState<String?>,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    actions: DiscoverActions,
) {
    val gridState = rememberLazyGridState()
    val shows = (state as? ShowsState.Loaded)?.shows.orEmpty()
    // A theme is cut by publisher, books by kind, everything else by theme.
    val byPublisher = Collections.theme(collection) != null
    val books = collection == Collections.BOOKS
    val filters =
        remember(shows, byPublisher, french) {
            if (books) {
                PodcastShelves.genres(shows).map { (genre, count) -> ShowFilter(genre, genre, count) }
            } else if (byPublisher) {
                PodcastShelves.publishers(shows, area).map { ShowFilter(it.name, it.name, it.shows.size) }
            } else {
                PodcastShelves.themes(shows).map { ShowFilter(it.theme.name, it.theme.label(french), it.count) }
            }
        }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf(if (collection == Collections.RECENT) PodcastSort.RECENT else PodcastSort.POPULAR) }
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
    // The remote starts on the first show, unless it comes back from one of them.
    val first = remember { FocusRequester() }
    val enters = remember { tv && returnTo.value == null }
    LaunchedEffect(shows.isNotEmpty()) {
        if (!enters || shows.isEmpty()) return@LaunchedEffect
        delay(RETURN_FOCUS_DELAY_MS)
        runCatching { first.requestFocus() }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(320.dp),
        state = gridState,
        contentPadding = contentPadding,
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
            CollectionHeader(title, shows, if (books) R.plurals.podcasts_book_count else R.plurals.podcasts_count, tv, onBack)
        }
        if (shows.size > 1) {
            item(key = "filters", span = { GridItemSpan(maxLineSpan) }, contentType = "filters") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "sort") { SortPill(sort, tv) { sort = it } }
                    if (filters.size > 1) {
                        item(key = "all") { Pill(filter == null, stringResource(R.string.podcasts_filter_all), tv) { filter = null } }
                        items(filters, key = { "filter_${it.key}" }) { entry ->
                            Pill(filter == entry.key, "${entry.label} ${entry.count}", tv) { filter = entry.key.takeIf { it != filter } }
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
                    item(key = "none", span = { GridItemSpan(maxLineSpan) }) { Message(R.string.podcasts_nothing_found) }
                }
                itemsIndexed(shown, key = { _, show -> show.id }, contentType = { _, _ -> "show" }) { index, show ->
                    Box(if (index == 0) Modifier.focusRequester(first) else Modifier) {
                        ShowRow(
                            show = show,
                            rank = (index + 1).takeIf { show.charted && sort == PodcastSort.POPULAR && filter == null && !byPublisherPage(collection) },
                            followed = show.id in followedIds,
                            returnTo = returnTo,
                            returnKey = "collection_${show.id}",
                            french = french,
                            tv = tv,
                            dated = sort == PodcastSort.RECENT,
                            onFocus = { actions.spotlight(show) },
                            onToggleFollow = { actions.toggleFollow(show) },
                            onClick = { actions.open("collection", show) },
                        )
                    }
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
    tv: Boolean,
    onSelect: (PodcastSort) -> Unit,
) {
    @Composable
    fun label(entry: PodcastSort) =
        stringResource(
            when (entry) {
                PodcastSort.POPULAR -> R.string.podcasts_order_popular
                PodcastSort.RECENT -> R.string.podcasts_order_recent
                PodcastSort.NAME -> R.string.podcasts_order_name
            },
        )
    if (tv) {
        // One press for the next order: a menu would cost the remote three.
        Pill(false, label(sort), true, icon = R.drawable.sort_alt) { onSelect(PodcastSort.entries[(sort.ordinal + 1) % PodcastSort.entries.size]) }
        return
    }
    var expanded by remember { mutableStateOf(false) }
    Box {
        Pill(false, label(sort), false, icon = R.drawable.sort_alt) { expanded = true }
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
    countRes: Int,
    tv: Boolean,
    onBack: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        if (!tv) {
            Box(Modifier.fillMaxWidth()) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.arrow_back), contentDescription = stringResource(R.string.podcasts_back))
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
        ) {
            FannedCovers(remember(shows) { shows.map { it.artwork }.filter { it.isNotBlank() }.take(3) }, if (tv) 88.dp else 72.dp)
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
                        text = pluralStringResource(countRes, shows.size, shows.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}
