/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.alarm

import moe.rukamori.archivetune.search.YouTubeSearch
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.getSystemService
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.offline.Download
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import moe.rukamori.archivetune.constants.DownloadSourceConfig
import moe.rukamori.archivetune.constants.SongSortType
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.db.entities.PlaylistEntity
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.models.toMediaMetadata
import moe.rukamori.archivetune.playback.DownloadUtil
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.playback.queues.Queue
import moe.rukamori.archivetune.playback.queues.YouTubeQueue
import moe.rukamori.archivetune.radio.isRadioMediaId
import moe.rukamori.archivetune.radio.radioMediaMetadata
import moe.rukamori.archivetune.utils.isLocalMediaId
import timber.log.Timber

@EntryPoint
@InstallIn(SingletonComponent::class)
interface MusicAlarmEntryPoint {
    fun alarmDatabase(): MusicDatabase

    fun alarmDownloadUtil(): DownloadUtil
}

data class AlarmPlan(
    val queue: Queue?,
    val resumeLast: Boolean = false,
    val repeatMode: Int? = null,
    val usedOfflineFallback: Boolean = false,
    val isLive: Boolean = false,
)

class AlarmQueueResolver(
    private val context: Context,
) {
    private val entryPoint =
        EntryPointAccessors.fromApplication(context.applicationContext, MusicAlarmEntryPoint::class.java)
    private val database: MusicDatabase get() = entryPoint.alarmDatabase()
    private val downloadUtil: DownloadUtil get() = entryPoint.alarmDownloadUtil()

    fun isOnline(): Boolean {
        val manager = context.getSystemService<ConnectivityManager>() ?: return false
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    suspend fun resolve(alarm: MusicAlarm): AlarmPlan {
        val source = alarm.source
        val online = isOnline()
        if (source.type == AlarmSourceType.RESUME) return AlarmPlan(queue = null, resumeLast = true)
        if (!online && alarm.offlineFallback && source.needsNetwork()) {
            return offlinePlan(alarm)
        }
        val plan =
            runCatching { withTimeoutOrNull(RESOLVE_TIMEOUT_MS) { resolveSource(alarm) } }
                .onFailure { Timber.tag(TAG).w(it, "Alarm source %s failed", source.type) }
                .getOrNull()
        if (plan?.queue != null) return plan
        return if (alarm.offlineFallback) offlinePlan(alarm) else AlarmPlan(queue = null)
    }

    private fun AlarmSource.needsNetwork(): Boolean =
        when (type) {
            AlarmSourceType.DOWNLOADED, AlarmSourceType.RESUME -> false
            AlarmSourceType.SONG -> !id.isLocalMediaId()
            else -> true
        }

    private suspend fun offlinePlan(alarm: MusicAlarm): AlarmPlan {
        val songs = downloadedSongs().shuffled()
        if (songs.isEmpty()) return AlarmPlan(queue = null)
        return AlarmPlan(
            queue = ListQueue(title = alarm.source.title.ifBlank { null }, items = songs.map { it.toMediaItem() }),
            usedOfflineFallback = true,
        )
    }

    private suspend fun resolveSource(alarm: MusicAlarm): AlarmPlan? {
        val source = alarm.source
        return when (source.type) {
            AlarmSourceType.SONG -> songPlan(alarm)
            AlarmSourceType.PLAYLIST -> listPlan(alarm, playlistSongs(source.id).map { it.toMediaItem() })
            AlarmSourceType.ONLINE_PLAYLIST -> listPlan(alarm, onlinePlaylistItems(source.id))
            AlarmSourceType.ALBUM -> listPlan(alarm, albumItems(source.id), keepVideos = true)
            AlarmSourceType.ARTIST -> artistPlan(alarm)
            AlarmSourceType.RADIO ->
                AlarmPlan(
                    queue =
                        ListQueue(
                            title = source.title,
                            items = listOf(radioMediaMetadata(source.id, source.title, source.thumbnailUrl).toMediaItem()),
                        ),
                    isLive = true,
                )
            AlarmSourceType.LIKED ->
                listPlan(alarm, database.likedSongs(SongSortType.CREATE_DATE, descending = true).first().map { it.toMediaItem() })
            AlarmSourceType.DOWNLOADED -> listPlan(alarm, downloadedSongs().map { it.toMediaItem() })
            AlarmSourceType.LIBRARY_MIX ->
                listPlan(alarm.copy(shuffle = true), database.allSongs().first().filter { it.song.inLibrary != null }.map { it.toMediaItem() })
            AlarmSourceType.QUICK_PICKS -> listPlan(alarm, database.quickPicks().first().map { it.toMediaItem() })
            AlarmSourceType.SEARCH -> searchPlan(alarm)
            AlarmSourceType.RESUME -> AlarmPlan(queue = null, resumeLast = true)
        }
    }

    private fun listPlan(
        alarm: MusicAlarm,
        items: List<MediaItem>,
        keepVideos: Boolean = false,
    ): AlarmPlan? {
        if (items.isEmpty()) return null
        val ordered = if (alarm.shuffle) items.shuffled() else items
        val start = if (alarm.randomStart && !alarm.shuffle) ordered.indices.random() else 0
        return AlarmPlan(
            queue =
                ListQueue(
                    title = alarm.source.title.ifBlank { null },
                    items = ordered,
                    startIndex = start,
                    keepMusicVideos = keepVideos,
                ),
        )
    }

    private suspend fun songPlan(alarm: MusicAlarm): AlarmPlan? {
        val source = alarm.source
        if (source.id.isBlank()) return null
        if (source.id.isRadioMediaId()) {
            return resolveSource(alarm.copy(source = source.copy(type = AlarmSourceType.RADIO)))
        }
        val stored = database.song(source.id).first()
        val item =
            stored?.toMediaItem()
                ?: MediaMetadata(
                    id = source.id,
                    title = source.title,
                    artists = listOfNotNull(source.subtitle?.let { MediaMetadata.Artist(id = null, name = it) }),
                    duration = -1,
                    thumbnailUrl = source.thumbnailUrl,
                ).toMediaItem()
        return when (alarm.songEnd) {
            AlarmSongEnd.REPEAT ->
                AlarmPlan(queue = ListQueue(title = source.title, items = listOf(item)), repeatMode = Player.REPEAT_MODE_ONE)
            AlarmSongEnd.STOP -> AlarmPlan(queue = ListQueue(title = source.title, items = listOf(item)), repeatMode = Player.REPEAT_MODE_OFF)
            AlarmSongEnd.CONTINUE_RADIO ->
                if (source.id.isLocalMediaId() || !isOnline()) {
                    AlarmPlan(queue = ListQueue(title = source.title, items = listOf(item)))
                } else {
                    AlarmPlan(
                        queue =
                            YouTubeQueue(
                                endpoint = WatchEndpoint(videoId = source.id),
                                preloadItem = stored?.toMediaMetadata(),
                            ),
                    )
                }
        }
    }

    private suspend fun artistPlan(alarm: MusicAlarm): AlarmPlan? {
        val source = alarm.source
        val librarySongs = database.artistSongsByCreateDateAsc(source.id).first()
        val page =
            if (isOnline()) {
                YouTube.artist(source.id).getOrNull()
            } else {
                null
            }
        if (page != null) {
            when (alarm.artistMode) {
                AlarmArtistMode.RADIO ->
                    page.artist.radioEndpoint?.let { return AlarmPlan(queue = YouTubeQueue(it)) }
                AlarmArtistMode.SHUFFLE ->
                    page.artist.shuffleEndpoint?.let { return AlarmPlan(queue = YouTubeQueue(it)) }
                AlarmArtistMode.TOP_SONGS -> {
                    val top =
                        page.sections
                            .firstOrNull { section -> section.items.isNotEmpty() && section.items.all { it is SongItem } }
                            ?.items
                            ?.filterIsInstance<SongItem>()
                            .orEmpty()
                    if (top.isNotEmpty()) {
                        return listPlan(alarm, top.map { it.toMediaItem() })
                    }
                }
            }
            (page.artist.shuffleEndpoint ?: page.artist.radioEndpoint)?.let { return AlarmPlan(queue = YouTubeQueue(it)) }
        }
        if (librarySongs.isNotEmpty()) {
            return listPlan(alarm.copy(shuffle = alarm.shuffle || alarm.artistMode != AlarmArtistMode.TOP_SONGS), librarySongs.map { it.toMediaItem() })
        }
        return null
    }

    private suspend fun searchPlan(alarm: MusicAlarm): AlarmPlan? {
        val query = alarm.source.id.ifBlank { alarm.source.title }
        if (query.isBlank()) return null
        val songs =
            YouTubeSearch
                .search(query, YouTube.SearchFilter.FILTER_SONG)
                .getOrNull()
                ?.items
                ?.filterIsInstance<SongItem>()
                .orEmpty()
        val first = songs.firstOrNull() ?: return null
        return if (alarm.songEnd == AlarmSongEnd.CONTINUE_RADIO && !alarm.shuffle) {
            AlarmPlan(queue = YouTubeQueue(WatchEndpoint(videoId = first.id), preloadItem = null))
        } else {
            listPlan(alarm, songs.map { it.toMediaItem() })
        }
    }

    private suspend fun playlistSongs(playlistId: String): List<Song> =
        when (playlistId) {
            PlaylistEntity.LIKED_PLAYLIST_ID -> database.likedSongs(SongSortType.CREATE_DATE, descending = true).first()
            PlaylistEntity.DOWNLOADED_PLAYLIST_ID -> downloadedSongs()
            else -> database.playlistSongs(playlistId).first().map { it.song }
        }

    private suspend fun onlinePlaylistItems(playlistId: String): List<MediaItem> {
        val online =
            YouTube
                .playlist(playlistId)
                .getOrNull()
                ?.songs
                .orEmpty()
                .distinctBy { it.id }
                .map { it.toMediaItem() }
        if (online.isNotEmpty()) return online
        val local =
            database
                .playlistsByCreateDateAsc()
                .first()
                .firstOrNull { it.playlist.browseId == playlistId }
                ?: return emptyList()
        return database.playlistSongs(local.id).first().map { it.song.toMediaItem() }
    }

    private suspend fun albumItems(albumId: String): List<MediaItem> {
        val local = database.albumWithSongs(albumId).first()
        if (local != null && local.songs.isNotEmpty()) return local.songs.map { it.toMediaItem() }
        return YouTube
            .album(albumId)
            .getOrNull()
            ?.songs
            .orEmpty()
            .map { it.toMediaItem() }
    }

    private suspend fun downloadedSongs(): List<Song> {
        val ids =
            downloadUtil.downloads.value
                .filterValues { it.state == Download.STATE_COMPLETED }
                .keys
                .mapTo(HashSet()) { DownloadSourceConfig.downloadIdToSongId(it) }
        if (ids.isEmpty()) return emptyList()
        return database.allSongs().first().filter { it.id in ids }
    }

    companion object {
        private const val TAG = "MusicAlarm"
        private const val RESOLVE_TIMEOUT_MS = 25_000L
    }
}
