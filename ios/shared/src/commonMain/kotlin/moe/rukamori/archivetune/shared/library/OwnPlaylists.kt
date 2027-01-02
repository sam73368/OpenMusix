/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.library

import kotlinx.serialization.Serializable
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.YTItem

/** A playlist made in the app and kept on the device, like Android's local playlists (same "LP" ids). */
@Serializable
data class OwnPlaylist(
    val id: String,
    val name: String,
    val songs: List<SavedSong> = emptyList(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val cover: String?
        get() = songs.firstOrNull { it.thumbnail.isNotBlank() }?.thumbnail

    fun toSaved(): SavedPlaylist =
        SavedPlaylist(
            id = id,
            title = name,
            songCountText = "${songs.size} ${if (songs.size < 2) "titre" else "titres"}",
            thumbnail = cover,
        )

    companion object {
        const val PREFIX = "LP"
        const val MAX_NAME = 120
    }
}

fun String.isOwnPlaylistId(): Boolean = startsWith(OwnPlaylist.PREFIX)

/** All the playlists of the library, the ones made here first. */
fun LibraryData.allPlaylists(): List<SavedPlaylist> = ownPlaylists.map { it.toSaved() } + playlists

fun SavedPlaylist.toItem(): PlaylistItem =
    PlaylistItem(
        id = id,
        title = title,
        author = author?.let { Artist(it, null) },
        songCountText = songCountText,
        thumbnail = thumbnail,
        playEndpoint = null,
        shuffleEndpoint = null,
        radioEndpoint = null,
    )

fun SavedAlbum.toItem(): AlbumItem =
    AlbumItem(
        browseId = browseId,
        playlistId = playlistId,
        title = title,
        artists = artists.map { Artist(it.name, it.id) },
        year = year,
        thumbnail = thumbnail,
    )

fun FollowedArtist.toItem(): ArtistItem = ArtistItem(id = id, title = name, thumbnail = thumbnail, shuffleEndpoint = null, radioEndpoint = null)

/** Something kept in the quick access of the home page. */
@Serializable
data class Pin(
    val type: String,
    val id: String,
    val title: String,
    val subtitle: String = "",
    val thumbnail: String? = null,
    val song: SavedSong? = null,
) {
    fun toItem(): YTItem? =
        when (type) {
            SONG -> song?.toSongItem()
            ALBUM -> AlbumItem(browseId = id, playlistId = "", title = title, artists = listOf(Artist(subtitle, null)).filter { it.name.isNotBlank() }, thumbnail = thumbnail.orEmpty())
            ARTIST -> ArtistItem(id = id, title = title, thumbnail = thumbnail, shuffleEndpoint = null, radioEndpoint = null)
            PLAYLIST ->
                PlaylistItem(
                    id = id,
                    title = title,
                    author = subtitle.takeIf { it.isNotBlank() }?.let { Artist(it, null) },
                    songCountText = null,
                    thumbnail = thumbnail,
                    playEndpoint = null,
                    shuffleEndpoint = null,
                    radioEndpoint = null,
                )
            else -> null
        }

    companion object {
        const val SONG = "song"
        const val ALBUM = "album"
        const val ARTIST = "artist"
        const val PLAYLIST = "playlist"
        const val MAX = 25

        fun of(item: YTItem): Pin? =
            when (item) {
                is SongItem -> Pin(SONG, item.id, item.title, item.artists.joinToString { it.name }, item.thumbnail, item.toSaved())
                is AlbumItem -> Pin(ALBUM, item.browseId, item.title, item.artists.orEmpty().joinToString { it.name }, item.thumbnail)
                is ArtistItem -> Pin(ARTIST, item.id, item.title, thumbnail = item.thumbnail)
                is PlaylistItem -> Pin(PLAYLIST, item.id, item.title, item.author?.name.orEmpty(), item.thumbnail)
                else -> null
            }
    }
}
