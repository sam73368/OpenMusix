/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.radio

import android.net.Uri
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import timber.log.Timber
import java.io.IOException
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Finds the address that currently serves a live station.
 *
 * Curated stations try their candidate URLs in order (a quick GET that only
 * reads the response headers), then fall back to the Radio Browser directory
 * (radio-browser.info, a free community index of stations) searched by name.
 * So a station that moves its stream heals itself without an app update.
 *
 * Every host a radio stream is served from is remembered in [liveHosts]:
 * `MusicService` routes requests to those hosts (HLS variant playlists and
 * segments, which are fetched by plain https URL) through the uncached radio
 * data source instead of the song cache.
 */
object RadioStreamResolver {
    private const val TAG = "Radio"
    private const val RESOLUTION_TTL_MS = 20 * 60 * 1000L
    private const val USER_AGENT = "OpenMusix/1.0 (Android; live radio)"

    private val directoryHosts =
        listOf(
            "all.api.radio-browser.info",
            "de1.api.radio-browser.info",
            "fi1.api.radio-browser.info",
            "nl1.api.radio-browser.info",
        )

    val client: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                val request = chain.request()
                val response =
                    chain.proceed(
                        request
                            .newBuilder()
                            .header("User-Agent", USER_AGENT)
                            .build(),
                    )
                // Redirect targets (StreamTheWorld hands out a server per request) are radio hosts too.
                response.request.url.host.let(::rememberHost)
                response
            }.build()
    }

    private val probeClient: OkHttpClient by lazy {
        client
            .newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    private data class Resolution(
        val url: String,
        val at: Long,
    )

    private val resolutions = ConcurrentHashMap<String, Resolution>()

    /** Hosts known to serve live radio; never cached by the player. */
    val liveHosts: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    init {
        RadioStations.all.forEach { station ->
            station.streamUrls.forEach { url -> Uri.parse(url).host?.let(::rememberHost) }
        }
    }

    private fun rememberHost(host: String?) {
        host?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }?.let(liveHosts::add)
    }

    fun isLiveHost(host: String?): Boolean = host != null && host.lowercase(Locale.US) in liveHosts

    /** Forget the cached address (called when the stream failed, so the next open resolves again). */
    fun invalidate(mediaId: String) {
        resolutions.remove(mediaId)
    }

    /** Blocking: call from a loader / IO thread. */
    @Throws(IOException::class)
    fun resolve(mediaId: String): String {
        val now = System.currentTimeMillis()
        resolutions[mediaId]?.takeIf { now - it.at < RESOLUTION_TTL_MS }?.let { return it.url }

        val url =
            (
                RadioStations.forMediaId(mediaId)?.let(::resolveCurated)
                    ?: RadioStations.directoryUuid(mediaId)?.let(::resolveDirectoryUuid)
                    ?: throw IOException("No live stream found for $mediaId")
            ).let(::preferHttps)
        Uri.parse(url).host?.let(::rememberHost)
        resolutions[mediaId] = Resolution(url, now)
        return url
    }

    private fun resolveCurated(station: RadioStation): String? {
        for (candidate in station.streamUrls) {
            when (probe(candidate)) {
                ProbeResult.OK -> return candidate
                // A network hiccup says nothing about the URL: keep it rather than jump to a lookalike.
                ProbeResult.UNKNOWN -> if (station.directoryQuery == null) return candidate
                ProbeResult.DEAD -> Unit
            }
        }
        val query = station.directoryQuery
        if (query != null) {
            val match =
                runCatching { search(query, limit = 15, countryCode = station.countryCode) }
                    .getOrDefault(emptyList())
                    .let { bestMatch(station, it) }
            if (match != null) {
                Timber.tag(TAG).i("%s: using directory stream %s", station.id, match.url)
                return match.url
            }
        }
        return station.streamUrls.firstOrNull()
    }

    /** Many directory entries are plain http: use the https address when the same server offers it. */
    private fun preferHttps(url: String): String {
        if (!url.startsWith("http://", ignoreCase = true)) return url
        val secure = "https://" + url.substring("http://".length)
        return if (probe(secure) == ProbeResult.OK) secure else url
    }

    private fun bestMatch(
        station: RadioStation,
        results: List<DirectoryStation>,
    ): DirectoryStation? {
        val wanted = fold(station.directoryQuery ?: station.name).split(' ').filter { it.isNotBlank() }
        return results.firstOrNull { result ->
            val name = fold(result.name)
            wanted.all { token -> name.contains(token) }
        }
    }

    private fun resolveDirectoryUuid(uuid: String): String? =
        directoryGet("/json/stations/byuuid/${uuid.urlEncode()}")
            ?.let(::parseStations)
            ?.firstOrNull()
            ?.url

    private enum class ProbeResult { OK, DEAD, UNKNOWN }

    private fun probe(url: String): ProbeResult =
        try {
            probeClient
                .newCall(
                    Request
                        .Builder()
                        .url(url)
                        .header("Icy-MetaData", "0")
                        .build(),
                ).execute()
                .use { response ->
                    if (response.isSuccessful) ProbeResult.OK else ProbeResult.DEAD
                }
        } catch (error: IOException) {
            Timber.tag(TAG).d("probe %s failed: %s", url, error.message)
            ProbeResult.UNKNOWN
        } catch (error: IllegalArgumentException) {
            ProbeResult.DEAD
        }

    /** Stations of the Radio Browser directory matching [query] in [countryCode], most listened first. */
    fun search(
        query: String,
        limit: Int = 40,
        countryCode: String = "CA",
    ): List<DirectoryStation> {
        val path =
            "/json/stations/search?name=${query.urlEncode()}&countrycode=$countryCode&hidebroken=true" +
                "&order=clickcount&reverse=true&limit=$limit"
        return directoryGet(path)?.let(::parseStations).orEmpty()
    }

    /** Search of the Radio tab: Canada first, then the United States. */
    fun searchNorthAmerica(
        query: String,
        limit: Int = 40,
    ): List<DirectoryStation> {
        val seen = HashSet<String>()
        return (search(query, limit, "CA") + search(query, limit, "US")).filter { seen.add(it.uuid) }
    }

    /** The most listened stations of the Radio Browser directory located in Québec. */
    fun quebecStations(limit: Int = 150): List<DirectoryStation> = regionStations(RadioRegion.QUEBEC_MORE, limit)

    /**
     * The most listened stations of the directory for a section of the Radio tab:
     * the whole country for a "top" section, else the stations of its states/provinces.
     */
    fun regionStations(
        region: RadioRegion,
        limit: Int = 100,
    ): List<DirectoryStation> {
        val country = region.area.countryCode
        val base = "&countrycode=$country&hidebroken=true&order=clickcount&reverse=true&limit=$limit"
        val seen = HashSet<String>()
        val lists =
            if (region.directoryTop) {
                listOf(directoryGet("/json/stations/search?$base")?.let(::parseStations).orEmpty())
            } else {
                region.directoryStates.map { state ->
                    directoryGet("/json/stations/search?state=${state.urlEncode()}$base")?.let(::parseStations).orEmpty()
                }
            }
        return lists.flatten().filter { seen.add(it.uuid) }
    }

    private fun directoryGet(path: String): String? {
        for (host in directoryHosts) {
            val body =
                runCatching {
                    client
                        .newCall(Request.Builder().url("https://$host$path").build())
                        .execute()
                        .use { response -> if (response.isSuccessful) response.body.string() else null }
                }.onFailure { Timber.tag(TAG).d("directory %s failed: %s", host, it.message) }
                    .getOrNull()
            if (body != null) return body
        }
        return null
    }

    private fun parseStations(json: String): List<DirectoryStation> =
        runCatching {
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val url =
                    item.optString("url_resolved").takeIf { it.startsWith("http") }
                        ?: item.optString("url").takeIf { it.startsWith("http") }
                        ?: return@mapNotNull null
                val uuid = item.optString("stationuuid").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                DirectoryStation(
                    uuid = uuid,
                    name = item.optString("name").trim().ifBlank { return@mapNotNull null },
                    url = url,
                    hls = item.optInt("hls", 0) == 1 || url.substringBefore('?').endsWith(".m3u8", ignoreCase = true),
                    favicon = item.optString("favicon").takeIf { it.startsWith("http") },
                    city = item.optString("state").takeIf { it.isNotBlank() },
                    tags = item.optString("tags").takeIf { it.isNotBlank() },
                    codec = item.optString("codec").takeIf { it.isNotBlank() },
                    bitrate = item.optInt("bitrate", 0),
                )
            }
        }.getOrDefault(emptyList())

    private fun fold(value: String): String =
        Normalizer
            .normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase(Locale.ROOT)
            .replace(',', '.')
            .replace(Regex("[^a-z0-9.]+"), " ")
            .trim()

    private fun String.urlEncode(): String = URLEncoder.encode(this, "UTF-8")
}
