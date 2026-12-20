/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.catalog

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.AlbumReleaseType
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.filterVideo
import moe.rukamori.archivetune.shared.catalog.ExplicitDuplicates.dropCleanTwins
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import kotlin.time.Clock

object NewReleaseSweepTracker {
    const val BASELINE_DAY = 0L
    const val FRESH_DAYS = 30L
    const val MAX_SEEN_ENTRIES = 3000
    const val MAX_SWEPT_ARTISTS = 500

    @Serializable
    data class State(
        val seen: Map<String, Long> = emptyMap(),
        val sweptArtists: Set<String> = emptySet(),
    )

    data class Outcome(
        val state: State,
        val freshAlbumIds: Set<String>,
    )

    fun update(
        state: State,
        releasesByArtist: Map<String, List<String>>,
        today: Long,
    ): Outcome {
        val seen = LinkedHashMap(state.seen)
        val swept = LinkedHashSet(state.sweptArtists)
        for ((artistId, albumIds) in releasesByArtist) {
            val firstSweep = artistId !in swept
            for (albumId in albumIds) {
                if (albumId.isBlank() || albumId in seen) continue
                seen[albumId] = if (firstSweep) BASELINE_DAY else today
            }
            swept += artistId
        }
        val fresh =
            releasesByArtist.values
                .flatten()
                .filter { id ->
                    val day = seen[id] ?: return@filter false
                    day != BASELINE_DAY && today - day <= FRESH_DAYS
                }.toSet()
        val boundedSeen =
            if (seen.size <= MAX_SEEN_ENTRIES) {
                seen
            } else {
                seen.entries
                    .sortedByDescending { it.value }
                    .take(MAX_SEEN_ENTRIES)
                    .associate { it.key to it.value }
            }
        val boundedSwept = swept.toList().takeLast(MAX_SWEPT_ARTISTS).toSet()
        return Outcome(State(boundedSeen, boundedSwept), fresh)
    }
}

data class NewReleaseContent(
    val albums: List<AlbumItem>,
    val singles: List<AlbumItem>,
    val eps: List<AlbumItem>,
) {
    val isEmpty: Boolean
        get() = albums.isEmpty() && singles.isEmpty() && eps.isEmpty()
}

class NewReleasesLoader(
    private val storage: KeyValueStorage,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var cached: List<AlbumItem> = emptyList()
    private var cachedAt = 0L

    private fun now(): Long = Clock.System.now().toEpochMilliseconds()

    fun cachedContent(): NewReleaseContent? = cached.takeIf { it.isNotEmpty() }?.let(::split)

    suspend fun load(followed: List<Pair<String, String>>): NewReleaseContent {
        if (cached.isNotEmpty() && now() - cachedAt < CACHE_MS) return split(cached)
        val catalogue = YouTube.newReleaseAlbums().getOrNull().orEmpty()
        val swept = if (followed.isEmpty()) emptyList() else keepFresh(sweep(followed.take(MAX_SWEEP_ARTISTS)))
        val ranks = followed.mapIndexed { index, (id, _) -> id to index }.toMap()
        val all =
            (catalogue + swept)
                .distinctBy { it.id }
                .filterVideo()
                .dropCleanTwins()
                .withIndex()
                .sortedWith(
                    compareBy<IndexedValue<AlbumItem>> { indexed ->
                        indexed.value.artists.orEmpty().firstNotNullOfOrNull { artist -> artist.id?.let(ranks::get) } ?: Int.MAX_VALUE
                    }.thenBy { it.index },
                ).map { it.value }
        if (all.isEmpty() && catalogue.isEmpty()) error("Impossible de charger les nouveautés.")
        cached = all
        cachedAt = now()
        return split(all)
    }

    private fun split(albums: List<AlbumItem>) =
        NewReleaseContent(
            albums = albums.filter { it.releaseType == AlbumReleaseType.ALBUM },
            singles = albums.filter { it.releaseType == AlbumReleaseType.SINGLE },
            eps = albums.filter { it.releaseType == AlbumReleaseType.EP },
        )

    private fun keepFresh(releasesByArtist: List<Pair<String, List<AlbumItem>>>): List<AlbumItem> {
        if (releasesByArtist.isEmpty()) return emptyList()
        val state = storage.get(KEY)?.let { runCatching { json.decodeFromString(NewReleaseSweepTracker.State.serializer(), it) }.getOrNull() } ?: NewReleaseSweepTracker.State()
        val outcome =
            NewReleaseSweepTracker.update(
                state = state,
                releasesByArtist = releasesByArtist.associate { (artistId, albums) -> artistId to albums.map { it.id } },
                today = now() / 86_400_000L,
            )
        storage.set(KEY, json.encodeToString(NewReleaseSweepTracker.State.serializer(), outcome.state))
        return releasesByArtist.flatMap { it.second }.filter { it.id in outcome.freshAlbumIds }
    }

    private suspend fun sweep(artists: List<Pair<String, String>>): List<Pair<String, List<AlbumItem>>> {
        val currentYear = (1970 + now() / 31_556_952_000L).toInt()
        val semaphore = Semaphore(SWEEP_CONCURRENCY)
        val pages =
            coroutineScope {
                artists.map { (artistId, artistName) ->
                    async { semaphore.withPermit { YouTube.artist(artistId).getOrNull()?.let { Triple(artistId, artistName, it) } } }
                }.awaitAll()
            }
        return pages.filterNotNull().map { (artistId, artistName, page) ->
            artistId to
                page.sections.flatMap { section ->
                    val releaseType =
                        when {
                            section.title.contains("single", ignoreCase = true) -> AlbumReleaseType.SINGLE
                            section.title.contains("ep", ignoreCase = true) -> AlbumReleaseType.EP
                            else -> AlbumReleaseType.ALBUM
                        }
                    section.items.filterIsInstance<AlbumItem>().map { album ->
                        album.copy(
                            artists = album.artists?.takeIf { it.isNotEmpty() } ?: listOf(Artist(name = artistName, id = artistId)),
                            releaseType = releaseType,
                        )
                    }
                }.filter { album -> album.year == null || album.year!! >= currentYear - 1 }
        }
    }

    companion object {
        const val KEY = "openmusix.newreleases.sweep.v1"
        const val CACHE_MS = 5 * 60 * 1000L
        const val MAX_SWEEP_ARTISTS = 30
        const val SWEEP_CONCURRENCY = 4
    }
}
