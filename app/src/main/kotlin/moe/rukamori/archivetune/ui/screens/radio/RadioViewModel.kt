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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.radio.DirectoryStation
import moe.rukamori.archivetune.radio.RadioRegion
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
    /** Directory stations of each section that has been opened (see [RadioRegion.hasDirectory]). */
    private val _directory = MutableStateFlow<Map<RadioRegion, DirectoryState>>(emptyMap())
    val directory: StateFlow<Map<RadioRegion, DirectoryState>> = _directory.asStateFlow()

    /** Logo found in the directory for each curated station id. */
    private val _logos = MutableStateFlow<Map<String, String>>(emptyMap())
    val logos: StateFlow<Map<String, String>> = _logos.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _searchResults = MutableStateFlow<DirectoryState?>(null)
    val searchResults: StateFlow<DirectoryState?> = _searchResults.asStateFlow()

    private var searchJob: Job? = null
    private val loading = HashSet<RadioRegion>()

    init {
        // Québec's directory list also gives the curated Québec stations their logos: load it right away.
        load(RadioRegion.QUEBEC_MORE)
    }

    /** Loads a section's directory stations the first time it is opened. */
    fun ensureLoaded(region: RadioRegion) {
        if (!region.hasDirectory) return
        val current = _directory.value[region]
        if (current is DirectoryState.Loaded || region in loading) return
        load(region)
    }

    fun load(region: RadioRegion) {
        if (!region.hasDirectory || !loading.add(region)) return
        _directory.update { it + (region to DirectoryState.Loading) }
        viewModelScope.launch {
            val stations =
                withContext(Dispatchers.IO) { runCatching { RadioStreamResolver.regionStations(region) }.getOrNull() }
            loading -= region
            if (stations.isNullOrEmpty()) {
                _directory.update { it + (region to DirectoryState.Failed) }
                return@launch
            }
            // Curated stations of the same country are listed in their own sections: take their
            // logo from the directory, and (in Québec's list) do not list them twice.
            val curatedLogos = HashMap<String, String>()
            val usedByCurated = HashSet<String>()
            RadioStations.all
                .filter { it.region.area.countryCode == region.area.countryCode }
                .forEach { station ->
                    val tokens = fold(station.directoryQuery ?: station.name).split(' ').filter { it.isNotBlank() }
                    stations
                        .firstOrNull { candidate -> tokens.all { fold(candidate.name).contains(it) } }
                        ?.let { match ->
                            usedByCurated += match.uuid
                            match.favicon?.let { curatedLogos[station.id] = it }
                        }
                }
            _logos.update { curatedLogos + it }
            val shown = if (region == RadioRegion.QUEBEC_MORE) stations.filterNot { it.uuid in usedByCurated } else stations
            _directory.update { it + (region to DirectoryState.Loaded(shown)) }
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
                    withContext(Dispatchers.IO) { runCatching { RadioStreamResolver.searchNorthAmerica(value.trim()) }.getOrNull() }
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
