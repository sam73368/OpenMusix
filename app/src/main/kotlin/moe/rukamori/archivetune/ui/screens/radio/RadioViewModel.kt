/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.radio

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.radio.DirectoryStation
import moe.rukamori.archivetune.radio.RadioArea
import moe.rukamori.archivetune.radio.RadioFavorite
import moe.rukamori.archivetune.radio.RadioGenre
import moe.rukamori.archivetune.radio.RadioLogoRequest
import moe.rukamori.archivetune.radio.RadioLogos
import moe.rukamori.archivetune.radio.RadioPlaces
import moe.rukamori.archivetune.radio.RadioRegion
import moe.rukamori.archivetune.radio.RadioSearch
import moe.rukamori.archivetune.radio.RadioSearchEntry
import moe.rukamori.archivetune.radio.RadioStation
import moe.rukamori.archivetune.radio.RadioStations
import moe.rukamori.archivetune.radio.RadioStreamResolver
import java.util.Locale

/** One station as the Radio tab shows it, curated or from the directory. */
@Immutable
data class StationUi(
    val mediaId: String,
    val name: String,
    val subtitle: String?,
    val favicon: String? = null,
    val homepage: String? = null,
    val countryCode: String = "",
) {
    fun logoRequest() = RadioLogoRequest(mediaId, name, favicon, homepage, countryCode)
}

fun RadioStation.toUi() = StationUi(mediaId, name, subtitle, logoUrl)

fun RadioFavorite.toUi() = StationUi(mediaId, name, subtitle, artwork)

fun DirectoryStation.toUi() =
    StationUi(
        mediaId = mediaId,
        name = name,
        subtitle =
            listOfNotNull(
                city,
                countryCode
                    .takeIf { it.length == 2 && it != "CA" && it != "US" }
                    ?.let { Locale.Builder().setRegion(it).build().displayCountry },
                tags
                    ?.split(',')
                    ?.map { it.trim() }
                    ?.filter { it.isNotBlank() }
                    ?.take(2)
                    ?.joinToString(", ")
                    ?.takeIf { it.isNotBlank() },
            ).joinToString(" · ").takeIf { it.isNotBlank() },
        favicon = favicon,
        homepage = homepage,
        countryCode = countryCode,
    )

sealed interface DirectoryState {
    data object Loading : DirectoryState

    data object Failed : DirectoryState

    data class Loaded(
        val stations: List<StationUi>,
        /** More results are still on their way. */
        val searching: Boolean = false,
    ) : DirectoryState
}

class RadioViewModel : ViewModel() {
    /** Directory stations of each section that has been opened (see [RadioRegion.hasDirectory]). */
    private val _directory = MutableStateFlow<Map<RadioRegion, DirectoryState>>(emptyMap())
    val directory: StateFlow<Map<RadioRegion, DirectoryState>> = _directory.asStateFlow()

    /** Logo of each station, by media id. */
    val logos: StateFlow<Map<String, String>> = RadioLogos.known

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _searchResults = MutableStateFlow<DirectoryState?>(null)
    val searchResults: StateFlow<DirectoryState?> = _searchResults.asStateFlow()

    private val _genreResults = MutableStateFlow<DirectoryState?>(null)
    val genreResults: StateFlow<DirectoryState?> = _genreResults.asStateFlow()

    private var searchJob: Job? = null
    private var genreJob: Job? = null
    private val loading = HashSet<RadioRegion>()

