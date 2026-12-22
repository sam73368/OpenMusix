/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * Finds a real logo for every live station (same steps as Android's RadioLogos):
 * the directory's own logo, the same station elsewhere in the directory, the
 * TuneIn catalogue, then the icon of the station's website. Each candidate is
 * measured before it is kept.
 */

package moe.rukamori.archivetune.shared.radio

import io.ktor.http.Url
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage

@Serializable
private class TuneInAnswer(
    val body: List<TuneInItem> = emptyList(),
)

@Serializable
private class TuneInItem(
    val text: String = "",
    val item: String = "",
    val image: String = "",
    val location: String = "",
    val children: List<TuneInItem> = emptyList(),
)

class RadioLogos(
    private val storage: KeyValueStorage,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }
    private val serializer = MapSerializer(String.serializer(), String.serializer())
    private val _known =
        MutableStateFlow(
            // The curated stations come with their logo; a remembered address replaces one that died.
            RadioStations.all.mapNotNull { station -> station.logoUrl?.let { station.mediaId to it } }.toMap() +
                storage.get(KEY)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }.orEmpty(),
        )

    /** Logo address of each station it was found for, by media id. */
    val known: StateFlow<Map<String, String>> = _known.asStateFlow()

    private val searched = HashSet<String>()
    private val slots = Semaphore(4)

    /** Looks for the logo once per run of the app; the result shows up in [known]. Call from the main thread. */
    suspend fun find(station: RadioFavorite) {
        if (station.mediaId in _known.value || !searched.add(station.mediaId)) return
        var finished = false
        try {
            val url = slots.withPermit { search(station) }
            finished = true
            if (url != null) save(_known.value + (station.mediaId to url))
        } finally {
            if (!finished) searched.remove(station.mediaId)
        }
    }

    private fun save(logos: Map<String, String>) {
        _known.value = logos
        val found = logos.filter { (id, url) -> RadioStations.forMediaId(id)?.logoUrl != url }
        storage.set(KEY, json.encodeToString(serializer, found))
    }

    /** The remembered address stopped working: look again next time. */
    fun forget(mediaId: String) {
        if (mediaId !in _known.value) return
        save(_known.value - mediaId)
        searched.remove(mediaId)
    }

    private suspend fun search(station: RadioFavorite): String? {
        val curated = RadioStations.forMediaId(station.mediaId)
        val lookupName = curated?.directoryQuery ?: station.name
        val country = curated?.countryCode ?: station.countryCode
        val twins =
            if (country != "CA" && country.isNotBlank()) {
                emptyList()
            } else {
                val index = RadioDirectory.canadaIndex()
                withContext(Dispatchers.Default) {
                    index.filter { RadioSearch.sameStation(lookupName, "${it.name} ${it.city.orEmpty()}") }.take(4)
                }
            }
        var best: Pair<String, Int>? = null
        val steps: List<suspend () -> List<String>> =
            listOf(
                { listOfNotNull(curated?.logoUrl, station.artwork) },
                { twins.mapNotNull { it.favicon } },
                { listOfNotNull(tuneInLogo(country, lookupName, curated?.name ?: station.name)) },
                { (listOfNotNull(station.homepage) + twins.mapNotNull { it.homepage }).mapNotNull(::siteOf).distinct().take(2).map(RadioLogoRules::siteIconUrl) },
            )
        val tried = HashSet<String>()
        for (step in steps) {
            for (url in step()) {
                if (!tried.add(url)) continue
                val side = RadioDirectory.bytes(url)?.let(RadioImageProbe::smallestSide) ?: continue
                if (side >= GOOD_SIDE) return url
                if (side >= SMALLEST_SIDE && side > (best?.second ?: 0)) best = url to side
            }
        }
        return best?.first
    }

    private fun siteOf(homepage: String): String? =
        runCatching { Url(homepage).host.removePrefix("www.") }
            .getOrNull()
            ?.takeUnless { host -> host.isBlank() || RadioLogoRules.sharedSites.any { host == it || host.endsWith(".$it") } }

    private suspend fun isInCountry(
        logo: String,
        countryCode: String,
    ): Boolean {
        val id = RadioLogoRules.tuneInId(logo)?.takeIf { countryCode.isNotBlank() } ?: return true
        val location =
            RadioDirectory.text(RadioLogoRules.tuneInDescribeUrl(id))?.let { body ->
                runCatching { json.decodeFromString(TuneInAnswer.serializer(), body).body.first().location }.getOrNull()
            }
        return RadioLogoRules.isInCountry(location.orEmpty(), countryCode)
    }

    private suspend fun tuneInLogo(
        countryCode: String,
        vararg names: String,
    ): String? {
        for (query in RadioLogoRules.tuneInQueries(*names)) {
            val body = RadioDirectory.text(RadioLogoRules.tuneInUrl(query.encodeURLParameter())) ?: continue
            RadioLogoRules.pick(names.toList(), parseTuneIn(body))?.takeIf { isInCountry(it, countryCode) }?.let { return it }
        }
        return null
    }

    companion object {
        const val KEY = "openmusix.radio.logos.v1"
        private const val GOOD_SIDE = 96
        private const val SMALLEST_SIDE = 32
        private val lenient = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        var shared = RadioLogos(InMemoryStorage())

        /** Name and logo of the stations in a TuneIn answer (results can be nested one level down). */
        fun parseTuneIn(body: String): List<Pair<String, String>> {
            fun walk(items: List<TuneInItem>): List<Pair<String, String>> =
                items.flatMap { item ->
                    val own = if (item.item == "station" && item.image.startsWith("http")) listOf(item.text to item.image) else emptyList()
                    own + walk(item.children)
                }
            return runCatching { walk(lenient.decodeFromString(TuneInAnswer.serializer(), body).body) }.getOrDefault(emptyList())
        }
    }
}
