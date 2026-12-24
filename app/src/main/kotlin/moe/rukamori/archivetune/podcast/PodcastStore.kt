/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.podcast

import android.content.Context
import android.content.SharedPreferences
import java.util.TimeZone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.rukamori.archivetune.models.MediaMetadata

/** Last episodes started, whatever their source, for "Continue listening". */
object PodcastRecents {
    private const val PREFS = "podcast_recents"
    private const val KEY = "episodes"

    private val _episodes = MutableStateFlow<List<PodcastEpisodeRef>>(emptyList())
    val episodes: StateFlow<List<PodcastEpisodeRef>> = _episodes.asStateFlow()

    @Volatile
    private var prefs: SharedPreferences? = null

    @Synchronized
    fun load(context: Context): SharedPreferences {
        prefs?.let { return it }
        val store = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _episodes.value = PodcastLists.decodeEpisodes(store.getString(KEY, "").orEmpty())
        prefs = store
        return store
    }

    @Synchronized
    fun record(
        context: Context,
        episode: PodcastEpisodeRef,
    ) {
        val store = load(context)
        if (_episodes.value.firstOrNull()?.id == episode.id) return
        _episodes.value = PodcastLists.addRecent(_episodes.value, episode)
        store.edit().putString(KEY, PodcastLists.encodeEpisodes(_episodes.value)).apply()
    }

    @Synchronized
    fun remove(
        context: Context,
        episodeId: String,
    ) {
        val store = load(context)
        _episodes.value = _episodes.value.filterNot { it.id == episodeId }
        store.edit().putString(KEY, PodcastLists.encodeEpisodes(_episodes.value)).apply()
    }

    /** What is still to finish stays: it is not on the history's list. */
    @Synchronized
    fun clear(
        context: Context,
        kept: List<PodcastEpisodeRef>,
    ) {
        val store = load(context)
        _episodes.value = kept
        store.edit().putString(KEY, PodcastLists.encodeEpisodes(kept)).apply()
    }
}

/** What the person arranged on "For you": episodes kept for later, and those taken off "Continue listening". */
object PodcastPicks {
    private const val PREFS = "podcast_picks"
    private const val LATER_KEY = "later"
    private const val HIDDEN_KEY = "hidden"
    private const val MAX_HIDDEN = 60

    private val _later = MutableStateFlow<List<PodcastEpisodeRef>>(emptyList())

    /** In the order they were added. */
    val later: StateFlow<List<PodcastEpisodeRef>> = _later.asStateFlow()

    private val _hidden = MutableStateFlow<Map<String, Long>>(emptyMap())

    /** When each episode was taken off the list. */
    val hidden: StateFlow<Map<String, Long>> = _hidden.asStateFlow()

    @Volatile
    private var prefs: SharedPreferences? = null

    @Synchronized
    fun load(context: Context): SharedPreferences {
        prefs?.let { return it }
        val store = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _later.value = PodcastLists.decodeEpisodes(store.getString(LATER_KEY, "").orEmpty())
        _hidden.value = PodcastLists.decodeTimes(store.getString(HIDDEN_KEY, "").orEmpty())
        prefs = store
        return store
    }

    @Synchronized
    fun toggleLater(
        context: Context,
        episode: PodcastEpisodeRef,
    ) {
        val store = load(context)
        val others = _later.value.filterNot { it.id == episode.id }
        val added = others.size == _later.value.size
        // One already heard is wanted again.
        if (added && PodcastProgress.entries.value[episode.id]?.finished == true) PodcastProgress.setFinished(context, episode, false)
        _later.value = if (added) others + episode else others
        store.edit().putString(LATER_KEY, PodcastLists.encodeEpisodes(_later.value)).apply()
    }

    @Synchronized
    fun hide(
        context: Context,
        episodeId: String,
    ) {
        val store = load(context)
        _hidden.value =
            (_hidden.value + (episodeId to System.currentTimeMillis()))
                .entries
                .sortedByDescending { it.value }
                .take(MAX_HIDDEN)
                .associate { it.key to it.value }
        store.edit().putString(HIDDEN_KEY, PodcastLists.encodeTimes(_hidden.value)).apply()
    }
}

fun MediaMetadata.toEpisodeRef(): PodcastEpisodeRef =
    PodcastEpisodeRef(
        id = id,
        title = title,
        showId = album?.id.orEmpty().ifBlank { artists.firstOrNull()?.id.orEmpty() },
        showTitle = album?.title.orEmpty().ifBlank { artists.firstOrNull()?.name.orEmpty() },
        artwork = thumbnailUrl.orEmpty(),
        durationSec = duration.coerceAtLeast(0),
    )

fun PodcastEpisodeRef.toMediaMetadata(): MediaMetadata =
    MediaMetadata(
        id = id,
        title = title,
        artists = listOf(MediaMetadata.Artist(id = null, name = showTitle)),
        duration = if (durationSec > 0) durationSec else -1,
        thumbnailUrl = artwork.takeIf { it.isNotBlank() },
        album = showId.takeIf { it.isNotBlank() }?.let { MediaMetadata.Album(id = it, title = showTitle) },
        isPodcast = true,
    )

/** Seconds between UTC and the phone's clock at [atSec]. */
fun utcOffsetSec(atSec: Long): Int = TimeZone.getDefault().getOffset(atSec * 1000L) / 1000
