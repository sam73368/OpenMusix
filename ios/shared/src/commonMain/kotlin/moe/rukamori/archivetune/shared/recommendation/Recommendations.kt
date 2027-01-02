/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.recommendation

import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.LibraryData
import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.radio.isRadioMediaId
import moe.rukamori.archivetune.shared.stats.StatsData
import kotlin.time.Clock

class RecommendedSong(
    val song: SongItem,
    val reason: String,
    val artistId: String?,
)

class RecommendationShelves(
    val forYou: List<RecommendedSong> = emptyList(),
    val discover: List<RecommendedSong> = emptyList(),
    val similar: List<RecommendedSong> = emptyList(),
    val coldStart: Boolean = false,
)

/** Same shelves as Android's home page, worked out on the phone from what it already keeps. */
object Recommendations {
    fun build(
        library: LibraryData,
        stats: StatsData,
        downloads: List<SavedSong>,
        current: SongItem?,
        recencyWeight: Float,
        nowMs: Long = Clock.System.now().toEpochMilliseconds(),
    ): RecommendationShelves {
        val playlistSongs = library.ownPlaylists.flatMap { it.songs }
        val known =
            (library.likedSongs + library.history + downloads + playlistSongs + stats.songs.values)
                .filterNot { it.isPodcast || it.id.isRadioMediaId() }
                .associateBy { it.id }
        if (known.isEmpty()) return RecommendationShelves(coldStart = true)
        val liked = library.likedSongs.mapTo(HashSet()) { it.id }
        val rejected = library.notRecommended.toSet()
        val plays = stats.events.groupBy { it.id }
        val added = playlistSongs.groupingBy { it.id }.eachCount()
        val songs =
            known.values.map { song ->
                val events = plays[song.id].orEmpty()
                val seconds = song.duration ?: 0
                val shares = if (seconds > 0) events.map { (it.seconds.toFloat() / seconds).coerceIn(0f, 1f) } else emptyList()
                RecSongStats(
                    songId = song.id,
                    title = song.title,
                    artistIds = song.artists.map { it.id ?: it.name },
                    artistNames = song.artists.map { it.name },
                    albumId = song.albumId,
                    albumTitle = song.albumName,
                    thumbnailUrl = song.thumbnail,
                    libraryAvailable = song.id !in rejected,
                    playCount = events.size,
                    totalListenedMs = events.sumOf { it.seconds * 1000L },
                    avgCompletion = if (shares.isEmpty()) 0.5f else shares.average().toFloat(),
                    earlySkipCount = 0,
                    lastPlayedAtMs = (events.maxOfOrNull { it.at } ?: 0L) * 1000L,
                    liked = song.id in liked,
                    playlistAddCount = added[song.id] ?: 0,
                )
            }
        val artists = artistStats(songs)
        val context = RecContext(current?.id, current?.artists.orEmpty().map { it.id ?: it.name }, current?.album?.id)
        val config = RecEngineConfig(recencyWeight = recencyWeight)
        val candidates = RecommendationEngine.generateCandidates(songs, artists, context, config)

        fun rank(
            from: List<RecommendationEngine.Candidate>,
            around: RecContext,
            settings: RecEngineConfig,
        ) = RecommendationEngine.rank(from, songs, artists, library.recFeedback, emptyMap(), around, settings, nowMs)

        fun List<RankedRecommendation>.toSongs() = mapNotNull { item -> known[item.stats.songId]?.let { RecommendedSong(it.toSongItem(), item.text(), item.stats.artistIds.firstOrNull()) } }
        val forYou = rank(candidates, context, config)
        return RecommendationShelves(
            forYou = forYou.toSongs(),
            discover = rank(candidates.filter { it.stats.playCount == 0 }, RecContext(), config.copy(diversityArtistCap = 3)).toSongs(),
            similar = if (current == null) emptyList() else forYou.filter { it.reason == RecReason.SAME_ARTIST_AS_CONTEXT || it.reason == RecReason.SAME_ALBUM_AS_CONTEXT }.toSongs(),
            coldStart = RecommendationEngine.isColdStart(songs, artists, config),
        )
    }

    private fun artistStats(songs: List<RecSongStats>): List<RecArtistStats> {
        val artists = LinkedHashMap<String, RecArtistStats>()
        songs.forEach { song ->
            song.artistIds.forEachIndexed { index, id ->
                val known = artists[id] ?: RecArtistStats(id, song.artistNames.getOrNull(index) ?: id, 0, 0L, 0L, 0)
                artists[id] =
                    known.copy(
                        playCount = known.playCount + song.playCount,
                        totalListenedMs = known.totalListenedMs + song.totalListenedMs,
                        lastPlayedAtMs = maxOf(known.lastPlayedAtMs, song.lastPlayedAtMs),
                        likedSongCount = known.likedSongCount + if (song.liked) 1 else 0,
                    )
            }
        }
        return artists.values.toList()
    }

    private fun RankedRecommendation.text(): String =
        when (reason) {
            RecReason.TOP_ARTIST -> "Parce que vous écoutez ${reasonSeed.orEmpty()}"
            RecReason.NOVEL_FROM_LIKED_ARTIST -> "D'artistes que vous aimez, comme ${reasonSeed.orEmpty()}"
            RecReason.SAME_ARTIST_AS_CONTEXT -> "Semblable à ce qui joue"
            RecReason.SAME_ALBUM_AS_CONTEXT -> "De l'album en cours de lecture"
            RecReason.FORGOTTEN_FAVORITE -> "Un favori que vous n'avez pas écouté depuis longtemps"
            RecReason.DISCOVERY_KEYWORD -> "Un titre que vous n'avez jamais écouté"
            RecReason.KEEP_LISTENING_ARTIST -> "Les artistes que vous avez écoutés cette semaine"
        }
}
