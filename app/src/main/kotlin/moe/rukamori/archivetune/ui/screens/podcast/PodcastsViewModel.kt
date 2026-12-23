/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.podcast

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.podcast.PodcastArea
import moe.rukamori.archivetune.podcast.PodcastCatalog
import moe.rukamori.archivetune.podcast.PodcastEpisodeRef
import moe.rukamori.archivetune.podcast.PodcastNetwork
import moe.rukamori.archivetune.podcast.PodcastShow
import moe.rukamori.archivetune.podcast.PodcastTheme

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

    private val _newEpisodes = MutableStateFlow<List<PodcastEpisodeRef>>(emptyList())
    val newEpisodes: StateFlow<List<PodcastEpisodeRef>> = _newEpisodes.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private var searchJob: Job? = null
    private var featuredJob: Job? = null
    private var themedJob: Job? = null
    private var episodesJob: Job? = null
    private var area: PodcastArea? = null

    fun showArea(selected: PodcastArea) {
        if (selected == area && _featured.value is ShowsState.Loaded) return
        area = selected
        featuredJob?.cancel()
        _featured.value = ShowsState.Loading
        featuredJob = viewModelScope.launch { _featured.value = state(directory.chart(selected, null)) }
        // The search in progress answers for the new country.
        if (_query.value.isNotBlank()) onQueryChange(_query.value)
    }

    fun showTheme(
        selected: PodcastArea,
        theme: PodcastTheme?,
    ) {
        themedJob?.cancel()
        _themed.value = ShowsState.Loading
        if (theme == null) return
        themedJob = viewModelScope.launch { _themed.value = state(directory.chart(selected, theme)) }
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
            viewModelScope.launch {
                // The catalog only takes about twenty requests a minute.
                delay(SEARCH_PAUSE_MS)
                _results.value = state(directory.search(value, area ?: PodcastArea.QUEBEC))
            }
    }

    fun loadEpisodes(
        followed: List<PodcastShow>,
        force: Boolean = false,
    ) {
        episodesJob?.cancel()
        episodesJob =
            viewModelScope.launch {
                _refreshing.value = followed.isNotEmpty()
                try {
                    directory.newEpisodes(followed, force) { _newEpisodes.value = it }
                } finally {
                    _refreshing.value = false
                }
            }
    }

    private fun state(shows: List<PodcastShow>?): ShowsState = shows?.let(ShowsState::Loaded) ?: ShowsState.Failed

    private companion object {
        const val SEARCH_PAUSE_MS = 500L
    }
}
