/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * What the Podcasts tab shows: charts, search, feeds, new episodes of the
 * followed shows, and the lists it remembers. The Android and iOS copies of
 * this file only differ by their package name; each app brings its network
 * and its cache through [PodcastPlatform].
 */

package moe.rukamori.archivetune.shared.podcast

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** An episode as the lists remember it, enough to play it again without its feed. */
@Serializable
data class PodcastEpisodeRef(
    val id: String,
    val title: String,
    val showId: String,
    val showTitle: String,
    val artwork: String = "",
    /** Seconds since 1970. */
    val publishedAt: Long = 0L,
    val durationSec: Int = 0,
)

/** The lists kept in the settings, as JSON. */
object PodcastLists {
    private const val MAX_RECENTS = 60
    private const val MAX_SEARCHES = 8
    private val json = Json { ignoreUnknownKeys = true }
    private val shows = ListSerializer(PodcastShow.serializer())
    private val episodes = ListSerializer(PodcastEpisodeRef.serializer())
    private val texts = ListSerializer(String.serializer())
    private val times = MapSerializer(String.serializer(), Long.serializer())

    fun decodeShows(raw: String): List<PodcastShow> =
        if (raw.isBlank()) emptyList() else runCatching { json.decodeFromString(shows, raw) }.getOrDefault(emptyList())

    fun encodeShows(value: List<PodcastShow>): String = json.encodeToString(shows, value)

    /** Follows [show], first in the list, or stops following it. */
    fun toggle(
        raw: String,
        show: PodcastShow,
    ): String {
        val current = decodeShows(raw)
        val others = current.filterNot { it.id == show.id }
        return encodeShows(if (others.size < current.size) others else listOf(show) + others)
    }

    fun decodeEpisodes(raw: String): List<PodcastEpisodeRef> =
        if (raw.isBlank()) emptyList() else runCatching { json.decodeFromString(episodes, raw) }.getOrDefault(emptyList())

    fun encodeEpisodes(value: List<PodcastEpisodeRef>): String = json.encodeToString(episodes, value)

    fun addRecent(
        current: List<PodcastEpisodeRef>,
        episode: PodcastEpisodeRef,
    ): List<PodcastEpisodeRef> = (listOf(episode) + current.filterNot { it.id == episode.id }).take(MAX_RECENTS)

    fun decodeTimes(raw: String): Map<String, Long> =
        if (raw.isBlank()) emptyMap() else runCatching { json.decodeFromString(times, raw) }.getOrDefault(emptyMap())

    fun encodeTimes(value: Map<String, Long>): String = json.encodeToString(times, value)

    fun decodeSearches(raw: String): List<String> =
        if (raw.isBlank()) emptyList() else runCatching { json.decodeFromString(texts, raw) }.getOrDefault(emptyList())

    /** The searches that led somewhere, last one first. */
    fun addSearch(
        raw: String,
        search: String,
    ): String {
        val text = search.trim()
        val current = decodeSearches(raw)
        if (text.isEmpty()) return raw
        return json.encodeToString(texts, (listOf(text) + current.filterNot { it.equals(text, ignoreCase = true) }).take(MAX_SEARCHES))
    }
}

interface PodcastPlatform {
    class Response(
        val bytes: ByteArray,
        val contentType: String,
    )

    /** At most [maxBytes] of the page, null when it cannot be read. */
    suspend fun fetch(
        url: String,
        maxBytes: Int,
        headers: Map<String, String> = emptyMap(),
    ): Response?

    suspend fun readCache(name: String): String?

    suspend fun writeCache(
        name: String,
        text: String,
    )

    /** Milliseconds since 1970. */
    fun now(): Long
}

