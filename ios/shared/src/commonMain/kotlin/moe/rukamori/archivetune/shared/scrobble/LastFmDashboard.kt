/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.scrobble

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class LastFmProfile(
    val name: String,
    val scrobbles: Long,
    val image: String?,
    val url: String?,
)

data class LastFmEntry(
    val name: String,
    val artist: String?,
    val url: String?,
    val image: String?,
    val playCount: Int,
    val nowPlaying: Boolean = false,
) {
    val key: String
        get() = "${name.trim().lowercase()}::${artist.orEmpty().trim().lowercase()}"
}

data class LastFmList(
    val entries: List<LastFmEntry>,
    val total: Long,
)

object LastFmDashboard {
    private const val EMPTY_ARTWORK = "2a96cbd8b46e442fc41c2b86b821562f"

    fun profile(body: JsonObject): LastFmProfile? {
        val user = body["user"] as? JsonObject ?: return null
        val name = user.text("name") ?: return null
        return LastFmProfile(name, user.text("playcount")?.toLongOrNull() ?: 0, artwork(user), user.text("url"))
    }

    fun list(
        body: JsonObject,
        root: String,
        item: String,
    ): LastFmList {
        val container = body[root] as? JsonObject ?: return LastFmList(emptyList(), 0)
        val entries = elements(container[item]).mapNotNull(::entry)
        val total = (container["@attr"] as? JsonObject)?.text("total")?.toLongOrNull()
        return LastFmList(entries, total ?: entries.size.toLong())
    }

    fun mergeRepeats(entries: List<LastFmEntry>): List<LastFmEntry> {
        val nowPlayingKey = entries.firstOrNull { it.nowPlaying }?.key
        val merged = mutableListOf<LastFmEntry>()
        entries.forEach { entry ->
            if (entry.key == nowPlayingKey && !entry.nowPlaying) return@forEach
            val last = merged.lastOrNull()
            if (last != null && last.key == entry.key) {
                merged[merged.lastIndex] = last.copy(playCount = last.playCount + 1)
            } else {
                merged += entry.copy(playCount = 1)
            }
        }
        return merged
    }

    private fun entry(item: JsonObject): LastFmEntry? {
        val name = item.text("name") ?: return null
        val artist = item["artist"]
        return LastFmEntry(
            name = name,
            artist = (artist as? JsonObject)?.let { it.text("name") ?: it.text("#text") } ?: (artist as? JsonPrimitive)?.contentOrNull,
            url = item.text("url"),
            image = artwork(item),
            playCount = item.text("playcount")?.toIntOrNull() ?: 0,
            nowPlaying = (item["@attr"] as? JsonObject)?.text("nowplaying") == "true",
        )
    }

    private fun artwork(item: JsonObject): String? =
        elements(item["image"]).mapNotNull { it.text("#text") }.lastOrNull { EMPTY_ARTWORK !in it }

    private fun elements(value: JsonElement?): List<JsonObject> =
        when (value) {
            is JsonArray -> value.filterIsInstance<JsonObject>()
            is JsonObject -> listOf(value)
            else -> emptyList()
        }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
}
