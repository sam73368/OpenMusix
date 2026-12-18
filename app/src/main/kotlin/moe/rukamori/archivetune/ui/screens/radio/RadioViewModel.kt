/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.radio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.radio.DirectoryStation
import moe.rukamori.archivetune.radio.RadioStations
import moe.rukamori.archivetune.radio.RadioStreamResolver
import java.text.Normalizer
import java.util.Locale

sealed interface DirectoryState {
    data object Loading : DirectoryState

    data object Failed : DirectoryState

    data class Loaded(
        val stations: List<DirectoryStation>,
    ) : DirectoryState
}

@OptIn(FlowPreview::class)
class RadioViewModel : ViewModel() {
    private val _quebec = MutableStateFlow<DirectoryState>(DirectoryState.Loading)
    val quebec: StateFlow<DirectoryState> = _quebec.asStateFlow()

    /** Logo found in the directory for each curated station id. */
    private val _logos = MutableStateFlow<Map<String, String>>(emptyMap())
    val logos: StateFlow<Map<String, String>> = _logos.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _searchResults = MutableStateFlow<DirectoryState?>(null)
    val searchResults: StateFlow<DirectoryState?> = _searchResults.asStateFlow()

    private var searchJob: Job? = null

    init {
        loadQuebec()
    }

    fun loadQuebec() {
        _quebec.value = DirectoryState.Loading
        viewModelScope.launch {
            val stations = withContext(Dispatchers.IO) { runCatching { RadioStreamResolver.quebecStations() }.getOrNull() }
            if (stations.isNullOrEmpty()) {
                _quebec.value = DirectoryState.Failed
                return@launch
            }
            val curatedLogos = HashMap<String, String>()
            val usedByCurated = HashSet<String>()
            RadioStations.all.forEach { station ->
                val tokens = fold(station.directoryQuery ?: station.name).split(' ').filter { it.isNotBlank() }
                stations
                    .firstOrNull { candidate -> tokens.all { fold(candidate.name).contains(it) } }
                    ?.let { match ->
                        usedByCurated += match.uuid
                        match.favicon?.let { curatedLogos[station.id] = it }
                    }
            }
            _logos.value = curatedLogos
            // The curated stations are listed above: only show the others here.
            _quebec.value = DirectoryState.Loaded(stations.filterNot { it.uuid in usedByCurated })
        }
    }

    fun onQueryChange(value: String) {
        _query.value = value
        searchJob?.cancel()
        if (value.isBlank()) {
            _searchResults.value = null
            return
        }
        _searchResults.value = DirectoryState.Loading
        searchJob =
            viewModelScope.launch {
                delay(400)
                val results =
                    withContext(Dispatchers.IO) { runCatching { RadioStreamResolver.search(value.trim()) }.getOrNull() }
                _searchResults.value = if (results == null) DirectoryState.Failed else DirectoryState.Loaded(results)
            }
    }

    private fun fold(value: String): String =
        Normalizer
            .normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase(Locale.ROOT)
            .replace(',', '.')
            .replace(Regex("[^a-z0-9.]+"), " ")
            .trim()
}
