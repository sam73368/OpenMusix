/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * The free catalog of OHdio, Radio-Canada's audio site: podcasts, audiobooks,
 * series and radio shows. Few of them have a public feed, so the site's pages
 * are read instead: each carries its content as JSON. The Android and iOS
 * copies of this file only differ by their package name.
 */

package moe.rukamori.archivetune.shared.podcast

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

object Ohdio {
    const val SITE = "https://ici.radio-canada.ca/ohdio"
    const val AUTHOR = "Radio-Canada"

    /** The podcasts of other makers it carries. */
    private const val PARTNER = "OHdio"
    private const val PARTNER_TAG = 16013
    private const val COVER_WIDTH = "600"
    private const val MEDIA = "?idMedia="
    private const val STREAM = "&hls=1"
    private const val VALIDATION = "https://services.radio-canada.ca/media/validation/v2/?appCode=medianet&connectionType=hd&deviceType=ipad&output=json"
    private const val STATE = "window._rcState_"
    private const val SERVICES = "https://services.radio-canada.ca/bff/audio/graphql"
    private const val EPISODE_TYPE = 18
    private const val TRANSCRIPT_QUERY =
        "query Transcriptions(\$params: TranscriptionsInput!) " +
            "{ transcriptions(params: \$params) { mediaId paragraphs { interlocutor items { seekTime timeStamp value } } } }"

    /** Pages whose cards make the list of shows. */
    val showPages =
        listOf(
            "$SITE/categories/1003064/balados",
            "$SITE/categories/1008369/grandes-series",
            "$SITE/premiere/emissions",
            "$SITE/musique/emissions",
        )

    /** The most popular books first, then all of them. */
    val bookPages = listOf("$SITE/categories/1011881/livres-audio-en-vedette", "$SITE/categories/1003063/livres-audio")

