/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.player

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.library.toSaved

@Serializable
data class SavedQueue(
    val songs: List<SavedSong> = emptyList(),
    val index: Int = 0,
    val positionMs: Long = 0,
    val title: String? = null,
)

class QueueStore(
    private val storage: KeyValueStorage,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var lastSongs: List<SongItem>? = null
    private var lastPlace: Pair<Int, Long>? = null

    fun load(): SavedQueue? =
        storage
            .get(KEY)
            ?.let { runCatching { json.decodeFromString(SavedQueue.serializer(), it) }.getOrNull() }
            ?.takeIf { it.index in it.songs.indices }

    fun save(player: PlayerController) {
        val all = player.queue.value
        val current = player.currentIndex.value
        if (current !in all.indices) return
        val position = player.positionMs.value / POSITION_STEP_MS * POSITION_STEP_MS
        if (all === lastSongs && lastPlace == current to position) return
        lastSongs = all
        lastPlace = current to position
        val from = (current - KEEP_BEFORE).coerceAtLeast(0)
        val saved =
            SavedQueue(
                songs = all.subList(from, all.size).take(MAX_SONGS).map { it.toSaved().copy(addedAt = 0L) },
                index = current - from,
                positionMs = position,
                title = player.queueTitle.value,
            )
        storage.set(KEY, json.encodeToString(SavedQueue.serializer(), saved))
    }

    companion object {
        const val KEY = "openmusix.queue.v1"
        private const val KEEP_BEFORE = 50
        private const val MAX_SONGS = 300
        private const val POSITION_STEP_MS = 10_000L
    }
}
