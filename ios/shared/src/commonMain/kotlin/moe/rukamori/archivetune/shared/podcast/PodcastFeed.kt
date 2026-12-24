/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * Public podcasts: identifiers, RSS feed reading, and the Apple Podcasts
 * catalog (search, charts, lookup). Pure Kotlin, no network: the Android and
 * iOS copies of this file only differ by their package name.
 */

package moe.rukamori.archivetune.shared.podcast

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

const val PODCAST_MEDIA_ID_SCHEME = "ompod"

/** Media id of an episode: this prefix, then the address of its audio file. */
const val PODCAST_MEDIA_ID_PREFIX = "$PODCAST_MEDIA_ID_SCHEME:"

/** Id of a show: this prefix, then the address of its RSS feed. */
const val PODCAST_FEED_PREFIX = "omfeed:"

fun String?.isPodcastMediaId(): Boolean = this?.startsWith(PODCAST_MEDIA_ID_PREFIX) == true

fun String?.isPodcastFeedId(): Boolean = this?.startsWith(PODCAST_FEED_PREFIX) == true

fun podcastAudioUrl(mediaId: String): String = mediaId.removePrefix(PODCAST_MEDIA_ID_PREFIX)

fun podcastFeedUrl(showId: String): String = showId.removePrefix(PODCAST_FEED_PREFIX)

/** A show as the lists display it. [id] is a feed id, or a YouTube Music browse id. */
@Serializable
data class PodcastShow(
    val id: String,
    val title: String,
    val author: String = "",
    val artwork: String = "",
    /** Names of its [PodcastTheme]s, the main one first. */
    val themes: List<String> = emptyList(),
    /** Date of its last episode when the list was read, in seconds since 1970; 0 when unknown. */
    val updatedAt: Long = 0L,
    /** Its place in the list comes from a chart. */
    val charted: Boolean = false,
    /** Who speaks in it, when the author is only the publisher. */
    val hosts: String = "",
    /** Kind of book, for an audiobook only. */
    val genre: String = "",
    /** Length of a whole book, 0 for a show. */
    val durationSec: Int = 0,
) {
    val isBook: Boolean
        get() = genre.isNotBlank()

    val theme: PodcastTheme?
        get() = themes.firstNotNullOfOrNull { name -> PodcastTheme.entries.firstOrNull { it.name == name } }
}

data class FeedEpisode(
    val audioUrl: String,
    val title: String,
    val description: String,
    /** Seconds since 1970, 0 when the feed gives no readable date. */
    val publishedAt: Long,
    val durationSec: Int,
    val artwork: String,
    /** 0 outside of any season. */
    val season: Int = 0,
    /** 0 when it has none. */
    val number: Int = 0,
    /** Address of what is said in it, when the feed gives one. */
    val transcript: String = "",
) {
    val mediaId: String
        get() = PODCAST_MEDIA_ID_PREFIX + audioUrl
}

data class PodcastFeed(
    val title: String,
    val author: String,
    val description: String,
    val artwork: String,
    /** Newest first. */
    val episodes: List<FeedEpisode>,
    /** A story to follow from its first episode, such as a book: the last one is the end. */
    val serial: Boolean = false,
)

data class PodcastSeason(
    /** 0 for the episodes outside of any season. */
    val number: Int,
    val artwork: String,
    val episodeCount: Int,
)

/** Seasons and numbers of the episodes, from the feed's own fields or from titles such as "S9E52 - …". */
object PodcastSeasons {
    private const val DAY = 86_400L
    private val short = Regex("(?:^|[^a-zà-ÿ0-9])s\\s?(\\d{1,4})\\s?[-.:,|]?\\s?(?:e|ep|ép)\\.?\\s?(\\d{1,4})(?![0-9])")
    private val long = Regex("(?:saison|season)\\s+(\\d{1,4})[^0-9]{1,4}(?:épisode|episode|ép|ep)\\.?\\s*(\\d{1,4})(?![0-9])")

    /** Without an episode number, only at the start: "Retour sur la saison 3 de…" is about another show. */
    private val alone = Regex("^[^a-zà-ÿ0-9]*(?:saison|season)\\s+(\\d{1,4})(?![0-9])")

