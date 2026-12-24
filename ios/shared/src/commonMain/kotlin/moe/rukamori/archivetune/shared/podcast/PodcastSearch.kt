/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * Search of the Podcasts tab: the shows already known to the device answer at
 * every letter, whatever the typos and accents, then the catalog completes
 * them. Pure Kotlin: the Android and iOS copies only differ by their package.
 */

package moe.rukamori.archivetune.shared.podcast

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import moe.rukamori.archivetune.shared.radio.RadioSearch

data class PodcastResults(
    val shows: List<PodcastShow> = emptyList(),
    val episodes: List<PodcastEpisodeRef> = emptyList(),
    /** Themes and publishers the search names. */
    val themes: List<PodcastTheme> = emptyList(),
    val publishers: List<PublisherShelf> = emptyList(),
    /** The catalog has not finished answering. */
    val searching: Boolean = false,
    /** The catalog could not be reached. */
    val failed: Boolean = false,
) {
    val isEmpty: Boolean
        get() = shows.isEmpty() && episodes.isEmpty() && themes.isEmpty() && publishers.isEmpty()
}

object PodcastSearch {
    private const val ACCENTED = "àâäáãåéèêëíîïìóôöõòúùûüÿçñ"
    private const val PLAIN = "aaaaaaeeeeiiiiooooouuuuycn"
    private const val MIN_TYPO = 4

    /** Words that say nothing about which show is wanted. */
    private val noise =
        setOf(
            "le", "la", "les", "l", "un", "une", "des", "de", "du", "d", "et", "en", "au", "aux", "the", "a", "an", "of", "and",
            "podcast", "podcasts", "balado", "balados", "baladodiffusion", "emission", "show",
            "livre", "livres", "audio", "audiobook",
        )

    /** What people type for a theme, over its two names. */
    private val aliases =
        mapOf(
            PodcastTheme.NEWS to listOf("actualite", "nouvelles", "info", "infos", "politique", "politics", "journal"),
            PodcastTheme.COMEDY to listOf("humoriste", "humoristes", "comedie", "drole", "blagues", "funny"),
            PodcastTheme.TRUE_CRIME to listOf("crime", "crimes", "meurtre", "meurtres", "enquete", "enquetes", "criminel", "disparition"),
            PodcastTheme.SOCIETY to listOf("documentaire", "documentaires", "culture", "philosophie"),
            PodcastTheme.SPORTS to listOf("sport", "hockey", "canadiens", "football", "soccer", "baseball"),
            PodcastTheme.SCIENCE to listOf("science", "espace", "nature", "astronomie"),
            PodcastTheme.HISTORY to listOf("historique", "guerre"),
            PodcastTheme.BUSINESS to listOf("argent", "finance", "finances", "economie", "entrepreneur", "investissement", "bourse", "money"),
            PodcastTheme.HEALTH to listOf("sante", "psychologie", "bien etre", "meditation", "sommeil", "nutrition", "fitness"),
            PodcastTheme.TECHNOLOGY to listOf("technologie", "informatique", "tech"),
            PodcastTheme.CULTURE to listOf("art", "culture", "livre", "livres", "litterature", "lecture", "books"),
            PodcastTheme.MUSIC to listOf("musiques", "chanson", "chansons"),
            PodcastTheme.SCREEN to listOf("tele", "cinema", "film", "films", "series", "television", "movies"),
            PodcastTheme.EDUCATION to listOf("apprendre", "langue", "langues", "anglais", "francais", "cours"),
            PodcastTheme.KIDS to listOf("enfant", "enfants", "jeunesse", "parents", "kids", "contes"),
            PodcastTheme.FICTION to listOf("roman", "feuilleton", "horreur"),
            PodcastTheme.LEISURE to listOf("jeu", "jeux", "jeux video", "games", "gaming", "auto", "autos"),
        )

    /** Lower case, no accents, everything but letters and digits as single spaces. */
    fun fold(value: String): String =
        buildString(value.length) {
            value.lowercase().forEach { char ->
                val at = ACCENTED.indexOf(char)
                when {
                    at >= 0 -> append(PLAIN[at])
                    char == 'œ' -> append("oe")
                    char == 'æ' -> append("ae")
                    char.isLetterOrDigit() -> append(char)
                    isNotEmpty() && last() != ' ' -> append(' ')
                }
            }
        }.trim()

    private fun words(value: String): List<String> = fold(value).split(' ').filter { it.isNotEmpty() }

    /** The words of [query] that must be found; the small ones only when there is nothing else. */
    fun wanted(query: String): List<String> {
        val all = words(query)
        return all.filterNot { it in noise }.ifEmpty { all }.distinct()
    }

