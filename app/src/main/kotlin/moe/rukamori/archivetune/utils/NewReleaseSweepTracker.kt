/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.utils

object NewReleaseSweepTracker {
    const val BASELINE_DAY = 0L
    const val FRESH_DAYS = 30L
    const val MAX_SEEN_ENTRIES = 3000
    const val MAX_SWEPT_ARTISTS = 500

    data class State(
        val seen: Map<String, Long>,
        val sweptArtists: Set<String>,
    )

    data class Outcome(
        val state: State,
        val freshAlbumIds: Set<String>,
    )

    fun update(
        state: State,
        releasesByArtist: Map<String, List<String>>,
        today: Long,
    ): Outcome {
        val seen = LinkedHashMap(state.seen)
        val swept = LinkedHashSet(state.sweptArtists)
        for ((artistId, albumIds) in releasesByArtist) {
            val firstSweep = artistId !in swept
            for (albumId in albumIds) {
                if (albumId.isBlank() || albumId in seen) continue
                seen[albumId] = if (firstSweep) BASELINE_DAY else today
            }
            swept += artistId
        }
        val fresh =
            releasesByArtist.values
                .flatten()
                .filter { id ->
                    val day = seen[id] ?: return@filter false
                    day != BASELINE_DAY && today - day <= FRESH_DAYS
                }.toSet()
        val boundedSeen =
            if (seen.size <= MAX_SEEN_ENTRIES) {
                seen
            } else {
                seen.entries
                    .sortedByDescending { it.value }
                    .take(MAX_SEEN_ENTRIES)
                    .associate { it.key to it.value }
            }
        val boundedSwept = swept.toList().takeLast(MAX_SWEPT_ARTISTS).toSet()
        return Outcome(State(boundedSeen, boundedSwept), fresh)
    }

    fun decodeSeen(raw: String?): Map<String, Long> =
        raw.orEmpty()
            .splitToSequence(',')
            .mapNotNull { entry ->
                val separator = entry.lastIndexOf(':')
                if (separator <= 0) return@mapNotNull null
                val day = entry.substring(separator + 1).toLongOrNull() ?: return@mapNotNull null
                entry.substring(0, separator) to day
            }.toMap()

    fun encodeSeen(seen: Map<String, Long>): String = seen.entries.joinToString(",") { "${it.key}:${it.value}" }

    fun decodeArtists(raw: String?): Set<String> =
        raw.orEmpty().splitToSequence(',').filter { it.isNotBlank() }.toCollection(LinkedHashSet())

    fun encodeArtists(artists: Set<String>): String = artists.joinToString(",")
}
