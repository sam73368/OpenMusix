/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.stats

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.library.toSaved

@Serializable
data class ListenEvent(
    val id: String,
    val at: Long,
    val seconds: Int,
)

@Serializable
data class StatsData(
    val songs: Map<String, SavedSong> = emptyMap(),
    val events: List<ListenEvent> = emptyList(),
)

enum class StatsPeriod(
    val label: String,
    val days: Int?,
) {
    DAY("24 h", 1),
    WEEK("1 semaine", 7),
    MONTH("1 mois", 30),
    THREE_MONTHS("3 mois", 91),
    SIX_MONTHS("6 mois", 182),
    YEAR("1 an", 365),
    ALL("Tout", null),
}

data class SongStat(
    val song: SavedSong,
    val plays: Int,
    val seconds: Long,
)

data class ArtistStat(
    val name: String,
    val id: String?,
    val thumbnail: String?,
    val plays: Int,
    val seconds: Long,
    val songs: Int = 1,
)

data class AlbumStat(
    val name: String,
    val id: String?,
    val artist: String?,
    val thumbnail: String?,
    val plays: Int,
)

data class StatsSummary(
    val totalSeconds: Long,
    val plays: Int,
    val distinctSongs: Int,
    val distinctArtists: Int,
    val byWeekday: List<Long> = List(7) { 0L },
    val byHour: List<Long> = List(24) { 0L },
    val topSongs: List<SongStat>,
    val topArtists: List<ArtistStat>,
    val topAlbums: List<AlbumStat>,
)

class StatsStore(
    private val storage: KeyValueStorage,
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val _data = MutableStateFlow(load())
    val data: StateFlow<StatsData> = _data.asStateFlow()

    private fun load(): StatsData =
        storage.get(KEY)?.let { runCatching { json.decodeFromString(StatsData.serializer(), it) }.getOrNull() }
            ?: StatsData()

    private fun save(updated: StatsData) {
        _data.value = updated
        storage.set(KEY, json.encodeToString(StatsData.serializer(), updated))
    }

    fun record(
        song: SongItem,
        startedAtMs: Long,
        listenedMs: Long,
    ) {
        if (!counts(song.duration, listenedMs)) return
        val current = _data.value
        val events = (current.events + ListenEvent(song.id, startedAtMs / 1000, (listenedMs / 1000).toInt())).takeLast(MAX_EVENTS)
        val kept = events.mapTo(HashSet()) { it.id }
        val songs = (current.songs + (song.id to song.toSaved())).filterKeys { it in kept }
        save(StatsData(songs, events))
    }

    fun clear() = save(StatsData())

    fun summary(
        period: StatsPeriod,
        nowSec: Long,
        limit: Int = 10,
    ): StatsSummary = summarize(_data.value, period, nowSec, limit)

    companion object {
        const val KEY = "openmusix.stats.v1"
        const val MAX_EVENTS = 6000
        const val MIN_LISTEN_MS = 30_000L

        fun counts(
            durationSec: Int?,
            listenedMs: Long,
        ): Boolean {
            if (listenedMs >= MIN_LISTEN_MS) return true
            val duration = durationSec ?: return false
            return duration > 0 && listenedMs >= duration * 500L
        }

        fun summarize(
            data: StatsData,
            period: StatsPeriod,
            nowSec: Long,
            limit: Int,
        ): StatsSummary = summarizeBetween(data, period.days?.let { nowSec - it * 86_400L } ?: Long.MIN_VALUE, Long.MAX_VALUE, limit)

        /** 0 is Sunday; the first of January 1970 was a Thursday. */
        fun weekday(
            epochSec: Long,
            utcOffsetSec: Int,
        ): Int = ((epochSec + utcOffsetSec).floorDiv(86_400L) + 4).mod(7)

        fun summarizeBetween(
            data: StatsData,
            fromSec: Long,
            untilSec: Long,
            limit: Int,
            utcOffsetSec: Int = 0,
        ): StatsSummary {
            val events = data.events.filter { it.at in fromSec..untilSec && data.songs.containsKey(it.id) }
            val bySong = events.groupBy { it.id }
            val topSongs =
                bySong
                    .map { (id, list) -> SongStat(data.songs.getValue(id), list.size, list.sumOf { it.seconds.toLong() }) }
                    .sortedWith(compareByDescending<SongStat> { it.plays }.thenByDescending { it.seconds })
            val artistMap = LinkedHashMap<String, ArtistStat>()
            topSongs.forEach { stat ->
                stat.song.artists.filter { it.name.isNotBlank() }.forEach { artist ->
                    val key = artist.id ?: artist.name.lowercase()
                    val previous = artistMap[key]
                    artistMap[key] =
                        ArtistStat(
                            name = artist.name,
                            id = artist.id,
                            thumbnail = previous?.thumbnail ?: stat.song.thumbnail,
                            plays = (previous?.plays ?: 0) + stat.plays,
                            seconds = (previous?.seconds ?: 0L) + stat.seconds,
                            songs = (previous?.songs ?: 0) + 1,
                        )
                }
            }
            val albumMap = LinkedHashMap<String, AlbumStat>()
            topSongs.forEach { stat ->
                val name = stat.song.albumName?.takeIf { it.isNotBlank() } ?: return@forEach
                val key = stat.song.albumId ?: name.lowercase()
                val previous = albumMap[key]
                albumMap[key] =
                    AlbumStat(
                        name = name,
                        id = stat.song.albumId,
                        artist = previous?.artist ?: stat.song.artists.firstOrNull()?.name,
                        thumbnail = previous?.thumbnail ?: stat.song.thumbnail,
                        plays = (previous?.plays ?: 0) + stat.plays,
                    )
            }
            return StatsSummary(
                totalSeconds = events.sumOf { it.seconds.toLong() },
                plays = events.size,
                distinctSongs = bySong.size,
                distinctArtists = artistMap.size,
                byWeekday = LongArray(7).also { days -> events.forEach { days[weekday(it.at, utcOffsetSec)] += it.seconds.toLong() } }.toList(),
                byHour = LongArray(24).also { hours -> events.forEach { hours[((it.at + utcOffsetSec).mod(86_400L) / 3_600L).toInt()] += it.seconds.toLong() } }.toList(),
                topSongs = topSongs.take(limit),
                topArtists = artistMap.values.sortedWith(compareByDescending<ArtistStat> { it.plays }.thenByDescending { it.seconds }).take(limit),
                topAlbums = albumMap.values.sortedByDescending { it.plays }.take(limit),
            )
        }
    }
}

fun formatListeningTime(seconds: Long): String {
    val minutes = seconds / 60
    val hours = minutes / 60
    return when {
        hours >= 1 -> "$hours h ${(minutes % 60).toString().padStart(2, '0')} min"
        else -> "$minutes min"
    }
}

val LocalStats = staticCompositionLocalOf { StatsStore(InMemoryStorage()) }
