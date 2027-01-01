/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.listentogether

import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.soundcloud.isOutsideYouTube
import moe.rukamori.archivetune.shared.radio.isRadioMediaId

fun SongItem.toTrackInfo(): TrackInfo? =
    if (id.isRadioMediaId() || id.isOutsideYouTube()) {
        null
    } else {
        TrackInfo(
            id = id,
            title = title,
            artist = artists.joinToString(", ") { it.name },
            album = album?.name,
            duration = (duration ?: 180) * 1000L,
            thumbnail = thumbnail.takeIf { it.isNotBlank() },
        )
    }

fun TrackInfo.toSongItem(): SongItem =
    SongItem(
        id = id,
        title = title,
        artists = artist.split(", ").filter { it.isNotBlank() }.map { Artist(it, null) },
        duration = (duration / 1000L).toInt().takeIf { it > 0 },
        thumbnail = thumbnail.orEmpty(),
    )

class PlayerLtPlayer(
    private val player: PlayerController,
) : LtPlayer {
    override val trackId: String?
        get() = player.currentSong?.id

    override val isPlaying: Boolean
        get() = player.isPlaying.value

    override val isBuffering: Boolean
        get() = player.isBuffering.value

    override val positionMs: Long
        get() = player.positionMs.value

    override fun currentTrack(): TrackInfo? = player.currentSong?.toTrackInfo()

    override fun currentQueue(): List<TrackInfo> = player.queue.value.mapNotNull { it.toTrackInfo() }

    override fun queueTitle(): String? = player.queueTitle.value

    override fun load(
        queue: List<TrackInfo>,
        index: Int,
        title: String?,
    ) = player.playQueue(queue.map { it.toSongItem() }, index, title, continueWithRadio = false, autoplay = false)

    override fun play() = player.play()

    override fun pause() = player.pause()

    override fun seek(positionMs: Long) = player.seekTo(positionMs)

    override fun queueNext(tracks: List<TrackInfo>) = tracks.asReversed().forEach { player.playNext(it.toSongItem()) }

    override fun queueLast(tracks: List<TrackInfo>) {
        if (tracks.isNotEmpty()) player.addToQueue(tracks.map { it.toSongItem() })
    }

    override fun setRoomGain(gain: Float) = player.setRoomGain(gain)

    override fun next() = player.next()

    override fun previous() = player.previous()

    override fun playNow(track: TrackInfo) {
        player.playNext(track.toSongItem())
        if (player.queue.value.size > 1) player.next()
    }

    override fun playQueued(trackId: String) {
        val ids = player.queue.value.map { it.id }
        val current = player.currentIndex.value
        val index = ids.indices.firstOrNull { it > current && ids[it] == trackId } ?: ids.lastIndexOf(trackId)
        if (index >= 0) player.playIndex(index)
    }
}