    /** Season and number written in [title]; what is not written is 0. */
    fun inTitle(title: String): Pair<Int, Int> {
        val text = title.lowercase()
        (short.find(text) ?: long.find(text))?.let { return it.groupValues[1].toInt() to it.groupValues[2].toInt() }
        return (alone.find(text)?.groupValues?.get(1)?.toInt() ?: 0) to 0
    }

    /**
     * Newest first. Episodes put online the same day follow their numbers: a season published at
     * once has them at any hour, or all at the same one.
     */
    fun ordered(episodes: List<FeedEpisode>): List<FeedEpisode> =
        episodes
            .sortedByDescending { it.publishedAt }
            .groupBy { it.publishedAt.floorDiv(DAY) }
            .values
            .flatMap { day ->
                if (day.size > 1 && day.all { it.number > 0 }) {
                    day.sortedWith(compareByDescending(FeedEpisode::season).thenByDescending(FeedEpisode::number))
                } else {
                    day
                }
            }

    /** Last season first, then what belongs to none. Empty when the show is not cut in seasons. */
    fun of(feed: PodcastFeed): List<PodcastSeason> {
        val groups = feed.episodes.groupBy { it.season }
        val outside = groups[0]?.size ?: 0
        if (groups.keys.count { it > 0 } < 2 || outside * 2 > feed.episodes.size) return emptyList()
        return groups.entries
            .sortedWith(compareBy({ it.key == 0 }, { -it.key }))
            .map { (number, episodes) -> PodcastSeason(number, cover(episodes).ifBlank { feed.artwork }, episodes.size) }
    }

    /** The cover most of its episodes share, or that of the last one when each has its own. */
    private fun cover(episodes: List<FeedEpisode>): String {
        val covers = episodes.map { it.artwork }.filter { it.isNotBlank() }
        return covers.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key.orEmpty()
    }
}

object PodcastFeedParser {
    private const val MAX_EPISODES = 3000
    private const val MAX_DESCRIPTION = 4000

    private class Item {
        var title = ""
        var description = ""
        var summary = ""
        var audioUrl = ""
        var date = 0L
        var duration = 0
        var artwork = ""
        var season = 0
        var number = 0
        var transcript = ""
        var transcriptRank = 0
    }

