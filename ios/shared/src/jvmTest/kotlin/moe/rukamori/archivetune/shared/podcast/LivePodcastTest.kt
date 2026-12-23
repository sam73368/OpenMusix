/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.podcast

import kotlinx.coroutines.runBlocking
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import kotlin.test.Test
import kotlin.test.assertTrue

/** Reads the real catalog and a real feed from CI, like the tab does. */
class LivePodcastTest {
    private fun notice(message: String) = println("::notice title=live-podcasts::$message")

    @Test
    fun chartsAndFeedsAnswer() =
        runBlocking {
            val directory = PodcastDirectory(PodcastNetwork(InMemoryStorage()))
            val quebec = directory.chart(PodcastArea.QUEBEC, null).orEmpty()
            notice("Québec: ${quebec.size} shows, by ${quebec.groupingBy { it.author }.eachCount().entries.sortedByDescending { it.value }.take(12)}")
            assertTrue(quebec.size >= 20, "only ${quebec.size} shows for Québec")
            val france = directory.chart(PodcastArea.FRANCE, PodcastTheme.NEWS).orEmpty()
            notice("France, news: ${france.take(5).map { it.title }}")
            assertTrue(france.isNotEmpty(), "no chart for France")
            val feed = quebec.take(3).firstNotNullOfOrNull { directory.feed(it.id) }
            notice("feed '${feed?.title}': ${feed?.episodes?.size} episodes, last '${feed?.episodes?.firstOrNull()?.title}'")
            assertTrue(!feed?.episodes.isNullOrEmpty(), "no feed could be read")
        }
}
