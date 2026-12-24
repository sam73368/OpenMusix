/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.podcast

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Clock

sealed interface ShowsState {
    data object Loading : ShowsState

    data object Failed : ShowsState

    data class Loaded(
        val shows: List<PodcastShow>,
    ) : ShowsState
}

/** How the full list of a theme or publisher was left, for the way back from one of its shows. */
class ShowsView(
    val collection: String,
    sort: PodcastSort,
) {
    val filter = MutableStateFlow<String?>(null)
    val sort = MutableStateFlow(sort)
    val gridState = LazyGridState()
}

/** What the Podcasts tab shows. It outlives the tab, which is drawn again at every visit. */
class PodcastsModel(
    private val directory: PodcastDirectory = PodcastLibrary.directory,
    private val scope: CoroutineScope = MainScope(),
) {
    private val searcher = PodcastSearcher(directory) { Clock.System.now().epochSeconds }
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _results = MutableStateFlow<PodcastResults?>(null)

    /** Null while nothing is searched. */
    val results: StateFlow<PodcastResults?> = _results.asStateFlow()

    private val _featured = MutableStateFlow<ShowsState>(ShowsState.Loading)

    /** Every theme together. */
    val featured: StateFlow<ShowsState> = _featured.asStateFlow()

    private val _themed = MutableStateFlow<ShowsState>(ShowsState.Loading)
    val themed: StateFlow<ShowsState> = _themed.asStateFlow()

    private val _books = MutableStateFlow<ShowsState>(ShowsState.Loading)

    /** Free audiobooks, nothing where they cannot be played. */
    val books: StateFlow<ShowsState> = _books.asStateFlow()

    private val _newEpisodes = MutableStateFlow<List<PodcastEpisodeRef>>(emptyList())
    val newEpisodes: StateFlow<List<PodcastEpisodeRef>> = _newEpisodes.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _fetching = MutableStateFlow<String?>(null)

    /** Show whose last episodes are being read, to play them. */
    val fetching: StateFlow<String?> = _fetching.asStateFlow()

    /** The cover in front on "Discover": it lights the page. */
    val spotlit = MutableStateFlow<PodcastShow?>(null)

    /** Where the page was: it is drawn again when its shows close. */
    val listState = LazyListState()

    /** The page the person picked, null until they do. */
    val forYou = MutableStateFlow<Boolean?>(null)

    /** What the results are narrowed to: only the episodes, the shows or the books, and one theme. */
    val episodesChosen = MutableStateFlow<Boolean?>(null)
    val themeChosen = MutableStateFlow<PodcastTheme?>(null)
    val booksChosen = MutableStateFlow(false)

    /** The whole list instead of its first episodes. */
    val allNew = MutableStateFlow(false)
    val allHistory = MutableStateFlow(false)

    val themesExpanded = MutableStateFlow(false)

    /** Set anew at each opening. */
    var showsView: ShowsView? = null

    private var searchJob: Job? = null
    private var featuredJob: Job? = null
    private var themedJob: Job? = null
    private var booksJob: Job? = null
    private var episodesJob: Job? = null
    private var latestJob: Job? = null
    private var loadedTheme: Pair<PodcastArea, PodcastTheme>? = null
    private var area: PodcastArea? = null
    private var place = SearchPlace.ALL
    private var followed: List<PodcastShow> = emptyList()
    private var heard: List<PodcastEpisodeRef> = emptyList()

    fun showArea(selected: PodcastArea) {
        if (selected == area && _featured.value is ShowsState.Loaded) return
        val changed = selected != area
        area = selected
        featuredJob?.cancel()
        _featured.value = ShowsState.Loading
        featuredJob = scope.launch { _featured.value = state(directory.chart(selected, null)) }
        if (changed) spotlit.value = null
        loadBooks()
    }

    fun loadBooks() {
        booksJob?.cancel()
        if (area?.hasOhdio != true) {
            _books.value = ShowsState.Loaded(emptyList())
            return
        }
        if ((_books.value as? ShowsState.Loaded)?.shows?.isNotEmpty() == true) return
        _books.value = ShowsState.Loading
        booksJob = scope.launch { _books.value = state(directory.books()) }
    }

    /** Where the search looks from now on. The one in progress starts again there. */
    fun searchIn(selected: SearchPlace) {
        if (selected == place) return
        place = selected
        if (_query.value.isBlank()) return
        _results.value = null
        onQueryChange(_query.value)
    }

    /** Coming back to the theme already shown reads nothing again. */
    fun showTheme(theme: PodcastTheme) {
        val wanted = (area ?: PodcastArea.QUEBEC) to theme
        if (loadedTheme == wanted && _themed.value is ShowsState.Loaded) return
        loadedTheme = wanted
        themedJob?.cancel()
        _themed.value = ShowsState.Loading
        themedJob = scope.launch { _themed.value = state(directory.chart(wanted.first, theme)) }
    }

    fun onQueryChange(value: String) {
        _query.value = value
        searchJob?.cancel()
        if (value.isBlank() || PodcastCatalog.typedFeed(value) != null) {
            _results.value = null
            episodesChosen.value = null
            themeChosen.value = null
            booksChosen.value = false
            return
        }
        // The answers of the letters before stay until the first new ones, a moment later.
        if (_results.value == null) _results.value = PodcastResults(searching = true)
        val country = area ?: PodcastArea.QUEBEC
        // A publisher opens among the shows of the page's country.
        val publishers =
            if (place == SearchPlace.ALL || place.countries == listOf(country.storeCountry)) {
                PodcastShelves.publishers((_featured.value as? ShowsState.Loaded)?.shows.orEmpty(), country)
            } else {
                emptyList()
            }
        val episodes = _newEpisodes.value + heard
        searchJob =
            scope.launch {
                searcher.search(value, place, followed, publishers, episodes).collect { _results.value = it }
            }
    }

    /** Episodes played lately: the search finds them too. */
    fun rememberHeard(episodes: List<PodcastEpisodeRef>) {
        heard = episodes
    }

    fun loadEpisodes(followed: List<PodcastShow>) {
        this.followed = followed
        episodesJob?.cancel()
        episodesJob =
            scope.launch {
                _refreshing.value = followed.isNotEmpty()
                directory.newEpisodes(followed, force = false) { _newEpisodes.value = it }
                _refreshing.value = false
            }
    }

    /** [onFound] gets the episodes to start [show] with, the last ones or the first of a story, none when its feed cannot be read. */
    fun latestEpisodes(
        show: PodcastShow,
        onFound: (List<PodcastEpisodeRef>) -> Unit,
    ) {
        if (_fetching.value == show.id) return
        latestJob?.cancel()
        _fetching.value = show.id
        latestJob =
            scope.launch {
                val feed = directory.feed(show.id)
                _fetching.value = null
                onFound(feed?.run { (if (serial) episodes.asReversed() else episodes).take(QUEUED_EPISODES).map { it.toRef(show.id, this, show) } }.orEmpty())
            }
    }

    private fun state(shows: List<PodcastShow>?): ShowsState = shows?.let(ShowsState::Loaded) ?: ShowsState.Failed

    companion object {
        private const val QUEUED_EPISODES = 30

        val shared: PodcastsModel by lazy { PodcastsModel() }
    }
}
