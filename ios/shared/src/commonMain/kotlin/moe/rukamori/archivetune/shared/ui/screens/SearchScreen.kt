/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import moe.rukamori.archivetune.shared.covers.itemCover
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.SearchFilter
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.AlbumReleaseType
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.EpisodeItem
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.PodcastItem
import moe.rukamori.archivetune.shared.podcast.playItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.shared.catalog.AllResults
import moe.rukamori.archivetune.shared.catalog.SearchRanking
import moe.rukamori.archivetune.shared.catalog.SearchSection
import moe.rukamori.archivetune.shared.library.LocalLibrary
import kotlinx.coroutines.CancellationException
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.soundcloud.SoundCloud
import moe.rukamori.archivetune.shared.soundcloud.SoundCloudResults
import moe.rukamori.archivetune.shared.plex.LocalPlex
import moe.rukamori.archivetune.shared.plex.PlexSearchResult
import moe.rukamori.archivetune.shared.plex.PlexState
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.ErrorBox
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.SectionTitle
import moe.rukamori.archivetune.shared.ui.SongRow
import moe.rukamori.archivetune.shared.ui.Thumbnail
import moe.rukamori.archivetune.shared.ui.currentSongIdState
import moe.rukamori.archivetune.shared.ui.subtitleText

private enum class SearchTab(
    val label: String,
    val filter: SearchFilter?,
) {
    ALL("Tout", null),
    SONGS("Chansons", SearchFilter.FILTER_SONG),
    ALBUMS("Albums", SearchFilter.FILTER_ALBUM),
    ARTISTS("Artistes", SearchFilter.FILTER_ARTIST),
    PLAYLISTS("Playlists", SearchFilter.FILTER_FEATURED_PLAYLIST),
    COMMUNITY("Playlists de la communauté", SearchFilter.FILTER_COMMUNITY_PLAYLIST),
    VIDEOS("Vidéos", SearchFilter.FILTER_VIDEO),
    SOUNDCLOUD("SoundCloud", null),
}

private sealed interface SearchState {
    data object Idle : SearchState

    data object Loading : SearchState

    data class All(
        val results: AllResults,
    ) : SearchState

    data class Items(
        val items: List<YTItem>,
    ) : SearchState

    data class OnSoundCloud(
        val results: SoundCloudResults,
    ) : SearchState

    data class Error(
        val message: String,
    ) : SearchState
}

private data class LiveSuggestions(
    val queries: List<String> = emptyList(),
    val items: List<YTItem> = emptyList(),
)

private val ALL_FILTERS =
    listOf(
        "Chansons" to SearchFilter.FILTER_SONG,
        "Vidéos" to SearchFilter.FILTER_VIDEO,
        "Albums" to SearchFilter.FILTER_ALBUM,
        "Artistes" to SearchFilter.FILTER_ARTIST,
        "Playlists de la communauté" to SearchFilter.FILTER_COMMUNITY_PLAYLIST,
        "Playlists" to SearchFilter.FILTER_FEATURED_PLAYLIST,
    )

private suspend fun loadAll(
    query: String,
    showVideos: Boolean,
): SearchState =
    coroutineScope {
        val suggested = async { YouTube.searchSuggestions(query).getOrNull()?.recommendedItems.orEmpty().filterIsInstance<ArtistItem>() }
        val summary = async { YouTube.searchSummary(query) }
        val filtered =
            ALL_FILTERS
                .filter { (_, filter) -> showVideos || filter != SearchFilter.FILTER_VIDEO }
                .map { (title, filter) -> async { Triple(title, filter, YouTube.search(query, filter)) } }
        val summaryResult = summary.await()
        val sections = filtered.awaitAll()
        if (summaryResult.isFailure && sections.all { it.third.isFailure }) {
            val error = summaryResult.exceptionOrNull()
            return@coroutineScope SearchState.Error(error?.message ?: error.toString())
        }
        val top =
            SearchRanking.cleanSongs(
                (suggested.await() + summaryResult.getOrNull()?.summaries?.firstOrNull()?.items.orEmpty()).distinctBy { it.id },
                showVideos,
            )
        val lists =
            sections.mapNotNull { (title, filter, result) ->
                val items = result.getOrNull()?.items ?: return@mapNotNull null
                val cleaned = if (filter == SearchFilter.FILTER_SONG) SearchRanking.cleanSongs(items, showVideos) else SearchRanking.clean(items, showVideos)
                SearchSection(title, cleaned)
            }
        SearchState.All(SearchRanking.buildAll(top, lists, query))
    }

