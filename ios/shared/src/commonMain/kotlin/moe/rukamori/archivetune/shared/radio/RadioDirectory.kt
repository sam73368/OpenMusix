/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.radio

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.UserAgent
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.shared.library.KeyValueStorage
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
    val homepage: String = "",
    val countrycode: String = "",
    val votes: Int = 0,
    val clickcount: Int = 0,
)

object RadioDirectory {
    const val USER_AGENT = "OpenMusix/1.0 (https://github.com/sam73368/OpenMusix; iOS)"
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
            install(UserAgent) { agent = USER_AGENT }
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
            val match =
                search(query, limit = 15, countryCode = station.countryCode).firstOrNull { RadioSearch.sameStation(query, it.name) }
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

    /** Set by the app so the Canadian list survives a restart. */
    var storage: KeyValueStorage? = null

    private const val INDEX_KEY = "radio-directory-ca.json"
    private const val INDEX_DATE_KEY = "radio-directory-ca-date.txt"
    private const val INDEX_TTL_MS = 3 * 24 * 60 * 60 * 1000L
    private val canadaLock = Mutex()
    private var canada: List<DirectoryStation>? = null

    /**
     * Every working Canadian station of the directory: instant search that forgives typos, and the logos
     * of the curated stations. Empty when the directory cannot be reached and no earlier copy exists.
     */
    suspend fun canadaIndex(): List<DirectoryStation> =
        canada ?: canadaLock.withLock {
            canada ?: withContext(Dispatchers.Default) {
                val savedAt = storage?.get(INDEX_DATE_KEY)?.trim()?.toLongOrNull() ?: 0L
                val stored = if (now() - savedAt < INDEX_TTL_MS) storage?.get(INDEX_KEY)?.let(::parse).orEmpty() else emptyList()
                if (stored.isNotEmpty()) return@withContext stored.also { canada = it }
                val body = directoryGet("/json/stations/search?countrycode=CA&hidebroken=true&order=clickcount&reverse=true&limit=4000")
                val downloaded = body?.let(::parse).orEmpty()
                if (downloaded.isNotEmpty()) {
                    storage?.set(INDEX_KEY, body.orEmpty())
                    storage?.set(INDEX_DATE_KEY, now().toString())
                    downloaded.also { canada = it }
                } else {
                    storage?.get(INDEX_KEY)?.let(::parse).orEmpty()
                }
            }
        }

    /** The Canadian stations already in memory: never waits. */
    fun canadaIndexIfReady(): List<DirectoryStation> = canada.orEmpty()

    /** Directory stations that may match [query], from anywhere, unranked. Null when the directory did not answer. */
    suspend fun searchCandidates(query: String): List<DirectoryStation>? =
        coroutineScope {
            val order = "&hidebroken=true&order=clickcount&reverse=true"
            val paths =
                buildList {
                    RadioSearch.directoryNames(query).forEach { name ->
                        val encoded = name.encodeURLParameter()
                        add("/json/stations/search?name=$encoded&countrycode=US$order&limit=60")
                        add("/json/stations/search?name=$encoded$order&limit=60")
                        if (canada == null) add("/json/stations/search?name=$encoded&countrycode=CA$order&limit=100")
                    }
                    RadioSearch.directoryTags(query).forEach { tag ->
                        add("/json/stations/search?tag=${tag.encodeURLParameter()}&countrycode=US$order&limit=40")
                    }
                }
            val answers = paths.map { path -> async { directoryGet(path)?.let(::parse) } }.awaitAll()
            if (answers.all { it == null }) null else answers.filterNotNull().flatten().distinctBy { it.uuid }
        }

    suspend fun genreStations(
        genre: RadioGenre,
        countryCode: String,
    ): List<DirectoryStation>? =
        directoryGet(
            "/json/stations/search?tag=${genre.directoryTag.encodeURLParameter()}&countrycode=$countryCode&hidebroken=true" +
                "&order=clickcount&reverse=true&limit=100",
        )?.let(::parse)

    suspend fun regionStations(
        region: RadioRegion,
        limit: Int = 100,
    ): List<DirectoryStation> {
        if (region.area.countryCode == "CA") {
            val index = canadaIndex()
            if (index.isNotEmpty()) {
                return index
                    .filter { station -> region.directoryTop || region.directoryStates.any { RadioPlaces.matches(station.city ?: station.name, it) } }
                    .distinctBy { RadioSearch.identity(it.name) }
                    .take(if (region == RadioRegion.QUEBEC_MORE) 300 else limit)
            }
        }
        val base = "&countrycode=${region.area.countryCode}&hidebroken=true&order=clickcount&reverse=true&limit=$limit"
        val stations =
            if (region.directoryTop) {
                directoryGet("/json/stations/search?$base")?.let(::parse).orEmpty()
            } else {
                region.directoryStates.flatMap { state ->
                    // The directory looks for a piece of text: "Kansas" also returns Arkansas.
                    directoryGet("/json/stations/search?state=${state.encodeURLParameter()}$base")
                        ?.let(::parse)
                        .orEmpty()
                        .filter { RadioPlaces.matches(it.city.orEmpty(), state) }
                }
            }
        return stations.distinctBy { it.uuid }.distinctBy { RadioSearch.identity(it.name) }
    }

    private suspend fun directoryGet(path: String): String? {
        for (host in hosts) {
            val body =
                try {
                    val response =
                        client.get("https://$host$path")
                    if (response.status.isSuccess()) response.bodyAsText() else null
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    null
                }
            if (body != null) return body
        }
        return null
    }

    /** Body of [url], or null; used for the logo catalogue. */
    suspend fun text(url: String): String? =
        try {
            val response = client.get(url)
            if (response.status.isSuccess()) response.bodyAsText() else null
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        }

    suspend fun bytes(url: String): ByteArray? =
        try {
            val response = client.get(url)
            if (response.status.isSuccess()) response.bodyAsBytes() else null
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        }

    fun parse(body: String): List<DirectoryStation> =
        runCatching { json.decodeFromString<List<DirectoryEntry>>(body) }
            .getOrDefault(emptyList())
            .mapNotNull { it.toStation() }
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
        homepage = homepage.takeIf { it.startsWith("http") },
        countryCode = countrycode.uppercase(),
        popularity = votes + clickcount * 5,
    )
}