    init {
        // The Canadian list serves the search, the logos and the province sections: have it ready.
        viewModelScope.launch(Dispatchers.IO) { runCatching { RadioStreamResolver.canadaIndex() } }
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
                withContext(Dispatchers.IO) {
                    runCatching {
                        val found = RadioStreamResolver.regionStations(region)
                        // Québec's curated stations have their own sections: do not list them twice.
                        val curated = if (region == RadioRegion.QUEBEC_MORE) curatedOf(RadioArea.QUEBEC) else emptyList()
                        found.filterNot { station -> curated.any { it.isCopy(station) } }.map { it.toUi() }
                    }.getOrNull()
                }
            loading -= region
            val state = if (stations.isNullOrEmpty()) DirectoryState.Failed else DirectoryState.Loaded(stations)
            _directory.update { it + (region to state) }
        }
    }

    suspend fun findLogo(station: StationUi) = RadioLogos.find(station.logoRequest())

    fun onQueryChange(value: String) {
        _query.value = value
        searchJob?.cancel()
        if (value.isBlank()) {
            _searchResults.value = null
            return
        }
        searchJob =
            viewModelScope.launch {
                // What the device already knows answers at every letter, the directory once typing pauses.
                val local = withContext(Dispatchers.IO) { rank(value, RadioStreamResolver.canadaIndexIfReady()) }
                _searchResults.value =
                    if (local.isEmpty()) DirectoryState.Loading else DirectoryState.Loaded(local, searching = true)
                delay(350)
                val remote = withContext(Dispatchers.IO) { runCatching { RadioStreamResolver.searchCandidates(value) }.getOrNull() }
                val results =
                    withContext(Dispatchers.IO) { rank(value, RadioStreamResolver.canadaIndexIfReady() + remote.orEmpty()) }
                _searchResults.value =
                    if (remote == null && results.isEmpty()) DirectoryState.Failed else DirectoryState.Loaded(results)
            }
    }

    /** Lists the stations of one kind in [area]; null goes back to the regions. */
    fun showGenre(
        area: RadioArea,
        genre: RadioGenre?,
    ) {
        genreJob?.cancel()
        if (genre == null) {
            _genreResults.value = null
            return
        }
        _genreResults.value = DirectoryState.Loading
        genreJob =
            viewModelScope.launch {
                _genreResults.value =
                    withContext(Dispatchers.IO) {
                        val curated = curatedOf(area).filter { genre.matches("", it.subtitle) }
                        val directory =
                            runCatching {
                                if (area == RadioArea.USA) {
                                    RadioStreamResolver.genreStations(genre, area.countryCode)
                                } else {
                                    RadioStreamResolver.canadaIndex().ifEmpty { null }?.filter { station ->
                                        (area == RadioArea.CANADA || RadioPlaces.isQuebec("${station.city.orEmpty()} ${station.name}")) &&
                                            genre.matches(station.tags.orEmpty())
                                    }
                                }
                            }.getOrNull()
                        if (directory == null && curated.isEmpty()) {
                            DirectoryState.Failed
                        } else {
                            val others =
                                directory
                                    .orEmpty()
                                    .filterNot { station -> curated.any { it.isCopy(station) } }
                                    .distinctBy { RadioSearch.identity(it.name) }
                                    .take(150)
                            DirectoryState.Loaded(curated.map { it.toUi() } + others.map { it.toUi() })
                        }
                    }
            }
    }

    private fun curatedOf(area: RadioArea) = RadioStations.all.filter { it.region.area == area }

    private fun RadioStation.isCopy(station: DirectoryStation) =
        RadioSearch.isCopyOf(name, directoryQuery, "$subtitle ${region.nameFr}", station.name)

    private fun rank(
        query: String,
        directory: List<DirectoryStation>,
    ): List<StationUi> {
        val stations = LinkedHashMap<String, StationUi>()
        val curated =
            RadioStations.all.map { station ->
                stations[station.mediaId] = station.toUi()
                RadioSearchEntry(
                    mediaId = station.mediaId,
                    name = station.name,
                    details = "${station.subtitle} ${station.region.nameFr} ${station.directoryQuery.orEmpty()}",
                    countryCode = station.countryCode,
                    curated = true,
                )
            }
        val others =
            directory.distinctBy { it.uuid }.map { station ->
                stations[station.mediaId] = station.toUi()
                RadioSearchEntry(
                    mediaId = station.mediaId,
                    name = station.name,
                    details = station.city.orEmpty() + if (RadioPlaces.isQuebec(station.name)) " Quebec" else "",
                    tags = station.tags.orEmpty(),
                    countryCode = station.countryCode,
                    popularity = station.popularity,
                )
            }
        val ranked = RadioSearch.rank(query, curated + others)
        val shownCurated = ranked.filter { it.curated }.mapNotNull { RadioStations.forMediaId(it.mediaId) }
        return ranked
            .filterNot { entry ->
                !entry.curated &&
                    shownCurated.any {
                        it.countryCode == entry.countryCode &&
                            RadioSearch.isCopyOf(it.name, it.directoryQuery, "${it.subtitle} ${it.region.nameFr}", entry.name)
                    }
            }.mapNotNull { stations[it.mediaId] }
    }
}
