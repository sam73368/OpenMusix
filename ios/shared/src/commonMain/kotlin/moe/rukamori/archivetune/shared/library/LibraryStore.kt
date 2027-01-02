/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.library

import moe.rukamori.archivetune.shared.recommendation.RecFeedbackKind
import moe.rukamori.archivetune.shared.recommendation.RecFeedback
import kotlin.time.Clock
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.innertube.models.Album
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.SongItem

interface KeyValueStorage {
    fun get(key: String): String?

    fun set(
        key: String,
        value: String,
    )
}

class InMemoryStorage : KeyValueStorage {
    private val map = HashMap<String, String>()

    override fun get(key: String): String? = map[key]

    override fun set(
        key: String,
        value: String,
    ) {
        map[key] = value
    }
}

@Serializable
data class SavedArtist(
    val name: String,
    val id: String? = null,
)

@Serializable
data class SavedSong(
    val id: String,
    val title: String,
    val artists: List<SavedArtist> = emptyList(),
    val albumName: String? = null,
    val albumId: String? = null,
    val duration: Int? = null,
    val thumbnail: String = "",
    val explicit: Boolean = false,
    val addedAt: Long = 0L,
    val isPodcast: Boolean = false,
) {
    fun toSongItem(): SongItem =
        SongItem(
            id = id,
            title = title,
            artists = artists.map { Artist(it.name, it.id) },
            album = if (albumName != null && albumId != null) Album(albumName, albumId) else null,
            duration = duration,
            thumbnail = thumbnail,
            explicit = explicit,
            isPodcast = isPodcast,
        )
}

@Serializable
data class SavedAlbum(
    val browseId: String,
    val playlistId: String = "",
    val title: String,
    val artists: List<SavedArtist> = emptyList(),
    val year: Int? = null,
    val thumbnail: String = "",
)

@Serializable
data class SavedPlaylist(
    val id: String,
    val title: String,
    val author: String? = null,
    val songCountText: String? = null,
    val thumbnail: String? = null,
)

@Serializable
data class FollowedArtist(
    val id: String,
    val name: String,
    val thumbnail: String? = null,
)

@Serializable
data class LibraryData(
    val likedSongs: List<SavedSong> = emptyList(),
    val albums: List<SavedAlbum> = emptyList(),
    val playlists: List<SavedPlaylist> = emptyList(),
    val artists: List<FollowedArtist> = emptyList(),
    val history: List<SavedSong> = emptyList(),
    val searches: List<String> = emptyList(),
    val hiddenPlaylists: List<String> = emptyList(),
    val playlistTags: List<PlaylistTag> = emptyList(),
    val ownPlaylists: List<OwnPlaylist> = emptyList(),
    val pins: List<Pin> = emptyList(),
    val notRecommended: List<String> = emptyList(),
    val recFeedback: List<RecFeedback> = emptyList(),
)

@Serializable
data class PlaylistTag(
    val id: String,
    val name: String,
    val color: String,
    val playlistIds: List<String> = emptyList(),
) {
    companion object {
        val colors = listOf("#FF6B6B", "#4ECDC4", "#45B7D1", "#FFA07A", "#98D8C8", "#F7DC6F", "#BB8FCE", "#85C1E2", "#F8B739", "#52B788")
    }
}

fun SongItem.toSaved(): SavedSong =
    SavedSong(
        id = id,
        title = title,
        artists = artists.map { SavedArtist(it.name, it.id) },
        albumName = album?.name,
        albumId = album?.id,
        duration = duration,
        thumbnail = thumbnail,
        explicit = explicit,
        isPodcast = isPodcast,
    )

fun AlbumItem.toSaved(): SavedAlbum =
    SavedAlbum(
        browseId = browseId,
        playlistId = playlistId,
        title = title,
        artists = artists.orEmpty().map { SavedArtist(it.name, it.id) },
        year = year,
        thumbnail = thumbnail,
    )

fun PlaylistItem.toSaved(): SavedPlaylist =
    SavedPlaylist(
        id = id,
        title = title,
        author = author?.name,
        songCountText = songCountText,
        thumbnail = thumbnail,
    )

