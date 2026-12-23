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

        assertEquals(listOf(PodcastTheme.NEWS), PodcastShelves.themes(shows).map { it.theme })
        val covers = PodcastShelves.themeCovers(shows)
        assertEquals("cover-a", covers[PodcastTheme.NEWS])
        assertEquals("cover-e", covers[PodcastTheme.COMEDY])
        assertNull(covers[PodcastTheme.SPORTS])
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
}
