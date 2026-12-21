/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.lyrics

import moe.rukamori.archivetune.shared.catalog.TextFold

object LyricsTitleMatch {
    private const val MIN_SIMILARITY = 0.8
    private const val MIN_CONTAINMENT = 0.4
    private val BRACKETED = Regex("""[(\[{][^)\]}]*[)\]}]""")
    private val ARTIST_SEPARATORS = Regex("""\s*(?:,|&|/|;|\bfeat\.?|\bft\.?|\bfeaturing\b|\bx\b|\bet\b|\band\b)\s*""", RegexOption.IGNORE_CASE)

    fun words(text: String): List<String> =
        TextFold
            .stripAccents(text)
            .lowercase()
            .map { if (it.isLetterOrDigit()) it else ' ' }
            .joinToString("")
            .split(' ')
            .filter { it.isNotEmpty() }

    private fun core(title: String): String {
        val stripped = title.replace(BRACKETED, " ").substringBefore(" - ")
        return words(stripped).joinToString(" ").ifEmpty { words(title).joinToString(" ") }
    }

    fun titleMatches(
        wanted: String,
        found: String?,
    ): Boolean {
        if (found.isNullOrBlank()) return false
        val a = core(wanted)
        val b = core(found)
        if (a.isEmpty() || b.isEmpty()) return false
        return a == b || similarity(a, b) >= MIN_SIMILARITY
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
        return wantedNames.any { name -> foundNames.any { it == name || similarity(it, name) >= MIN_SIMILARITY } }
    }

    fun sameLyrics(
        a: String,
        b: String,
    ): Boolean {
        val first = words(a).zipWithNext().toSet()
        val second = words(b).zipWithNext().toSet()
        val smallest = minOf(first.size, second.size)
        if (smallest == 0) return true
        return first.count { it in second }.toDouble() / smallest >= MIN_CONTAINMENT
    }

    private fun names(artist: String): List<String> =
        artist
            .split(ARTIST_SEPARATORS)
            .map { words(it).joinToString(" ") }
            .filter { it.isNotEmpty() }

    fun similarity(
        a: String,
        b: String,
    ): Double {
        if (a == b) return 1.0
        val longest = maxOf(a.length, b.length)
        if (longest == 0) return 1.0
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
        return 1.0 - previous[b.length].toDouble() / longest
    }
}
