/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.lyrics

object LyricsTitleMatch {
    private const val MIN_TITLE_SIMILARITY = 0.8
    private val BRACKETED = Regex("""[(\[{][^)\]}]*[)\]}]""")
    private val ARTIST_SEPARATORS = Regex("""\s*(?:,|&|/|;|\bfeat\.?|\bft\.?|\bfeaturing\b|\bx\b|\bet\b|\band\b)\s*""", RegexOption.IGNORE_CASE)

    private fun core(title: String): String {
        val base = title.forLyricsSearch()
        val stripped = base.replace(BRACKETED, " ").substringBefore(" - ")
        return LyricsConsensus.words(stripped).joinToString(" ").ifEmpty { LyricsConsensus.words(base).joinToString(" ") }
    }

    fun titleMatches(
        wanted: String,
        found: String?,
    ): Boolean {
        if (found.isNullOrBlank()) return false
        val a = core(wanted)
        val b = core(found)
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        return similarity(a, b) >= MIN_TITLE_SIMILARITY
    }

    fun artistMatches(
        wanted: String,
        found: String?,
    ): Boolean {
        if (wanted.isBlank()) return true
        if (found.isNullOrBlank()) return false
        val wantedNames = names(wanted)
        val foundNames = names(found)
        if (wantedNames.isEmpty() || foundNames.isEmpty()) return true
        return wantedNames.any { name -> foundNames.any { it == name || similarity(it, name) >= MIN_TITLE_SIMILARITY } }
    }

    private fun names(artist: String): List<String> =
        artist
            .split(ARTIST_SEPARATORS)
            .map { LyricsConsensus.words(it).joinToString(" ") }
            .filter { it.isNotEmpty() }

    fun similarity(
        a: String,
        b: String,
    ): Double {
        if (a == b) return 1.0
        val longest = maxOf(a.length, b.length)
        if (longest == 0) return 1.0
        return 1.0 - levenshtein(a, b).toDouble() / longest
    }

    private fun levenshtein(
        a: String,
        b: String,
    ): Int {
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }
}
