/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.podcast

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.podcast.PodcastArea
import moe.rukamori.archivetune.podcast.PodcastCatalog
import moe.rukamori.archivetune.podcast.PodcastEpisodeRef
import moe.rukamori.archivetune.podcast.PodcastNetwork
import moe.rukamori.archivetune.podcast.PodcastResults
import moe.rukamori.archivetune.podcast.PodcastSearcher
import moe.rukamori.archivetune.podcast.PodcastShelves
import moe.rukamori.archivetune.podcast.PodcastShow
import moe.rukamori.archivetune.podcast.PodcastTheme
import moe.rukamori.archivetune.podcast.toRef

sealed interface ShowsState {
    data object Loading : ShowsState

    data object Failed : ShowsState

    @Immutable
    data class Loaded(
        val shows: List<PodcastShow>,
    ) : ShowsState
}

class PodcastsViewModel : ViewModel() {
    private val directory = PodcastNetwork.directory
    private val searcher = PodcastSearcher(directory) { System.currentTimeMillis() / 1000L }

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

    private val _newEpisodes = MutableStateFlow<List<PodcastEpisodeRef>>(emptyList())
    val newEpisodes: StateFlow<List<PodcastEpisodeRef>> = _newEpisodes.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _fetching = MutableStateFlow<String?>(null)

    /** Show whose last episodes are being read, to play them. */
    val fetching: StateFlow<String?> = _fetching.asStateFlow()

    private var searchJob: Job? = null
    private var featuredJob: Job? = null
    private var themedJob: Job? = null
    private var episodesJob: Job? = null
    private var latestJob: Job? = null
    private var area: PodcastArea? = null
    private var followed: List<PodcastShow> = emptyList()
    private var heard: List<PodcastEpisodeRef> = emptyList()
    private var loadedTheme: Pair<PodcastArea, PodcastTheme>? = null

    fun showArea(selected: PodcastArea) {
        if (selected == area && _featured.value is ShowsState.Loaded) return
        area = selected
        featuredJob?.cancel()
        _featured.value = ShowsState.Loading
        featuredJob = viewModelScope.launch { _featured.value = state(directory.chart(selected, null)) }
        // The search in progress answers for the new country.
        if (_query.value.isNotBlank()) onQueryChange(_query.value)
    }

    /** Coming back to the theme already shown reads nothing again: the page keeps its place. */
    fun showTheme(
        selected: PodcastArea,
        theme: PodcastTheme,
    ) {
        val wanted = selected to theme
        if (loadedTheme == wanted && _themed.value is ShowsState.Loaded) return
        loadedTheme = wanted
        themedJob?.cancel()
        _themed.value = ShowsState.Loading
        themedJob = viewModelScope.launch { _themed.value = state(directory.chart(selected, theme)) }
    }

    fun onQueryChange(value: String) {
        _query.value = value
        searchJob?.cancel()
        if (value.isBlank() || PodcastCatalog.typedFeed(value) != null) {
            _results.value = null
            return
        }
        // The answers of the letters before stay until the first new ones, a moment later.
        if (_results.value == null) _results.value = PodcastResults(searching = true)
        val country = area ?: PodcastArea.QUEBEC
        val publishers = PodcastShelves.publishers((_featured.value as? ShowsState.Loaded)?.shows.orEmpty(), country)
        val episodes = _newEpisodes.value + heard
        searchJob =
            viewModelScope.launch {
                searcher.search(value, country, followed, publishers, episodes).collect { _results.value = it }
            }
    }

    /** Episodes played lately: the search finds them too. */
    fun rememberHeard(episodes: List<PodcastEpisodeRef>) {
        heard = episodes
    }

    fun loadEpisodes(
        followed: List<PodcastShow>,
        force: Boolean = false,
    ) {
        this.followed = followed
        episodesJob?.cancel()
        episodesJob =
            viewModelScope.launch {
                _refreshing.value = followed.isNotEmpty()
                directory.newEpisodes(followed, force) { _newEpisodes.value = it }
                _refreshing.value = false
            }
    }

    /** [onFound] gets the last episodes of [show], none when its feed cannot be read. */
    fun latestEpisodes(
        show: PodcastShow,
        onFound: (List<PodcastEpisodeRef>) -> Unit,
    ) {
        if (_fetching.value == show.id) return
        latestJob?.cancel()
        _fetching.value = show.id
        latestJob =
            viewModelScope.launch {
                val feed = directory.feed(show.id)
                _fetching.value = null
                onFound(feed?.run { episodes.take(QUEUED_EPISODES).map { it.toRef(show.id, this, show) } }.orEmpty())
            }
    }

    private fun state(shows: List<PodcastShow>?): ShowsState = shows?.let(ShowsState::Loaded) ?: ShowsState.Failed

    private companion object {
        const val QUEUED_EPISODES = 30
    }
}