    /**
     * Shows for [query], best first. [found] is the catalog's answer, in its order: it also looks
     * where the device cannot, such as the guests' names, so its shows are never dropped, only placed
     * after those whose name matches. A show of [known] needs every word, or half of them when none has all.
     */
    fun rank(
        query: String,
        known: List<PodcastShow>,
        found: List<PodcastShow>,
        followedIds: Set<String>,
        nowSec: Long,
        limit: Int = 80,
    ): List<PodcastShow> {
        val wanted = wanted(query)
        if (wanted.isEmpty()) return emptyList()
        val whole = words(query).joinToString(" ")
        val places = found.withIndex().associate { (place, show) -> show.id to place }
        val scored =
            (known + found).distinctBy { it.id }.mapNotNull { show ->
                val place = places[show.id]
                val match = match(show, wanted, whole)
                if (match.words == 0 && place == null) return@mapNotNull null
                var score = match.score
                if (show.id in followedIds) score += 30
                if (show.charted) score += 8
                if (PodcastCatalog.quebecPublishers.any { it.owns(show.author) }) score += 8
                if (show.updatedAt >= nowSec - ACTIVE_SECONDS) score += 6
                if (place != null) score += (16 - place * 0.5).coerceAtLeast(0.0)
                Scored(show, score, match.words, place != null)
            }
        val complete = scored.any { it.words == wanted.size }
        return scored
            .filter { it.words == wanted.size || it.fromCatalog || (!complete && it.words * 2 >= wanted.size) }
            .sortedWith(compareByDescending<Scored> { it.words == wanted.size }.thenByDescending { it.score })
            .map { it.show }
            // The catalog has some shows twice, under two addresses.
            .distinctBy { fold(it.title) + "|" + fold(it.author) }
            .take(limit)
    }

    /** Episodes named after the search first, the newest before the others; the catalog's order for the rest. */
    fun rankEpisodes(
        query: String,
        known: List<PodcastEpisodeRef>,
        found: List<PodcastEpisodeRef>,
        limit: Int = 60,
    ): List<PodcastEpisodeRef> {
        val wanted = wanted(query)
        if (wanted.isEmpty()) return emptyList()

        fun named(episode: PodcastEpisodeRef): Boolean {
            val title = words(episode.title)
            return wanted.all { wordScore(it, title) > 0.0 }
        }
        val (titled, others) = (known.filter(::named) + found).distinctBy { it.id }.partition(::named)
        return (titled.sortedByDescending { it.publishedAt } + others).take(limit)
    }

    /** The themes [query] names: "humour", "faits vécus", "crime". */
    fun themes(query: String): List<PodcastTheme> {
        val wanted = wanted(query)
        if (wanted.isEmpty()) return emptyList()
        val whole = wanted.joinToString(" ")
        return PodcastTheme.entries.filter { theme ->
            (listOf(theme.nameFr, theme.nameEn) + aliases[theme].orEmpty()).any { name ->
                val folded = words(name).filterNot { it in noise }.joinToString(" ")
                folded == whole || (whole.length >= MIN_TYPO && (folded.startsWith(whole) || isTypo(whole, folded)))
            }
        }
    }

    /** The publishers [query] names. */
    fun publishers(
        query: String,
        publishers: List<PublisherShelf>,
    ): List<PublisherShelf> {
        val wanted = wanted(query)
        if (wanted.isEmpty() || wanted.sumOf { it.length } < 3) return emptyList()
        return publishers.filter { publisher ->
            val name = words(publisher.name)
            val glued = name.joinToString("")
            wanted.all { wordScore(it, name) > 0.0 } || glued.startsWith(wanted.joinToString(""))
        }
    }

    /**
     * [query] with its mistyped words written as in the names of [known], null when nothing changes:
     * the catalog forgives few typos.
     */
    fun corrected(
        query: String,
        known: List<PodcastShow>,
    ): String? {
        val typed = words(query)
        if (typed.none { it.length >= MIN_TYPO }) return null
        val vocabulary = HashMap<String, Int>()
        known.forEach { show ->
            (words(show.title) + words(show.author) + words(show.hosts)).forEach { word ->
                if (word.length >= MIN_TYPO) vocabulary[word] = (vocabulary[word] ?: 0) + 1
            }
        }
        val fixed =
            typed.map { word ->
                if (word.length < MIN_TYPO || word in vocabulary || vocabulary.keys.any { it.startsWith(word) }) return@map word
                vocabulary.entries
                    .filter { isTypo(word, it.key) }
                    .maxWithOrNull(compareBy({ -RadioSearch.distance(word, it.key, 3) }, { it.value }))
                    ?.key ?: word
            }
        return fixed.joinToString(" ").takeIf { fixed != typed }
    }