class LibraryStore(
    private val storage: KeyValueStorage,
    private val onLiked: (SongItem) -> Unit = {},
) {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        }

    private val _data = MutableStateFlow(load())
    val data: StateFlow<LibraryData> = _data.asStateFlow()

    private fun load(): LibraryData =
        storage.get(KEY)?.let { runCatching { json.decodeFromString(LibraryData.serializer(), it) }.getOrNull() }
            ?: LibraryData()

    private inline fun update(change: (LibraryData) -> LibraryData) {
        val updated = change(_data.value)
        if (updated == _data.value) return
        _data.value = updated
        storage.set(KEY, json.encodeToString(LibraryData.serializer(), updated))
    }

    fun isLiked(songId: String): Boolean = _data.value.likedSongs.any { it.id == songId }

    fun toggleLike(song: SongItem) {
        val added = !isLiked(song.id)
        changeLike(song)
        if (added) onLiked(song)
    }

    private fun changeLike(song: SongItem) =
        update { data ->
            if (data.likedSongs.any { it.id == song.id }) {
                data.copy(likedSongs = data.likedSongs.filterNot { it.id == song.id })
            } else {
                data.copy(likedSongs = listOf(song.toSaved().copy(addedAt = Clock.System.now().toEpochMilliseconds())) + data.likedSongs)
            }
        }

    fun isAlbumSaved(browseId: String): Boolean = _data.value.albums.any { it.browseId == browseId }

    fun toggleAlbum(album: AlbumItem) =
        update { data ->
            if (data.albums.any { it.browseId == album.browseId }) {
                data.copy(albums = data.albums.filterNot { it.browseId == album.browseId })
            } else {
                data.copy(albums = listOf(album.toSaved()) + data.albums)
            }
        }

    fun isPlaylistSaved(id: String): Boolean = _data.value.playlists.any { it.id == id }

    fun togglePlaylist(playlist: PlaylistItem) =
        update { data ->
            if (data.playlists.any { it.id == playlist.id }) {
                data.copy(playlists = data.playlists.filterNot { it.id == playlist.id })
            } else {
                data.copy(playlists = listOf(playlist.toSaved()) + data.playlists)
            }
        }

    fun toggleArtist(artist: FollowedArtist) =
        update { data ->
            if (data.artists.any { it.id == artist.id }) {
                data.copy(artists = data.artists.filterNot { it.id == artist.id })
            } else {
                data.copy(artists = listOf(artist) + data.artists)
            }
        }

    fun setPlaylistHidden(
        id: String,
        hidden: Boolean,
    ) = update { data ->
        val others = data.hiddenPlaylists - id
        data.copy(hiddenPlaylists = if (hidden) others + id else others)
    }

    fun createTag(name: String): Boolean {
        val cleaned = name.trim().take(40)
        if (cleaned.isEmpty() || _data.value.playlistTags.any { it.name.equals(cleaned, ignoreCase = true) }) return false
        update { data ->
            val tag =
                PlaylistTag(
                    id = "TAG" + Clock.System.now().toEpochMilliseconds(),
                    name = cleaned,
                    color = PlaylistTag.colors[data.playlistTags.size % PlaylistTag.colors.size],
                )
            data.copy(playlistTags = data.playlistTags + tag)
        }
        return true
    }

    fun deleteTag(id: String) = update { data -> data.copy(playlistTags = data.playlistTags.filterNot { it.id == id }) }

    fun toggleTag(
        tagId: String,
        playlistId: String,
    ) = update { data ->
        data.copy(
            playlistTags =
                data.playlistTags.map { tag ->
                    when {
                        tag.id != tagId -> tag
                        playlistId in tag.playlistIds -> tag.copy(playlistIds = tag.playlistIds - playlistId)
                        else -> tag.copy(playlistIds = tag.playlistIds + playlistId)
                    }
                },
        )
    }

    fun ownPlaylist(id: String): OwnPlaylist? = _data.value.ownPlaylists.firstOrNull { it.id == id }

    fun createOwnPlaylist(
        name: String,
        songs: List<SongItem> = emptyList(),
    ): String? {
        val cleaned = name.trim().take(OwnPlaylist.MAX_NAME)
        if (cleaned.isEmpty()) return null
        val now = Clock.System.now().toEpochMilliseconds()
        val taken = _data.value.ownPlaylists.mapTo(HashSet()) { it.id }
        var number = now
        while (OwnPlaylist.PREFIX + number in taken) number++
        val playlist = OwnPlaylist(OwnPlaylist.PREFIX + number, cleaned, songs.map { it.toSaved().copy(addedAt = now) }, now, now)
        update { data -> data.copy(ownPlaylists = listOf(playlist) + data.ownPlaylists) }
        return playlist.id
    }

    private fun updateOwn(
        id: String,
        change: (OwnPlaylist) -> OwnPlaylist,
    ) = update { data ->
        val now = Clock.System.now().toEpochMilliseconds()
        data.copy(ownPlaylists = data.ownPlaylists.map { if (it.id == id) change(it).copy(updatedAt = now) else it })
    }

    fun renameOwnPlaylist(
        id: String,
        name: String,
    ) {
        val cleaned = name.trim().take(OwnPlaylist.MAX_NAME)
        if (cleaned.isNotEmpty()) updateOwn(id) { it.copy(name = cleaned) }
    }

    fun deleteOwnPlaylist(id: String) =
        update { data ->
            data.copy(
                ownPlaylists = data.ownPlaylists.filterNot { it.id == id },
                hiddenPlaylists = data.hiddenPlaylists - id,
                playlistTags = data.playlistTags.map { it.copy(playlistIds = it.playlistIds - id) },
                pins = data.pins.filterNot { it.id == id },
            )
        }

    fun addToOwnPlaylist(
        id: String,
        songs: List<SongItem>,
    ) {
        val now = Clock.System.now().toEpochMilliseconds()
        if (songs.isNotEmpty()) updateOwn(id) { playlist -> playlist.copy(songs = playlist.songs + songs.map { it.toSaved().copy(addedAt = now) }) }
    }

    fun removeFromOwnPlaylist(
        id: String,
        index: Int,
        songId: String,
    ) {
        if (ownPlaylist(id)?.songs?.getOrNull(index)?.id != songId) return
        updateOwn(id) { playlist -> playlist.copy(songs = playlist.songs.filterIndexed { at, _ -> at != index }) }
    }

    fun moveInOwnPlaylist(
        id: String,
        from: Int,
        to: Int,
    ) {
        val size = ownPlaylist(id)?.songs?.size ?: return
        if (from == to || from !in 0 until size || to !in 0 until size) return
        updateOwn(id) { playlist -> playlist.copy(songs = playlist.songs.toMutableList().apply { add(to, removeAt(from)) }) }
    }

    fun isPinned(id: String): Boolean = _data.value.pins.any { it.id == id }

    /** Android keeps 25 pins at most. */
    fun togglePin(pin: Pin) =
        update { data ->
            data.copy(pins = if (data.pins.any { it.id == pin.id }) data.pins.filterNot { it.id == pin.id } else (data.pins + pin).take(Pin.MAX))
        }

    fun toggleNotRecommended(songId: String) =
        update { data ->
            data.copy(notRecommended = if (songId in data.notRecommended) data.notRecommended - songId else data.notRecommended + songId)
        }

    fun addRecommendationFeedback(
        kind: RecFeedbackKind,
        songId: String? = null,
        artistId: String? = null,
    ) = update { data -> data.copy(recFeedback = (data.recFeedback + RecFeedback(songId, artistId, kind, Clock.System.now().toEpochMilliseconds())).takeLast(MAX_FEEDBACK)) }

    fun clearRecommendationFeedback() = update { it.copy(recFeedback = emptyList(), notRecommended = emptyList()) }

    fun recordPlay(song: SongItem) =
        update { data ->
            val saved = song.toSaved().copy(addedAt = Clock.System.now().toEpochMilliseconds())
            data.copy(history = (listOf(saved) + data.history.filterNot { it.id == song.id }).take(HISTORY_LIMIT))
        }

    fun removeFromHistory(
        songId: String,
        addedAt: Long,
    ) = update { data -> data.copy(history = data.history.filterNot { it.id == songId && it.addedAt == addedAt }) }

    fun clearHistory() = update { it.copy(history = emptyList()) }

    fun recordSearch(query: String) {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return
        update { data ->
            data.copy(searches = (listOf(cleaned) + data.searches.filterNot { it.equals(cleaned, ignoreCase = true) }).take(SEARCH_LIMIT))
        }
    }

    fun removeSearch(query: String) = update { data -> data.copy(searches = data.searches.filterNot { it == query }) }

    fun clearSearches() = update { it.copy(searches = emptyList()) }

    companion object {
        private const val MAX_FEEDBACK = 1000
        const val KEY = "openmusix.library.v1"
        const val HISTORY_LIMIT = 300
        const val SEARCH_LIMIT = 30
    }
}

val LocalLibrary = staticCompositionLocalOf { LibraryStore(InMemoryStorage()) }
