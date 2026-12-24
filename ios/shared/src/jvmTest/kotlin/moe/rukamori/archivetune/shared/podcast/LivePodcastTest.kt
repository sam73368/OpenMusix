/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.podcast

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import kotlin.test.Test
import kotlin.test.assertTrue

/** Reads the real catalog and a real feed from CI, like the tab does. */
class LivePodcastTest {
    private fun notice(message: String) = println("::notice title=live-podcasts::$message")

    private fun firstBytes(address: String): String =
        runCatching {
            val connection = java.net.URI(address).toURL().openConnection() as java.net.HttpURLConnection
            connection.setRequestProperty("Range", "bytes=0-1023")
            val size = connection.inputStream.use { it.readBytes().size }
            "answer ${connection.responseCode} ${connection.contentType} ${connection.getHeaderField("Content-Range")}, $size bytes read"
        }.getOrElse { it.toString() }

    @Test
    fun chartsAndFeedsAnswer() =
        runBlocking {
            val directory = PodcastDirectory(PodcastNetwork(InMemoryStorage()))
            val quebec = directory.chart(PodcastArea.QUEBEC, null).orEmpty()
            notice("Québec: ${quebec.size} shows, by ${quebec.groupingBy { it.author }.eachCount().entries.sortedByDescending { it.value }.take(12)}")
            assertTrue(quebec.size >= 20, "only ${quebec.size} shows for Québec")
            notice("Québec: ${quebec.count { it.charted }} charted, first ${quebec.take(12).map { it.title }}")
            notice("themes: ${PodcastShelves.themes(quebec).map { "${it.theme} ${it.count}" }}, featured ${PodcastShelves.featured(quebec, 6).map { it.title }}")
            val searcher = PodcastSearcher(directory) { System.currentTimeMillis() / 1000L }
            listOf("pire moment de lhistoire", "mike wrad", "napoléon").forEach { query ->
                val found = searcher.search(query, SearchPlace.ALL, emptyList(), emptyList(), emptyList()).toList()
                notice("search '$query': first letters ${found.first().shows.take(3).map { it.title }}")
                notice("search '$query': ${found.last().shows.take(6).map { it.title }}, episodes ${found.last().episodes.take(4).map { it.title }}")
            }
            quebec.firstOrNull { "Pires Moments" in it.title }?.let { show ->
                val history = directory.feed(show.id)!!
                notice("'${history.title}': ${history.episodes.take(6).map { it.title }}, seasons ${PodcastSeasons.of(history)}")
            }
            val ohdio = quebec.filter { Ohdio.isPage(podcastFeedUrl(it.id)) }
            val books = directory.books().orEmpty()
            notice("OHdio: ${ohdio.size} shows, ${ohdio.count { it.themes.isEmpty() }} without a theme; ${books.size} books, ${PodcastShelves.genres(books)}")
            assertTrue(ohdio.size > 300 && books.size > 200, "OHdio: ${ohdio.size} shows and ${books.size} books")
            listOf("convictions simon coutu", "le libraire gérard bessette").forEach { query ->
                val found = searcher.search(query, SearchPlace.QUEBEC, emptyList(), emptyList(), emptyList()).toList().last()
                notice("Québec '$query': ${found.shows.take(3).map { "${it.title} (${PodcastShelves.caption(it, french = true)})" }}, ${found.episodes.size} episodes")
                val feed = directory.feed(found.shows.first().id)!!
                val first = feed.episodes.last()
                // Some addresses are only given in Canada, where this does not run.
                val address = directory.audioAddress(first.mediaId)
                notice("'${feed.title}': ${feed.episodes.size} episodes, serial ${feed.serial}, first '${first.title}' at $address, ${address?.let(::firstBytes)}")
                assertTrue(feed.serial, "${feed.title} does not start with its first episode")
                val transcript = directory.transcript(first.mediaId, found.shows.first().id)?.lyrics?.lines()
                notice("'${feed.title}': transcript of ${transcript?.size} lines, ${transcript?.take(6)}")
                assertTrue("Convictions" !in feed.title || (transcript?.size ?: 0) > 100, "no transcript for ${feed.title}")
            }
            ohdio.filter { "/musique/" in it.id }.take(1).forEach { show ->
                val last = directory.feed(show.id)?.episodes?.firstOrNull()
                notice("music '${show.title}': '${last?.title}', stream ${Ohdio.isStream(last?.mediaId)} at ${last?.let { directory.audioAddress(it.mediaId) }?.substringBefore('?')}")
            }
            SearchPlace.entries.forEach { place ->
                val found = searcher.search("histoire", place, emptyList(), emptyList(), emptyList()).toList().last()
                notice("'histoire' in $place: ${found.shows.size} shows ${found.shows.take(5).map { it.title }}, ${found.episodes.size} episodes")
            }
            listOf(PodcastArea.QUEBEC, PodcastArea.FRANCE, PodcastArea.USA).forEach { area ->
                val feeds = directory.chart(area, null).orEmpty().filterNot { Ohdio.isPage(podcastFeedUrl(it.id)) }.take(25).mapNotNull { show -> directory.feed(show.id)?.let { show to it } }
                val written = feeds.filter { (_, feed) -> feed.episodes.take(5).any { it.transcript.isNotBlank() } }
                notice("transcripts in $area: ${written.size} of ${feeds.size} feeds, ${written.map { it.second.title }}")
                written.take(3).forEach { (show, feed) ->
                    val episode = feed.episodes.first { it.transcript.isNotBlank() }
                    val lines = directory.transcript(episode.mediaId, show.id)?.lyrics?.lines()
                    notice("transcript of '${feed.title}' at ${episode.transcript.substringBefore('?')}: ${lines?.size} lines, ${lines?.drop(3)?.take(4)}")
                }
            }
            // Shows known to publish theirs.
            listOf("https://feeds.buzzsprout.com/231452.rss", "https://feeds.podcastindex.org/pc20.xml").forEach { address ->
                val show = PODCAST_FEED_PREFIX + address
                val feed = directory.feed(show)
                val episode = feed?.episodes?.firstOrNull { it.transcript.isNotBlank() }
                val lines = episode?.let { directory.transcript(it.mediaId, show) }?.lyrics?.lines()
                notice("transcript of '${feed?.title}' (${feed?.episodes?.size} episodes) at ${episode?.transcript}: ${lines?.size} lines, ${lines?.drop(3)?.take(5)}")
            }
            val france = directory.chart(PodcastArea.FRANCE, PodcastTheme.NEWS).orEmpty()
            notice("France, news: ${france.take(5).map { it.title }}")
            assertTrue(france.isNotEmpty(), "no chart for France")
            val feed = quebec.take(3).firstNotNullOfOrNull { directory.feed(it.id) }
            notice("feed '${feed?.title}': ${feed?.episodes?.size} episodes, last '${feed?.episodes?.firstOrNull()?.title}'")
            assertTrue(!feed?.episodes.isNullOrEmpty(), "no feed could be read")
        }
}
