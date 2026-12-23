/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.podcast

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ShowsState {
    data object Loading : ShowsState

    data object Failed : ShowsState

    data class Loaded(
        val shows: List<PodcastShow>,
    ) : ShowsState
}

/** What the Podcasts tab shows. It outlives the tab, which is drawn again at every visit. */
class PodcastsModel(
    private val directory: PodcastDirectory = PodcastLibrary.directory,
    private val scope: CoroutineScope = MainScope(),
) {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _results = MutableStateFlow<ShowsState?>(null)

    /** Null while nothing is searched. */
    val results: StateFlow<ShowsState?> = _results.asStateFlow()

    private val _featured = MutableStateFlow<ShowsState>(ShowsState.Loading)

    /** Every theme together. */
    val featured: StateFlow<ShowsState> = _featured.asStateFlow()

    private val _themed = MutableStateFlow<ShowsState>(ShowsState.Loading)
    val themed: StateFlow<ShowsState> = _themed.asStateFlow()

    private val _theme = MutableStateFlow<PodcastTheme?>(null)
    val theme: StateFlow<PodcastTheme?> = _theme.asStateFlow()

    private val _newEpisodes = MutableStateFlow<List<PodcastEpisodeRef>>(emptyList())
    val newEpisodes: StateFlow<List<PodcastEpisodeRef>> = _newEpisodes.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** The page the person picked, null until they do. */
    val forYou = MutableStateFlow<Boolean?>(null)

    private var searchJob: Job? = null
    private var featuredJob: Job? = null
    private var themedJob: Job? = null
    private var episodesJob: Job? = null
    private var area: PodcastArea? = null

    fun showArea(selected: PodcastArea) {
        if (selected == area && _featured.value is ShowsState.Loaded) return
        val changed = selected != area
        area = selected
        featuredJob?.cancel()
        _featured.value = ShowsState.Loading
        featuredJob = scope.launch { _featured.value = state(directory.chart(selected, null)) }
        if (!changed) return
        _theme.value?.let(::loadTheme)
        // The search in progress answers for the new country.
        if (_query.value.isNotBlank()) onQueryChange(_query.value)
    }

    fun showTheme(selected: PodcastTheme?) {
        _theme.value = selected
        themedJob?.cancel()
        if (selected != null) loadTheme(selected)
    }

    private fun loadTheme(selected: PodcastTheme) {
        themedJob?.cancel()
        _themed.value = ShowsState.Loading
        themedJob = scope.launch { _themed.value = state(directory.chart(area ?: PodcastArea.QUEBEC, selected)) }
    }

    fun onQueryChange(value: String) {
        _query.value = value
        searchJob?.cancel()
        if (value.isBlank() || PodcastCatalog.typedFeed(value) != null) {
            _results.value = null
            return
        }
        _results.value = ShowsState.Loading
        searchJob =
            scope.launch {
                // The catalog only takes about twenty requests a minute.
                delay(SEARCH_PAUSE_MS)
                _results.value = state(directory.search(value, area ?: PodcastArea.QUEBEC))
            }
    }

    fun loadEpisodes(followed: List<PodcastShow>) {
        episodesJob?.cancel()
        episodesJob =
            scope.launch {
                _refreshing.value = followed.isNotEmpty()
                directory.newEpisodes(followed, force = false) { _newEpisodes.value = it }
                _refreshing.value = false
            }
    }

    private fun state(shows: List<PodcastShow>?): ShowsState = shows?.let(ShowsState::Loaded) ?: ShowsState.Failed

    companion object {
        private const val SEARCH_PAUSE_MS = 500L

        val shared: PodcastsModel by lazy { PodcastsModel() }
    }
}
