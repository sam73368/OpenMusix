/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.search

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.innertube.models.Album
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem

/** Songs of the library as search results, for when YouTube gives nothing. */
object LibrarySongs {
    suspend fun matching(
        database: MusicDatabase,
        query: String,
        limit: Int = 12,
    ): List<SongItem> =
        try {
            // Plex and phone files have their own search: their ids are not YouTube ids.
            database
                .searchSongs(escapeLike(query.trim()), limit * 3)
                .first()
                .filter { isYouTubeId(it.id) && !it.song.isLocal }
                .take(limit)
                .map(::toItem)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            emptyList()
        }

    internal fun isYouTubeId(id: String): Boolean = YOUTUBE_ID.matches(id)

    internal fun escapeLike(text: String): String =
        text
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")

    private fun toItem(song: Song) =
        SongItem(
            id = song.id,
            title = song.title,
            artists = song.artists.map { Artist(name = it.name, id = it.id) },
            album = song.album?.let { Album(name = it.title, id = it.id) },
            duration = song.song.duration.takeIf { it > 0 },
            thumbnail = song.thumbnailUrl.orEmpty(),
            explicit = song.song.explicit,
        )

    private val YOUTUBE_ID = Regex("[A-Za-z0-9_-]{11}")
}
