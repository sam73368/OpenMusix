/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.catalog

import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.YTItem
import kotlin.math.abs

object ExplicitDuplicates {
    private val EDITION_MARKERS =
        listOf("remaster", "live", "remix", "acoustic", "demo", "instrumental", "radio edit", "slowed", "sped up")

    private const val DURATION_TOLERANCE_SEC = 4

    private val nonAlphaNum = Regex("[^a-z0-9]+")
    private val featuring = Regex("""\b(feat|ft|featuring)\b.*$""")
    private val noise = Regex("""\b(explicit|clean|remaster|remastered|version|audio|official)\b""")
    private val spaces = Regex("\\s+")

    fun normalize(value: String?): String =
        value
            ?.let { TextFold.fold(it) }
            ?.replace(nonAlphaNum, " ")
            ?.trim()
            .orEmpty()

    fun normalizeTitle(value: String): String =
        normalize(value)
            .replace(featuring, "")
            .replace(noise, " ")
            .replace(spaces, " ")
            .trim()

    fun <T : YTItem> List<T>.dropCleanTwins(): List<T> {
        if (size < 2 || none { it.explicit }) return this

        val explicitByKey = HashMap<String, MutableList<YTItem>>()
        for (item in this) {
            if (!item.explicit) continue
            val key = twinKey(item) ?: continue
            explicitByKey.getOrPut(key) { mutableListOf() }.add(item)
        }
        if (explicitByKey.isEmpty()) return this

        return filterNot { item ->
            if (item.explicit) return@filterNot false
            val twins = twinKey(item)?.let(explicitByKey::get) ?: return@filterNot false
            twins.any { twin -> sameLength(item, twin) }
        }
    }

    private fun twinKey(item: YTItem): String? =
        when (item) {
            is SongItem -> {
                val artist = normalize(item.artists.firstOrNull()?.name)
                "song|${normalizeTitle(item.title)}|$artist|${markers(item.title)}"
            }

            is AlbumItem -> {
                val artist = normalize(item.artists?.firstOrNull()?.name)
                "album|${normalizeTitle(item.title)}|$artist|${markers(item.title)}"
            }

            else -> null
        }?.takeIf { key -> key.split('|').getOrNull(1).orEmpty().isNotBlank() }

    private fun markers(title: String): String {
        val normalized = normalize(title)
        return EDITION_MARKERS.filter { " $normalized ".contains(" $it ") }.joinToString(",")
    }

    private fun sameLength(
        a: YTItem,
        b: YTItem,
    ): Boolean {
        val first = (a as? SongItem)?.duration ?: return true
        val second = (b as? SongItem)?.duration ?: return true
        return abs(first - second) <= DURATION_TOLERANCE_SEC
    }
}
