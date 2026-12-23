/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * "Discover" page of the Podcasts tab: the spotlight, themes, chart,
 * publishers and shelves, and the page that opens one of them in full.
 */

package moe.rukamori.archivetune.ui.screens.podcast

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.podcast.PodcastArea
import moe.rukamori.archivetune.podcast.PodcastShelves
import moe.rukamori.archivetune.podcast.PodcastShow
import moe.rukamori.archivetune.podcast.PodcastTheme
import moe.rukamori.archivetune.podcast.PublisherShelf
import moe.rukamori.archivetune.ui.screens.HomeShimmerBox
import kotlin.math.absoluteValue

private const val SPOTLIGHT_COUNT = 10
private const val CHART_COUNT = 24
private const val CHART_ROWS = 3
private const val SHELF_COUNT = 12

/** Swiping goes round: the pager starts in the middle of this many tours. */
private const val SPOTLIGHT_TOURS = 200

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
    // Québec has no chart: a rank there would be invented.
    val ranked = area != PodcastArea.QUEBEC
    val top = shows.take(SPOTLIGHT_COUNT)
    if (top.isNotEmpty()) {
        item(key = "spotlight_${area.name}", contentType = "spotlight") {
            if (tv) {
                TvSpotlight(top, spotlit?.takeIf { it in top } ?: top.first(), area, ranked, french, returnTo, actions)
            } else {
                Spotlight(top, area, ranked, french, followedIds, fetching, actions)
            }
        }
    }

    item(key = "themes_title", contentType = "title") { SectionTitle(stringResource(R.string.podcasts_themes)) }
    item(key = "theme_tiles", contentType = "themes") {
        ThemeTiles(remember(shows) { PodcastShelves.themeCovers(shows) }, french, tv, returnTo) { theme ->
            actions.openCollection("tile_${theme.name}", Collections.of(theme))
        }
    }

    // What the spotlight already shows is not repeated, except in a chart, which starts at its first.
    val chart = if (ranked) shows.take(CHART_COUNT) else shows.drop(SPOTLIGHT_COUNT).take(CHART_COUNT)
    if (chart.isNotEmpty()) {
        item(key = "chart_title", contentType = "title") {
            SectionTitle(
                stringResource(if (ranked) R.string.podcasts_top else R.string.podcasts_quebec),
                onSeeAll = { actions.openCollection("chart_all", Collections.ALL) }.takeIf { !tv },
            )
        }
        item(key = "chart_${area.name}", contentType = "chart") {
            ChartColumns(chart, ranked, french, tv, followedIds, returnTo, actions)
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
                    PublisherCard(publisher, tv, returnTo) {
                        actions.openCollection("publisher_${publisher.name}", Collections.of(publisher))
                    }
                }
            }
        }
    }

    PodcastShelves.themes(shows).forEach { shelf ->
        val collection = Collections.of(shelf.theme)
        val key = "shelf_${shelf.theme.name}"
        item(key = "${key}_title", contentType = "title") {
            SectionTitle(
                text = shelf.theme.label(french),
                accent = shelf.theme.tileColor,
                onSeeAll = { actions.openCollection("${key}_all", collection) }.takeIf { !tv },
            )
        }
        item(key = key, contentType = "covers") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = PagePadding, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(shelf.shows.take(SHELF_COUNT), key = { it.id }) { show ->
                    CoverCard(show, 132.dp, tv, returnTo, "${key}_${show.id}", onFocus = { actions.spotlight(show) }) {
                        actions.open(key, show)
                    }
                }
                if (tv) {
                    item(key = "all") { SeeAllCard(132.dp, returnTo, "${key}_all") { actions.openCollection("${key}_all", collection) } }
                }
            }
        }
    }
}