    private val json = Json { ignoreUnknownKeys = true }
    private val breaks = Regex("<\\s*(br|/p|/div|/li)\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val tags = Regex("<[a-zA-Z/!][^>]*>")
    private val spaces = Regex("[ \\t\\u00A0]+")
    private val lines = Regex("\\s*\\n\\s*")
    private val digits = Regex("\\d+")

    /** One page of a show. The others are at [pageUrl] and [otherSeasons]. */
    class Page(
        val title: String,
        val author: String,
        val hosts: String,
        val description: String,
        val artwork: String,
        /** In the site's order. */
        val episodes: List<FeedEpisode>,
        val pageCount: Int,
        val season: Int,
        /** Address of each season that is not on this page. */
        val otherSeasons: Map<Int, String>,
        val isBook: Boolean,
    )

    class Answers(
        val shows: List<PodcastShow>,
        val episodes: List<PodcastEpisodeRef>,
    )

    fun isPage(address: String): Boolean = address.startsWith("$SITE/")

    /** [showId] is an audiobook. */
    fun isBook(showId: String): Boolean = "$SITE/livres-audio/" in showId

    /** The episode only exists as a stream: there is no file to download. */
    fun isStream(mediaId: String?): Boolean = mediaId != null && mediaId.endsWith(STREAM) && isPage(podcastAudioUrl(mediaId))

    /** Page of the site for an episode's address. */
    fun publicPage(address: String): String = address.substringBefore('?')

    fun pageUrl(
        address: String,
        page: Int,
    ): String = if (page <= 1) address else "$address?pageNumber=$page"

    fun searchUrl(query: String): String = "$SITE/rechercher?query=${PodcastCatalog.encode(query)}"

    /** Number of the audio in an episode's address, null when only its page knows it. */
    fun mediaNumber(address: String): String? =
        address.substringAfter(MEDIA, "").substringBefore('&').takeIf { number -> number.isNotEmpty() && number.all { it.isDigit() } }

    /** Asks where the audio is: a file, or a stream for the shows that have no file. */
    fun audioRequest(
        mediaNumber: String,
        stream: Boolean,
    ): String = "$VALIDATION&idMedia=$mediaNumber&tech=${if (stream) "hls" else "progressive"}"

    /** Address of the audio, null when it cannot be played here. */
    fun audioAddress(answer: String): String? {
        val root = runCatching { json.parseToJsonElement(answer) as? JsonObject }.getOrNull() ?: return null
        return root.text("url").takeIf { root.number("errorCode") == 0 && it.startsWith("https://") }
    }

    /** Number of the audio on an episode's own page. */
    fun mediaNumberOnPage(html: String): String? =
        content(html)?.child("header")?.child("playlistItemId")?.text("mediaId")?.takeIf { it.isNotBlank() }

    /** What the site's services want from a program that is not a browser's form. */
    val serviceHeaders = mapOf("apollo-require-preflight" to "true")

    /** Number of the episode in its address. Null for a book, and for a piece cut out of a radio show. */
    fun episodeNumber(address: String): String? {
        val path = publicPage(address).removePrefix("$SITE/").split('/')
        if (path.first() == "livres-audio" || "segments" in path) return null
        // The number of the show comes before.
        return path.lastOrNull { part -> part.isNotEmpty() && part.all { it.isDigit() } }.takeIf { path.size > 3 }
    }

    /** Number of the whole episode, on the page of one of its pieces. */
    fun episodeNumberOnPage(html: String): String? =
        content(html)?.child("clip")?.child("playbackInformation")?.child("globalId")?.text("id")?.takeIf { it.isNotBlank() }

    /** Asks what is said in an episode, with [serviceHeaders]. */
    fun transcriptRequest(episodeNumber: String): String =
        "$SERVICES?query=${PodcastCatalog.encode(TRANSCRIPT_QUERY)}&variables=" +
            PodcastCatalog.encode("""{"params":{"globalId":{"contentType":{"id":$EPISODE_TYPE},"id":"$episodeNumber"}}}""")

    /** Null when the answer cannot be read, empty when nothing was written down. */
    fun parseTranscript(
        answer: String,
        mediaNumber: String?,
    ): List<TranscriptCue>? {
        val root = runCatching { json.parseToJsonElement(answer) as? JsonObject }.getOrNull()
        val data = root?.child("data") ?: return null
        // A radio show in several pieces has one text for each.
        val texts = data.list("transcriptions")
        val text = if (mediaNumber == null) texts.firstOrNull() else texts.firstOrNull { it.text("mediaId") == mediaNumber }
        return text?.list("paragraphs").orEmpty().flatMap { paragraph ->
            paragraph.list("items").map { item ->
                TranscriptCue(
                    startMs = startMs(item.text("timeStamp"), item.number("seekTime") ?: 0),
                    endMs = 0L,
                    text = plain(item.text("value")),
                    speaker = paragraph.text("interlocutor"),
                )
            }
        }
    }

    /** "00:01:08.360", where the zeros after the seconds can be dots: "00:01:08..36". */
    private fun startMs(
        timeStamp: String,
        seconds: Int,
    ): Long {
        val fraction = timeStamp.substringAfterLast(':', "").drop(3).replace('.', '0')
        return seconds * 1000L + (fraction.padEnd(3, '0').take(3).toLongOrNull() ?: 0L)
    }

    /** Shows and books of a list page, in its order. Null when the page cannot be read. */
    fun parseShows(html: String): List<PodcastShow>? {
        val page = content(html) ?: return null
        return cards(page).mapNotNull(::show).distinctBy { it.id }
    }

    /** What the site's own search finds. [byNumber] gives the show of a piece of a radio show. */
    fun parseSearch(
        html: String,
        byNumber: Map<Int, PodcastShow>,
    ): Answers? {
        val page = content(html) ?: return null
        val cards = cards(page)
        return Answers(
            shows = cards.mapNotNull(::show).distinctBy { it.id },
            episodes = cards.mapNotNull { episode(it, byNumber) }.distinctBy { it.id },
        )
    }

    /** Number of a show or a book in its id. */
    fun number(showId: String): Int? =
        showId
            .substringAfter("$SITE/", "")
            .split('/')
            .firstNotNullOfOrNull { it.toIntOrNull() }

    fun parsePage(html: String): Page? {
        val page = content(html) ?: return null
        return if (page.text("typename") == "AudioBook") book(page) else program(page)
    }

    private fun program(page: JsonObject): Page? {
        val program = page.child("program") ?: return null
        val number = program.child("globalId")?.text("id")?.toIntOrNull()
        val stream = isStreamShow(program.text("canonicalUrl"), number)
        val seasons = page.list("filters").filter { it.text("url").isNotBlank() }
        val chosen = seasons.firstOrNull { it.text("selected") == "true" }

        fun season(filter: JsonObject): Int = digits.find(filter.text("name"))?.value?.toIntOrNull() ?: (seasons.indexOf(filter) + 1)
        val season = chosen?.let(::season) ?: 0
        val pagination = page.child("pagination")
        val size = pagination?.number("pageSize")?.takeIf { it > 0 } ?: 50
        return Page(
            title = plain(program.text("title")),
            author = AUTHOR,
            hosts = plain(program.text("subtitle")),
            description = plain(program.text("summary")),
            artwork = cover(program),
            episodes = page.list("episodes").flatMap { episodes(it, season, stream) },
            pageCount = ((pagination?.number("totalCount") ?: 0) + size - 1) / size,
            season = season,
            otherSeasons = seasons.filter { it !== chosen }.associate { season(it) to SITE + it.text("url") },
            isBook = false,
        )
    }

    /** An episode of a radio show can be in several pieces, without the length of each. */
    private fun episodes(
        entry: JsonObject,
        season: Int,
        stream: Boolean,
    ): List<FeedEpisode> {
        val medias = (entry["mediaIds"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.filter { it.isNotBlank() }
        val title = plain(entry.text("title"))
        val (titleSeason, number) = PodcastSeasons.inTitle(title)
        return medias.mapIndexed { index, media ->
            FeedEpisode(
                audioUrl = audioUrl(entry.text("url"), media, stream),
                title = if (medias.size > 1) "$title (${index + 1}/${medias.size})" else title,
                description = plain(entry.text("summary")),
                publishedAt = PodcastDates.parse(entry.text("broadcastedFirstTimeAt")),
                durationSec = if (medias.size > 1) 0 else seconds(entry),
                artwork = "",
                season = if (season > 0) season else titleSeason,
                number = number,
            )
        }
    }

    private fun book(page: JsonObject): Page? {
        val header = page.child("header") ?: return null
        val content = page.child("content")
        val title = plain(header.text("title"))
        return Page(
            title = title,
            author = plain(header.text("subtitle")),
            hosts = plain(page.child("description")?.text("title").orEmpty()),
            description = plain(header.text("summary").ifBlank { content?.child("about")?.text("summary").orEmpty() }),
            artwork = cover(header),
            episodes =
                content?.child("contentDetail")?.list("items").orEmpty().mapIndexedNotNull { index, part ->
                    val media = part.child("playlistItemId")?.text("mediaId").orEmpty().ifBlank { return@mapIndexedNotNull null }
                    FeedEpisode(
                        audioUrl = audioUrl(page.text("canonicalUrl"), media, stream = false),
                        title = plain(part.text("title")).ifBlank { title },
                        description = plain(part.text("summary")),
                        publishedAt = 0L,
                        durationSec = seconds(part),
                        artwork = "",
                        number = index + 1,
                    )
                },
            pageCount = 1,
            season = 0,
            otherSeasons = emptyMap(),
            isBook = true,
        )
    }

    /** The show made of its [pages], the seasons in any order. Null without an episode. */
    fun feed(pages: List<Page>): PodcastFeed? {
        val first = pages.firstOrNull() ?: return null
        val listed = pages.sortedBy { it.season }.flatMap { it.episodes }.distinctBy { it.audioUrl }
        if (listed.isEmpty()) return null
        // The site lists a story from its beginning, and what follows the news from the end.
        val own = first.episodes
        val serial = first.isBook || (own.size > 1 && own.first().publishedAt <= own.last().publishedAt)
        return PodcastFeed(
            title = first.title,
            author = first.author,
            description = listOf(credit(first), first.description).filter { it.isNotBlank() }.joinToString("\n"),
            artwork = first.artwork,
            episodes = if (serial) listed.asReversed() else PodcastSeasons.ordered(listed),
            serial = serial,
        )
    }

    private fun credit(page: Page): String =
        when {
            page.hosts.isBlank() -> ""
            page.isBook -> "Lu par ${page.hosts}"
            else -> page.hosts
        }

    /**
     * The shows of the feeds and of OHdio in one list. A show found on both sides stays once: OHdio
     * has every episode of Radio-Canada's, where their feeds only keep the last ones, and the maker's
     * own feed is better for the others. Those with a place in a chart stay in front.
     */
    fun merged(
        feeds: List<PodcastShow>,
        ohdio: List<PodcastShow>,
    ): List<PodcastShow> {
        if (ohdio.isEmpty()) return feeds
        val byTitle = ohdio.asReversed().associateBy { PodcastSearch.fold(it.title) }
        val taken = HashSet<String>()
        val kept =
            feeds
                .map { show ->
                    val twin = byTitle[PodcastSearch.fold(show.title)] ?: return@map show
                    taken += twin.id
                    if (!isRadioCanada(show.author)) return@map show
                    twin.copy(
                        artwork = show.artwork.ifBlank { twin.artwork },
                        themes = (show.themes + twin.themes).distinct(),
                        updatedAt = maxOf(show.updatedAt, twin.updatedAt),
                        charted = show.charted,
                    )
                }.distinctBy { it.id }
        val (charted, others) = kept.partition { it.charted }
        val added = ohdio.filterNot { it.id in taken }.sortedByDescending { it.updatedAt }.iterator()
        return buildList {
            addAll(charted)
            others.forEachIndexed { index, show ->
                add(show)
                if (index % 2 == 1 && added.hasNext()) add(added.next())
            }
            added.forEach(::add)
        }.distinctBy { it.id }
    }

    private fun isRadioCanada(author: String): Boolean = author.lowercase().let { "radio-canada" in it || "ohdio" in it }

    private fun show(card: JsonObject): PodcastShow? {
        val kind = card.text("typename")
        val url = card.text("url")
        val title = plain(card.text("title"))
        if (url.isBlank() || title.isBlank()) return null
        val subtitle = plain(card.text("subtitle"))
        return when (kind) {
            "CardLivreAudio" ->
                PodcastShow(
                    id = PODCAST_FEED_PREFIX + SITE + url,
                    title = title,
                    author = subtitle,
                    artwork = cover(card),
                    updatedAt = PodcastDates.parse(card.text("displayDate")),
                    genre = plain(card.text("kicker")).substringAfter('•', "").trim().ifBlank { "Livre audio" },
                    durationSec = seconds(card),
                )

            "CardBalado", "CardGrandesSeries", "CardEmission" -> {
                val id = PODCAST_FEED_PREFIX + SITE + url
                PodcastShow(
                    id = id,
                    title = title,
                    author = if (card.number("primaryClassificationTagId") == PARTNER_TAG) PARTNER else AUTHOR,
                    artwork = cover(card),
                    themes = number(id)?.let { OhdioTable.themes[it] }.orEmpty(),
                    // Only the date of a podcast says when it was put online.
                    updatedAt = if (kind == "CardBalado") PodcastDates.parse(card.text("displayDate")) else 0L,
                    hosts = subtitle,
                )
            }

            else -> null
        }
    }

    private fun episode(
        card: JsonObject,
        byNumber: Map<Int, PodcastShow>,
    ): PodcastEpisodeRef? {
        val kind = card.text("typename")
        val url = card.text("url")
        val media = card.text("mediaId")
        // The page of an episode of a radio show has no audio of its own.
        val readable = media.isNotBlank() || kind == "CardEpisodeBalado" || kind == "CardEpisodeGrandesSeries"
        if (url.isBlank() || !readable || (kind != "CardSegment" && !kind.startsWith("CardEpisode"))) return null
        val program = card.child("parents")?.child("program")
        val number = program?.text("id")?.substringAfter('-')?.toIntOrNull()
        val known = number?.let { byNumber[it] }
        val address = url.split('/').filter { it.isNotEmpty() }
        val showUrl =
            when (address.firstOrNull()) {
                "balados" -> address.take(3)
                "premiere" -> address.take(4).takeIf { "grandes-series" in it }
                else -> null
            }?.joinToString("/", prefix = "/")
        return PodcastEpisodeRef(
            id = PODCAST_MEDIA_ID_PREFIX + audioUrl(url, media, isStreamShow(url, number)),
            title = plain(card.text("title")).ifBlank { return null },
            showId = known?.id ?: showUrl?.let { PODCAST_FEED_PREFIX + SITE + it }.orEmpty(),
            showTitle = plain(program?.text("title").orEmpty()).ifBlank { AUTHOR },
            artwork = cover(card),
            publishedAt = PodcastDates.parse(card.text("displayDate")),
            durationSec = seconds(card),
        )
    }

    private fun isStreamShow(
        url: String,
        number: Int?,
    ): Boolean = url.startsWith("/musique/") || (number != null && number in OhdioTable.streams)

    private fun audioUrl(
        url: String,
        media: String,
        stream: Boolean,
    ): String = SITE + url + MEDIA + media + if (stream) STREAM else ""

    private fun cards(page: JsonObject): List<JsonObject> = page.child("superLineup")?.list("lineups").orEmpty().flatMap { it.list("items") }

    private fun cover(entry: JsonObject): String =
        entry.child("picture")?.text("pattern").orEmpty().replace("{width}", COVER_WIDTH).replace("{ratio}", "1x1")

    private fun seconds(entry: JsonObject): Int = entry.child("duration")?.number("durationInSeconds") ?: 0

    /** The content of the page's only entry in its state. */
    private fun content(html: String): JsonObject? {
        val at = html.indexOf(STATE)
        val open = if (at < 0) -1 else html.indexOf('{', at)
        val close = if (open < 0) -1 else objectEnd(html, open)
        if (close < 0) return null
        val state = runCatching { json.parseToJsonElement(html.substring(open, close + 1)) as? JsonObject }.getOrNull()
        val pages = state?.child("pages")?.child("pages") ?: return null
        return (pages.values.firstOrNull() as? JsonObject)?.child("data")
    }

    /** Where the object opened at [open] closes. */
    private fun objectEnd(
        text: String,
        open: Int,
    ): Int {
        var depth = 0
        var quoted = false
        var at = open
        while (at < text.length) {
            when (text[at]) {
                '\\' -> if (quoted) at++
                '"' -> quoted = !quoted
                '{' -> if (!quoted) depth++
                '}' ->
                    if (!quoted) {
                        depth--
                        if (depth == 0) return at
                    }
            }
            at++
        }
        return -1
    }

    private fun plain(html: String): String =
        PodcastFeedParser
            .decodeEntities(html.replace(breaks, "\n").replace(tags, ""))
            .replace(spaces, " ")
            .replace(lines, "\n")
            .trim()

    private fun JsonObject.child(key: String): JsonObject? = get(key) as? JsonObject

    private fun JsonObject.list(key: String): List<JsonObject> = (get(key) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

    private fun JsonObject.text(key: String): String = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty().trim()

    private fun JsonObject.number(key: String): Int? = (get(key) as? JsonPrimitive)?.intOrNull
}
