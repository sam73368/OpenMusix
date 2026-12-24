/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.podcast

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastFeedTest {
    private val feed =
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <rss><channel>
          <title><![CDATA[L'heure & la nouvelle]]></title>
          <itunes:author>Une radio</itunes:author>
          <description>&lt;p&gt;Un balado &amp;eacute;tonnant&lt;/p&gt;</description>
          <image><title>Autre titre</title><url>https://a.example/plain.jpg</url></image>
          <itunes:image href="https://a.example/show.jpg?a=1&amp;b=2"/>
          <!-- <item><title>Mis de côté</title></item> -->
          <item>
            <title>Épisode 1 &#8211; début</title>
            <enclosure url="https://a.example/1.mp3?x=1&amp;y=2" length="10" type="audio/mpeg"/>
            <pubDate>Mon, 21 Dec 2026 05:00:00 -0500</pubDate>
            <itunes:duration>1:02:03</itunes:duration>
            <description><![CDATA[<p>Un.</p><p>Deux &amp; trois.</p>]]></description>
          </item>
          <item>
            <title>Épisode 2</title>
            <itunes:title>2</itunes:title>
            <enclosure type='audio/x-m4a' url='https://a.example/2.m4a' />
            <pubDate>Tue, 22 Dec 2026 10:00:00 GMT</pubDate>
            <itunes:duration>3723</itunes:duration>
            <itunes:image href="https://a.example/2.jpg"/>
          </item>
          <item><title>Sans audio</title><enclosure url="https://a.example/x.pdf" type="application/pdf"/></item>
        </channel></rss>
        """.trimIndent()

    @Test
    fun readsAFeed() {
        val parsed = PodcastFeedParser.parse(feed)!!
        assertEquals("L'heure & la nouvelle", parsed.title)
        assertEquals("Une radio", parsed.author)
        assertEquals("Un balado étonnant", parsed.description)
        assertEquals("https://a.example/show.jpg?a=1&b=2", parsed.artwork)
        assertEquals(listOf("Épisode 2", "Épisode 1 – début"), parsed.episodes.map { it.title })
        val first = parsed.episodes.last()
        assertEquals("ompod:https://a.example/1.mp3?x=1&y=2", first.mediaId)
        assertEquals("Un.\nDeux & trois.", first.description)
        assertEquals(3723, first.durationSec)
        assertEquals("https://a.example/2.jpg", parsed.episodes.first().artwork)
    }

    @Test
    fun keepsTheEpisodesBeforeACut() {
        val cut = feed.substring(0, feed.indexOf("Épisode 2") + 4)
        assertEquals(1, PodcastFeedParser.parse(cut)!!.episodes.size)
        assertNull(PodcastFeedParser.parse("<html><body>Not found</body></html>"))
    }

    @Test
    fun readsDates() {
        val expected = 1_797_847_200L
        assertEquals(expected, PodcastDates.parse("Mon, 21 Dec 2026 05:00:00 -0500"))
        assertEquals(expected, PodcastDates.parse("21 Dec 2026 10:00 GMT"))
        assertEquals(expected, PodcastDates.parse("Mon, 21 Dec 2026 05:00:00 EST"))
        assertEquals(expected, PodcastDates.parse("2026-12-21T10:00:00Z"))
        assertEquals(expected, PodcastDates.parse("2026-12-21T05:00:00.000-05:00"))
        assertEquals(0L, PodcastDates.parse("bientôt"))
    }

    @Test
    fun writesDatesAndDurations() {
        val now = 1_797_847_200L
        assertEquals("Aujourd’hui", PodcastTexts.date(now - 3600, now, 0, french = true))
        assertEquals("Hier", PodcastTexts.date(now - 12 * 3600, now, 0, french = true))
        assertEquals("21 nov.", PodcastTexts.date(now - 30 * 86_400L, now, 0, french = true))
        assertEquals("Dec 21, 2025", PodcastTexts.date(now - 365 * 86_400L, now, 0, french = false))
        assertEquals("47 min", PodcastTexts.duration(47 * 60))
        assertEquals("1 h 05", PodcastTexts.duration(65 * 60))
        assertEquals("", PodcastTexts.duration(0))
    }

    @Test
    fun readsOldEncodings() {
        val page = "<?xml version=\"1.0\" encoding=\"windows-1252\"?><a>été</a>"
        val bytes = page.map { it.code.toByte() }.toByteArray() + byteArrayOf(0x92.toByte())
        assertEquals("$page’", decodePage(bytes, "text/xml; charset=utf-8"))
    }

    @Test
    fun readsTheCatalog() {
        val shows =
            PodcastCatalog.parseShows(
                """{"results":[
                {"collectionId":1,"collectionName":"Un","artistName":"Radio-Canada","feedUrl":"https://a.example/1","artworkUrl600":"https://is1.mzstatic.com/600x600bb.jpg","genreIds":["1489","26"]},
                {"collectionId":2,"collectionName":"Payant","artistName":"X"}]}""",
            )!!
        assertEquals(listOf("omfeed:https://a.example/1"), shows.map { it.show.id })
        assertEquals(PodcastTheme.NEWS, shows.single().show.theme)
        assertEquals("https://is1.mzstatic.com/200x200bb.jpg", podcastCover(shows.single().show.artwork, 200))
        val entry = """{"id":{"attributes":{"im:id":"42"}}}"""
        assertEquals(listOf("42"), PodcastCatalog.parseChart("""{"feed":{"entry":$entry}}"""))
        assertEquals(listOf("42", "42"), PodcastCatalog.parseChart("""{"feed":{"entry":[$entry,$entry]}}"""))
        assertNull(PodcastCatalog.parseChart("oops"))
        assertTrue(PodcastCatalog.searchUrl("télé québec", "CA").endsWith("term=t%C3%A9l%C3%A9+qu%C3%A9bec"))
    }

    @Test
    fun quebecListsActiveShowsFirst() {
        fun page(vararg shows: String) = shows.joinToString(",", """{"results":[""", "]}")

        fun show(
            id: Int,
            author: String,
            last: String,
        ) = """{"collectionId":$id,"collectionName":"$id","artistName":"$author","feedUrl":"https://a/$id","releaseDate":"$last"}"""
        val pages =
            PodcastCatalog.quebecPublishers.flatMap { it.terms }.associate { term ->
                PodcastCatalog.searchUrl(term, "CA", byPublisher = true, limit = 200) to
                    when (term) {
                        "Radio-Canada" -> page(show(1, "Radio-Canada", "2019-01-01T00:00:00Z"), show(2, "Radio-Canada", "2026-12-22T10:00:00Z"))
                        "QUB" -> page(show(3, "QUB radio", "2026-12-20T10:00:00Z"), show(4, "Un autre", "2026-12-20T10:00:00Z"))
                        "QUB radio" -> page(show(3, "QUB radio", "2026-12-20T10:00:00Z"), show(5, "QUB radio", "2026-12-20T10:00:00Z"))
                        else -> page()
                    }
            }
        val directory = PodcastDirectory(FakePlatform(pages, time = 1_798_000_000_000L))
        runBlocking { assertEquals(listOf("2", "3", "5", "1"), directory.chart(PodcastArea.QUEBEC, null)?.map { it.title }) }
    }

    @Test
    fun recognizesAnAddress() {
        assertEquals("https://a.example/feed", PodcastCatalog.typedFeed(" https://a.example/feed "))
        assertEquals("https://a.example/feed", PodcastCatalog.typedFeed("feed://a.example/feed"))
        assertNull(PodcastCatalog.typedFeed("les nouvelles"))
        assertNull(PodcastCatalog.typedFeed("https://"))
    }

    @Test
    fun followsAndUnfollows() {
        val show = PodcastShow("omfeed:https://a.example/1", "Un")
        val followed = PodcastLists.toggle("", show)
        assertEquals(listOf(show), PodcastLists.decodeShows(followed))
        assertTrue(PodcastLists.decodeShows(PodcastLists.toggle(followed, show)).isEmpty())
        assertTrue(PodcastLists.decodeShows("oops").isEmpty())
    }

    private class FakePlatform(
        var pages: Map<String, String>,
        var time: Long,
    ) : PodcastPlatform {
        val cache = HashMap<String, String>()
        val read = ArrayList<String>()

        override suspend fun fetch(
            url: String,
            maxBytes: Int,
            headers: Map<String, String>,
        ): PodcastPlatform.Response? {
            read += url
            return pages[url]?.let { PodcastPlatform.Response(it.encodeToByteArray(), "") }
        }

        override suspend fun readCache(name: String): String? = cache[name]

        override suspend fun writeCache(
            name: String,
            text: String,
        ) {
            cache[name] = text
        }

        override fun now(): Long = time
    }

    @Test
    fun keepsChartsHalfADayAndServesThemOffline() {
        val chart = PodcastCatalog.chartUrl("FR", null)
        val lookup = PodcastCatalog.lookupUrl(listOf("2", "1"), "FR")
        val platform =
            FakePlatform(
                mapOf(
                    chart to """{"feed":{"entry":[{"id":{"attributes":{"im:id":"2"}}},{"id":{"attributes":{"im:id":"1"}}}]}}""",
                    lookup to
                        """{"results":[{"collectionId":1,"collectionName":"Un","feedUrl":"https://a/1"},{"collectionId":2,"collectionName":"Deux","feedUrl":"https://a/2"}]}""",
                ),
                time = 1_000_000_000_000L,
            )
        runBlocking {
            assertEquals(listOf("Deux", "Un"), PodcastDirectory(platform).chart(PodcastArea.FRANCE, null)?.map { it.title })
            PodcastDirectory(platform).chart(PodcastArea.FRANCE, null)
            assertEquals(2, platform.read.size)
            platform.pages = emptyMap()
            platform.time += 24 * 3_600_000L
            assertEquals(2, PodcastDirectory(platform).chart(PodcastArea.FRANCE, null)?.size)
            assertNull(PodcastDirectory(platform).chart(PodcastArea.USA, null))
        }
    }

    @Test
    fun listsNewEpisodesOfFollowedShows() {
        val show = PodcastShow(PODCAST_FEED_PREFIX + "https://a.example/feed", "Un", artwork = "cover")
        val platform = FakePlatform(mapOf("https://a.example/feed" to feed), time = 1_798_000_000_000L)
        val updates = ArrayList<List<PodcastEpisodeRef>>()
        runBlocking { PodcastDirectory(platform).newEpisodes(listOf(show, PodcastShow("MPSP1", "YouTube")), force = false) { updates += it } }
        assertEquals(listOf("Épisode 2", "Épisode 1 – début"), updates.last().map { it.title })
        assertEquals(listOf("https://a.example/2.jpg", "cover"), updates.last().map { it.artwork })
        assertEquals(1, platform.read.size)
        assertFalse(updates.first().isNotEmpty())
        // The next start shows them at once, without the network.
        updates.clear()
        runBlocking { PodcastDirectory(platform).newEpisodes(listOf(show), force = false) { updates += it } }
        assertEquals(2, updates.single().size)
        assertEquals(1, platform.read.size)
    }

    @Test
    fun arrangesShelves() {
        fun show(
            title: String,
            author: String,
            vararg themes: PodcastTheme,
        ) = PodcastShow(title, title, author, artwork = "cover-$title", themes = themes.map { it.name })

        val shows =
            listOf(
                show("a", "QUB radio", PodcastTheme.NEWS, PodcastTheme.COMEDY),
                show("b", "QUB", PodcastTheme.NEWS),
                show("c", "QUB", PodcastTheme.NEWS),
                show("d", "Autre", PodcastTheme.NEWS),
                show("e", "Autre", PodcastTheme.COMEDY),
            )
        val publishers = PodcastShelves.publishers(shows, PodcastArea.QUEBEC)
        assertEquals(listOf("QUB"), publishers.map { it.name })
        assertEquals(listOf("a", "b", "c"), publishers.single().shows.map { it.title })
        // Elsewhere two spellings are two publishers, and neither has three shows.
        assertTrue(PodcastShelves.publishers(shows, PodcastArea.FRANCE).isEmpty())

        assertEquals(listOf(PodcastTheme.NEWS to 4, PodcastTheme.COMEDY to 2), PodcastShelves.themes(shows).map { it.theme to it.count })
        val covers = PodcastShelves.themeCovers(shows)
        assertEquals("cover-a", covers[PodcastTheme.NEWS])
        assertEquals("cover-e", covers[PodcastTheme.COMEDY])
        assertNull(covers[PodcastTheme.SPORTS])
    }

    @Test
    fun ordersAListOfShows() {
        val shows =
            listOf(
                PodcastShow("1", "Zoo", "A", updatedAt = 900_000L),
                PodcastShow("2", "Été", "A", updatedAt = 1_000_000L),
                PodcastShow("3", "Dodo", "A", updatedAt = 950_000L),
                PodcastShow("4", "Fin", "B", updatedAt = 100L),
            )
        assertEquals(listOf("3", "2", "4", "1"), PodcastShelves.arranged(shows, PodcastSort.NAME).map { it.id })
        assertEquals(listOf("2", "3", "1", "4"), PodcastShelves.arranged(shows, PodcastSort.RECENT).map { it.id })
        // Two shows of a publisher at most, and none older than a week.
        assertEquals(listOf("2", "3"), PodcastShelves.recent(shows, 1_000_000L, 12).map { it.id })
    }

    @Test
    fun putsChartedShowsFirst() {
        fun found(id: String) = PodcastCatalog.Found(id, PodcastShow(id, id))
        val ordered = PodcastCatalog.byPopularity(listOf("a", "b", "c", "d").map(::found), listOf(listOf("x", "d"), listOf("c", "d")))
        assertEquals(listOf("d", "c", "a", "b"), ordered.map { it.show.title })
        assertEquals(listOf(true, true, false, false), ordered.map { it.show.charted })
    }

    @Test
    fun findsSeasons() {
        assertEquals(9 to 52, PodcastSeasons.inTitle("S9E52 - La course au pôle Sud"))
        assertEquals(2 to 3, PodcastSeasons.inTitle("[S02 Ép. 03] Début"))
        assertEquals(4 to 1, PodcastSeasons.inTitle("Saison 4 | Épisode 1 : le retour"))
        assertEquals(3 to 0, PodcastSeasons.inTitle("Saison 3 : bande-annonce"))
        assertEquals(0 to 0, PodcastSeasons.inTitle("Retour sur la saison 3 de la série"))
        assertEquals(0 to 0, PodcastSeasons.inTitle("Les 3 épisodes, succès 4 ep 5"))

        fun item(
            title: String,
            date: String,
            cover: String,
            more: String = "",
        ) = """<item><title>$title</title><enclosure url="https://a/$title.mp3" type="audio/mpeg"/><pubDate>$date</pubDate><itunes:image href="$cover"/>$more</item>"""

        val day = "Fri, 19 Dec 2025 05:00:00 GMT"
        val feed =
            PodcastFeedParser.parse(
                "<rss><channel><title>Un</title>" +
                    item("S8E47", day, "huit") + item("S8E49", day, "huit") + item("S8E48", day, "autre") +
                    item("La suite", "Sat, 19 Dec 2026 05:00:00 GMT", "neuf", "<itunes:season>9</itunes:season><itunes:episode>1</itunes:episode>") +
                    "</channel></rss>",
            )!!
        assertEquals(listOf("La suite", "S8E49", "S8E48", "S8E47"), feed.episodes.map { it.title })
        assertEquals(listOf(PodcastSeason(9, "neuf", 1), PodcastSeason(8, "huit", 3)), PodcastSeasons.of(feed))
        // One season says nothing.
        assertTrue(PodcastSeasons.of(feed.copy(episodes = feed.episodes.drop(1))).isEmpty())
    }

    private val known =
        listOf(
            PodcastShow("ward", "Mike Ward Sous Écoute", "Mike Ward", themes = listOf("COMEDY")),
            PodcastShow("pires", "Les Pires Moments de l'Histoire", "URBANIA", themes = listOf("HISTORY")),
            PodcastShow("soir", "La soirée est (encore) jeune", "Radio-Canada", themes = listOf("COMEDY")),
            PodcastShow("affaire", "Affaires criminelles", "QUB", themes = listOf("TRUE_CRIME")),
            PodcastShow("autre", "Ward et compagnie", "Quelqu'un"),
        )

    private fun search(
        query: String,
        found: List<PodcastShow> = emptyList(),
    ) = PodcastSearch.rank(query, known, found, emptySet(), 0L).map { it.id }

    @Test
    fun searchForgivesTyposAndAccents() {
        assertEquals("ward", search("mike ward").first())
        assertEquals(listOf("ward"), search("sous ecoute"))
        assertEquals(listOf("ward"), search("sousecoute"))
        assertEquals(listOf("pires"), search("pire moment histoir"))
        assertEquals(listOf("pires"), search("urbannia"))
        assertEquals(listOf("soir"), search("soiree jeune"))
        assertEquals(listOf("affaire"), search("affiares"))
        assertTrue(search("hockey").isEmpty())
        // What only the catalog finds comes after what is named so.
        val guest = PodcastShow("guest", "Un balado", "Un auteur")
        assertEquals(listOf("ward", "guest"), search("sous écoute", listOf(guest)))
        assertEquals("pires moments", PodcastSearch.corrected("pirse moments", known))
        assertNull(PodcastSearch.corrected("pires mom", known))
    }

    @Test
    fun searchNamesThemesAndPublishers() {
        assertEquals(listOf(PodcastTheme.COMEDY), PodcastSearch.themes("humour"))
        assertEquals(listOf(PodcastTheme.TRUE_CRIME), PodcastSearch.themes("faits vecus"))
        assertEquals(listOf(PodcastTheme.TRUE_CRIME), PodcastSearch.themes("Crime"))
        assertTrue(PodcastSearch.themes("mike ward").isEmpty())
        val publishers = listOf(PublisherShelf("Radio-Canada", emptyList()), PublisherShelf("QUB", emptyList()))
        assertEquals(listOf("Radio-Canada"), PodcastSearch.publishers("radio canada", publishers).map { it.name })
        assertEquals(listOf("QUB"), PodcastSearch.publishers("qub", publishers).map { it.name })
    }

    @Test
    fun searchReadsEpisodes() {
        val body =
            """{"results":[
            {"trackName":"Avec un invité","collectionName":"Un","feedUrl":"https://a/1","episodeUrl":"https://a/1.mp3","releaseDate":"2026-12-20T10:00:00Z","trackTimeMillis":600000},
            {"trackName":"Napoléon","collectionName":"Deux","feedUrl":"https://a/2","episodeUrl":"https://a/2.mp3","releaseDate":"2025-12-20T10:00:00Z"},
            {"trackName":"Sans audio","feedUrl":"https://a/3"}]}"""
        val found = PodcastCatalog.parseEpisodes(body)!!
        assertEquals(listOf("ompod:https://a/1.mp3", "ompod:https://a/2.mp3"), found.map { it.id })
        assertEquals(600, found.first().durationSec)
        assertEquals(listOf("Napoléon", "Avec un invité"), PodcastSearch.rankEpisodes("napoleon", emptyList(), found).map { it.title })
    }

    @Test
    fun searchAnswersBeforeTheCatalog() {
        val directory = PodcastDirectory(FakePlatform(emptyMap(), 0L))
        val steps = ArrayList<PodcastResults>()
        runBlocking { PodcastSearcher(directory) { 0L }.search("urbania", SearchPlace.QUEBEC, known, emptyList(), emptyList()).collect { steps += it } }
        assertEquals(listOf("pires"), steps.first().shows.map { it.id })
        assertTrue(steps.first().searching)
        assertTrue(steps.last().failed)
        assertFalse(steps.last().searching)
    }

    @Test
    fun remembersSearches() {
        val raw = PodcastLists.addSearch(PodcastLists.addSearch(PodcastLists.addSearch("", "un"), "deux "), "UN")
        assertEquals(listOf("UN", "deux"), PodcastLists.decodeSearches(raw))
    }

    @Test
    fun keepsEpisodesThatFitInTheTimeAtHand() {
        val short = PodcastEpisodeRef("short", "", "", "", durationSec = 600)
        val long = PodcastEpisodeRef("long", "", "", "", durationSec = 3600)
        val unknown = PodcastEpisodeRef("unknown", "", "", "")
        val all = listOf(short, long, unknown)
        assertEquals(all, PodcastShelves.fitting(all, null) { null })
        assertEquals(listOf(short), PodcastShelves.fitting(all, 15) { null })
        assertEquals(listOf(short, long), PodcastShelves.fitting(all, 15) { id -> 300_000L.takeIf { id == "long" } })
    }

    @Test
    fun findsEpisodesWhateverTheAccents() {
        assertTrue(PodcastShelves.matches("quebec elections", "Les Élections au Québec"))
        assertFalse(PodcastShelves.matches("quebec hockey", "Les Élections au Québec"))
    }

    private fun ohdioPage(data: String) = """<html><script>window._rcState_ = {"pages":{"pages":{"/ohdio/x":{"data":$data}}}};</script></html>"""

    private fun ohdioCards(vararg cards: String) = ohdioPage("""{"superLineup":{"lineups":[{"items":[${cards.joinToString(",")}]}]}}""")

    private val convictions =
        """{"typename":"CardBalado","title":"Convictions","subtitle":"Simon Coutu","url":"/balados/8367/convictions",""" +
            """"displayDate":"2026-12-01T10:00:00Z","picture":{"pattern":"https://images.example/w_{width}/{ratio}/c.jpg"},"primaryClassificationTagId":1}"""
    private val libraire =
        """{"typename":"CardLivreAudio","title":"Le libraire","subtitle":"Gérard Bessette","kicker":"Livre audio • Roman",""" +
            """"url":"/livres-audio/105722/le-libraire","duration":{"durationInSeconds":9477}}"""

    @Test
    fun readsTheListsOfOhdio() {
        val (show, book) = Ohdio.parseShows(ohdioCards(convictions, libraire, """{"typename":"CardAutre","title":"x","url":"/x"}"""))!!
        assertEquals("omfeed:https://ici.radio-canada.ca/ohdio/balados/8367/convictions", show.id)
        assertEquals("Radio-Canada", show.author)
        assertEquals("Simon Coutu", show.hosts)
        assertEquals("https://images.example/w_600/1x1/c.jpg", show.artwork)
        assertFalse(show.isBook)
        assertTrue(book.isBook)
        assertTrue(Ohdio.isBook(book.id))
        assertEquals("Gérard Bessette · Roman · ${PodcastTexts.duration(9477)}", PodcastShelves.caption(book, french = true))
        assertEquals(listOf("Roman" to 1), PodcastShelves.genres(listOf(book)))
        assertNull(Ohdio.parseShows("<html>Une autre page</html>"))
        val known = listOf(show, book)
        assertEquals(listOf("Convictions"), PodcastSearch.rank("simon coutu", known, emptyList(), emptySet(), 0L).map { it.title })
        assertEquals(listOf("Le libraire"), PodcastSearch.rank("libraire bessette", known, emptyList(), emptySet(), 0L).map { it.title })
    }

    @Test
    fun readsAShowOfOhdioFromItsBeginning() {
        fun episode(
            number: Int,
            date: String,
        ) = """{"title":"S1 EP$number - Titre","url":"/balados/8367/convictions/$number/titre","mediaIds":["$number"],""" +
            """"broadcastedFirstTimeAt":"$date","duration":{"durationInSeconds":60}}"""

        fun page(vararg episodes: String) =
            Ohdio.parsePage(
                ohdioPage(
                    """{"program":{"title":"Convictions","subtitle":"Simon Coutu","summary":"<p>Une enquête {fermée}.</p>","canonicalUrl":"/balados/8367/convictions"},""" +
                        """"episodes":[${episodes.joinToString(",")}],"pagination":{"totalCount":60,"pageSize":50}}""",
                ),
            )!!
        val story = page(episode(1, "2026-01-01T10:00:00Z"), episode(2, "2026-01-08T10:00:00Z"))
        assertEquals(2, story.pageCount)
        val feed = Ohdio.feed(listOf(story))!!
        assertTrue(feed.serial)
        assertEquals("Simon Coutu\nUne enquête {fermée}.", feed.description)
        assertEquals(listOf(2, 1), feed.episodes.map { it.number })
        val id = feed.episodes.last().mediaId
        assertEquals("ompod:https://ici.radio-canada.ca/ohdio/balados/8367/convictions/1/titre?idMedia=1", id)
        assertEquals("1", Ohdio.mediaNumber(podcastAudioUrl(id)))
        assertFalse(Ohdio.isStream(id))
        assertFalse(Ohdio.feed(listOf(page(episode(2, "2026-01-08T10:00:00Z"), episode(1, "2026-01-01T10:00:00Z"))))!!.serial)
    }

    @Test
    fun readsABookOfOhdio() {
        fun part(number: Int) = """{"title":"Partie $number","playlistItemId":{"mediaId":"$number"},"duration":{"durationInSeconds":100}}"""
        val page =
            ohdioPage(
                """{"typename":"AudioBook","canonicalUrl":"/livres-audio/105722/le-libraire","header":{"title":"Le libraire","subtitle":"Gérard Bessette"},""" +
                    """"description":{"title":"Renaud Paradis"},"content":{"contentDetail":{"items":[${part(1)},${part(2)}]}}}""",
            )
        val feed = Ohdio.feed(listOf(Ohdio.parsePage(page)!!))!!
        assertTrue(feed.serial)
        assertEquals("Lu par Renaud Paradis", feed.description)
        assertEquals(listOf("Partie 2", "Partie 1"), feed.episodes.map { it.title })
    }

    @Test
    fun findsTheAudioOfOhdio() {
        assertEquals("https://a.example/1.mp4", Ohdio.audioAddress("""{"url":"https://a.example/1.mp4","errorCode":0}"""))
        assertNull(Ohdio.audioAddress("""{"url":null,"errorCode":1}"""))
        assertNull(Ohdio.audioAddress("<html>"))
        val id = "ompod:https://ici.radio-canada.ca/ohdio/balados/1/a/2/b?idMedia=77"
        val answers = mapOf(Ohdio.audioRequest("77", stream = false) to """{"url":"https://a.example/77.mp4","errorCode":0}""")
        val directory = PodcastDirectory(FakePlatform(answers, 0L))
        runBlocking {
            assertEquals("https://a.example/77.mp4", directory.audioAddress(id))
            assertNull(directory.audioAddress("$id&hls=1"))
            assertEquals("https://b.example/x.mp3", directory.audioAddress("ompod:https://b.example/x.mp3"))
        }
    }

    @Test
    fun putsOhdioAmongTheShowsOfQuebec() {
        fun show(
            id: String,
            title: String,
            author: String,
            charted: Boolean = false,
        ) = PodcastShow(id, title, author, charted = charted)
        val feeds = listOf(show("a", "Convictions", "Radio-Canada", charted = true), show("b", "Autre", "QUB"), show("c", "Partagé", "Studio"))
        val ohdio = listOf(show("o1", "Convictions", "Radio-Canada"), show("o2", "Partagé", "OHdio"), show("o3", "Seul", "Radio-Canada"))
        val merged = Ohdio.merged(feeds, ohdio)
        // Radio-Canada's comes from OHdio with its place, the others keep their own feed.
        assertEquals(listOf("o1", "b", "c", "o3"), merged.map { it.id })
        assertTrue(merged.first().charted)
    }

    @Test
    fun remembersWhereToSearch() {
        assertEquals(SearchPlace.QUEBEC, SearchPlace.named("QUEBEC"))
        assertEquals(SearchPlace.ALL, SearchPlace.named(null))
        assertEquals(SearchPlace.ALL, SearchPlace.entries.last().next)
        assertFalse(SearchPlace.FRANCE.hasOhdio)
    }

    @Test
    fun resumesWhatWasNotTakenOff() {
        fun heard(
            finished: Boolean,
            at: Long,
        ) = EpisodeProgress(60_000L, 600_000L, finished, at)
        val recents = listOf("new", "done", "hidden", "back").map { PodcastEpisodeRef(it, it, "", "") }
        val progress = mapOf("new" to heard(false, 5L), "done" to heard(true, 5L), "hidden" to heard(false, 5L), "back" to heard(false, 9L))
        val hidden = PodcastLists.decodeTimes(PodcastLists.encodeTimes(mapOf("hidden" to 7L, "back" to 7L)))
        assertEquals(listOf("new", "back"), PodcastShelves.toResume(recents, progress, hidden, 9).map { it.id })
        assertTrue(PodcastLists.decodeTimes("").isEmpty())
    }

    @Test
    fun suggestsShowsLikeTheFollowedOnes() {
        fun show(
            id: String,
            theme: PodcastTheme,
        ) = PodcastShow(id, id, artwork = "https://a.example/$id.jpg", themes = listOf(theme.name))
        val shows =
            listOf(show("n1", PodcastTheme.NEWS), show("c1", PodcastTheme.COMEDY), show("c2", PodcastTheme.COMEDY), show("n2", PodcastTheme.NEWS))
        assertEquals(listOf("c2", "n1"), PodcastShelves.suggestions(shows, listOf(shows[1]), emptyList(), 2).map { it.id })
        val heard = listOf(PodcastEpisodeRef("e", "e", "n1", ""))
        assertEquals(listOf("n2", "c1", "c2"), PodcastShelves.suggestions(shows, emptyList(), heard, 9).map { it.id })
        assertEquals(4, PodcastShelves.suggestions(shows, emptyList(), emptyList(), 9).size)
    }

    @Test
    fun startsAtTheFirstEpisodeOnlyWithoutSeasons() {
        fun feed(season: Int) =
            PodcastFeedParser.parse(
                "<rss><channel><title>t</title><itunes:type>serial</itunes:type><item><title>a</title><itunes:season>$season</itunes:season>" +
                    "<enclosure url=\"https://a.example/a.mp3\"/></item></channel></rss>",
            )!!
        assertTrue(feed(1).serial)
        assertFalse(feed(3).serial)
    }

    @Test
    fun followsOhdioTranscripts() {
        val answer =
            """
            {"data":{"transcriptions":[{"mediaId":7,"paragraphs":[
              {"interlocutor":"Personne 5","items":[
                {"seekTime":0,"timeStamp":"00:00:00.512","value":"Bonjour tout le monde."},
                {"seekTime":40,"timeStamp":"00:00:40..49","value":"Deux jours plus tard,"},
                {"seekTime":41,"timeStamp":"00:00:41.6.3","value":"il annonce sa démission."}]},
              {"interlocutor":"Personne 7","items":[
                {"seekTime":3725,"timeStamp":"01:02:05.100","value":"Merci."},
                {"seekTime":3726,"timeStamp":"01:02:06.100","value":"..."}]}]},
              {"mediaId":null,"paragraphs":[]}]}}
            """.trimIndent()
        val cues = Ohdio.parseTranscript(answer, "7")!!
        assertEquals(listOf(512L, 40_049L, 41_603L), cues.take(3).map { it.startMs })
        assertEquals(
            "[00:00.51]Bonjour tout le monde.\n[00:40.04]Deux jours plus tard, il annonce sa démission.\n[62:05.10]– Merci.",
            TranscriptParser.of(cues, "OHdio")?.lyrics,
        )
        assertTrue(Ohdio.parseTranscript(answer, "8")!!.isEmpty())
        assertNull(TranscriptParser.of(emptyList(), "OHdio"))
        assertNull(Ohdio.parseTranscript("oops", "7"))
        assertEquals("531172", Ohdio.episodeNumber("${Ohdio.SITE}/balados/8367/convictions/531172/societe-medias?idMedia=8444334"))
        assertEquals("1243161", Ohdio.episodeNumber("${Ohdio.SITE}/premiere/emissions/feu-vert/episodes/1243161/lecoanxiete?idMedia=1"))
        assertNull(Ohdio.episodeNumber("${Ohdio.SITE}/premiere/emissions/panorama/segments/rattrapage/2546969/plan-climat?idMedia=1"))
        assertNull(Ohdio.episodeNumber("${Ohdio.SITE}/livres-audio/105722/le-libraire?idMedia=1"))
    }

    @Test
    fun readsTranscriptFormats() {
        val captions =
            """
            WEBVTT

            1
            00:01.000 --> 00:02.500
            <v Anne>Une phrase coupée

            00:02.500 --> 00:04.000
            <v Anne>en deux &amp; finie.

            01:00:00.000 --> 01:00:01.000 align:start
            <v Luc>Oui.
            """.trimIndent()
        assertEquals("[00:01.00]Anne : Une phrase coupée en deux & finie.\n[60:00.00]Luc : Oui.", TranscriptParser.parse(captions, "s")?.lyrics)
        val srt = "1\r\n00:00:01,250 --> 00:00:02,000\r\nUn.\r\n\r\n2\r\n00:00:03,000 --> 00:00:04,000\r\nDeux.\r\n"
        assertEquals("[00:01.25]Un.\n[00:03.00]Deux.", TranscriptParser.parse(srt, "s")?.lyrics)
        val words =
            """{"version":"1.0.0","segments":[{"speaker":"A","startTime":0.5,"endTime":0.9,"body":"Bonjour"},{"speaker":"A","startTime":0.9,"endTime":1.2,"body":"!"},{"speaker":"A","startTime":2,"endTime":3,"body":"Ça va?"}]}"""
        assertEquals("[00:00.50]Bonjour!\n[00:02.00]Ça va?", TranscriptParser.parse(words, "s")?.lyrics)
        val page = "<html><head><title>x</title></head><body><p>Un &eacute;t&eacute;.</p>\n<p>Deux.</p></body></html>"
        assertEquals("Un été.\nDeux.", TranscriptParser.parse(page, "s")?.lyrics)
        assertNull(TranscriptParser.parse("{\"error\":1}", "s"))
        assertNull(TranscriptParser.parse("  ", "s"))
    }

    @Test
    fun cutsLongSentencesInTime() {
        val text = "mot ".repeat(40).trim() + "."
        val lines = TranscriptParser.lines(listOf(TranscriptCue(0L, 15_900L, text)))
        assertEquals(text, lines.joinToString(" ") { it.text })
        assertEquals(2, lines.size)
        assertTrue(lines[1].startMs in 7_000L..9_000L)
    }

    @Test
    fun findsTheTranscriptOfAnEpisode() {
        val xml =
            """
            <rss><channel><title>Un</title><item><title>a</title><enclosure url="https://a.example/a.mp3?s=feed" type="audio/mpeg"/>
            <podcast:transcript url="https://a.example/a.html" type="text/html"/>
            <podcast:transcript url="https://a.example/a.vtt" type="text/vtt"/>
            <podcast:transcript url="https://a.example/a.json" type="application/json"/></item></channel></rss>
            """.trimIndent()
        val platform =
            FakePlatform(
                mapOf("https://a.example/feed" to xml, "https://a.example/a.vtt" to "WEBVTT\n\n00:01.000 --> 00:02.000\nBonjour."),
                time = 1_000_000_000_000L,
            )
        val directory = PodcastDirectory(platform)
        runBlocking {
            val found = directory.transcript("ompod:https://a.example/a.mp3?s=search", "omfeed:https://a.example/feed")
            assertEquals("[00:01.00]Bonjour.", found?.lyrics)
            assertEquals("Un", found?.source)
            assertNull(directory.transcript("ompod:https://a.example/b.mp3", "omfeed:https://a.example/feed"))
            // An answer already read is not asked again.
            platform.pages = emptyMap()
            assertEquals(found, directory.transcript("ompod:https://a.example/a.mp3?s=search", ""))
        }
    }
}
