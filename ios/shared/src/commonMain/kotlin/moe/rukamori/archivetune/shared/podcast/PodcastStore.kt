/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.podcast

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.player.PodcastMemory
import kotlin.time.Clock

/** How far an episode was heard. Same rules as Android's `EpisodeProgress`. */
@Serializable
data class EpisodeProgress(
    val positionMs: Long,
    val durationMs: Long,
    val finished: Boolean,
    val updatedAt: Long,
) {
    val fraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    /** Where to start again: a finished episode starts over. */
    val resumeMs: Long
        get() = if (finished) 0L else positionMs

    companion object {
        private const val MIN_POSITION_MS = 15_000L
        private const val END_MARGIN_MS = 30_000L
        private const val END_FRACTION = 0.97f

        /** Null when too little was heard to be worth remembering. */
        fun of(
            positionMs: Long,
            durationMs: Long,
            now: Long,
        ): EpisodeProgress? {
            if (positionMs < MIN_POSITION_MS) return null
            val finished = durationMs > 0L && (durationMs - positionMs <= END_MARGIN_MS || positionMs >= durationMs * END_FRACTION)
            return EpisodeProgress(positionMs, durationMs, finished, now)
        }
    }
}

/** The show an episode belongs to, null for anything but a podcast. */
fun SongItem.podcastShowKey(): String? {
    if (!isPodcast) return null
    val show = artists.firstOrNull() ?: return null
    return show.id?.takeIf(String::isNotBlank) ?: show.name.takeIf(String::isNotBlank)
}

/** Positions in episodes and the speed chosen for each show. */
class PodcastStore(
    private val storage: KeyValueStorage,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : PodcastMemory {
    private val json = Json { ignoreUnknownKeys = true }
    private val progressSerializer = MapSerializer(String.serializer(), EpisodeProgress.serializer())
    private val speedSerializer = MapSerializer(String.serializer(), Float.serializer())
    private var writtenAt = 0L

    private val _progress =
        MutableStateFlow(
            storage.get(PROGRESS_KEY)?.let { runCatching { json.decodeFromString(progressSerializer, it) }.getOrNull() } ?: emptyMap(),
        )
    val progress: StateFlow<Map<String, EpisodeProgress>> = _progress.asStateFlow()

    private val _speeds =
        MutableStateFlow(
            storage.get(SPEEDS_KEY)?.let { runCatching { json.decodeFromString(speedSerializer, it) }.getOrNull() } ?: emptyMap(),
        )
    val speeds: StateFlow<Map<String, Float>> = _speeds.asStateFlow()

    override fun resumeMs(song: SongItem): Long = if (song.isPodcast) _progress.value[song.id]?.resumeMs ?: 0L else 0L

    override fun speed(song: SongItem): Float? = song.podcastShowKey()?.let { _speeds.value[it] }

    override fun onSpeedChosen(
        song: SongItem,
        speed: Float,
    ) {
        song.podcastShowKey()?.let { setSpeed(it, speed) }
    }

    fun setSpeed(
        showKey: String,
        speed: Float,
    ) {
        _speeds.value += (showKey to speed)
        storage.set(SPEEDS_KEY, json.encodeToString(speedSerializer, _speeds.value))
    }

    /** What the person says, whatever was heard. Not finished anymore means not started. */
    fun setFinished(
        episode: PodcastEpisodeRef,
        finished: Boolean,
    ) {
        val time = now()
        val length = _progress.value[episode.id]?.durationMs?.takeIf { it > 0L } ?: (episode.durationSec * 1000L)
        _progress.value =
            if (finished) _progress.value + (episode.id to EpisodeProgress(length, length, finished = true, time)) else _progress.value - episode.id
        write(time)
    }

    /** [flush] writes at once; otherwise the positions are written at most every 30 seconds. */
    fun record(
        episodeId: String,
        positionMs: Long,
        durationMs: Long,
        flush: Boolean,
    ) {
        val time = now()
        val entry = EpisodeProgress.of(positionMs, durationMs, time)
        if (entry == null) {
            // Back at the beginning: forget the old position, unless nothing was known.
            if (episodeId !in _progress.value) return
            _progress.value -= episodeId
            write(time)
            return
        }
        var entries = _progress.value + (episodeId to entry)
        val extra = entries.size - MAX_EPISODES
        if (extra > 0) {
            entries = entries - entries.entries.sortedBy { it.value.updatedAt }.take(extra).map { it.key }.toSet()
        }
        _progress.value = entries
        if (flush || time - writtenAt >= WRITE_INTERVAL_MS) write(time)
    }

    private fun write(time: Long) {
        writtenAt = time
        storage.set(PROGRESS_KEY, json.encodeToString(progressSerializer, _progress.value))
    }

    companion object {
        const val PROGRESS_KEY = "openmusix.podcast.progress.v1"
        const val SPEEDS_KEY = "openmusix.podcast.speeds.v1"
        private const val MAX_EPISODES = 500
        private const val WRITE_INTERVAL_MS = 30_000L
        val speedOptions = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

        var shared: PodcastStore = PodcastStore(InMemoryStorage())
    }
}