private suspend fun loadTab(
    query: String,
    tab: SearchTab,
    showVideos: Boolean,
): SearchState {
    if (tab == SearchTab.SOUNDCLOUD) {
        return try {
            SearchState.OnSoundCloud(SoundCloud.shared.search(query))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            SearchState.Error("SoundCloud ne répond pas.")
        }
    }
    val filter = tab.filter ?: return loadAll(query, showVideos)
    val result = YouTube.search(query, filter)
    val items = result.getOrNull()?.items ?: return SearchState.Error(result.exceptionOrNull()?.message ?: "Erreur de recherche")
    val cleaned =
        when (tab) {
            SearchTab.SONGS -> SearchRanking.cleanSongs(items, showVideos)
            SearchTab.VIDEOS -> items
            SearchTab.ARTISTS -> SearchRanking.rankByName(SearchRanking.clean(items, showVideos), query) { it.title }
            else -> SearchRanking.clean(items, showVideos)
        }
    return SearchState.Items(cleaned)
}

@Composable
fun SearchScreen(
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var tab by remember { mutableStateOf(SearchTab.ALL) }
    var state by remember { mutableStateOf<SearchState>(SearchState.Idle) }
    var live by remember { mutableStateOf(LiveSuggestions()) }
    var retry by remember { mutableStateOf(0) }
    val focusManager = LocalFocusManager.current
    val currentId = player.currentSongIdState()
    val scope = rememberCoroutineScope()
    val settings by LocalSettings.current.settings.collectAsState()
    val showVideos = settings.showVideosInSearch
    val library = LocalLibrary.current
    val libraryData by library.data.collectAsState()
    val plex = LocalPlex.current
    val plexState by plex.state.collectAsState()
    var plexResult by remember { mutableStateOf<PlexSearchResult?>(null) }
    val tabs = SearchTab.entries.filter { showVideos || it != SearchTab.VIDEOS }
    if (tab !in tabs) tab = SearchTab.ALL

    LaunchedEffect(submitted, plexState) {
        plexResult = null
        val server = (plexState as? PlexState.Connected)?.server ?: return@LaunchedEffect
        if (submitted.isBlank()) return@LaunchedEffect
        plexResult = runCatching { plex.api.search(server, submitted) }.getOrNull()
    }

    LaunchedEffect(query, showVideos) {
        if (query.isBlank() || query == submitted) {
            live = LiveSuggestions()
            return@LaunchedEffect
        }
        delay(250)
        val page = YouTube.searchSuggestions(query).getOrNull()
        val queries = page?.queries.orEmpty().take(6)
        val recommended = SearchRanking.clean(page?.recommendedItems.orEmpty(), showVideos)
        live = LiveSuggestions(queries, recommended)
        live = LiveSuggestions(queries, SearchRanking.popularSongsFirst(recommended, query))
    }

    LaunchedEffect(submitted, tab, retry, showVideos) {
        if (submitted.isBlank()) {
            state = SearchState.Idle
            return@LaunchedEffect
        }
        state = SearchState.Loading
        state = loadTab(submitted, tab, showVideos)
    }

    fun submit(text: String) {
        val q = text.trim()
        if (q.isEmpty()) return
        query = q
        submitted = q
        live = LiveSuggestions()
        library.recordSearch(q)
        focusManager.clearFocus()
    }

    val pendingSearch by navigator.pendingSearch
    LaunchedEffect(pendingSearch) {
        val text = pendingSearch ?: return@LaunchedEffect
        navigator.pendingSearch.value = null
        tab = SearchTab.ALL
        submit(text)
    }

    fun onItemClick(
        item: YTItem,
        siblings: List<YTItem>,
    ) {
        if (navigator.open(item)) return
        if (item is SongItem) {
            if (tab == SearchTab.SONGS) {
                val songs = siblings.filterIsInstance<SongItem>()
                player.playQueue(songs, songs.indexOf(item).coerceAtLeast(0), title = "Recherche : $submitted")
            } else {
                player.playRadio(item)
            }
        } else {
            player.playItem(item, siblings)
        }
    }

    val typing = query.isNotBlank() && query != submitted
    LazyColumn(contentPadding = contentPadding) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                trailingIcon =
                    if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = {
                                query = ""
                                submitted = ""
                            }) { Icon(AppIcons.Close, contentDescription = "Effacer") }
                        }
                    } else {
                        null
                    },
                placeholder = { Text("Chansons, albums, artistes…") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(query) }),
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        if (query.isBlank() && submitted.isBlank() && libraryData.searches.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Recherches récentes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = library::clearSearches) { Text("Tout effacer") }
                }
            }
            items(libraryData.searches.take(12), key = { "recent-$it" }) { recent ->
                SuggestionRow(recent, icon = AppIcons.History, onClick = { submit(recent) }, onRemove = { library.removeSearch(recent) })
            }
        }

        if (query.isBlank() && submitted.isBlank()) {
            item(key = "explore") { SearchExplorePanel(navigator) }
        }

        if (typing) {
            val matchingRecent = libraryData.searches.filter { it.contains(query.trim(), ignoreCase = true) && !it.equals(query.trim(), ignoreCase = true) }.take(3)
            items(matchingRecent, key = { "hist-$it" }) { recent ->
                SuggestionRow(recent, icon = AppIcons.History, onClick = { submit(recent) }, onRemove = { library.removeSearch(recent) })
            }
            items(live.queries.distinct().filterNot { suggestion -> matchingRecent.any { it.equals(suggestion, ignoreCase = true) } }, key = { "q-$it" }) { suggestion ->
                SuggestionRow(suggestion, icon = AppIcons.Search, onClick = { submit(suggestion) })
            }
            items(live.items.distinctBy { it.id }, key = { "live-${it.id}" }) { item ->
                if (item is SongItem) {
                    SongRow(song = item, isCurrent = currentId == item.id, onClick = { onItemClick(item, live.items) })
                } else {
                    ResultRow(item = item, onClick = { onItemClick(item, live.items) })
                }
            }
        }

        if (submitted.isNotBlank() && !typing) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(tabs) { entry ->
                        FilterChip(
                            selected = tab == entry,
                            onClick = { tab = entry },
                            label = { Text(entry.label) },
                        )
                    }
                }
            }
            val youtubeArtists =
                when (val current = state) {
                    is SearchState.All -> current.results.artists.map { it.title } + listOfNotNull((current.results.hero as? ArtistItem)?.title)
                    is SearchState.Items -> current.items.filterIsInstance<ArtistItem>().map { it.title }
                    else -> emptyList()
                }.mapTo(HashSet()) { it.trim().lowercase() }
            val plexNow = plexResult
            if (plexNow != null && (state is SearchState.All || state is SearchState.Items)) {
                fun onYouTube(name: String?) = name != null && name.trim().lowercase() in youtubeArtists
                plexSearchSection(
                    result =
                        PlexSearchResult(
                            artists = plexNow.artists.filterNot { onYouTube(it.title) },
                            albums = plexNow.albums.filterNot { onYouTube(it.artist) },
                            tracks = plexNow.tracks.filterNot { onYouTube(it.artist) },
                        ),
                    plex = plex,
                    navigator = navigator,
                    player = player,
                    currentId = currentId,
                )
            }
            when (val current = state) {
                SearchState.Idle -> Unit
                SearchState.Loading -> item { LoadingBox() }
                is SearchState.Error -> item { ErrorBox(current.message, onRetry = { retry++ }) }
                is SearchState.Items -> {
                    if (current.items.isEmpty()) item { EmptyResults() }
                    items(current.items.distinctBy { it.id }, key = { "i-${it.id}" }) { item ->
                        ResultItem(item, currentId, onClick = { onItemClick(item, current.items) })
                    }
                }
                is SearchState.OnSoundCloud -> soundCloudResults(current.results, submitted, navigator, player, currentId)
                is SearchState.All -> allResults(current.results, currentId, navigator, player, scope, ::onItemClick)
            }
        }
    }
}

