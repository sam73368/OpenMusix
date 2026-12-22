/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * Finds a real logo for every live station. Most directory entries have no
 * logo, a dead link or a 16 px icon, so each candidate is downloaded and
 * measured: the directory's own logo, the logo of the same station elsewhere
 * in the directory, the TuneIn catalogue, then the icon of the station's
 * website. The address that works is remembered on the device.
 */

package moe.rukamori.archivetune.radio

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import moe.rukamori.archivetune.App
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Collections
import java.util.concurrent.TimeUnit

/** What is needed to look for the logo of a station. */
data class RadioLogoRequest(
    val mediaId: String,
    val name: String,
    val favicon: String? = null,
    val homepage: String? = null,
    val countryCode: String = "",
)

/** Wikimedia, where many station logos are, refuses pictures to a client that does not say which app it is. */
object WikimediaUserAgent : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.url.host.endsWith("wikimedia.org")) return chain.proceed(request)
        return chain.proceed(
            request
                .newBuilder()
                .header("User-Agent", "OpenMusix/1.0 (https://github.com/sam73368/OpenMusix; Android)")
                .build(),
        )
    }
}

object RadioLogos {
    private const val PREFS = "radio_logos"

    /** A logo this large is taken at once; smaller ones only when nothing better exists. */
    private const val GOOD_SIDE = 96
    private const val SMALLEST_SIDE = 32
    private const val MAX_BYTES = 3L * 1024 * 1024

    private val prefs by lazy { App.instance.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    private val _known by lazy {
        MutableStateFlow(
            // The curated stations come with their logo; a remembered address replaces one that died.
            RadioStations.all.mapNotNull { station -> station.logoUrl?.let { station.mediaId to it } }.toMap() +
                prefs.all.mapNotNull { (id, url) -> (url as? String)?.let { id to it } },
        )
    }

    /** Logo address of each station it was found for, by media id. */
    val known: StateFlow<Map<String, String>> by lazy { _known.asStateFlow() }

    private val searched: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val slots = Semaphore(4)

    private val client by lazy {
        OkHttpClient
            .Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .addInterceptor(WikimediaUserAgent)
            .build()
    }

    /** Looks for the logo once per run of the app; the result shows up in [known]. */
    suspend fun find(request: RadioLogoRequest) {
        if (request.mediaId in _known.value || !searched.add(request.mediaId)) return
        var finished = false
        try {
            val url = slots.withPermit { runInterruptible(Dispatchers.IO) { search(request) } }
            finished = true
            if (url != null) remember(request.mediaId, url)
        } finally {
            // Scrolled away before the answer: allow another try.
            if (!finished) searched.remove(request.mediaId)
        }
    }

    /** The remembered address stopped working: look again. */
    fun forget(mediaId: String) {
        if (mediaId !in _known.value) return
        prefs.edit { remove(mediaId) }
        _known.update { it - mediaId }
        searched.remove(mediaId)
    }

    private fun remember(
        mediaId: String,
        url: String,
    ) {
        prefs.edit { putString(mediaId, url) }
        _known.update { it + (mediaId to url) }
    }

    private fun search(request: RadioLogoRequest): String? {
        val curated = RadioStations.forMediaId(request.mediaId)
        val lookupName = curated?.directoryQuery ?: request.name
        val country = curated?.countryCode ?: request.countryCode
        val twins =
            if (country != "CA" && country.isNotBlank()) {
                emptyList()
            } else {
                RadioStreamResolver
                    .canadaIndex()
                    .filter { RadioSearch.sameStation(lookupName, "${it.name} ${it.city.orEmpty()}") }
                    .take(4)
            }
        var best: Pair<String, Int>? = null

        // Each step only runs when the ones before did not give a large logo.
        val steps =
            listOf(
                { listOfNotNull(curated?.logoUrl, request.favicon) },
                { twins.mapNotNull { it.favicon } },
                { listOfNotNull(tuneInLogo(country, lookupName, curated?.name ?: request.name)) },
                { (listOfNotNull(request.homepage) + twins.mapNotNull { it.homepage }).distinctBy(::siteOf).take(2).mapNotNull(::siteIcon) },
            )
        val tried = HashSet<String>()
        for (step in steps) {
            for (url in step()) {
                if (!tried.add(url)) continue
                val side = measure(url) ?: continue
                if (side >= GOOD_SIDE) return url
                if (side >= SMALLEST_SIDE && side > (best?.second ?: 0)) best = url to side
            }
        }
        return best?.first
    }

    private fun measure(url: String): Int? =
        runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful || response.body.contentLength() > MAX_BYTES) return@use null
                // The size is in the first bytes, except in some JPEG files that start with a long description.
                val source = response.body.source()
                source.request(256L * 1024)
                RadioImageProbe.smallestSide(source.buffer.snapshot().toByteArray())
            }
        }.getOrNull()

    private fun siteOf(homepage: String): String? = homepage.toHttpUrlOrNull()?.host?.removePrefix("www.")

    private fun siteIcon(homepage: String): String? =
        siteOf(homepage)
            ?.takeUnless { host -> RadioLogoRules.sharedSites.any { host == it || host.endsWith(".$it") } }
            ?.let(RadioLogoRules::siteIconUrl)

    private fun text(url: String): String? =
        runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { if (it.isSuccessful) it.body.string() else null }
        }.getOrNull()

    private fun isInCountry(
        logo: String,
        countryCode: String,
    ): Boolean {
        val id = RadioLogoRules.tuneInId(logo)?.takeIf { countryCode.isNotBlank() } ?: return true
        val location =
            runCatching {
                JSONObject(text(RadioLogoRules.tuneInDescribeUrl(id)).orEmpty())
                    .getJSONArray("body")
                    .getJSONObject(0)
                    .optString("location")
            }.getOrDefault("")
        return RadioLogoRules.isInCountry(location, countryCode)
    }

    private fun tuneInLogo(
        countryCode: String,
        vararg names: String,
    ): String? {
        RadioLogoRules.tuneInQueries(*names).forEach { query ->
            val body = text(RadioLogoRules.tuneInUrl(URLEncoder.encode(query, "UTF-8"))) ?: return@forEach
            val found = runCatching { stationsOf(JSONObject(body).optJSONArray("body")) }.getOrDefault(emptyList())
            RadioLogoRules.pick(names.toList(), found)?.takeIf { isInCountry(it, countryCode) }?.let { return it }
        }
        return null
    }

    /** Name and logo of the stations in a TuneIn answer (results can be nested one level down). */
    private fun stationsOf(items: JSONArray?): List<Pair<String, String>> {
        if (items == null) return emptyList()
        return (0 until items.length()).flatMap { index ->
            val item = items.optJSONObject(index) ?: return@flatMap emptyList()
            val image = item.optString("image")
            val own =
                if (item.optString("item") == "station" && image.startsWith("http")) listOf(item.optString("text") to image) else emptyList()
            own + stationsOf(item.optJSONArray("children"))
        }
    }
}
