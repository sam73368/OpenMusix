/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.settings

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.EpisodeItem
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.PodcastItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage

/** Hides the channels that the AiSList community list marks as made by AI; same lists and same rules as Android. */
class AiContentFilter(
    private val storage: KeyValueStorage = InMemoryStorage(),
    private val fetch: suspend (String) -> String? = ::download,
) {
    private var blocked = storage.get(BLOCKED_KEY)?.let(::parse).orEmpty()
    private var doubtful = storage.get(DOUBTFUL_KEY)?.let(::parse).orEmpty()
    private var updatedAt = storage.get(UPDATED_KEY)?.toLongOrNull() ?: 0L

    private val _size = MutableStateFlow(blocked.size to doubtful.size)

    /** Sure channels, then doubtful ones. */
    val size: StateFlow<Pair<Int, Int>> = _size.asStateFlow()

    /** False when a list could not be read; the kept one then stays in use. */
    suspend fun refresh(
        nowMs: Long,
        force: Boolean = false,
    ): Boolean {
        if (!force && blocked.isNotEmpty() && nowMs - updatedAt < REFRESH_MS) return true
        val sure = fetch(BLOCKED_URL)?.takeIf { parse(it).isNotEmpty() }
        val unsure = fetch(DOUBTFUL_URL)?.takeIf { parse(it).isNotEmpty() }
        sure?.let {
            blocked = parse(it)
            storage.set(BLOCKED_KEY, it)
        }
        unsure?.let {
            doubtful = parse(it)
            storage.set(DOUBTFUL_KEY, it)
        }
        _size.value = blocked.size to doubtful.size
        if (sure == null || unsure == null) return false
        updatedAt = nowMs
        storage.set(UPDATED_KEY, nowMs.toString())
        return true
    }

    fun hides(
        item: YTItem,
        moderate: Boolean,
    ): Boolean = (blocked.isNotEmpty() || doubtful.isNotEmpty()) && creators(item).any { it in blocked || (moderate && it in doubtful) }

    private fun creators(item: YTItem): List<String> =
        when (item) {
            is SongItem -> item.artists.flatMap(::keys)
            is AlbumItem -> item.artists.orEmpty().flatMap(::keys)
            is PlaylistItem -> item.author?.let(::keys).orEmpty()
            is PodcastItem -> item.author?.let(::keys).orEmpty()
            is EpisodeItem -> item.podcast?.let { listOfNotNull(key(it.name), it.id?.let(::key)) }.orEmpty()
            is ArtistItem -> listOfNotNull(key(item.title), key(item.id), item.channelId?.let(::key))
        }

    private fun keys(artist: Artist): List<String> = listOfNotNull(key(artist.name), artist.id?.let(::key))

    companion object {
        var shared = AiContentFilter()

        private const val BLOCKED_URL = "https://raw.githubusercontent.com/Override92/AiSList/main/AiSList/aislist_blocklist.txt"
        private const val DOUBTFUL_URL = "https://raw.githubusercontent.com/Override92/AiSList/main/AiSList/aislist_warnlist.txt"
        private const val BLOCKED_KEY = "aislist.blocked"
        private const val DOUBTFUL_KEY = "aislist.doubtful"
        private const val UPDATED_KEY = "aislist.updated"
        private const val REFRESH_MS = 4 * 60 * 60 * 1000L

        fun parse(raw: String): Set<String> =
            raw
                .lineSequence()
                .map(String::trim)
                .filter { it.isNotEmpty() && !it.startsWith('!') }
                .mapNotNull(::key)
                .toSet()

        fun key(name: String): String? =
            name
                .trim()
                .removePrefix("@")
                .filter(Char::isLetterOrDigit)
                .lowercase()
                .takeIf { it.isNotBlank() }

        private suspend fun download(url: String): String? {
            val client = HttpClient()
            return try {
                client.get(url).takeIf { it.status.isSuccess() }?.bodyAsText()
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (_: Exception) {
                null
            } finally {
                client.close()
            }
        }
    }
}