private fun LazyListScope.allResults(
    results: AllResults,
    currentId: String?,
    navigator: Navigator,
    player: PlayerController,
    scope: CoroutineScope,
    onItemClick: (YTItem, List<YTItem>) -> Unit,
) {
    if (results.hero == null && results.artists.isEmpty() && results.sections.isEmpty()) {
        item { EmptyResults() }
        return
    }
    results.hero?.let { hero ->
        item(key = "hero") {
            HeroCard(
                item = hero,
                isCurrent = currentId == hero.id,
                onOpen = { onItemClick(hero, listOf(hero)) },
                actions = heroActions(hero, player, scope),
            )
        }
    }
    if (results.artists.isNotEmpty()) {
        item(key = "artists-title") { SectionTitle("Artistes") }
        item(key = "artists") {
            LazyRow(contentPadding = PaddingValues(horizontal = 10.dp)) {
                items(results.artists, key = { "artist-${it.id}" }) { artist ->
                    ArtistBubble(artist) { navigator.open(artist) }
                }
            }
        }
    }
    results.sections.forEachIndexed { index, section ->
        item(key = "title-$index") { SectionTitle(section.title) }
        val shown = if (section.title == "Meilleurs résultats") section.items else section.items.take(SECTION_PREVIEW)
        items(shown, key = { "s$index-${it.id}" }) { item ->
            ResultItem(item, currentId, onClick = { onItemClick(item, section.items) })
        }
    }
}

private const val SECTION_PREVIEW = 6

private data class HeroAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