    /** Null when [xml] is not a feed. A feed cut in the middle gives the episodes before the cut. */
    fun parse(xml: String): PodcastFeed? {
        val stack = ArrayList<String>()
        val text = StringBuilder()
        val episodes = ArrayList<FeedEpisode>()
        var title = ""
        var author = ""
        var description = ""
        var summary = ""
        var artwork = ""
        var plainImage = ""
        var item: Item? = null
        var sawChannel = false
        var serial = false
        var at = 0

        while (at < xml.length) {
            val open = xml.indexOf('<', at)
            if (open < 0) break
            if (open > at) text.append(xml, at, open)
            if (xml.startsWith("<![CDATA[", open)) {
                val end = xml.indexOf("]]>", open + 9)
                if (end < 0) break
                text.append(xml, open + 9, end)
                at = end + 3
                continue
            }
            if (xml.startsWith("<!--", open)) {
                val end = xml.indexOf("-->", open + 4)
                if (end < 0) break
                at = end + 3
                continue
            }
            val close = tagEnd(xml, open + 1)
            if (close < 0) break
            at = close + 1
            when (xml[open + 1]) {
                '?', '!' -> continue
                '/' -> {
                    val name = xml.substring(open + 2, close).trim().lowercase()
                    val index = stack.lastIndexOf(name)
                    if (index < 0) continue
                    val parent = stack.getOrNull(index - 1)
                    while (stack.size > index) stack.removeAt(stack.lastIndex)
                    val current = item
                    if (name == "item" && current != null) {
                        if (current.audioUrl.isNotBlank()) {
                            // The title is what people read: it wins over a field left at its first value.
                            val (season, number) = PodcastSeasons.inTitle(current.title)
                            episodes +=
                                FeedEpisode(
                                    audioUrl = current.audioUrl,
                                    title = current.title.ifBlank { title },
                                    description = current.description.ifBlank { current.summary },
                                    publishedAt = current.date,
                                    durationSec = current.duration,
                                    artwork = current.artwork,
                                    season = if (season > 0) season else current.season,
                                    number = if (number > 0) number else current.number,
                                    transcript = current.transcript,
                                )
                            if (episodes.size >= MAX_EPISODES) break
                        }
                        item = null
                    } else if (current != null && parent == "item") {
                        when (name) {
                            "title" -> current.title = clean(text)
                            "itunes:title" -> if (current.title.isBlank()) current.title = clean(text)
                            "description" -> current.description = clean(text)
                            "itunes:summary", "content:encoded" -> if (current.summary.isBlank()) current.summary = clean(text)
                            "pubdate" -> current.date = PodcastDates.parse(text.toString().trim())
                            "itunes:duration" -> current.duration = duration(text.toString().trim())
                            "itunes:season" -> current.season = text.toString().trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
                            "itunes:episode" -> current.number = text.toString().trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
                        }
                    } else if (current == null && parent == "channel") {
                        when (name) {
                            "title" -> title = clean(text)
                            "itunes:author" -> author = clean(text)
                            "description" -> description = clean(text)
                            "itunes:summary" -> summary = clean(text)
                            "itunes:type" -> serial = text.toString().trim().equals("serial", ignoreCase = true)
                        }
                    } else if (current == null && parent == "image" && name == "url") {
                        plainImage = decodeEntities(text.toString()).trim()
                    }
                    text.clear()
                }
                else -> {
                    val selfClosing = xml[close - 1] == '/'
                    val tag = xml.substring(open + 1, if (selfClosing) close - 1 else close)
                    val name = tag.takeWhile { !it.isWhitespace() }.lowercase()
                    val current = item
                    when (name) {
                        "channel" -> sawChannel = true
                        "item" -> item = Item()
                        "enclosure" ->
                            if (current != null && current.audioUrl.isBlank()) {
                                val type = attribute(tag, "type").lowercase()
                                val url = attribute(tag, "url").trim()
                                if (url.startsWith("http", ignoreCase = true) && !type.startsWith("image") && type != "application/pdf") {
                                    current.audioUrl = url
                                }
                            }
                        "podcast:transcript" ->
                            if (current != null) {
                                val url = attribute(tag, "url").trim()
                                val rank = transcriptRank(attribute(tag, "type").lowercase(), url)
                                if (rank > current.transcriptRank && url.startsWith("http", ignoreCase = true)) {
                                    current.transcript = url
                                    current.transcriptRank = rank
                                }
                            }
                        "itunes:image" -> {
                            val url = attribute(tag, "href").trim()
                            if (current != null) current.artwork = url else if (artwork.isBlank()) artwork = url
                        }
                    }
                    if (!selfClosing) stack += name
                    text.clear()
                }
            }
        }
        if (!sawChannel) return null
        return PodcastFeed(
            title = title,
            author = author,
            description = description.ifBlank { summary },
            artwork = artwork.ifBlank { plainImage },
            episodes = PodcastSeasons.ordered(episodes.distinctBy { it.audioUrl }),
            // Shows that come back season after season also call themselves serial: people want their last episodes.
            serial = serial && episodes.none { it.season > 1 },
        )
    }

    /** Formats with times first: only those follow the voice. */
    private fun transcriptRank(
        type: String,
        url: String,
    ): Int {
        val path = url.substringBefore('?').lowercase()
        return when {
            "vtt" in type || path.endsWith(".vtt") -> 5
            "srt" in type || "subrip" in type || path.endsWith(".srt") -> 4
            "json" in type || path.endsWith(".json") -> 3
            "html" in type -> 2
            "text" in type || type.isEmpty() -> 1
            else -> 0
        }
    }

    /** End of the tag that starts at [from]; a '>' inside a quoted attribute does not count. */
    private fun tagEnd(
        xml: String,
        from: Int,
    ): Int {
        var quote = ' '
        for (index in from until xml.length) {
            val char = xml[index]
            when {
                quote != ' ' -> if (char == quote) quote = ' '
                char == '>' -> return index
                char == '"' || char == '\'' -> quote = char
            }
        }
        return -1
    }

    private fun attribute(
        tag: String,
        name: String,
    ): String {
        var from = 0
        while (true) {
            val index = tag.indexOf(name, from, ignoreCase = true)
            if (index < 0) return ""
            from = index + name.length
            if (index == 0 || !tag[index - 1].isWhitespace()) continue
            var cursor = from
            while (cursor < tag.length && tag[cursor].isWhitespace()) cursor++
            if (cursor >= tag.length || tag[cursor] != '=') continue
            cursor++
            while (cursor < tag.length && tag[cursor].isWhitespace()) cursor++
            val quote = tag.getOrNull(cursor) ?: return ""
            if (quote != '"' && quote != '\'') continue
            val end = tag.indexOf(quote, cursor + 1)
            if (end < 0) return ""
            return decodeEntities(tag.substring(cursor + 1, end))
        }
    }

