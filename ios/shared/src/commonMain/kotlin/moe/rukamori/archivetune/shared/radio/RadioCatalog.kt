/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * Lists of the Radio tab: search results, stations of one kind, and the
 * directory part of a region. Same rules as Android's RadioViewModel.
 */

package moe.rukamori.archivetune.shared.radio

object RadioCatalog {
    fun rank(
        query: String,
        directory: List<DirectoryStation>,
    ): List<RadioFavorite> {
        val stations = LinkedHashMap<String, RadioFavorite>()
        val curated =
            RadioStations.all.map { station ->
                stations[station.mediaId] = station.toFavorite()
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
                stations[station.mediaId] = station.toFavorite()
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
                !entry.curated && shownCurated.any { it.countryCode == entry.countryCode && it.hasCopy(entry.name) }
            }.mapNotNull { stations[it.mediaId] }
    }

    /** Stations of one kind; null when the directory did not answer and nothing curated fits. */
    suspend fun genre(
        area: RadioArea,
        genre: RadioGenre,
    ): List<RadioFavorite>? {
        val curated = curatedOf(area).filter { genre.matches("", it.subtitle) }
        val directory =
            if (area == RadioArea.USA) {
                RadioDirectory.genreStations(genre, area.countryCode)
            } else {
                RadioDirectory.canadaIndex().ifEmpty { null }?.filter { station ->
                    (area == RadioArea.CANADA || RadioPlaces.isQuebec("${station.city.orEmpty()} ${station.name}")) && genre.matches(station.tags.orEmpty())
                }
            }
        if (directory == null && curated.isEmpty()) return null
        val others =
            directory
                .orEmpty()
                .filterNot { station -> curated.any { it.hasCopy(station.name) } }
                .distinctBy { RadioSearch.identity(it.name) }
                .take(150)
        return curated.map { it.toFavorite() } + others.map { it.toFavorite() }
    }

    /** Directory stations of a region, without the curated ones already listed in Québec's own sections. */
    suspend fun region(region: RadioRegion): List<RadioFavorite> {
        val curated = if (region == RadioRegion.QUEBEC_MORE) curatedOf(RadioArea.QUEBEC) else emptyList()
        return RadioDirectory.regionStations(region).filterNot { station -> curated.any { it.hasCopy(station.name) } }.map { it.toFavorite() }
    }

    private fun curatedOf(area: RadioArea) = RadioStations.all.filter { it.region.area == area }

    private fun RadioStation.hasCopy(name: String) = RadioSearch.isCopyOf(this.name, directoryQuery, "$subtitle ${region.nameFr}", name)
}