    private class Scored(
        val show: PodcastShow,
        val score: Double,
        val words: Int,
        val fromCatalog: Boolean,
    )

    private class Match(
        val score: Double,
        val words: Int,
    )

    private fun match(
        show: PodcastShow,
        wanted: List<String>,
        whole: String,
    ): Match {
        val title = words(show.title)
        val author = words(show.author) + words(show.hosts)
        val glued = title.joinToString("")
        var sum = 0.0
        var found = 0
        var titled = 0
        wanted.forEach { token ->
            var inTitle = wordScore(token, title)
            // "sousecoute", "3bieres": words the show writes apart.
            if (token.length >= MIN_TYPO && token in glued) inTitle = maxOf(inTitle, 0.7)
            val best = maxOf(inTitle, wordScore(token, author) * 0.7)
            if (best > 0.0) found++
            if (inTitle > 0.0) titled++
            sum += best
        }
        if (found == 0) return Match(0.0, 0)
        var score = sum / wanted.size * 100
        val name = title.joinToString(" ")
        if (name == whole) {
            score += 40
        } else if (name.startsWith("$whole ")) {
            score += 20
        }
        // "Mike Ward sous écoute" before "Mike Ward chez les autres, l'émission du matin".
        val useful = title.count { it !in noise }.coerceAtLeast(1)
        score += 10.0 * titled / maxOf(useful, wanted.size)
        return Match(score, found)
    }

    private fun wordScore(
        token: String,
        words: List<String>,
    ): Double {
        var best = 0.0
        words.forEach { word ->
            val value =
                when {
                    word == token -> 1.0
                    token.length >= 2 && word.startsWith(token) -> 0.8
                    // "sports" for "sport", "nouvelle" for "nouvelles".
                    word.length >= MIN_TYPO && token.length == word.length + 1 && token.startsWith(word) -> 0.8
                    isTypo(token, word) -> 0.6
                    else -> 0.0
                }
            if (value > best) best = value
        }
        return best
    }

    /** One wrong, missing, extra or swapped letter (two from eight letters), also while still typing the word. */
    private fun isTypo(
        typed: String,
        word: String,
    ): Boolean {
        if (typed.length < MIN_TYPO || word.length < MIN_TYPO || typed[0].isDigit() || word[0].isDigit()) return false
        val allowed = if (typed.length >= 8) 2 else 1
        if (RadioSearch.distance(typed, word, allowed) <= allowed) return true
        return typed.length >= 5 && word.length > typed.length && RadioSearch.distance(typed, word.take(typed.length), 1) <= 1
    }

    private const val ACTIVE_SECONDS = 60 * 86_400L
}

/** Follows one search from the first letters to the catalog's last answer. */
class PodcastSearcher(
    private val directory: PodcastDirectory,
    private val nowSec: () -> Long,
) {
    fun search(
        query: String,
        place: SearchPlace,
        followed: List<PodcastShow>,
        publishers: List<PublisherShelf>,
        episodes: List<PodcastEpisodeRef>,
    ): Flow<PodcastResults> =
        flow {
            directory.recallLists()
            val known = (followed + directory.known.value[place].orEmpty()).distinctBy { it.id }
            val followedIds = followed.mapTo(HashSet()) { it.id }

            fun shows(found: List<PodcastShow>) = PodcastSearch.rank(query, known, found, followedIds, nowSec())
            val local =
                PodcastResults(
                    shows = shows(emptyList()),
                    episodes = PodcastSearch.rankEpisodes(query, episodes, emptyList()),
                    themes = PodcastSearch.themes(query),
                    publishers = PodcastSearch.publishers(query, publishers),
                    searching = true,
                )
            emit(local)
            if (query.trim().length < 2) {
                emit(local.copy(searching = false))
                return@flow
            }
            // The catalog only takes about twenty requests a minute.
            delay(PAUSE_MS)
            val asked = directory.search(query.trim(), place)
            val corrected = PodcastSearch.corrected(query, known)
            var found = asked.orEmpty()
            var now = local.copy(shows = shows(found), failed = asked == null)
            emit(now)
            if (corrected != null) {
                found = (found + directory.search(corrected, place).orEmpty()).distinctBy { it.id }
                now = now.copy(shows = shows(found))
                emit(now)
            }
            val heard = directory.searchEpisodes(corrected?.takeIf { asked.isNullOrEmpty() } ?: query.trim(), place).orEmpty()
            emit(now.copy(episodes = PodcastSearch.rankEpisodes(query, episodes, heard), searching = false))
        }.flowOn(Dispatchers.Default)

    private companion object {
        const val PAUSE_MS = 450L
    }
}