    /** "3723", "62:03" or "1:02:03" in seconds. */
    fun duration(value: String): Int {
        val parts = value.split(':').map { it.trim().substringBefore('.').toIntOrNull() ?: return 0 }
        if (parts.size > 3) return 0
        return parts.fold(0) { total, part -> total * 60 + part }.coerceAtLeast(0)
    }

    private val breaks = Regex("<\\s*(br|/p|/div|/li|/h[1-6])\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val tags = Regex("<[a-zA-Z/!][^>]*>")
    private val spaces = Regex("[ \\t\\u00A0]+")
    private val lines = Regex("\\s*\\n\\s*")

    /** Text of a field, without its HTML. Feeds often escape it twice. */
    private fun clean(raw: StringBuilder): String {
        val source = if (raw.length > MAX_DESCRIPTION * 2) raw.substring(0, MAX_DESCRIPTION * 2) else raw.toString()
        val plain = decodeEntities(source).replace(breaks, "\n").replace(tags, "")
        return decodeEntities(plain).replace(spaces, " ").replace(lines, "\n").trim().take(MAX_DESCRIPTION)
    }

    private val named =
        mapOf(
            "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
            "eacute" to "é", "egrave" to "è", "ecirc" to "ê", "euml" to "ë", "agrave" to "à", "acirc" to "â", "ccedil" to "ç",
            "icirc" to "î", "iuml" to "ï", "ocirc" to "ô", "ucirc" to "û", "ugrave" to "ù", "oelig" to "œ",
            "Eacute" to "É", "Egrave" to "È", "Ecirc" to "Ê", "Agrave" to "À", "Ccedil" to "Ç",
            "rsquo" to "’", "lsquo" to "‘", "ldquo" to "“", "rdquo" to "”", "laquo" to "«", "raquo" to "»",
            "ndash" to "–", "mdash" to "—", "hellip" to "…", "bull" to "•", "middot" to "·", "copy" to "©",
        )

    fun decodeEntities(value: String): String {
        if ('&' !in value) return value
        val out = StringBuilder(value.length)
        var at = 0
        while (at < value.length) {
            val char = value[at]
            val end = if (char == '&') value.indexOf(';', at + 1) else -1
            if (end < 0 || end - at > 10) {
                out.append(char)
                at++
                continue
            }
            val name = value.substring(at + 1, end)
            val decoded =
                when {
                    name.startsWith("#x", ignoreCase = true) -> name.drop(2).toIntOrNull(16)?.let(::codePoint)
                    name.startsWith("#") -> name.drop(1).toIntOrNull()?.let(::codePoint)
                    else -> named[name]
                }
            if (decoded == null) {
                out.append(char)
                at++
            } else {
                out.append(decoded)
                at = end + 1
            }
        }
        return out.toString()
    }

    private fun codePoint(code: Int): String? =
        when (code) {
            in 1..0xD7FF, in 0xE000..0xFFFF -> code.toChar().toString()
            in 0x10000..0x10FFFF -> {
                val offset = code - 0x10000
                charArrayOf((0xD800 + (offset shr 10)).toChar(), (0xDC00 + (offset and 0x3FF)).toChar()).concatToString()
            }
            else -> null
        }
}

object PodcastDates {
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val zones =
        mapOf("EST" to -5, "EDT" to -4, "CST" to -6, "CDT" to -5, "MST" to -7, "MDT" to -6, "PST" to -8, "PDT" to -7)
    private val rfc =
        Regex("(\\d{1,2})\\s+([A-Za-z]{3})[a-z]*\\.?\\s+(\\d{2,4})(?:\\s+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?)?\\s*([A-Za-z]+|[+-]\\d{2}:?\\d{2})?")
    private val iso =
        Regex("(\\d{4})-(\\d{2})-(\\d{2})(?:[T ](\\d{2}):(\\d{2})(?::(\\d{2}))?(?:\\.\\d+)?\\s*(Z|[+-]\\d{2}:?\\d{2})?)?")

