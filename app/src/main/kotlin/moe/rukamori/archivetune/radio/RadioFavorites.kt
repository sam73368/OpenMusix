/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * Pinned ("favorite") radio stations, shown at the top of the Radio tab.
 * Stored as a small JSON array in DataStore (`RadioFavoritesKey`) so a
 * directory station keeps its name and logo without a new lookup.
 */

package moe.rukamori.archivetune.radio

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class RadioFavorite(
    val mediaId: String,
    val name: String,
    val subtitle: String?,
    val artwork: String?,
)

object RadioFavorites {
    fun decode(json: String): List<RadioFavorite> =
        runCatching {
            if (json.isBlank()) return emptyList()
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id").takeIf { it.isRadioMediaId() } ?: return@mapNotNull null
                RadioFavorite(
                    mediaId = id,
                    name = item.optString("name").ifBlank { return@mapNotNull null },
                    subtitle = item.optString("subtitle").takeIf { it.isNotBlank() },
                    artwork = item.optString("artwork").takeIf { it.isNotBlank() },
                )
            }.distinctBy { it.mediaId }
        }.getOrDefault(emptyList())

    fun encode(favorites: List<RadioFavorite>): String =
        JSONArray()
            .apply {
                favorites.forEach { favorite ->
                    put(
                        JSONObject()
                            .put("id", favorite.mediaId)
                            .put("name", favorite.name)
                            .put("subtitle", favorite.subtitle.orEmpty())
                            .put("artwork", favorite.artwork.orEmpty()),
                    )
                }
            }.toString()

    /** Adds the station at the end, or removes it when it is already pinned. */
    fun toggle(
        json: String,
        favorite: RadioFavorite,
    ): String {
        val current = decode(json)
        return encode(
            if (current.any { it.mediaId == favorite.mediaId }) {
                current.filterNot { it.mediaId == favorite.mediaId }
            } else {
                current + favorite
            },
        )
    }

    /** The recently played list with [station] moved to the front. */
    fun addRecent(
        json: String,
        station: RadioFavorite,
    ): String = encode((listOf(station) + decode(json).filterNot { it.mediaId == station.mediaId }).take(MAX_RECENTS))

    private const val MAX_RECENTS = 12
}

fun RadioFavorite.toMediaMetadata() = radioMediaMetadata(mediaId, name, artwork)
