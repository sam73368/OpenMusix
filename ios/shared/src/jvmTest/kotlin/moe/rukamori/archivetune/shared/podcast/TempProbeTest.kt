package moe.rukamori.archivetune.shared.podcast

import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.runBlocking
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import kotlin.test.Test

class TempProbeTest {
    private val net = PodcastNetwork(InMemoryStorage())

    private fun status(url: String): String =
        runCatching {
            val c = URI(url).toURL().openConnection() as HttpURLConnection
            c.setRequestProperty("User-Agent", "OpenMusix (podcasts)")
            c.setRequestProperty("Range", "bytes=0-1")
            c.connectTimeout = 8000
            c.readTimeout = 15000
            "${c.responseCode} ${c.contentType}"
        }.getOrElse { it.toString() }

    @Test
    fun probe() =
        runBlocking {
            val directory = PodcastDirectory(net)
            println("PROBE top CA ${directory.chart(PodcastArea.CANADA, null)?.map { it.title + " / " + it.author }}")
            val quebec = directory.chart(PodcastArea.QUEBEC, null).orEmpty()
            println("PROBE quebec order ${quebec.take(40).map { it.title + " / " + it.author }}")
            println("PROBE quebec themes ${PodcastTheme.entries.map { t -> t.name + "=" + quebec.count { t.name in it.themes } }}")
            println("PROBE quebec by author ${quebec.groupingBy { it.author }.eachCount().entries.sortedByDescending { it.value }}")
            println("PROBE radio-canada ${quebec.filter { "radio-canada" in it.author.lowercase() }.map { it.title }}")
            for (show in quebec.take(25)) {
                val feed = directory.feed(show.id)
                val first = feed?.episodes?.firstOrNull()
                println("PROBE feed '${show.title}' ${show.id} eps=${feed?.episodes?.size} last=${first?.publishedAt} dur=${first?.durationSec} audio=${first?.let { it.audioUrl + " " + status(it.audioUrl) }}")
            }
        }
}