    /** RFC 822 ("Wed, 23 Dec 2026 05:00:00 -0500") or ISO 8601, in seconds since 1970; 0 when unreadable. */
    fun parse(value: String): Long {
        iso.find(value)?.let { match ->
            val (year, month, day, hour, minute, second, zone) = match.destructured
            return seconds(year.toInt(), month.toInt(), day.toInt(), hour, minute, second, zone)
        }
        val match = rfc.find(value) ?: return 0L
        val (day, monthName, yearText, hour, minute, second, zone) = match.destructured
        val month = months.indexOf(monthName.lowercase()) + 1
        if (month == 0) return 0L
        val year = yearText.toInt().let { if (it < 100) it + 2000 else it }
        return seconds(year, month, day.toInt(), hour, minute, second, zone)
    }

    private fun seconds(
        year: Int,
        month: Int,
        day: Int,
        hour: String,
        minute: String,
        second: String,
        zone: String,
    ): Long {
        val time = (hour.toIntOrNull() ?: 0) * 3600L + (minute.toIntOrNull() ?: 0) * 60L + (second.toIntOrNull() ?: 0)
        return daysSinceEpoch(year, month, day) * 86_400L + time - offset(zone)
    }

    private fun offset(zone: String): Long {
        if (zone.isEmpty()) return 0L
        if (zone[0] != '+' && zone[0] != '-') return (zones[zone.uppercase()] ?: 0) * 3600L
        val digits = zone.drop(1).replace(":", "")
        val value = digits.take(2).toInt() * 3600L + digits.drop(2).toInt() * 60L
        return if (zone[0] == '-') -value else value
    }

    private fun daysSinceEpoch(
        year: Int,
        month: Int,
        day: Int,
    ): Long {
        val y = (if (month <= 2) year - 1 else year).toLong()
        val era = y / 400
        val yearOfEra = y - era * 400
        val dayOfYear = (153 * (month + (if (month > 2) -3 else 9)) + 2) / 5 + day - 1
        return era * 146_097 + yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear - 719_468
    }
}

enum class PodcastArea(
    val nameFr: String,
    val nameEn: String,
    val storeCountry: String,
) {
    QUEBEC("Québec", "Québec", "CA"),
    CANADA("Canada", "Canada", "CA"),
    FRANCE("France", "France", "FR"),
    USA("États-Unis", "United States", "US"),
    ;

    /** Where OHdio's shows and books are offered: they can only be played in Canada. */
    val hasOhdio: Boolean
        get() = storeCountry == "CA"

    fun label(french: Boolean): String = if (french) nameFr else nameEn
}

/** Where the search looks. Apple's catalog is the same everywhere, but each country's answers put its own shows first. */
enum class SearchPlace(
    val nameFr: String,
    val nameEn: String,
    /** The catalogs asked. */
    val countries: List<String>,
    val hasOhdio: Boolean,
) {
    ALL("Tout", "Everywhere", listOf("CA", "FR", "US"), true),
    QUEBEC("Québec", "Québec", listOf("CA"), true),
    CANADA("Canada", "Canada", listOf("CA"), true),
    FRANCE("France", "France", listOf("FR"), false),
    USA("États-Unis", "United States", listOf("US"), false),
    ;

    fun label(french: Boolean): String = if (french) nameFr else nameEn

    val next: SearchPlace
        get() = entries[(ordinal + 1) % entries.size]

    companion object {
        fun named(name: String?): SearchPlace = entries.firstOrNull { it.name == name } ?: ALL
    }
}

/** Apple's categories. [color] is the tile's, 0xRRGGBB. */
enum class PodcastTheme(
    val genreId: Int,
    val nameFr: String,
    val nameEn: String,
    val color: Int,
) {
    NEWS(1489, "Actualités", "News", 0xC8500A),
    COMEDY(1303, "Humour", "Comedy", 0xB86A00),
    TRUE_CRIME(1488, "Faits vécus", "True crime", 0x9C36B5),
    SOCIETY(1324, "Société", "Society", 0xC2255C),
    SPORTS(1545, "Sports", "Sports", 0x2B8A3E),
    SCIENCE(1533, "Sciences", "Science", 0x1971C2),
    HISTORY(1487, "Histoire", "History", 0x846358),
    BUSINESS(1321, "Affaires", "Business", 0x0C7285),
    HEALTH(1512, "Santé", "Health", 0x087F5B),
    TECHNOLOGY(1318, "Techno", "Technology", 0x3B5BDB),
    CULTURE(1301, "Arts", "Arts", 0xA61E4D),
    MUSIC(1310, "Musique", "Music", 0x7048E8),
    SCREEN(1309, "Télé et cinéma", "TV & film", 0x5F3DC4),
    EDUCATION(1304, "Éducation", "Education", 0x5C7A0A),
    KIDS(1305, "Famille", "Kids & family", 0xC9366F),
    FICTION(1483, "Fiction", "Fiction", 0x495AA8),
    LEISURE(1502, "Loisirs", "Leisure", 0x4E7D2D),
    ;

    fun label(french: Boolean): String = if (french) nameFr else nameEn
}

/** Addresses and answers of the Apple Podcasts catalog, which needs no key. */
object PodcastCatalog {
    private const val HOST = "https://itunes.apple.com"
    private const val CHART_SIZE = 100
    private val json = Json { ignoreUnknownKeys = true }

