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
