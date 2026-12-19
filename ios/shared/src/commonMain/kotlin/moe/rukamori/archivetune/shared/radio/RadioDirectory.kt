/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.radio

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Clock

@Serializable
data class DirectoryEntry(
    val stationuuid: String = "",
    val name: String = "",
    val url: String = "",
    @SerialName("url_resolved") val urlResolved: String = "",
    val favicon: String = "",
    val state: String = "",
    val tags: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
    val hls: Int = 0,
)

object RadioDirectory {
    private const val USER_AGENT = "OpenMusix/1.0 (iOS; live radio)"
    private const val RESOLUTION_TTL_MS = 20 * 60 * 1000L
    private val hosts =
        listOf(
            "all.api.radio-browser.info",
            "de1.api.radio-browser.info",
            "fi1.api.radio-browser.info",
            "nl1.api.radio-browser.info",
        )
    private val json = Json { ignoreUnknownKeys = true }
    private val resolutions = mutableMapOf<String, Pair<String, Long>>()

    private val client by lazy {
        HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 15000
                connectTimeoutMillis = 8000
            }
        }
    }

    fun invalidate(mediaId: String) {
        resolutions.remove(mediaId)
    }

    private fun now(): Long = Clock.System.now().toEpochMilliseconds()

    suspend fun resolve(mediaId: String): String? {
        val time = now()
        resolutions[mediaId]?.takeIf { time - it.second < RESOLUTION_TTL_MS }?.let { return it.first }
        val url =
            RadioStations.forMediaId(mediaId)?.let { resolveCurated(it) }
                ?: RadioStations.directoryUuid(mediaId)?.let { resolveUuid(it) }
                ?: return null
        val final = preferHttps(url)
        resolutions[mediaId] = final to time
        return final
    }

    private suspend fun resolveCurated(station: RadioStation): String? {
        for (candidate in station.streamUrls) {
            when (probe(candidate)) {
                true -> return candidate
                null -> if (station.directoryQuery == null) return candidate
                false -> Unit
            }
        }
        val query = station.directoryQuery
        if (query != null) {
            val wanted = fold(query).split(' ').filter { it.isNotBlank() }
            val match =
                search(query, limit = 15, countryCode = station.countryCode).firstOrNull { result ->
                    val name = fold(result.name)
                    wanted.all { name.contains(it) }
                }
            if (match != null) return match.url
        }
        return station.streamUrls.firstOrNull()
    }

    private suspend fun resolveUuid(uuid: String): String? =
        directoryGet("/json/stations/byuuid/${uuid.encodeURLParameter()}")?.let(::parse)?.firstOrNull()?.url

    private suspend fun preferHttps(url: String): String {
        if (!url.startsWith("http://", ignoreCase = true)) return url
        val secure = "https://" + url.substring("http://".length)
        return if (probe(secure) == true) secure else url
    }

    private suspend fun probe(url: String): Boolean? =
        try {
            client
                .prepareGet(url) {
                    header("User-Agent", USER_AGENT)
                    header("Icy-MetaData", "0")
                    timeout {
                        requestTimeoutMillis = 6000
                        connectTimeoutMillis = 4000
                    }
                }.execute { response -> response.status.isSuccess() }
        } catch (error: CancellationException) {
            throw error
        } catch (error: IllegalArgumentException) {
            false
        } catch (error: Exception) {
            null
        }

    suspend fun search(
        query: String,
        limit: Int = 40,
        countryCode: String = "CA",
    ): List<DirectoryStation> =
        directoryGet(
            "/json/stations/search?name=${query.encodeURLParameter()}&countrycode=$countryCode&hidebroken=true" +
                "&order=clickcount&reverse=true&limit=$limit",
        )?.let(::parse).orEmpty()

    suspend fun searchNorthAmerica(query: String): List<DirectoryStation> {
        val seen = HashSet<String>()
        return (search(query, 40, "CA") + search(query, 40, "US")).filter { seen.add(it.uuid) }
    }

    suspend fun regionStations(
        region: RadioRegion,
        limit: Int = 100,
    ): List<DirectoryStation> {
        val base = "&countrycode=${region.area.countryCode}&hidebroken=true&order=clickcount&reverse=true&limit=$limit"
        val lists =
            if (region.directoryTop) {
                listOf(directoryGet("/json/stations/search?$base")?.let(::parse).orEmpty())
            } else {
                region.directoryStates.map { state ->
                    directoryGet("/json/stations/search?state=${state.encodeURLParameter()}$base")?.let(::parse).orEmpty()
                }
            }
        val seen = HashSet<String>()
        return lists.flatten().filter { seen.add(it.uuid) }
    }

    private suspend fun directoryGet(path: String): String? {
        for (host in hosts) {
            val body =
                runCatching {
                    val response =
                        client.get("https://$host$path") {
                            header("User-Agent", USER_AGENT)
                        }
                    if (response.status.isSuccess()) response.bodyAsText() else null
                }.getOrNull()
            if (body != null) return body
        }
        return null
    }

    fun parse(body: String): List<DirectoryStation> =
        runCatching { json.decodeFromString<List<DirectoryEntry>>(body) }
            .getOrDefault(emptyList())
            .mapNotNull { it.toStation() }

    fun fold(value: String): String {
        val accents = mapOf('à' to 'a', 'â' to 'a', 'ä' to 'a', 'á' to 'a', 'ç' to 'c', 'é' to 'e', 'è' to 'e', 'ê' to 'e', 'ë' to 'e', 'î' to 'i', 'ï' to 'i', 'í' to 'i', 'ô' to 'o', 'ö' to 'o', 'ó' to 'o', 'ù' to 'u', 'û' to 'u', 'ü' to 'u', 'ú' to 'u', 'ÿ' to 'y', 'ñ' to 'n')
        return value
            .lowercase()
            .map { accents[it] ?: it }
            .joinToString("")
            .replace(',', '.')
            .replace(Regex("[^a-z0-9.]+"), " ")
            .trim()
    }
}

private fun DirectoryEntry.toStation(): DirectoryStation? {
    val streamUrl = urlResolved.takeIf { it.startsWith("http") } ?: url.takeIf { it.startsWith("http") } ?: return null
    if (stationuuid.isBlank() || name.isBlank()) return null
    return DirectoryStation(
        uuid = stationuuid,
        name = name.trim(),
        url = streamUrl,
        hls = hls == 1 || streamUrl.substringBefore('?').endsWith(".m3u8", ignoreCase = true),
        favicon = favicon.takeIf { it.startsWith("http") },
        city = state.takeIf { it.isNotBlank() },
        tags = tags.takeIf { it.isNotBlank() },
        codec = codec.takeIf { it.isNotBlank() },
        bitrate = bitrate,
    )
}