    data class Found(
        val collectionId: String,
        val show: PodcastShow,
    )

    /** [terms] are searched among the authors; an author must contain one of [names] (lower case). */
    class Publisher(
        val terms: List<String>,
        private vararg val names: String,
    ) {
        fun owns(author: String): Boolean = names.any { it in author.lowercase() }
    }

    /** Publishers whose shows make the Québec page: Apple has no chart for Québec. */
    val quebecPublishers =
        listOf(
            Publisher(listOf("Radio-Canada"), "radio-canada", "ohdio"),
            // One search gives a hundred shows at most, QUB has more.
            Publisher(listOf("QUB", "QUB radio"), "qub"),
            Publisher(listOf("Cogeco"), "cogeco"),
            Publisher(listOf("La Presse"), "la presse"),
            Publisher(listOf("Télé-Québec"), "télé-québec"),
            Publisher(listOf("Le Devoir"), "le devoir"),
            Publisher(listOf("URBANIA"), "urbania"),
            Publisher(listOf("Savoir média"), "savoir média", "savoir media"),
            Publisher(listOf("BPM Sports"), "bpm sports"),
            Publisher(listOf("Transistor Média"), "transistor média"),
            Publisher(listOf("Magnéto"), "magnéto"),
            Publisher(listOf("Mike Ward"), "mike ward"),
        )

    fun searchUrl(
        term: String,
        country: String,
        byPublisher: Boolean = false,
        limit: Int = 50,
    ): String =
        "$HOST/search?media=podcast&entity=podcast&country=$country&limit=$limit&term=${encode(term)}" +
            if (byPublisher) "&attribute=artistTerm" else ""

    fun episodeSearchUrl(
        term: String,
        country: String,
        limit: Int = 50,
    ): String = "$HOST/search?media=podcast&entity=podcastEpisode&country=$country&limit=$limit&term=${encode(term)}"

    fun chartUrl(
        country: String,
        theme: PodcastTheme?,
    ): String {
        val genre = theme?.let { "/genre=${it.genreId}" }.orEmpty()
        return "$HOST/${country.lowercase()}/rss/toppodcasts/limit=$CHART_SIZE$genre/json"
    }

    fun lookupUrl(
        ids: List<String>,
        country: String,
    ): String = "$HOST/lookup?country=$country&entity=podcast&id=${ids.joinToString(",")}"

