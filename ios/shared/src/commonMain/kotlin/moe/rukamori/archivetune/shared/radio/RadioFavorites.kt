/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.radio

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage

@Serializable
data class RadioFavorite(
    val mediaId: String,
    val name: String,
    val subtitle: String? = null,
    val artwork: String? = null,
)

fun RadioStation.toFavorite() = RadioFavorite(mediaId, name, subtitle, logoUrl)

fun DirectoryStation.toFavorite() = RadioFavorite(mediaId, name, listOfNotNull(city, tags?.split(',')?.firstOrNull()).joinToString(" · ").ifBlank { null }, favicon)

fun RadioFavorite.toSongItem(): SongItem =
    SongItem(
        id = mediaId,
        title = name,
        artists = listOf(Artist(subtitle ?: RADIO_ARTIST_NAME, null)),
        thumbnail = artwork.orEmpty(),
    )

class RadioFavoritesStore(
    private val storage: KeyValueStorage,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(RadioFavorite.serializer())

    private val _favorites =
        MutableStateFlow(
            storage.get(KEY)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }.orEmpty(),
        )
    val favorites: StateFlow<List<RadioFavorite>> = _favorites.asStateFlow()

    fun isFavorite(mediaId: String): Boolean = _favorites.value.any { it.mediaId == mediaId }

    fun toggle(favorite: RadioFavorite) {
        val current = _favorites.value
        val updated =
            if (current.any { it.mediaId == favorite.mediaId }) {
                current.filterNot { it.mediaId == favorite.mediaId }
            } else {
                current + favorite
            }
        _favorites.value = updated
        storage.set(KEY, json.encodeToString(serializer, updated))
    }

    companion object {
        const val KEY = "openmusix.radio.favorites.v1"
    }
}

val LocalRadioFavorites = staticCompositionLocalOf { RadioFavoritesStore(InMemoryStorage()) }
