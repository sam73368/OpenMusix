/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.lyrics

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.podcast.PodcastLibrary
import moe.rukamori.archivetune.shared.podcast.isPodcastMediaId
import kotlinx.coroutines.CancellationException
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.innertube.models.YouTubeClient.Companion.WEB_REMIX
import moe.rukamori.archivetune.innertube.models.response.BrowseResponse
import kotlin.math.abs

@Serializable
data class SimpMusicTrack(
    val duration: Long = 0,
    val syncedLyrics: String? = null,
    val plainLyrics: String? = null,
)

@Serializable
data class SimpMusicResponse(
    val success: Boolean = false,
    val data: List<SimpMusicTrack> = emptyList(),
)

@Serializable
data class LrcLibTrack(
    val trackName: String? = null,
    val artistName: String? = null,
    val duration: Double? = null,
    val instrumental: Boolean = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null,
)

class LyricsRepository(
    private val client: HttpClient = defaultClient(),
    private val storage: KeyValueStorage? = null,
) {
    /** Chosen in the settings: the source asked before the others, and the ones never asked. */
    var firstSource: LyricsSource? = null
    var offSources: Set<LyricsSource> = emptySet()


    private val cache = mutableMapOf<String, Lyrics?>()
    private val betterLyrics = BetterLyricsSource(client)
    private val kuGou = KuGouSource(client)
    private val lrcRed = LrcRedSource(client)
    private val bini = BiniLyricsSource(client)
    private val youLyPlus = YouLyPlusSource(client)
    private val unison = UnisonSource(client)

    private val sources = mutableMapOf<String, LyricsSource?>()
    private val origins = ArrayDeque<Pair<Lyrics, LyricsSource>>()

    private fun from(
        source: LyricsSource,
        lyrics: Lyrics?,
    ): Lyrics? {
        if (lyrics != null) {
            origins.addLast(lyrics to source)
            if (origins.size > MAX_ORIGINS) origins.removeFirst()
        }
        return lyrics
    }

    private fun rememberOrigin(
        song: SongItem,
        lyrics: Lyrics,
    ) {
        val source = origins.lastOrNull { it.first === lyrics }?.second
        sources[song.id] = source
        storage?.set(sourceKey(song), source?.name.orEmpty())
    }

    /** Who gave the lyrics of this song; null for the ones written by hand. */
    fun sourceOf(song: SongItem): LyricsSource? =
        sources.getOrPut(song.id) { storage?.get(sourceKey(song))?.let { name -> LyricsSource.entries.firstOrNull { it.name == name } } }

    private fun sourceKey(song: SongItem) = storageKey(song).replaceFirst("lyrics.", "lyrics-source.")

    fun forget(song: SongItem) {
        cache.remove(song.id)
        storage?.set(storageKey(song), "")
    }

    fun forgetAll() = cache.clear()

    private fun storageKey(song: SongItem): String = "lyrics." + song.id.map { if (it.isLetterOrDigit() || it == '-') it else '_' }.joinToString("")

    private fun saved(song: SongItem): Lyrics? {
        val raw = storage?.get(storageKey(song))?.takeIf { it.isNotBlank() } ?: return null
        if (raw.startsWith(PLAIN_MARK)) return Lyrics.Plain(raw.removePrefix(PLAIN_MARK))
        return runCatching { Lyrics.Synced(storedJson.decodeFromString(storedLines, raw)) }.getOrNull()
    }

    /** Keeps lyrics chosen or written by the person. */
    fun keep(
        song: SongItem,
        lyrics: Lyrics,
    ) {
        cache[song.id] = lyrics
        rememberOrigin(song, lyrics)
        when (lyrics) {
            is Lyrics.Synced -> storage?.set(storageKey(song), storedJson.encodeToString(storedLines, lyrics.lines))
            is Lyrics.Plain -> storage?.set(storageKey(song), PLAIN_MARK + lyrics.text)
            Lyrics.Instrumental -> Unit
        }
    }

    /** How much earlier (positive) or later (negative) the lines of this song come. */
    fun offsetMs(song: SongItem): Long = storage?.get(offsetKey(song))?.toLongOrNull() ?: 0L

    fun setOffsetMs(
        song: SongItem,
        offsetMs: Long,
    ) {
        storage?.set(offsetKey(song), if (offsetMs == 0L) "" else offsetMs.toString())
    }

    private fun offsetKey(song: SongItem) = storageKey(song).replaceFirst("lyrics.", "lyrics-offset.")

    private suspend fun fetch(
        source: LyricsSource,
        song: SongItem,
        title: String,
        artist: String,
    ): Lyrics? {
        val album = song.album?.name
        val duration = song.duration
        val isYouTube = VIDEO_ID.matches(song.id)
        val lyrics =
            when (source) {
                LyricsSource.LRCLIB -> exact(title, artist, album, duration)?.toLyrics() ?: search(title, artist, duration)?.toLyrics()
                LyricsSource.LRC_RED -> lrcRed.fetch(title, artist, duration)
                LyricsSource.BINI -> bini.fetch(title, artist, album, duration)
                LyricsSource.BETTER -> betterLyrics.fetch(title, artist, album, duration)
                LyricsSource.BETTER_PORTATO -> betterLyrics.fetch(title, artist, album, duration, BetterLyricsSource.PORTATO_PATH)
                LyricsSource.YOULY_PLUS -> youLyPlus.fetch(title, artist, album, duration)
                LyricsSource.UNISON -> unison.fetch(title, artist, album, duration)
                LyricsSource.SIMPMUSIC -> if (isYouTube) simpMusic(song.id, duration) else null
                LyricsSource.KUGOU -> kuGou.fetch(title, artist, duration)
                LyricsSource.YOUTUBE -> if (isYouTube) youTubeMusic(song.id) else null
            }
        return from(source, lyrics)
    }

    /** Everything the sources know for a title and an artist typed by hand. */
    suspend fun findAll(
        song: SongItem,
        title: String,
        artist: String,
    ): List<FoundLyrics> =
        coroutineScope {
            LyricsSource.entries
                .map { source -> async { withTimeoutOrNull(MANUAL_SEARCH_MS) { attempt { fetch(source, song, title, artist) } }?.let { FoundLyrics(source, it) } } }
                .awaitAll()
                .filterNotNull()
                .filter { it.lyrics.asText().isNotBlank() }
        }

    suspend fun lyricsFor(
        song: SongItem,
        wordByWord: Boolean = true,
    ): Lyrics? {
        if (cache.containsKey(song.id)) return cache[song.id]
        saved(song)?.let {
            cache[song.id] = it
            return it
        }
        if (song.isPodcast) return transcriptOf(song)
        val title = cleanTitle(song.title)
        val artist = song.artists.firstOrNull()?.name.orEmpty()
        val duration = song.duration
        val isYouTube = VIDEO_ID.matches(song.id)
        firstSource?.takeIf { it !in offSources }?.let { source ->
            val wanted = withTimeoutOrNull(TIMED_SOURCE_MS) { attempt { fetch(source, song, title, artist) } }
            if (wanted is Lyrics.Synced) {
                keep(song, wanted)
                return wanted
            }
        }
        val result =
            coroutineScope {
                val timed = if (wordByWord) timedSources(title, artist, song.album?.name, duration).map { async { withTimeoutOrNull(TIMED_SOURCE_MS) { attempt(it) } } } else emptyList()
                val usual =
                    (if (on(LyricsSource.LRCLIB)) attempt { from(LyricsSource.LRCLIB, exact(title, artist, song.album?.name, duration)?.toLyrics()) } else null)
                        ?: (if (isYouTube && on(LyricsSource.SIMPMUSIC)) attempt { from(LyricsSource.SIMPMUSIC, simpMusic(song.id, duration)) } else null)
                        ?: (if (on(LyricsSource.LRCLIB)) attempt { from(LyricsSource.LRCLIB, search(title, artist, duration)?.toLyrics()) } else null)
                val candidates = timed.awaitAll().filterIsInstance<Lyrics.Synced>()
                val reference = if (candidates.isEmpty()) null else usual ?: if (isYouTube) attempt { youTubeMusic(song.id) } else null
                choose(usual, reference, candidates) ?: lastResort(song, title, artist, duration, isYouTube)
            }
        cache[song.id] = result
        if (result != null) rememberOrigin(song, result)
        if (result is Lyrics.Synced) storage?.set(storageKey(song), storedJson.encodeToString(storedLines, result.lines))
        return result
    }

    /** What is said in an episode. The lyrics sources would answer with a song of the same name. */
    private suspend fun transcriptOf(song: SongItem): Lyrics? {
        // YouTube does not give the captions of its episodes.
        if (!song.id.isPodcastMediaId()) return null
        val text = PodcastLibrary.directory.transcript(song.id, song.artists.firstOrNull()?.id.orEmpty())?.lyrics
        val lyrics = text?.takeIf { it.isNotBlank() }?.let { raw -> LrcParser.parse(raw).takeIf { it.isNotEmpty() }?.let(Lyrics::Synced) ?: Lyrics.Plain(raw) }
        // Nothing found can be a bad connection: the next opening asks again.
        if (lyrics != null) cache[song.id] = lyrics
        if (lyrics is Lyrics.Synced) storage?.set(storageKey(song), storedJson.encodeToString(storedLines, lyrics.lines))
        return lyrics
    }

    private fun timedSources(
        title: String,
        artist: String,
        album: String?,
        duration: Int?,
    ): List<suspend () -> Lyrics?> =
        listOf(
            LyricsSource.LRC_RED to suspend { lrcRed.fetch(title, artist, duration) },
            LyricsSource.BINI to suspend { bini.fetch(title, artist, album, duration) },
            LyricsSource.BETTER to suspend { betterLyrics.fetch(title, artist, album, duration) },
            LyricsSource.BETTER_PORTATO to suspend { betterLyrics.fetch(title, artist, album, duration, BetterLyricsSource.PORTATO_PATH) },
            LyricsSource.YOULY_PLUS to suspend { youLyPlus.fetch(title, artist, album, duration) },
            LyricsSource.UNISON to suspend { unison.fetch(title, artist, album, duration) },
        ).filter { on(it.first) }.map { (source, load) -> suspend { from(source, load()) } }

    private fun on(source: LyricsSource): Boolean = source !in offSources

    private suspend fun lastResort(
        song: SongItem,
        title: String,
        artist: String,
        duration: Int?,
        isYouTube: Boolean,
    ): Lyrics? {
        val official = if (isYouTube) attempt { from(LyricsSource.YOUTUBE, youTubeMusic(song.id)) } else null
        val officialText = (official as? Lyrics.Plain)?.text

        fun accepted(lyrics: Lyrics?): Lyrics? {
            val synced = lyrics as? Lyrics.Synced ?: return null
            return synced.takeIf { officialText == null || LyricsTitleMatch.sameLyrics(officialText, it.lines.joinToString("\n") { line -> line.text }) }
        }
        return accepted(if (on(LyricsSource.BETTER)) attempt { from(LyricsSource.BETTER, betterLyrics.fetch(title, artist, song.album?.name, duration)) } else null)
            ?: accepted(if (on(LyricsSource.KUGOU)) attempt { from(LyricsSource.KUGOU, kuGou.fetch(title, artist, duration)) } else null)
            ?: official.takeIf { on(LyricsSource.YOUTUBE) }
    }

    private suspend fun attempt(block: suspend () -> Lyrics?): Lyrics? =
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        }

    private suspend fun simpMusic(
        videoId: String,
        duration: Int?,
    ): Lyrics? {
        val response: HttpResponse =
            client.get("$SIMPMUSIC$videoId") {
                header("User-Agent", USER_AGENT)
            }
        if (!response.status.isSuccess()) return null
        val body = response.body<SimpMusicResponse>()
        if (!body.success) return null
        val target = duration ?: 0
        val track =
            body.data
                .filter { target <= 0 || abs(it.duration - target) <= 10 }
                .minByOrNull { abs(it.duration - target) }
                ?: return null
        val lines = track.syncedLyrics?.let(LrcParser::parse).orEmpty()
        if (lines.isNotEmpty()) return Lyrics.Synced(lines)
        return track.plainLyrics?.takeIf { it.isNotBlank() }?.let { Lyrics.Plain(it.trim()) }
    }

    private suspend fun youTubeMusic(videoId: String): Lyrics? {
        val endpoint = YouTube.next(WatchEndpoint(videoId = videoId)).getOrNull()?.lyricsEndpoint ?: return null
        val response = YouTube.innerTube.browse(WEB_REMIX, endpoint.browseId, endpoint.params).body<BrowseResponse>()
        val text =
            response.contents
                ?.sectionListRenderer
                ?.contents
                ?.firstOrNull()
                ?.musicDescriptionShelfRenderer
                ?.description
                ?.runs
                ?.joinToString("") { it.text }
        return text?.takeIf { it.isNotBlank() }?.let { Lyrics.Plain(it.trim()) }
    }

    private suspend fun exact(
        title: String,
        artist: String,
        album: String?,
        duration: Int?,
    ): LrcLibTrack? {
        if (artist.isBlank()) return null
        val response: HttpResponse =
            client.get("$BASE/get") {
                header("User-Agent", USER_AGENT)
                parameter("track_name", title)
                parameter("artist_name", artist)
                if (!album.isNullOrBlank()) parameter("album_name", album)
                if (duration != null && duration > 0) parameter("duration", duration)
            }
        if (!response.status.isSuccess()) return null
        return response.body<LrcLibTrack>().takeIf { it.hasLyrics() }
    }

    private suspend fun search(
        title: String,
        artist: String,
        duration: Int?,
    ): LrcLibTrack? {
        val response: HttpResponse =
            client.get("$BASE/search") {
                header("User-Agent", USER_AGENT)
                parameter("track_name", title)
                if (artist.isNotBlank()) parameter("artist_name", artist)
            }
        if (!response.status.isSuccess()) return null
        return pickBest(response.body<List<LrcLibTrack>>(), duration, title, artist)
    }

    companion object {
        private const val MAX_ORIGINS = 60
        private const val TIMED_SOURCE_MS = 7_000L
        private const val MANUAL_SEARCH_MS = 12_000L
        private const val PLAIN_MARK = "text:"
        private val storedJson = Json { ignoreUnknownKeys = true }
        private val storedLines = ListSerializer(LyricLine.serializer())

        fun choose(
            usual: Lyrics?,
            reference: Lyrics?,
            candidates: List<Lyrics.Synced>,
        ): Lyrics? {
            if (usual is Lyrics.Instrumental) return usual
            val text =
                when (reference) {
                    is Lyrics.Synced -> reference.lines.joinToString("\n") { it.text }
                    is Lyrics.Plain -> reference.text
                    else -> null
                }
            val accepted = candidates.filter { text == null || LyricsTitleMatch.sameLyrics(text, it.lines.joinToString("\n") { line -> line.text }) }
            return accepted.firstOrNull { it.hasWords } ?: usual as? Lyrics.Synced ?: accepted.firstOrNull() ?: usual
        }

        private const val BASE = "https://lrclib.net/api"
        private const val SIMPMUSIC = "https://api-lyrics.simpmusic.org/v1/"
        private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
        private const val USER_AGENT = "OpenMusix iOS (https://github.com/sam73368/OpenMusix)"

        fun defaultClient(): HttpClient =
            HttpClient {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 12000
                    connectTimeoutMillis = 8000
                }
            }

        fun cleanTitle(title: String): String =
            title
                .replace(Regex("""\s*[(\[][^)\]]*(official|video|clip|audio|lyric|paroles|visuali[sz]er|remaster)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")
                .trim()

        fun pickBest(
            candidates: List<LrcLibTrack>,
            duration: Int?,
            title: String? = null,
            artist: String? = null,
        ): LrcLibTrack? {
            val usable =
                candidates.filter { track ->
                    track.hasLyrics() &&
                        (title == null || LyricsTitleMatch.titleMatches(title, track.trackName)) &&
                        (artist == null || LyricsTitleMatch.artistMatches(artist, track.artistName))
                }
            val closeEnough =
                if (duration == null || duration <= 0) {
                    usable
                } else {
                    usable.filter { it.duration == null || abs(it.duration - duration) <= 5 }
                }
            return closeEnough.firstOrNull { !it.syncedLyrics.isNullOrBlank() } ?: closeEnough.firstOrNull()
        }
    }
}

private fun LrcLibTrack.hasLyrics(): Boolean = instrumental || !syncedLyrics.isNullOrBlank() || !plainLyrics.isNullOrBlank()

private fun LrcLibTrack.toLyrics(): Lyrics? {
    if (instrumental) return Lyrics.Instrumental
    syncedLyrics?.takeIf { it.isNotBlank() }?.let { lrc ->
        val lines = LrcParser.parse(lrc)
        if (lines.isNotEmpty()) return Lyrics.Synced(lines)
    }
    return plainLyrics?.takeIf { it.isNotBlank() }?.let { Lyrics.Plain(it.trim()) }
}