    /** Shows of a search or a lookup. Those without a public feed are left out: nothing can play them. */
    fun parseShows(body: String): List<Found>? {
        val results = (root(body)?.get("results") as? JsonArray) ?: return null
        return results.mapNotNull { element ->
            val entry = element as? JsonObject ?: return@mapNotNull null
            val feed = entry.text("feedUrl").takeIf { it.startsWith("http", ignoreCase = true) } ?: return@mapNotNull null
            Found(
                collectionId = entry.text("collectionId"),
                show =
                    PodcastShow(
                        id = PODCAST_FEED_PREFIX + feed,
                        title = entry.text("collectionName").ifBlank { return@mapNotNull null },
                        author = entry.text("artistName"),
                        artwork = entry.text("artworkUrl600").ifBlank { entry.text("artworkUrl100") },
                        themes =
                            (entry["genreIds"] as? JsonArray).orEmpty().mapNotNull { genre ->
                                val id = (genre as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
                                PodcastTheme.entries.firstOrNull { it.genreId == id }?.name
                            },
                        updatedAt = PodcastDates.parse(entry.text("releaseDate")),
                    ),
            )
        }.distinctBy { it.show.id }
    }

    /** Episodes of a search. Those without a public feed or audio file are left out. */
    fun parseEpisodes(body: String): List<PodcastEpisodeRef>? {
        val results = (root(body)?.get("results") as? JsonArray) ?: return null
        return results.mapNotNull { element ->
            val entry = element as? JsonObject ?: return@mapNotNull null
            val audio = entry.text("episodeUrl").takeIf { it.startsWith("http", ignoreCase = true) } ?: return@mapNotNull null
            val feed = entry.text("feedUrl").takeIf { it.startsWith("http", ignoreCase = true) } ?: return@mapNotNull null
            PodcastEpisodeRef(
                id = PODCAST_MEDIA_ID_PREFIX + audio,
                title = entry.text("trackName").ifBlank { return@mapNotNull null },
                showId = PODCAST_FEED_PREFIX + feed,
                showTitle = entry.text("collectionName"),
                artwork = entry.text("artworkUrl600").ifBlank { entry.text("artworkUrl160") },
                publishedAt = PodcastDates.parse(entry.text("releaseDate")),
                durationSec = ((entry.text("trackTimeMillis").toLongOrNull() ?: 0L) / 1000L).toInt(),
            )
        }.distinctBy { it.id }
    }

    /** Catalog ids of a chart, best first. */
    fun parseChart(body: String): List<String>? {
        val feed = root(body)?.get("feed") as? JsonObject ?: return null
        // A chart of one show is an object, not a list.
        val entries: List<JsonElement> =
            when (val entry = feed["entry"]) {
                is JsonArray -> entry
                is JsonObject -> listOf(entry)
                else -> emptyList()
            }
        return entries.mapNotNull { element ->
            (((element as? JsonObject)?.get("id") as? JsonObject)?.get("attributes") as? JsonObject)?.text("im:id")?.takeIf { it.isNotBlank() }
        }
    }

    /** One show of each publisher in turn, so that no one fills the top of the page. */
    fun interleave(lists: List<List<Found>>): List<Found> {
        val longest = lists.maxOfOrNull { it.size } ?: 0
        return (0 until longest).flatMap { rank -> lists.mapNotNull { it.getOrNull(rank) } }.distinctBy { it.show.id }
    }

    /**
     * The shows found in [charts] first, marked as such, the others after them in their order.
     * The first chart is the general one: a place there is worth more than one in a theme's.
     */
    fun byPopularity(
        shows: List<Found>,
        charts: List<List<String>>,
    ): List<Found> {
        val places = HashMap<String, Int>()
        charts.forEachIndexed { index, ids ->
            ids.forEachIndexed { place, id ->
                val value = if (index == 0) place else CHART_SIZE + place
                places[id] = minOf(places[id] ?: Int.MAX_VALUE, value)
            }
        }
        val (known, others) = shows.partition { it.collectionId in places }
        return known.sortedBy { places.getValue(it.collectionId) }.map { it.copy(show = it.show.copy(charted = true)) } + others
    }

    /** The address typed in the search field, when it is one. */
    fun typedFeed(query: String): String? {
        val text = query.trim()
        if (text.any { it.isWhitespace() }) return null
        val url =
            when {
                text.startsWith("feed://", ignoreCase = true) -> "https://" + text.drop(7)
                text.startsWith("https://", ignoreCase = true) || text.startsWith("http://", ignoreCase = true) -> text
                else -> return null
            }
        return url.takeIf { '.' in it.substringAfter("://") }
    }

    private fun root(body: String): JsonObject? = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()

    private fun JsonObject.text(key: String): String =
        (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty().trim()

    internal fun encode(value: String): String =
        buildString {
            value.trim().encodeToByteArray().forEach { byte ->
                val code = byte.toInt() and 0xFF
                val char = code.toChar()
                when {
                    code < 128 && (char.isLetterOrDigit() || char in "-_.") -> append(char)
                    char == ' ' -> append('+')
                    else -> append('%').append(code.toString(16).uppercase().padStart(2, '0'))
                }
            }
        }
}
