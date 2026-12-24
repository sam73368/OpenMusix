/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.podcast

import android.content.Context
import android.content.SharedPreferences
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import moe.rukamori.archivetune.models.MediaMetadata

/** How far an episode was heard. */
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

    fun encode(): String = "$positionMs|$durationMs|${if (finished) 1 else 0}|$updatedAt"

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
            val finished =
                durationMs > 0L &&
                    (durationMs - positionMs <= END_MARGIN_MS || positionMs >= durationMs * END_FRACTION)
            return EpisodeProgress(positionMs, durationMs, finished, now)
        }

        fun decode(raw: String): EpisodeProgress? {
            val parts = raw.split('|')
            if (parts.size != 4) return null
            return EpisodeProgress(
                positionMs = parts[0].toLongOrNull() ?: return null,
                durationMs = parts[1].toLongOrNull() ?: return null,
                finished = parts[2] == "1",
                updatedAt = parts[3].toLongOrNull() ?: return null,
            )
        }
    }
}

/** Positions in podcast episodes. Kept out of the database: no migration, and any sync leaves them alone. */
object PodcastProgress {
    private const val PREFS = "podcast_progress"
    private const val MAX_EPISODES = 500
    private const val WRITE_INTERVAL_MS = 30_000L

    private val _entries = MutableStateFlow<Map<String, EpisodeProgress>>(emptyMap())
    val entries: StateFlow<Map<String, EpisodeProgress>> = _entries.asStateFlow()

    @Volatile
    private var prefs: SharedPreferences? = null
    private val writtenAt = HashMap<String, Long>()

    @Synchronized
    fun load(context: Context): SharedPreferences {
        prefs?.let { return it }
        val store = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _entries.value =
            store.all
                .mapNotNull { (id, raw) -> (raw as? String)?.let(EpisodeProgress::decode)?.let { id to it } }
                .toMap()
        prefs = store
        return store
    }

    fun resumeMs(
        context: Context,
        episodeId: String,
    ): Long {
        load(context)
        return _entries.value[episodeId]?.resumeMs ?: 0L
    }

    /** What the person says, whatever was heard. Not finished anymore means not started. */
    @Synchronized
    fun setFinished(
        context: Context,
        episode: PodcastEpisodeRef,
        finished: Boolean,
    ) {
        val store = load(context)
        if (finished) {
            val length = _entries.value[episode.id]?.durationMs?.takeIf { it > 0L } ?: (episode.durationSec * 1000L)
            val progress = EpisodeProgress(length, length, finished = true, System.currentTimeMillis())
            _entries.update { it + (episode.id to progress) }
            store.edit().putString(episode.id, progress.encode()).apply()
        } else {
            _entries.update { it - episode.id }
            store.edit().remove(episode.id).apply()
        }
    }

    /** [flush] writes at once; otherwise the file is written at most every 30 seconds. */
    @Synchronized
    fun record(
        context: Context,
        episodeId: String,
        positionMs: Long,
        durationMs: Long,
        flush: Boolean,
    ) {
        val store = load(context)
        val now = System.currentTimeMillis()
        val progress = EpisodeProgress.of(positionMs, durationMs, now)
        if (progress == null) {
            // Back at the beginning: forget the old position, unless nothing was known.
            if (episodeId !in _entries.value) return
            _entries.update { it - episodeId }
            store.edit().remove(episodeId).apply()
            return
        }
        _entries.update { it + (episodeId to progress) }
        if (!flush && now - (writtenAt[episodeId] ?: 0L) < WRITE_INTERVAL_MS) return
        writtenAt[episodeId] = now
        val editor = store.edit().putString(episodeId, progress.encode())
        val extra = _entries.value.size - MAX_EPISODES
        if (extra > 0) {
            val oldest =
                _entries.value.entries
                    .sortedBy { it.value.updatedAt }
                    .take(extra)
                    .map { it.key }
            _entries.update { it - oldest.toSet() }
            oldest.forEach(editor::remove)
        }
        editor.apply()
    }
}

/** Playback speed chosen for each show. A show without a choice follows the app's own speed. */
object PodcastSpeeds {
    private const val PREFS = "podcast_speeds"
    val options = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

    private val _speeds = MutableStateFlow<Map<String, Float>>(emptyMap())
    val speeds: StateFlow<Map<String, Float>> = _speeds.asStateFlow()

    @Volatile
    private var prefs: SharedPreferences? = null

    @Synchronized
    fun load(context: Context): SharedPreferences {
        prefs?.let { return it }
        val store = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _speeds.value =
            store.all
                .mapNotNull { (show, speed) -> (speed as? Float)?.takeIf { it in options }?.let { show to it } }
                .toMap()
        prefs = store
        return store
    }

    fun set(
        context: Context,
        showKey: String,
        speed: Float,
    ) {
        val store = load(context)
        _speeds.update { it + (showKey to speed) }
        store.edit().putFloat(showKey, speed).apply()
    }

    fun next(speed: Float): Float = options.firstOrNull { it > speed + 0.01f } ?: options.first()

    /** 1.5 → "1.5×", 2.0 → "2×", with the decimal mark of the phone's language. */
    fun label(speed: Float): String =
        String.format(Locale.getDefault(), "%.2f", speed).trimEnd('0').trimEnd('.', ',') + "×"
}

/** The show an episode belongs to, as the key of [PodcastSpeeds]. */
fun MediaMetadata.podcastShowKey(): String? {
    if (!isPodcast) return null
    return album?.id?.takeIf(String::isNotBlank)
        ?: artists.firstOrNull()?.let { it.id?.takeIf(String::isNotBlank) ?: it.name.takeIf(String::isNotBlank) }
}