class PodcastDirectory(
    private val platform: PodcastPlatform,
) {
    @Serializable
    private data class StoredList(
        val savedAt: Long,
        val shows: List<PodcastShow>,
    )

    @Serializable
    private data class Latest(
        val savedAt: Long,
        val episodes: List<PodcastEpisodeRef>,
    )

    private class Audio(
        val readAt: Long,
        val address: String,
    )

    private class ReadFeed(
        val readAt: Long,
        val feed: PodcastFeed,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val latestSerializer = MapSerializer(String.serializer(), Latest.serializer())
    private val mapLock = Mutex()
    private val lists = HashMap<String, StoredList>()
    private val listLocks = HashMap<String, Mutex>()
    private var recalled = false
    private val audioLock = Mutex()
    private val audios = LinkedHashMap<String, Audio>()
    private val transcriptLock = Mutex()
    private val transcripts = LinkedHashMap<String, PodcastTranscript>()
    private val feedLock = Mutex()
    private val feeds = LinkedHashMap<String, ReadFeed>()
    private val latestLock = Mutex()
    private var latest: Map<String, Latest>? = null
    private val answersLock = Mutex()
    private val showAnswers = LinkedHashMap<String, List<PodcastShow>>()
    private val episodeAnswers = LinkedHashMap<String, List<PodcastEpisodeRef>>()
    private var lastOhdio: Pair<String, Ohdio.Answers>? = null
    private val _known = MutableStateFlow<Map<SearchPlace, List<PodcastShow>>>(emptyMap())

    /** The shows and books of the lists read so far, by place: the search finds them without the network. */
    val known: StateFlow<Map<SearchPlace, List<PodcastShow>>> = _known.asStateFlow()

    /** Shows by popularity. For Québec, those of its publishers. Null when nothing could be read. */
    suspend fun chart(
        area: PodcastArea,
        theme: PodcastTheme?,
    ): List<PodcastShow>? =
        if (area == PodcastArea.QUEBEC) {
            // One of the two is enough for a page.
            val (feeds, ohdio) =
                coroutineScope {
                    val feeds = async { remembered(QUEBEC_LIST) { quebecShows() } }
                    val ohdio = async { remembered(OHDIO_LIST) { ohdioShows() } }
                    feeds.await() to ohdio.await()
                }
            val all = if (feeds == null && ohdio == null) null else withContext(Dispatchers.Default) { Ohdio.merged(feeds.orEmpty(), ohdio.orEmpty()) }
            if (theme == null) all else all?.filter { theme.name in it.themes }
        } else {
            remembered(chartName(area, theme)) {
                val ids = PodcastCatalog.parseChart(text(PodcastCatalog.chartUrl(area.storeCountry, theme)) ?: return@remembered null)
                if (ids.isNullOrEmpty()) return@remembered null
                val found = PodcastCatalog.parseShows(text(PodcastCatalog.lookupUrl(ids, area.storeCountry)) ?: return@remembered null)
                val byId = found.orEmpty().associateBy { it.collectionId }
                ids.mapNotNull { byId[it]?.show?.copy(charted = true) }.distinctBy { it.id }
            }
        }

    /** Free audiobooks, the most popular ones first. Null when they could not be read. */
    suspend fun books(): List<PodcastShow>? =
        remembered(BOOKS_LIST) {
            val pages = ohdioLists(Ohdio.bookPages)
            // The second page has them all.
            val all = pages.last() ?: return@remembered null
            (pages.first().orEmpty() + all.sortedByDescending { it.updatedAt }).filter { it.isBook }.distinctBy { it.id }
        }

    private suspend fun ohdioShows(): List<PodcastShow>? {
        val pages = ohdioLists(Ohdio.showPages)
        return if (pages.any { it == null }) null else pages.filterNotNull().flatten().distinctBy { it.id }
    }

    private suspend fun ohdioLists(addresses: List<String>): List<List<PodcastShow>?> =
        coroutineScope {
            addresses.map { address -> async { text(address)?.let { page -> withContext(Dispatchers.Default) { Ohdio.parseShows(page) } } } }.awaitAll()
        }

    private suspend fun quebecShows(): List<PodcastShow>? {
        val gate = Semaphore(PARALLEL_READS)
        val found =
            coroutineScope {
                PodcastCatalog.quebecPublishers
                    .map { publisher ->
                        async {
                            gate.withPermit {
                                publisher.terms
                                    .mapNotNull { term ->
                                        text(PodcastCatalog.searchUrl(term, "CA", byPublisher = true, limit = 200))?.let(PodcastCatalog::parseShows)
                                    }.takeIf { it.isNotEmpty() }
                                    ?.flatten()
                                    ?.distinctBy { it.show.id }
                                    ?.filter { publisher.owns(it.show.author) }
                            }
                        }
                    }.awaitAll()
            }
        // A list with holes would be kept for hours: better to try again.
        if (found.count { it == null } > found.size / 2) return null
        // The shows still going first: a publisher's list keeps those that ended years ago.
        val since = platform.now() / 1000L - ACTIVE_SECONDS
        val (active, ended) = found.filterNotNull().map { shows -> shows.partition { it.show.updatedAt >= since } }.unzip()
        val all = (PodcastCatalog.interleave(active) + PodcastCatalog.interleave(ended)).distinctBy { it.show.id }
        // Québec has no chart, but its shows have places in Canada's: a chart that does not answer only loses places.
        val charts =
            coroutineScope {
                (listOf(null) + PodcastTheme.entries)
                    .map { theme ->
                        async { gate.withPermit { text(PodcastCatalog.chartUrl("CA", theme))?.let(PodcastCatalog::parseChart).orEmpty() } }
                    }.awaitAll()
            }
        return PodcastCatalog.byPopularity(all, charts).map { it.show }
    }

    /** The main lists kept from an earlier visit, for the search. Asks nothing to the network. */
    suspend fun recallLists() {
        mapLock.withLock {
            if (recalled) return
            recalled = true
            (listOf(QUEBEC_LIST, OHDIO_LIST, BOOKS_LIST) + PodcastArea.entries.map { chartName(it, null) }).forEach { stored(it) }
        }
    }

    /** Shows of the catalogs for [term], in their order. Null when none answers. */
    suspend fun search(
        term: String,
        place: SearchPlace,
    ): List<PodcastShow>? =
        answer(showAnswers, "${place.name} $term") {
            // Few of the world's answers are from Québec: more are read to find them.
            val limit = if (place == SearchPlace.QUEBEC) 200 else 50
            coroutineScope {
                val ohdio = async { if (place.hasOhdio) ohdioAnswers(term)?.shows else null }
                val catalogs =
                    place.countries
                        .map { country ->
                            async { text(PodcastCatalog.searchUrl(term, country, limit = limit))?.let(PodcastCatalog::parseShows)?.map { it.show } }
                        }.awaitAll()
                        .map { shows -> shows?.filter { inPlace(it.id, it.author, place) } }
                val answers = (listOf(ohdio.await()) + catalogs).filterNotNull()
                if (answers.isEmpty()) null else inTurn(answers).distinctBy { it.id }
            }
        }

    suspend fun searchEpisodes(
        term: String,
        place: SearchPlace,
    ): List<PodcastEpisodeRef>? =
        answer(episodeAnswers, "${place.name} $term") {
            // The countries give nearly the same episodes: one is enough.
            val limit = if (place == SearchPlace.QUEBEC) 200 else 50
            val catalog =
                text(PodcastCatalog.episodeSearchUrl(term, place.countries.first(), limit))
                    ?.let(PodcastCatalog::parseEpisodes)
                    ?.filter { inPlace(it.showId, "", place) }
            val more = if (place.hasOhdio) ohdioAnswers(term)?.episodes else null
            if (catalog == null && more == null) null else (more.orEmpty() + catalog.orEmpty()).distinctBy { it.id }
        }

    /** Nothing in the catalog says where a show is from: Québec's are those of its publishers. */
    private fun inPlace(
        showId: String,
        author: String,
        place: SearchPlace,
    ): Boolean =
        place != SearchPlace.QUEBEC ||
            PodcastCatalog.quebecPublishers.any { it.owns(author) } ||
            _known.value[SearchPlace.QUEBEC].orEmpty().any { it.id == showId }

    /** The first of each list, then the second of each. */
    private fun <T> inTurn(lists: List<List<T>>): List<T> =
        (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { rank -> lists.mapNotNull { it.getOrNull(rank) } }

    /** OHdio answers for shows and episodes at once: the second question finds the first one's answer. */
    private suspend fun ohdioAnswers(term: String): Ohdio.Answers? {
        if (term.length < MIN_OHDIO_SEARCH) return null
        lastOhdio?.takeIf { it.first == term }?.let { return it.second }
        val page = text(Ohdio.searchUrl(term)) ?: return null
        return withContext(Dispatchers.Default) {
            Ohdio.parseSearch(page, _known.value[SearchPlace.QUEBEC].orEmpty().mapNotNull { show -> Ohdio.number(show.id)?.let { it to show } }.toMap())
        }?.also { lastOhdio = term to it }
    }

    /**
     * Address that plays [mediaId], null when it cannot be played here. An episode of OHdio is
     * known by its page: the site says where the audio is, and changes it.
     */
    suspend fun audioAddress(mediaId: String): String? {
        val address = podcastAudioUrl(mediaId)
        if (!Ohdio.isPage(address)) return address
        val stream = Ohdio.isStream(mediaId)
        // The address of a stream is only good for a moment.
        val life = if (stream) STREAM_LIFE_MS else AUDIO_LIFE_MS
        audioLock.withLock { audios[mediaId] }?.takeIf { platform.now() - it.readAt < life }?.let { return it.address }
        val number = Ohdio.mediaNumber(address) ?: text(Ohdio.publicPage(address))?.let(Ohdio::mediaNumberOnPage) ?: return null
        val found = text(Ohdio.audioRequest(number, stream))?.let(Ohdio::audioAddress) ?: return null
        audioLock.withLock {
            audios[mediaId] = Audio(platform.now(), found)
            while (audios.size > MAX_AUDIOS) audios.remove(audios.keys.first())
        }
        return found
    }

    /**
     * What is said in [mediaId], null when nobody wrote it down or it cannot be read. A feed is
     * the only place that says where its transcripts are, so [showId] is needed for its episodes.
     */
    suspend fun transcript(
        mediaId: String,
        showId: String,
    ): PodcastTranscript? {
        transcriptLock.withLock { transcripts[mediaId] }?.let { return it }
        val address = podcastAudioUrl(mediaId)
        val found = (if (Ohdio.isPage(address)) ohdioTranscript(address) else feedTranscript(address, showId)) ?: return null
        transcriptLock.withLock {
            transcripts[mediaId] = found
            while (transcripts.size > MAX_TRANSCRIPTS) transcripts.remove(transcripts.keys.first())
        }
        return found
    }

    private suspend fun ohdioTranscript(address: String): PodcastTranscript? {
        if (Ohdio.isBook(PODCAST_FEED_PREFIX + address)) return null
        val number = Ohdio.episodeNumber(address) ?: text(Ohdio.publicPage(address))?.let(Ohdio::episodeNumberOnPage) ?: return null
        val answer = platform.fetch(Ohdio.transcriptRequest(number), CATALOG_BYTES, Ohdio.serviceHeaders) ?: return null
        return withContext(Dispatchers.Default) {
            Ohdio.parseTranscript(answer.bytes.decodeToString(), Ohdio.mediaNumber(address))?.let { TranscriptParser.of(it, "OHdio") }
        }
    }

    private suspend fun feedTranscript(
        audioUrl: String,
        showId: String,
    ): PodcastTranscript? {
        if (!showId.isPodcastFeedId() || Ohdio.isPage(podcastFeedUrl(showId))) return null
        val feed = feedWith(audioUrl, showId) ?: return null
        val address = feed.episodeAt(audioUrl)?.transcript?.takeIf { it.isNotBlank() } ?: return null
        val page = platform.fetch(address, CATALOG_BYTES) ?: return null
        return withContext(Dispatchers.Default) { TranscriptParser.parse(decodePage(page.bytes, page.contentType), feed.title) }
    }

    /** The feed that has the episode: read already, or its start when that is enough. */
    private suspend fun feedWith(
        audioUrl: String,
        showId: String,
    ): PodcastFeed? {
        feedLock.withLock { feeds[showId] }?.feed?.takeIf { it.episodeAt(audioUrl) != null }?.let { return it }
        val start = platform.fetch(podcastFeedUrl(showId), RECENT_FEED_BYTES) ?: return null
        parsed(start)?.takeIf { it.episodeAt(audioUrl) != null }?.let { return it }
        return if (start.bytes.size < RECENT_FEED_BYTES) null else feed(showId)
    }

    /** The search gives some addresses with other parameters than the feed. */
    private fun PodcastFeed.episodeAt(audioUrl: String): FeedEpisode? =
        episodes.firstOrNull { it.audioUrl == audioUrl }
            ?: episodes.filter { it.audioUrl.substringBefore('?') == audioUrl.substringBefore('?') }.singleOrNull()

    /** The last answers are kept: a letter taken back asks nothing again. */
    private suspend fun <T> answer(
        answers: LinkedHashMap<String, List<T>>,
        key: String,
        load: suspend () -> List<T>?,
    ): List<T>? {
        answersLock.withLock { answers[key] }?.let { return it }
        val fresh = load() ?: return null
        answersLock.withLock {
            answers[key] = fresh
            while (answers.size > MAX_ANSWERS) answers.remove(answers.keys.first())
        }
        return fresh
    }

    /** The show with all its episodes. */
    suspend fun feed(showId: String): PodcastFeed? =
        feedLock.withLock {
            val now = platform.now()
            feeds[showId]?.takeIf { now - it.readAt < FEED_LIFE_MS }?.let { return@withLock it.feed }
            val feed = readFeed(showId, FULL_FEED_BYTES) ?: return@withLock feeds[showId]?.feed
            feeds.remove(showId)
            feeds[showId] = ReadFeed(now, feed)
            while (feeds.size > MAX_FEEDS) feeds.remove(feeds.keys.first())
            feed
        }

    /**
     * Episodes of the last weeks of the followed shows, newest first. [onUpdate] gets what is
     * already known at once, then the list again as the feeds answer.
     */
    suspend fun newEpisodes(
        shows: List<PodcastShow>,
        force: Boolean,
        onUpdate: (List<PodcastEpisodeRef>) -> Unit,
    ) = latestLock.withLock {
        val followed = shows.filter { it.id.isPodcastFeedId() }
        val ids = followed.mapTo(HashSet()) { it.id }
        var known =
            latest
                ?: platform.readCache(LATEST_CACHE)?.let { runCatching { json.decodeFromString(latestSerializer, it) }.getOrNull() }.orEmpty()
        known = known.filterKeys { it in ids }
        latest = known
        onUpdate(merged(known))

        val now = platform.now()
        val stale = followed.filter { force || now - (known[it.id]?.savedAt ?: 0L) > LATEST_LIFE_MS }
        if (stale.isEmpty()) return@withLock
        stale.chunked(PARALLEL_READS).forEach { group ->
            val answers = coroutineScope { group.map { show -> async { show to recentEpisodes(show, now) } }.awaitAll() }
            known = known + answers.mapNotNull { (show, episodes) -> episodes?.let { show.id to Latest(now, it) } }
            latest = known
            onUpdate(merged(known))
        }
        platform.writeCache(LATEST_CACHE, json.encodeToString(latestSerializer, known))
    }

    private fun merged(known: Map<String, Latest>): List<PodcastEpisodeRef> {
        val oldest = platform.now() / 1000L - NEW_EPISODE_SECONDS
        return known.values
            .flatMap { it.episodes }
            .filter { it.publishedAt >= oldest }
            .distinctBy { it.id }
            .sortedByDescending { it.publishedAt }
    }

    private suspend fun recentEpisodes(
        show: PodcastShow,
        nowMs: Long,
    ): List<PodcastEpisodeRef>? {
        val oldest = nowMs / 1000L - NEW_EPISODE_SECONDS
        if (Ohdio.isPage(podcastFeedUrl(show.id))) {
            // A book does not change.
            if (show.isBook) return emptyList()
            val feed = text(podcastFeedUrl(show.id))?.let { page -> withContext(Dispatchers.Default) { Ohdio.parsePage(page)?.let { Ohdio.feed(listOf(it)) } } }
            return feed?.episodes?.filter { it.publishedAt >= oldest }?.take(MAX_NEW_PER_SHOW)?.map { it.toRef(show.id, feed, show) }
        }
        // The newest episodes come first, so the start of the feed is enough, except in the rare
        // feeds written the other way round.
        val start = platform.fetch(podcastFeedUrl(show.id), RECENT_FEED_BYTES) ?: return null
        var feed = parsed(start) ?: return null
        if (start.bytes.size >= RECENT_FEED_BYTES && feed.episodes.none { it.publishedAt >= oldest }) {
            feed = readFeed(show.id, FULL_FEED_BYTES) ?: feed
        }
        return feed.episodes.filter { it.publishedAt >= oldest }.take(MAX_NEW_PER_SHOW).map { it.toRef(show.id, feed, show) }
    }

    private suspend fun readFeed(
        showId: String,
        maxBytes: Int,
    ): PodcastFeed? {
        val address = podcastFeedUrl(showId)
        return if (Ohdio.isPage(address)) ohdioFeed(address) else platform.fetch(address, maxBytes)?.let { parsed(it) }
    }

    /** Every season and every page of the show, up to a limit: some have ten thousand episodes. */
    private suspend fun ohdioFeed(address: String): PodcastFeed? {
        suspend fun page(url: String) = text(url)?.let { withContext(Dispatchers.Default) { Ohdio.parsePage(it) } }
        val first = page(address) ?: return null
        val gate = Semaphore(PARALLEL_READS)
        return coroutineScope {
            val seasons = first.otherSeasons.map { (_, url) -> url to async { gate.withPermit { page(url) } } }.map { (url, page) -> url to page.await() }
            val more =
                (listOf(address to first) + seasons)
                    .flatMap { (url, page) -> (2..(page?.pageCount ?: 0)).map { Ohdio.pageUrl(url, it) } }
                    .take(MAX_OHDIO_PAGES)
                    .map { url -> async { gate.withPermit { page(url) } } }
                    .awaitAll()
            // The next pages of a season are after its first one: they are put together by season, in this order.
            Ohdio.feed((listOf(first) + seasons.map { it.second } + more).filterNotNull())
        }
    }

    /** Away from the screen's thread: a feed can weigh several megabytes. */
    private suspend fun parsed(page: PodcastPlatform.Response): PodcastFeed? =
        withContext(Dispatchers.Default) { PodcastFeedParser.parse(decodePage(page.bytes, page.contentType)) }

    private suspend fun text(url: String): String? = platform.fetch(url, CATALOG_BYTES)?.bytes?.decodeToString()

    /** A list kept half a day. An older one still serves when the catalog does not answer. */
    private suspend fun remembered(
        name: String,
        load: suspend () -> List<PodcastShow>?,
    ): List<PodcastShow>? =
        mapLock.withLock { listLocks.getOrPut(name) { Mutex() } }.withLock {
            val stored = mapLock.withLock { stored(name) }
            val now = platform.now()
            if (stored != null && now - stored.savedAt < LIST_LIFE_MS) return@withLock stored.shows
            val fresh = load()?.takeIf { it.isNotEmpty() } ?: return@withLock stored?.shows
            val list = StoredList(now, fresh)
            mapLock.withLock { keep(name, list) }
            platform.writeCache("podcasts_$name.json", json.encodeToString(StoredList.serializer(), list))
            fresh
        }

    private suspend fun stored(name: String): StoredList? =
        lists[name]
            ?: platform.readCache("podcasts_$name.json")
                ?.let { runCatching { json.decodeFromString(StoredList.serializer(), it) }.getOrNull() }
                ?.also { keep(name, it) }

    private suspend fun keep(
        name: String,
        list: StoredList,
    ) {
        lists[name] = list
        // Off the screen's thread: a thousand shows are compared.
        _known.value =
            withContext(Dispatchers.Default) {
                fun charts(area: PodcastArea) = lists.filterKeys { it.startsWith("top_${area.name}_") }.values.flatMap { it.shows }
                val quebec =
                    Ohdio.merged(lists[QUEBEC_LIST]?.shows.orEmpty(), lists[OHDIO_LIST]?.shows.orEmpty()) + lists[BOOKS_LIST]?.shows.orEmpty()
                val places =
                    mapOf(
                        SearchPlace.QUEBEC to quebec,
                        SearchPlace.CANADA to quebec + charts(PodcastArea.CANADA),
                        SearchPlace.FRANCE to charts(PodcastArea.FRANCE),
                        SearchPlace.USA to charts(PodcastArea.USA),
                    )
                (places + (SearchPlace.ALL to places.values.flatten())).mapValues { (_, shows) -> shows.distinctBy { it.id } }
            }
    }

    private fun chartName(
        area: PodcastArea,
        theme: PodcastTheme?,
    ): String = "top_${area.name}_${theme?.name ?: "ALL"}"

    private companion object {
        const val QUEBEC_LIST = "top_quebec"
        const val OHDIO_LIST = "ohdio_shows"
        const val BOOKS_LIST = "ohdio_books"

        /** The site wants three letters. */
        const val MIN_OHDIO_SEARCH = 3
        const val MAX_OHDIO_PAGES = 12
        const val MAX_AUDIOS = 40
        const val MAX_TRANSCRIPTS = 6
        const val AUDIO_LIFE_MS = 30 * 60_000L
        const val STREAM_LIFE_MS = 45_000L
        const val MAX_ANSWERS = 40
        const val PARALLEL_READS = 4
        const val CATALOG_BYTES = 6_000_000
        const val FULL_FEED_BYTES = 15_000_000
        const val RECENT_FEED_BYTES = 400_000
        const val MAX_FEEDS = 6
        const val MAX_NEW_PER_SHOW = 20
        const val LIST_LIFE_MS = 12 * 3_600_000L
        const val FEED_LIFE_MS = 10 * 60_000L
        const val LATEST_LIFE_MS = 30 * 60_000L
        const val NEW_EPISODE_SECONDS = 30 * 86_400L
        const val ACTIVE_SECONDS = 45 * 86_400L
        const val LATEST_CACHE = "podcasts_latest.json"
    }
}

/** The catalog serves its covers in any size: a list has no use for the big one. */
fun podcastCover(
    url: String,
    pixels: Int,
): String =
    when {
        "mzstatic.com" in url -> url.replace("600x600", "${pixels}x$pixels")
        // Its site only asks for a few widths.
        "images.radio-canada.ca" in url && pixels <= 300 -> url.replace("w_600", "w_300")
        else -> url
    }

fun FeedEpisode.toRef(
    showId: String,
    feed: PodcastFeed,
    show: PodcastShow? = null,
) = PodcastEpisodeRef(
    id = mediaId,
    title = title,
    showId = showId,
    showTitle = feed.title.ifBlank { show?.title.orEmpty() },
    artwork = artwork.ifBlank { show?.artwork.orEmpty().ifBlank { feed.artwork } },
    publishedAt = publishedAt,
    durationSec = durationSec,
)

private val declaredEncoding = Regex("encoding\\s*=\\s*[\"']([A-Za-z0-9_-]+)[\"']")
private const val WINDOWS_1252 = "€\u0081‚ƒ„…†‡ˆ‰Š‹Œ\u008DŽ\u008F\u0090‘’“”•–—˜™š›œ\u009DžŸ"

/** Text of a feed: UTF-8, unless it says it uses the old Western encodings. */
fun decodePage(
    bytes: ByteArray,
    contentType: String,
): String {
    val start = bytes.copyOfRange(0, minOf(bytes.size, 200)).decodeToString()
    val charset =
        declaredEncoding.find(start)?.groupValues?.get(1)
            ?: contentType.substringAfter("charset=", "").substringBefore(';').trim(' ', '"')
    if (charset.lowercase() !in setOf("iso-8859-1", "iso-8859-15", "windows-1252", "latin1")) return bytes.decodeToString()
    return buildString(bytes.size) {
        bytes.forEach { byte ->
            val code = byte.toInt() and 0xFF
            append(if (code in 0x80..0x9F) WINDOWS_1252[code - 0x80] else code.toChar())
        }
    }
}

enum class EpisodeAge { TODAY, WEEK, OLDER }

/** Texts of the episode rows. [utcOffsetSec] is the device's, for the days to change at its midnight. */
object PodcastTexts {
    private val monthsFr = listOf("janv.", "févr.", "mars", "avr.", "mai", "juin", "juill.", "août", "sept.", "oct.", "nov.", "déc.")
    private val monthsEn = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    fun age(
        publishedAt: Long,
        nowSec: Long,
        utcOffsetSec: Int,
    ): EpisodeAge {
        val days = day(nowSec, utcOffsetSec) - day(publishedAt, utcOffsetSec)
        return when {
            days <= 0 -> EpisodeAge.TODAY
            days < 7 -> EpisodeAge.WEEK
            else -> EpisodeAge.OLDER
        }
    }

    fun date(
        publishedAt: Long,
        nowSec: Long,
        utcOffsetSec: Int,
        french: Boolean,
    ): String {
        if (publishedAt <= 0L) return ""
        val published = day(publishedAt, utcOffsetSec)
        val today = day(nowSec, utcOffsetSec)
        val days = today - published
        if (days <= 0) return if (french) "Aujourd’hui" else "Today"
        if (days == 1L) return if (french) "Hier" else "Yesterday"
        if (days < 7) return if (french) "Il y a $days jours" else "$days days ago"
        val (year, month, dayOfMonth) = civil(published)
        val text = if (french) "$dayOfMonth ${monthsFr[month - 1]}" else "${monthsEn[month - 1]} $dayOfMonth"
        return if (year == civil(today).first) text else if (french) "$text $year" else "$text, $year"
    }

    /** "47 min", "1 h 05". */
    fun duration(seconds: Int): String {
        if (seconds <= 0) return ""
        val minutes = (seconds + 30) / 60
        if (minutes < 60) return "${minutes.coerceAtLeast(1)} min"
        return "${minutes / 60} h" + if (minutes % 60 == 0) "" else " ${(minutes % 60).toString().padStart(2, '0')}"
    }

    private fun day(
        seconds: Long,
        offset: Int,
    ): Long = (seconds + offset).floorDiv(86_400L)

    /** Year, month and day of a number of days since 1970. */
    private fun civil(days: Long): Triple<Int, Int, Int> {
        val shifted = days + 719_468
        val era = shifted.floorDiv(146_097L)
        val dayOfEra = shifted - era * 146_097
        val yearOfEra = (dayOfEra - dayOfEra / 1460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
        val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
        val shiftedMonth = (5 * dayOfYear + 2) / 153
        val month = (if (shiftedMonth < 10) shiftedMonth + 3 else shiftedMonth - 9).toInt()
        val year = (yearOfEra + era * 400).toInt() + if (month <= 2) 1 else 0
        return Triple(year, month, (dayOfYear - (153 * shiftedMonth + 2) / 5 + 1).toInt())
    }
}