@Composable
internal fun SectionTitle(
    text: String,
    accent: Color? = null,
    details: String? = null,
    onSeeAll: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = PagePadding, end = 4.dp, top = 16.dp, bottom = 4.dp),
    ) {
        if (accent != null) {
            Box(Modifier.padding(end = 12.dp).width(4.dp).height(24.dp).clip(CircleShape).background(accent))
        }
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
            HomeShimmerBox(Modifier.size(232.dp), RoundedCornerShape(28.dp))
            HomeShimmerBox(Modifier.padding(top = 24.dp, bottom = 40.dp).width(200.dp).height(24.dp))
        }
        RowSkeletons(5)
    }
}

@Composable
private fun kicker(
    show: PodcastShow,
    rank: Int,
    area: PodcastArea,
    ranked: Boolean,
    french: Boolean,
): String =
    if (ranked) {
        stringResource(R.string.podcasts_rank_in, rank, area.label(french))
    } else {
        show.theme?.label(french) ?: stringResource(R.string.podcasts_featured)
    }

/** The first shows, one at a time: covers that turn under the finger, and what can be done with the one in front. */
@Composable
private fun Spotlight(
    shows: List<PodcastShow>,
    area: PodcastArea,
    ranked: Boolean,
    french: Boolean,
    followedIds: Set<String>,
    fetching: String?,
    actions: DiscoverActions,
) {
    val pagerState = rememberPagerState(initialPage = shows.size * (SPOTLIGHT_TOURS / 2)) { shows.size * SPOTLIGHT_TOURS }
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(actions)
    LaunchedEffect(pagerState, shows) {
        snapshotFlow { pagerState.settledPage }.collect { latest.spotlight(shows[it % shows.size]) }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cover = (maxWidth * 0.6f).coerceIn(180.dp, 280.dp)
            HorizontalPager(
                state = pagerState,
                pageSize = PageSize.Fixed(cover),
                contentPadding = PaddingValues(horizontal = (maxWidth - cover) / 2),
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 20.dp),
            ) { page ->
                val show = shows[page % shows.size]
                Box(
                    Modifier
                        .zIndex(if (page == pagerState.currentPage) 1f else 0f)
                        .graphicsLayer {
                            val away = (page - pagerState.currentPage) - pagerState.currentPageOffsetFraction
                            val turn = away.coerceIn(-1f, 1f)
                            val distance = away.absoluteValue.coerceAtMost(1f)
                            cameraDistance = 14f * density
                            rotationY = turn * -34f
                            scaleX = 1f - 0.2f * distance
                            scaleY = scaleX
                            alpha = 1f - 0.35f * distance
                            translationX = -turn * size.width * 0.09f
                        },
                ) {
                    PodcastCover(
                        url = show.artwork,
                        corner = 28.dp,
                        pixels = 600,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .shadow(20.dp, RoundedCornerShape(28.dp))
                                .clip(RoundedCornerShape(28.dp))
                                .clickable(onClickLabel = stringResource(R.string.podcasts_open_show)) {
                                    if (page == pagerState.currentPage) {
                                        actions.open("spotlight", show)
                                    } else {
                                        scope.launch { pagerState.animateScrollToPage(page) }
                                    }
                                },
                    )
                }
            }
        }
        val index = pagerState.currentPage % shows.size
        AnimatedContent(
            targetState = index,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
            label = "spotlight",
        ) { shown ->
            val show = shows[shown.coerceAtMost(shows.lastIndex)]
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
            ) {
                Text(
                    text = kicker(show, shown + 1, area, ranked, french).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = show.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    text = show.author,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(top = 16.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        modifier =
                            Modifier
                                .heightIn(min = 52.dp)
                                .widthIn(min = 208.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .clickable { actions.playLatest(show) }
                                .padding(horizontal = 24.dp),
                    ) {
                        if (fetching == show.id) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.play),
                                contentDescription = stringResource(R.string.play),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Text(
                            text = stringResource(R.string.podcasts_latest_episode),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            maxLines = 1,
                        )
                    }
                    FollowButton(show.id in followedIds, 52.dp) { actions.toggleFollow(show) }
                }
            }
        }
    }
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
    area: PodcastArea,
    ranked: Boolean,
    french: Boolean,
    returnTo: MutableState<String?>,
    actions: DiscoverActions,
) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.fillMaxWidth().height(108.dp).padding(horizontal = PagePadding), verticalArrangement = Arrangement.Bottom) {
            Text(
                text = kicker(current, shows.indexOf(current) + 1, area, ranked, french).uppercase(),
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
                text = current.author,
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

/** Theme names over their color, with the cover of one of their shows sliding out of the corner. */
@Composable
private fun ThemeTiles(
    covers: Map<PodcastTheme, String>,
    french: Boolean,
    tv: Boolean,
    returnTo: MutableState<String?>,
    onSelect: (PodcastTheme) -> Unit,
) {
    // Two rows: twice the themes in view for the same height.
    val columns = remember { PodcastTheme.entries.chunked(2) }
    LazyRow(
        contentPadding = PaddingValues(horizontal = PagePadding, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(columns, key = { it.first().name }) { pair ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { theme ->
                    val color = theme.tileColor
                    Box(
                        Modifier
                            .width(168.dp)
                            .height(88.dp)
                            .returnFocus(tv, returnTo, "tile_${theme.name}")
                            .podcastClickable(tv, 20.dp) { onSelect(theme) }
                            .background(Brush.linearGradient(listOf(lerp(color, Color.White, 0.08f), lerp(color, Color.Black, 0.45f)))),
                    ) {
                        covers[theme]?.let { cover ->
                            PodcastArtwork(
                                url = cover,
                                size = 68.dp,
                                corner = 10.dp,
                                modifier =
                                    Modifier
                                        .align(Alignment.BottomEnd)
                                        .offset(x = 14.dp, y = 12.dp)
                                        .rotate(18f)
                                        .shadow(8.dp, RoundedCornerShape(10.dp)),
                            )
                        }
                        Text(
                            text = theme.label(french),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = OnTile,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.TopStart).padding(12.dp).widthIn(max = 116.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Three shows in each column: a long list that takes little height. */
@Composable
private fun ChartColumns(
    shows: List<PodcastShow>,
    ranked: Boolean,
    french: Boolean,
    tv: Boolean,
    followedIds: Set<String>,
    returnTo: MutableState<String?>,
    actions: DiscoverActions,
) {
    val columns = remember(shows) { shows.withIndex().chunked(CHART_ROWS) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // The next column shows its edge: the row says that it goes on.
        val width = (maxWidth - 56.dp).coerceAtMost(if (tv) 340.dp else 360.dp)
        val rowState = rememberLazyListState()
        LazyRow(
            state = rowState,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            flingBehavior = rememberSnapFlingBehavior(rowState),
        ) {
            items(columns, key = { it.first().value.id }) { column ->
                Column(Modifier.width(width)) {
                    column.forEach { (index, show) ->
                        ShowRow(
                            show = show,
                            rank = if (ranked) index + 1 else null,
                            followed = show.id in followedIds,
                            returnTo = returnTo,
                            returnKey = "chart_${show.id}",
                            french = french,
                            tv = tv,
                            onFocus = { actions.spotlight(show) },
                            onToggleFollow = { actions.toggleFollow(show) },
                            onClick = { actions.open("chart", show) },
                        )
                    }
                }
            }
            if (tv) {
                item(key = "all") {
                    Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                        SeeAllCard(132.dp, returnTo, "chart_all") { actions.openCollection("chart_all", Collections.ALL) }
                    }
                }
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
private fun PublisherCard(
    publisher: PublisherShelf,
    tv: Boolean,
    returnTo: MutableState<String?>,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .width(172.dp)
                .returnFocus(tv, returnTo, "publisher_${publisher.name}")
                .podcastClickable(tv, 24.dp, onClick = onClick)
                .background(glass(0.06f))
                .padding(12.dp),
    ) {
        FannedCovers(remember(publisher) { publisher.shows.map { it.artwork } }, 76.dp)
        Text(
            text = publisher.name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            text = pluralStringResource(R.plurals.podcasts_count, publisher.shows.size, publisher.shows.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** Every show of a theme, of a publisher or of the country, as a wall of covers. */
@Composable
internal fun CollectionPage(
    title: String,
    state: ShowsState,
    ranked: Boolean,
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
    // The remote starts on the first cover, unless it comes back from one of them.
    val first = remember { FocusRequester() }
    val enters = remember { tv && returnTo.value == null }
    LaunchedEffect(shows.isNotEmpty()) {
        if (!enters || shows.isEmpty()) return@LaunchedEffect
        delay(RETURN_FOCUS_DELAY_MS)
        runCatching { first.requestFocus() }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(if (tv) 132.dp else 104.dp),
        state = gridState,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
            CollectionHeader(title, shows, tv, onBack)
        }
        when (state) {
            ShowsState.Loading ->
                items(12, contentType = { "skeleton" }) {
                    HomeShimmerBox(Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(16.dp))
                }

            ShowsState.Failed -> item(key = "failed", span = { GridItemSpan(maxLineSpan) }) { LoadFailed(onRetry) }

            is ShowsState.Loaded -> {
                if (shows.isEmpty()) {
                    item(key = "none", span = { GridItemSpan(maxLineSpan) }) { Message(R.string.podcasts_nothing_found) }
                }
                itemsIndexed(shows, key = { _, show -> show.id }, contentType = { _, _ -> "cover" }) { index, show ->
                    WallCover(
                        show = show,
                        rank = if (ranked) index + 1 else null,
                        followed = show.id in followedIds,
                        tv = tv,
                        modifier =
                            (if (index == 0) Modifier.focusRequester(first) else Modifier)
                                .returnFocus(tv, returnTo, "collection_${show.id}"),
                        onFocus = { actions.spotlight(show) },
                        onToggleFollow = { actions.toggleFollow(show) },
                        onClick = { actions.open("collection", show) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CollectionHeader(
    title: String,
    shows: List<PodcastShow>,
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
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        ) {
            FannedCovers(remember(shows) { shows.map { it.artwork }.filter { it.isNotBlank() }.take(3) }, if (tv) 104.dp else 88.dp)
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
                        text = pluralStringResource(R.plurals.podcasts_count, shows.size, shows.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WallCover(
    show: PodcastShow,
    rank: Int?,
    followed: Boolean,
    tv: Boolean,
    modifier: Modifier,
    onFocus: () -> Unit,
    onToggleFollow: () -> Unit,
    onClick: () -> Unit,
) {
    Column(modifier.podcastClickable(tv, 16.dp, onFocus, onClick)) {
        Box {
            PodcastCover(show.artwork, 16.dp, 400, Modifier.fillMaxWidth().aspectRatio(1f))
            if (rank != null) {
                Text(
                    text = rank.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = OnTile,
                    modifier =
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.68f))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            // The remote follows from the show's page: it cannot reach a button inside a card.
            if (!tv || followed) {
                Box(
                    contentAlignment = Alignment.TopEnd,
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(48.dp)
                            .then(if (tv) Modifier else Modifier.clip(CircleShape).clickable(onClick = onToggleFollow))
                            .padding(6.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(if (followed) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.6f)),
                    ) {
                        Icon(
                            painter = painterResource(if (followed) R.drawable.done else R.drawable.add),
                            contentDescription = stringResource(if (followed) R.string.podcasts_unfollow else R.string.podcasts_follow),
                            tint = if (followed) MaterialTheme.colorScheme.onPrimary else OnTile,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        Text(
            text = show.title,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = if (tv) 8.dp else 4.dp, end = if (tv) 8.dp else 4.dp, top = 8.dp, bottom = 4.dp),
        )
    }
}
