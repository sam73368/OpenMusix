/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.covers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import timber.log.Timber
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class CoverCandidate(
    /** Full-size image saved as the album's cover. */
    val url: String,
    /** Smaller image shown in the result grid. */
    val previewUrl: String,
    val title: String,
    val artist: String?,
    val source: String,
    /** Long edge in pixels when the source says it, for the size label. */
    val size: Int? = null,
)

/**
 * Searches public album-art catalogues (Apple Music/iTunes, Deezer, MusicBrainz's
 * Cover Art Archive) in parallel. None needs an account or a key.
 */
object AlbumCoverSearch {
    private const val TAG = "AlbumCoverSearch"
    private const val USER_AGENT = "OpenMusix/1.0 ( https://github.com/sam73368/openmusix )"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    suspend fun search(query: String): List<CoverCandidate> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        if (q.startsWith("http://", ignoreCase = true) || q.startsWith("https://", ignoreCase = true)) {
            return listOf(CoverCandidate(url = q, previewUrl = q, title = q.substringAfterLast('/'), artist = null, source = "URL"))
        }
        return coroutineScope {
            val itunes = async { safe("iTunes") { itunes(q) } }
            val deezer = async { safe("Deezer") { deezer(q) } }
            val musicBrainz = async { safe("MusicBrainz") { musicBrainz(q) } }
            interleave(listOf(itunes.await(), deezer.await(), musicBrainz.await()))
                .distinctBy { it.url }
        }
    }

    /** Takes one result from each source in turn so the best match of each comes first. */
    private fun interleave(lists: List<List<CoverCandidate>>): List<CoverCandidate> {
        val out = ArrayList<CoverCandidate>()
        val max = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) lists.forEach { list -> list.getOrNull(i)?.let(out::add) }
        return out
    }

    private suspend fun safe(
        name: String,
        block: suspend () -> List<CoverCandidate>,
    ): List<CoverCandidate> =
        try {
            block()
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "%s cover search failed", name)
            emptyList()
        }

    private suspend fun getJson(url: String): JSONObject =
        withContext(Dispatchers.IO) {
            val request =
                Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                JSONObject(response.body.string())
            }
        }

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")

    private suspend fun itunes(q: String): List<CoverCandidate> {
        val json = getJson("https://itunes.apple.com/search?media=music&entity=album&limit=20&term=${encode(q)}")
        val results = json.optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { i ->
            val item = results.optJSONObject(i) ?: return@mapNotNull null
            val art = item.optString("artworkUrl100").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            CoverCandidate(
                url = art.replace("100x100bb", "1400x1400bb"),
                previewUrl = art.replace("100x100bb", "400x400bb"),
                title = item.optString("collectionName"),
                artist = item.optString("artistName").takeIf { it.isNotBlank() },
                source = "Apple Music",
                size = 1400,
            )
        }
    }

    private suspend fun deezer(q: String): List<CoverCandidate> {
        val json = getJson("https://api.deezer.com/search/album?limit=20&q=${encode(q)}")
        val results = json.optJSONArray("data") ?: return emptyList()
        return (0 until results.length()).mapNotNull { i ->
            val item = results.optJSONObject(i) ?: return@mapNotNull null
            val xl = item.optString("cover_xl").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            CoverCandidate(
                url = xl,
                previewUrl = item.optString("cover_big").takeIf { it.isNotBlank() } ?: xl,
                title = item.optString("title"),
                artist = item.optJSONObject("artist")?.optString("name")?.takeIf { it.isNotBlank() },
                source = "Deezer",
                size = 1000,
            )
        }
    }

    private suspend fun musicBrainz(q: String): List<CoverCandidate> {
        val json = getJson("https://musicbrainz.org/ws/2/release-group/?fmt=json&limit=12&query=${encode(q)}")
        val groups = json.optJSONArray("release-groups") ?: return emptyList()
        return (0 until groups.length()).mapNotNull { i ->
            val item = groups.optJSONObject(i) ?: return@mapNotNull null
            val id = item.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val credit = item.optJSONArray("artist-credit")
            val artist =
                credit?.let { array ->
                    (0 until array.length()).joinToString("") { index ->
                        val part = array.optJSONObject(index)
                        part?.optString("name").orEmpty() + part?.optString("joinphrase").orEmpty()
                    }
                }?.takeIf { it.isNotBlank() }
            CoverCandidate(
                // Cover Art Archive redirects to the image; a group with no art answers 404
                // and the grid hides that tile once it fails to load.
                url = "https://coverartarchive.org/release-group/$id/front-1200",
                previewUrl = "https://coverartarchive.org/release-group/$id/front-500",
                title = item.optString("title"),
                artist = artist,
                source = "MusicBrainz",
                size = 1200,
            )
        }
    }
}
