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
            for (country in listOf("CA", "FR")) {
                for (term in listOf("Radio-Canada", "OHdio", "Ici Première", "QUB", "QUB radio", "Québecor", "TVA", "98.5", "Cogeco", "La Presse", "Télé-Québec", "Le Devoir", "URBANIA", "Savoir média", "Noovo", "BPM Sports", "RDS", "Le Journal de Montréal", "Transistor Média", "Magnéto", "Mike Ward")) {
                    val byArtist = PodcastCatalog.searchUrl(term, country, byPublisher = true, limit = 200)
                    val body = net.fetch(byArtist, 9_000_000)?.bytes?.decodeToString()
                    val raw = body?.let { Regex("\"resultCount\":(\\d+)").find(it)?.groupValues?.get(1) }
                    val shows = body?.let(PodcastCatalog::parseShows).orEmpty()
                    println("PROBE $country '$term' raw=$raw feeds=${shows.size} authors=${shows.groupingBy { it.show.author }.eachCount().entries.sortedByDescending { it.value }.take(14).map { "${it.key}:${it.value}" }}")
                    if (country == "CA" && term in setOf("Radio-Canada", "OHdio", "QUB", "QUB radio", "98.5")) {
                        println("PROBE   titles ${shows.map { it.show.title }}")
                    }
                    Thread.sleep(3200)
                }
                if (country == "CA") Thread.sleep(1000)
            }
            for (term in listOf("OHdio", "QUB radio", "Radio-Canada balado")) {
                val shows = net.fetch(PodcastCatalog.searchUrl(term, "CA", limit = 200), 9_000_000)?.bytes?.decodeToString()?.let(PodcastCatalog::parseShows).orEmpty()
                println("PROBE free '$term' ${shows.size} ${shows.take(80).map { it.show.title + " / " + it.show.author }}")
                Thread.sleep(3200)
            }
            val directory = PodcastDirectory(net)
            println("PROBE top CA ${directory.chart(PodcastArea.CANADA, null)?.map { it.title + " / " + it.author }}")
            val quebec = directory.chart(PodcastArea.QUEBEC, null).orEmpty()
            println("PROBE quebec order ${quebec.take(40).map { it.title + " / " + it.author }}")
            println("PROBE quebec themes ${PodcastTheme.entries.map { t -> t.name + "=" + quebec.count { t.name in it.themes } }}")
            for (show in quebec.take(40)) {
                val feed = directory.feed(show.id)
                val first = feed?.episodes?.firstOrNull()
                println("PROBE feed '${show.title}' ${show.id} eps=${feed?.episodes?.size} last=${first?.publishedAt} dur=${first?.durationSec} audio=${first?.let { it.audioUrl + " " + status(it.audioUrl) }}")
            }
        }
}
