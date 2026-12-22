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
    val homepage: String? = null,
    val countryCode: String = "",
)

fun RadioStation.toFavorite() = RadioFavorite(mediaId, name, subtitle, logoUrl)

fun DirectoryStation.toFavorite() =
    RadioFavorite(
        mediaId = mediaId,
        name = name,
        subtitle =
            listOfNotNull(
                city,
                countryCode.takeIf { it.isNotBlank() && it != "CA" && it != "US" },
                tags?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }?.take(2)?.joinToString(", "),
            ).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null },
        artwork = favicon,
        homepage = homepage,
        countryCode = countryCode,
    )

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

    private val _recents =
        MutableStateFlow(
            storage.get(RECENTS_KEY)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }.orEmpty(),
        )

    /** Last stations played from the Radio tab, newest first. */
    val recents: StateFlow<List<RadioFavorite>> = _recents.asStateFlow()

    fun addRecent(station: RadioFavorite) {
        val updated = (listOf(station) + _recents.value.filterNot { it.mediaId == station.mediaId }).take(MAX_RECENTS)
        _recents.value = updated
        storage.set(RECENTS_KEY, json.encodeToString(serializer, updated))
    }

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
        const val RECENTS_KEY = "openmusix.radio.recents.v1"
        private const val MAX_RECENTS = 12
    }
}

val LocalRadioFavorites = staticCompositionLocalOf { RadioFavoritesStore(InMemoryStorage()) }
