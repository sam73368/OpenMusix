/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.lyrics

import java.text.Normalizer
import java.util.Locale

object LyricsConsensus {
    const val SAME_SONG_MIN_OVERLAP = 0.4
    private const val MIN_COMPARABLE_SHINGLES = 4
    private const val MIN_WORDS_FOR_WORD_SHINGLES = 6
    private const val MIN_TITLE_LETTERS = 5
    private const val ID_BOUND_WEIGHT = 2.0
    private const val TITLE_MENTION_WEIGHT = 0.5

    val idBoundProviders: Set<String> = setOf("SimpMusic", "YouTube Music", "YouTube Subtitle")

    private val COMBINING_MARKS = Regex("""\p{Mn}+""")
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val BRACKETED = Regex("""[(\[{][^)\]}]*[)\]}]""")

    fun words(text: String): List<String> =
        Normalizer
            .normalize(text, Normalizer.Form.NFD)
            .replace(COMBINING_MARKS, "")
            .lowercase(Locale.ROOT)
            .split(NON_WORD)
            .filter { it.isNotEmpty() }

    private fun lyricWords(lyrics: String): List<String> = words(LyricsUtils.displayLyricsText(lyrics))

    fun shingles(lyrics: String): Set<String> {
        val words = lyricWords(lyrics)
        if (words.size >= MIN_WORDS_FOR_WORD_SHINGLES) {
            return words.zipWithNext { a, b -> "$a $b" }.toSet()
        }
        val joined = words.joinToString("")
        if (joined.length < 3) return emptySet()
        return joined.windowed(3).toSet()
    }

    fun overlap(
        a: Set<String>,
        b: Set<String>,
    ): Double? {
        if (a.size < MIN_COMPARABLE_SHINGLES || b.size < MIN_COMPARABLE_SHINGLES) return null
        val (small, large) = if (a.size <= b.size) a to b else b to a
        val shared = small.count { it in large }
        return shared.toDouble() / small.size
    }

    fun sameSong(
        a: String,
        b: String,
    ): Boolean? = overlap(shingles(a), shingles(b))?.let { it >= SAME_SONG_MIN_OVERLAP }

    fun mentionsTitle(
        lyrics: String,
        title: String?,
    ): Boolean {
        val wanted = titleWords(title ?: return false)
        if (wanted.size < 2 || wanted.sumOf { it.length } < MIN_TITLE_LETTERS) return false
        val text = " " + lyricWords(lyrics).joinToString(" ") + " "
        return text.contains(" " + wanted.joinToString(" ") + " ")
    }

    private fun titleWords(title: String): List<String> =
        words(title.forLyricsSearch().replace(BRACKETED, " ").substringBefore(" - "))

    fun <T> agreeing(
        candidates: List<T>,
        title: String?,
        providerOf: (T) -> String,
        lyricsOf: (T) -> String,
    ): List<T> {
        if (candidates.size < 2) return candidates
        val shingles = candidates.map { shingles(lyricsOf(it)) }
        val parent = IntArray(candidates.size) { it }

        fun root(index: Int): Int {
            var current = index
            while (parent[current] != current) current = parent[current]
            return current
        }

        val comparable = BooleanArray(candidates.size)
        for (i in candidates.indices) {
            for (j in i + 1 until candidates.size) {
                val score = overlap(shingles[i], shingles[j]) ?: continue
                comparable[i] = true
                comparable[j] = true
                if (score >= SAME_SONG_MIN_OVERLAP) parent[root(j)] = root(i)
            }
        }

        val groups = candidates.indices.filter { comparable[it] }.groupBy(::root)
        if (groups.size < 2) return candidates

        fun weight(index: Int): Double {
            val candidate = candidates[index]
            var value = if (providerOf(candidate) in idBoundProviders) ID_BOUND_WEIGHT else 1.0
            if (mentionsTitle(lyricsOf(candidate), title)) value += TITLE_MENTION_WEIGHT
            return value
        }

        val scores = groups.mapValues { (_, members) -> members.sumOf(::weight) }
        val best = scores.values.max()
        val leaders = scores.filterValues { it == best }.keys
        if (leaders.size != 1) return candidates
        val winner = leaders.single()
        val dropped = groups.filterKeys { it != winner }.values.flatten().toSet()
        return candidates.filterIndexed { index, _ -> index !in dropped }
    }

    fun isConfirmed(
        candidate: String,
        provider: String,
        others: List<String>,
    ): Boolean = provider in idBoundProviders || others.any { sameSong(candidate, it) == true }
}
