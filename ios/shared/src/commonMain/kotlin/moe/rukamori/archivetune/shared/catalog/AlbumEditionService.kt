/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.catalog

import moe.rukamori.archivetune.shared.search.SearchPriority
import moe.rukamori.archivetune.shared.search.YouTubeSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.innertube.SearchFilter
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.AlbumReleaseType
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import kotlin.time.Clock

class AlbumEditionService(
    private val storage: KeyValueStorage,
) {
    data class Result(
        val display: List<AlbumItem>,
        val replacements: Map<String, AlbumItem>,
        val baseOf: Map<String, AlbumItem>,
        /** Bloated editions (huge deluxe/box sets) hidden from the artist pages; they stay on the album page under other versions. */
        val otherVersions: List<AlbumItem> = emptyList(),
    )

    @Serializable
    data class StoredAlbum(
        val id: String,
        val playlistId: String,
        val title: String,
        val year: Int?,
        val thumbnail: String,
        val explicit: Boolean,
        val artistNames: List<String> = emptyList(),
        val artistIds: List<String> = emptyList(),
    )

    @Serializable
    data class StoredInfo(
        val fetchedAt: Long,
        val searchedAt: Long = 0L,
        val tracks: List<String>,
        val self: StoredAlbum,
        val siblings: List<StoredAlbum> = emptyList(),
    )

    @Serializable
    private data class Store(
        val infos: Map<String, StoredInfo> = emptyMap(),
    )

    private val json = Json { ignoreUnknownKeys = true }
    private var infos = LinkedHashMap<String, StoredInfo>()
    private var loaded = false

    private fun now(): Long = Clock.System.now().toEpochMilliseconds()

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val store = storage.get(KEY)?.let { runCatching { json.decodeFromString(Store.serializer(), it) }.getOrNull() } ?: Store()
        infos = LinkedHashMap(store.infos)
    }

    private suspend fun persist() {
        val snapshot =
            if (infos.size > MAX_INFOS) {
                infos.entries.sortedByDescending { it.value.fetchedAt }.take(MAX_INFOS).associate { it.key to it.value }
            } else {
                LinkedHashMap(infos)
            }
        val encoded = withContext(Dispatchers.Default) { runCatching { json.encodeToString(Store.serializer(), Store(snapshot)) }.getOrNull() }
        if (encoded != null) storage.set(KEY, encoded)
    }

    fun record(info: StoredInfo) {
        ensureLoaded()
        infos[info.self.id] = info
    }

    private fun infoOf(id: String): StoredInfo? = infos[id]

    private fun freshInfo(
        id: String,
        now: Long,
    ): StoredInfo? = infoOf(id)?.takeIf { now - it.fetchedAt < INFO_TTL_MS }

    private fun tracksOf(id: String): List<String>? = infoOf(id)?.tracks?.takeIf { it.isNotEmpty() }

    private fun compute(albums: List<AlbumItem>): Result {
        val universe = LinkedHashMap<String, AlbumItem>()
        albums.forEach { universe[it.id] = it }
        var frontier = albums.map { it.id }
        repeat(2) {
            val next = mutableListOf<String>()
            for (id in frontier) {
                val info = infoOf(id) ?: continue
                for (sibling in info.siblings) {
                    if (!universe.containsKey(sibling.id)) {
                        universe[sibling.id] = toAlbumItem(sibling)
                        next += sibling.id
                    }
                }
            }
            frontier = next
        }

        val replacements = HashMap<String, AlbumItem>()
        val baseOf = HashMap<String, AlbumItem>()
        val others = LinkedHashMap<String, AlbumItem>()
        for (family in AlbumEditions.families(universe.values.toList())) {
            if (family.size < 2) continue
            val editions = family.map { AlbumEditions.Edition(it, tracksOf(it.id)) }
            for (cluster in AlbumEditions.partition(editions)) {
                if (cluster.size < 2) continue
                val decision = AlbumEditions.decide(cluster)
                val byId = cluster.associateBy { it.album.id }
                val base = byId[decision.baseId]?.album ?: continue
                var display = byId[decision.displayId]?.album ?: continue
                if (display.id != base.id && base.year != null) display = display.copy(year = base.year)
                for (edition in cluster) {
                    if (edition.album.id != decision.displayId) replacements[edition.album.id] = display
                }
                if (display.id != base.id) baseOf[display.id] = base
                val displaySize = byId[decision.displayId]?.tracks?.size ?: 0
                for (edition in cluster) {
                    val size = edition.tracks?.size ?: continue
                    if (AlbumEditions.isBloated(size, displaySize)) others.getOrPut(edition.album.id) { edition.album }
                }
            }
        }

        val shown = LinkedHashMap<String, AlbumItem>()
        for (album in albums) {
            val chosen = replacements[album.id] ?: album
            if (!shown.containsKey(chosen.id)) shown[chosen.id] = chosen
        }
        val listIds = albums.mapTo(HashSet()) { it.id }
        return Result(shown.values.toList(), replacements.filterKeys { it in listIds }, baseOf, others.values.toList())
    }

    fun quick(albums: List<AlbumItem>): Result {
        ensureLoaded()
        return compute(albums)
    }

    private suspend fun fetchInfo(
        album: AlbumItem,
        now: Long,
    ): StoredInfo? {
        val page = YouTube.album(album.id).getOrNull() ?: return null
        val tracks = page.songs.map { it.title }
        if (tracks.isEmpty()) return null
        val siblings =
            page.otherVersions
                .filter { version ->
                    version.id != album.id &&
                        version.releaseType == AlbumReleaseType.ALBUM &&
                        AlbumEditions.sameFamilyTitles(version.title, album.title) &&
                        AlbumEditions.sharesArtist(album, version)
                }.distinctBy { it.id }
        val previous = infoOf(album.id)
        return StoredInfo(
            fetchedAt = now,
            searchedAt = previous?.searchedAt ?: 0L,
            tracks = tracks,
            self = toStored(album),
            siblings = (siblings + previous?.siblings.orEmpty().map(::toAlbumItem)).distinctBy { it.id }.map(::toStored),
        )
    }

    private suspend fun fetchInfos(
        targets: List<AlbumItem>,
        limit: Int,
        now: Long,
    ) {
        val todo = targets.distinctBy { it.id }.filter { freshInfo(it.id, now) == null }.take(limit)
        if (todo.isEmpty()) return
        val semaphore = Semaphore(PARALLEL_FETCHES)
        val results =
            coroutineScope {
                todo.map { album -> async { semaphore.withPermit { album to fetchInfo(album, now) } } }.awaitAll()
            }
        results.forEach { (album, info) -> if (info != null) infos[album.id] = info }
    }

    private suspend fun searchOriginals(
        albums: List<AlbumItem>,
        now: Long,
    ) {
        val candidates =
            albums
                .filter { album ->
                    val info = freshInfo(album.id, now)
                    val albumYear = album.year
                    info != null &&
                        info.searchedAt == 0L &&
                        AlbumEditions.hasEditionMarker(album.title) &&
                        info.siblings.none { sibling ->
                            val siblingYear = sibling.year
                            siblingYear != null &&
                                albumYear != null &&
                                siblingYear <= albumYear &&
                                !AlbumEditions.hasEditionMarker(sibling.title)
                        }
                }.take(MAX_SEARCHES)
        for (album in candidates) {
            val query = listOf(AlbumEditions.familyKey(album.title), album.artists?.firstOrNull()?.name.orEmpty()).joinToString(" ").trim()
            if (query.isBlank()) continue
            val found = YouTubeSearch.search(query, SearchFilter.FILTER_ALBUM, priority = SearchPriority.BACKGROUND).getOrNull()?.items ?: continue
            val matches =
                found
                    .filterIsInstance<AlbumItem>()
                    .filter { version ->
                        version.id != album.id &&
                            version.releaseType == AlbumReleaseType.ALBUM &&
                            AlbumEditions.sameFamilyTitles(version.title, album.title) &&
                            AlbumEditions.sharesArtist(album, version)
                    }.distinctBy { it.id }
            val info = infos[album.id] ?: continue
            infos[album.id] =
                info.copy(
                    searchedAt = now,
                    siblings = (info.siblings + matches.map(::toStored)).distinctBy { it.id },
                )
        }
    }

    suspend fun refine(albums: List<AlbumItem>): Result {
        ensureLoaded()
        val now = now()
        val fullAlbums =
            albums
                .filter { it.releaseType == AlbumReleaseType.ALBUM }
                .sortedBy { if (AlbumEditions.hasEditionMarker(it.title)) 0 else 1 }
        fetchInfos(fullAlbums, MAX_LIST_FETCHES, now)
        searchOriginals(fullAlbums, now)
        val discovered =
            fullAlbums
                .flatMap { album -> infoOf(album.id)?.siblings.orEmpty().map(::toAlbumItem) }
                .filter { sibling -> fullAlbums.none { it.id == sibling.id } }
        fetchInfos(discovered, MAX_SIBLING_FETCHES, now)
        persist()
        return compute(albums)
    }

    fun siblingsOf(albumId: String): List<AlbumItem> {
        ensureLoaded()
        val own = infos[albumId]?.siblings.orEmpty()
        val reverse =
            infos.values
                .filter { info -> info.self.id != albumId && info.siblings.any { it.id == albumId } }
                .flatMap { info -> listOf(info.self) + info.siblings }
        return (own + reverse).filter { it.id != albumId }.distinctBy { it.id }.map(::toAlbumItem)
    }

    companion object {
        const val KEY = "openmusix.album.editions.v1"
        const val INFO_TTL_MS = 45L * 24 * 60 * 60 * 1000
        const val MAX_INFOS = 600
        const val MAX_LIST_FETCHES = 45
        const val MAX_SIBLING_FETCHES = 25
        const val MAX_SEARCHES = 8
        const val PARALLEL_FETCHES = 3

        fun toStored(album: AlbumItem) =
            StoredAlbum(
                id = album.id,
                playlistId = album.playlistId,
                title = album.title,
                year = album.year,
                thumbnail = album.thumbnail,
                explicit = album.explicit,
                artistNames = album.artists.orEmpty().map { it.name },
                artistIds = album.artists.orEmpty().map { it.id.orEmpty() },
            )

        fun toAlbumItem(stored: StoredAlbum) =
            AlbumItem(
                browseId = stored.id,
                playlistId = stored.playlistId,
                title = stored.title,
                artists =
                    stored.artistNames
                        .mapIndexed { index, name -> Artist(name, stored.artistIds.getOrNull(index)?.takeIf { it.isNotBlank() }) }
                        .takeIf { it.isNotEmpty() },
                year = stored.year,
                thumbnail = stored.thumbnail,
                explicit = stored.explicit,
            )
    }
}

object SharedCatalog {
    var editions: AlbumEditionService = AlbumEditionService(InMemoryStorage())
    var albumKinds: AlbumKindRepository = AlbumKindRepository(InMemoryStorage())
    var newReleases: NewReleasesLoader = NewReleasesLoader(InMemoryStorage())
}
