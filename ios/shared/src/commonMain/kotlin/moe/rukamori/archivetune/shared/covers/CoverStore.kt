/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.covers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage

@Serializable
data class CoverOverride(
    val url: String,
    val original: String? = null,
)

class CoverStore(
    private val storage: KeyValueStorage,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(String.serializer(), CoverOverride.serializer())

    private val _overrides =
        MutableStateFlow(
            storage.get(KEY)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() } ?: emptyMap(),
        )
    val overrides: StateFlow<Map<String, CoverOverride>> = _overrides.asStateFlow()

    fun coverFor(albumId: String?): String? = albumId?.let { _overrides.value[it]?.url }?.let(::resolve)

    fun hasOverride(albumId: String?): Boolean = coverFor(albumId) != null

    fun set(
        albumId: String,
        url: String,
        currentThumbnail: String?,
    ) {
        val original = _overrides.value[albumId]?.original ?: currentThumbnail
        persist(_overrides.value + (albumId to CoverOverride(portable(url), original)))
    }

    fun clear(albumId: String): String? {
        val removed = _overrides.value[albumId] ?: return null
        persist(_overrides.value - albumId)
        return removed.original
    }

    fun replaceAll(entries: Map<String, CoverOverride>) = persist(entries)

    private fun persist(next: Map<String, CoverOverride>) {
        _overrides.value = next
        storage.set(KEY, json.encodeToString(serializer, next))
    }

    companion object {
        const val KEY = "openmusix.cover.overrides.v1"
        const val LOCAL_PREFIX = "local-cover:"
        private const val LOCAL_FOLDER = "/OpenMusixCovers/"

        var localBase: String? = null

        fun portable(url: String): String =
            if (url.startsWith("file:") && url.contains(LOCAL_FOLDER)) LOCAL_PREFIX + url.substringAfterLast(LOCAL_FOLDER) else url

        fun resolve(url: String): String? =
            if (url.startsWith(LOCAL_PREFIX)) localBase?.let { base -> base.trimEnd('/') + "/" + url.removePrefix(LOCAL_PREFIX) } else url

        var shared: CoverStore = CoverStore(InMemoryStorage())
    }
}

@Composable
fun albumCover(
    albumId: String?,
    fallback: String?,
): String? {
    val overrides by CoverStore.shared.overrides.collectAsState()
    return albumId?.let { overrides[it]?.url }?.let(CoverStore::resolve) ?: fallback
}

@Composable
fun itemCover(item: YTItem): String? =
    albumCover(
        when (item) {
            is AlbumItem -> item.id
            is SongItem -> item.album?.id
            else -> null
        },
        item.thumbnail,
    )
