/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.views

import moe.rukamori.archivetune.shared.search.SearchPriority
import moe.rukamori.archivetune.shared.search.YouTubeSearch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.innertube.SearchFilter
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.viewCount
import moe.rukamori.archivetune.shared.catalog.SongVersions
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.settings.LocalSettings
import kotlin.time.TimeMark
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

@Serializable
private data class SavedViewCounts(
    val songs: Map<String, Long> = emptyMap(),
    val groups: Map<String, Long> = emptyMap(),
    val lookedUp: Set<String> = emptySet(),
)

class ViewCounts(
    private val storage: KeyValueStorage,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val lowDataActive: () -> Boolean = { false },
    private val songCount: suspend (String) -> Long? = { YouTube.viewCount(it).getOrNull() },
    private val searchSongs: suspend (String) -> List<SongItem>? = { query ->
        YouTubeSearch.search(query, SearchFilter.FILTER_SONG, priority = SearchPriority.BACKGROUND).getOrNull()?.items?.filterIsInstance<SongItem>()
    },
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val songs = mutableStateMapOf<String, Long>()
    private val groups = mutableStateMapOf<String, Long>()
    private val lookedUp = mutableStateMapOf<String, Boolean>()
    private val failedAt = HashMap<String, TimeMark>()
    private val inFlight = HashSet<String>()
    private val permits = Semaphore(6)
    private var saving: Job? = null

    init {
        storage
            .get(KEY)
            ?.let { runCatching { json.decodeFromString(SavedViewCounts.serializer(), it) }.getOrNull() }
            ?.let { saved ->
                songs.putAll(saved.songs)
                groups.putAll(saved.groups)
                saved.lookedUp.forEach { lookedUp[it] = true }
            }
    }

    fun ofSong(id: String): Long? = songs[id]

    fun ofGroup(key: String): Long? = groups[key]

    fun raiseGroup(
        key: String,
        count: Long,
    ) {
        if (count <= (groups[key] ?: -1L)) return
        groups[key] = count
        saveSoon()
    }

    suspend fun load(id: String) {
        if (id in songs || lowDataActive()) return
        once("s|$id") {
            val count = songCount(id)?.takeIf { it >= 0 } ?: return@once false
            songs[id] = count
            true
        }
    }

    suspend fun loadGroup(group: SongVersions.ViewGroup) {
        if (group.key in lookedUp || lowDataActive()) return
        once("g|${group.key}") {
            val found = searchSongs(group.query) ?: return@once false
            found.filter { SongVersions.groupKeyOf(it) == group.key }.mapNotNull { it.viewCount }.maxOrNull()?.let { raiseGroup(group.key, it) }
            lookedUp[group.key] = true
            true
        }
    }

    private suspend fun once(
        key: String,
        fetch: suspend () -> Boolean,
    ) {
        if (failedAt[key]?.let { it.elapsedNow() < RETRY_AFTER } == true || !inFlight.add(key)) return
        try {
            permits.withPermit { if (fetch()) saveSoon() else failedAt[key] = TimeSource.Monotonic.markNow() }
        } finally {
            inFlight.remove(key)
        }
    }

    private fun saveSoon() {
        if (saving?.isActive == true) return
        saving =
            scope.launch {
                delay(SAVE_DELAY_MS)
                val saved = SavedViewCounts(songs.latest(), groups.latest(), lookedUp.latest().keys)
                storage.set(KEY, json.encodeToString(SavedViewCounts.serializer(), saved))
            }
    }

    private fun <T> Map<String, T>.latest(): Map<String, T> = entries.toList().takeLast(MAX_SAVED).associate { it.key to it.value }

    companion object {
        const val KEY = "openmusix.viewcounts.v1"
        const val SAVE_DELAY_MS = 3_000L
        private const val MAX_SAVED = 4_000
        private val RETRY_AFTER = 10.minutes

        var shared = ViewCounts(InMemoryStorage())
    }
}

val LocalViewCountGroupLookup = staticCompositionLocalOf { true }

private val YouTubeVideoId = Regex("^[A-Za-z0-9_-]{11}$")

internal fun compactCount(count: Long): String {
    fun oneDecimal(divisor: Long): String {
        val tenths = count / (divisor / 10)
        return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
    }
    return when {
        count < 1_000 -> "$count"
        count < 10_000 -> oneDecimal(1_000) + "K"
        count < 1_000_000 -> "${count / 1_000}K"
        count < 10_000_000 -> oneDecimal(1_000_000) + "M"
        count < 1_000_000_000 -> "${count / 1_000_000}M"
        count < 10_000_000_000 -> oneDecimal(1_000_000_000) + "B"
        else -> "${count / 1_000_000_000}B"
    }
}

@Composable
internal fun rememberViewCountText(song: SongItem): String? {
    val settings by LocalSettings.current.settings.collectAsState()
    val groupLookup = LocalViewCountGroupLookup.current
    val counts = ViewCounts.shared
    val artist = song.artists.firstOrNull()?.name
    val onYouTube = remember(song.id) { YouTubeVideoId.matches(song.id) } && !song.isPodcast
    val group = remember(song.title, artist, onYouTube) { if (onYouTube) SongVersions.viewGroupOf(song.title, artist) else null }
    if (!settings.showViewCounts) return null

    val known = song.viewCount
    LaunchedEffect(song.id, onYouTube, known == null) {
        if (onYouTube && known == null && song.viewCountText.isNullOrBlank()) {
            delay(250)
            counts.load(song.id)
        }
    }
    val own = listOfNotNull(known, if (onYouTube) counts.ofSong(song.id) else null).maxOrNull()
    LaunchedEffect(group?.key, own) {
        if (group != null && own != null) counts.raiseGroup(group.key, own)
    }
    LaunchedEffect(group?.key, groupLookup) {
        if (group != null && groupLookup) {
            delay(400)
            counts.loadGroup(group)
        }
    }
    val best = listOfNotNull(own, group?.let { counts.ofGroup(it.key) }).maxOrNull()
    return best?.let { "${compactCount(it)} vues" } ?: song.viewCountText?.takeIf { it.isNotBlank() }
}