private fun heroActions(
    item: YTItem,
    player: PlayerController,
    scope: CoroutineScope,
): List<HeroAction> =
    when (item) {
        is SongItem ->
            listOf(
                HeroAction("Lecture", AppIcons.Play) { player.playQueue(listOf(item), 0, title = item.title) },
                HeroAction("Radio", AppIcons.Radio) { player.playRadio(item) },
            )
        is AlbumItem ->
            listOf(
                HeroAction("Lecture", AppIcons.Play) {
                    scope.launch { YouTube.album(item.browseId).getOrNull()?.songs?.let { player.playQueue(it, 0, title = item.title) } }
                },
                HeroAction("Aléatoire", AppIcons.Shuffle) {
                    scope.launch { YouTube.album(item.browseId).getOrNull()?.songs?.let { player.playQueue(it.shuffled(), 0, title = item.title) } }
                },
            )
        is PlaylistItem ->
            listOf(
                HeroAction("Lecture", AppIcons.Play) {
                    scope.launch { YouTube.playlistAllSongs(item.id).getOrNull()?.second?.let { player.playQueue(it, 0, title = item.title) } }
                },
                HeroAction("Aléatoire", AppIcons.Shuffle) {
                    scope.launch { YouTube.playlistAllSongs(item.id).getOrNull()?.second?.let { player.playQueue(it.shuffled(), 0, title = item.title) } }
                },
            )
        is ArtistItem ->
            listOfNotNull(
                item.radioEndpoint?.videoId?.let { videoId ->
                    HeroAction("Radio", AppIcons.Radio) {
                        player.playRadio(SongItem(id = videoId, title = item.title, artists = emptyList(), thumbnail = item.thumbnail.orEmpty()))
                    }
                },
            )
        else -> emptyList()
    }

private fun typeLabel(item: YTItem): String? =
    when (item) {
        is SongItem -> "Chanson"
        is AlbumItem ->
            when (item.releaseType) {
                AlbumReleaseType.SINGLE -> "Single"
                AlbumReleaseType.EP -> "EP"
                AlbumReleaseType.ALBUM -> "Album"
            }
        is ArtistItem -> "Artiste"
        is PlaylistItem -> "Playlist"
        is PodcastItem -> "Podcast"
        is EpisodeItem -> "Épisode"
        else -> null
    }

@Composable
private fun HeroCard(
    item: YTItem,
    isCurrent: Boolean,
    onOpen: () -> Unit,
    actions: List<HeroAction>,
) {
    val tint = MaterialTheme.colorScheme.primary
    val container = MaterialTheme.colorScheme.surfaceVariant
    val details =
        when (item) {
            is SongItem -> listOfNotNull(item.artists.joinToString { it.name }.takeIf { it.isNotBlank() }, item.album?.name, item.viewCountText)
            is AlbumItem -> listOfNotNull(item.artists?.joinToString { it.name }?.takeIf { it.isNotBlank() }, item.year?.toString())
            is ArtistItem -> listOfNotNull(item.subscriberCountText ?: item.monthlyListenerCountText)
            is PlaylistItem -> listOfNotNull(item.author?.name, item.songCountText)
            else -> emptyList()
        }.joinToString(" • ")
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.18f), container, container)))
                .clickable(onClick = onOpen)
                .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumbnail(itemCover(item), 88.dp, shape = if (item is ArtistItem) CircleShape else RoundedCornerShape(14.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                typeLabel(item)?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                }
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (details.isNotBlank()) {
                    Text(details, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (actions.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                actions.forEachIndexed { index, action ->
                    val emphasized = index == 0
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable(onClick = action.onClick)
                                .padding(start = 14.dp, end = 18.dp, top = 9.dp, bottom = 9.dp),
                    ) {
                        val content = if (emphasized) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        Icon(action.icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(action.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = content)
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistBubble(
    artist: ArtistItem,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier.width(96.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Thumbnail(artist.thumbnail, 84.dp, shape = CircleShape)
        Spacer(Modifier.height(6.dp))
        Text(artist.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SuggestionRow(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 24.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(vertical = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (onRemove != null) {
            IconButton(onClick = onRemove) { Icon(AppIcons.Close, contentDescription = "Retirer", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun ResultItem(
    item: YTItem,
    currentId: String?,
    onClick: () -> Unit,
) {
    if (item is SongItem) {
        SongRow(song = item, isCurrent = currentId == item.id, onClick = onClick)
    } else {
        ResultRow(item = item, onClick = onClick)
    }
}

@Composable
private fun EmptyResults() {
    Text(
        "Aucun résultat.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(32.dp),
    )
}

@Composable
private fun ResultRow(
    item: YTItem,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(
            url = itemCover(item),
            size = 56.dp,
            shape = if (item is ArtistItem) CircleShape else RoundedCornerShape(8.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val subtitle = listOfNotNull(typeLabel(item)?.takeIf { item !is SongItem }, item.subtitleText().takeIf { it.isNotBlank() && item !is ArtistItem }).joinToString(" • ")
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
