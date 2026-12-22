/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.sponsorblock

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.shared.discord.sha256
import moe.rukamori.archivetune.shared.listentogether.ListenTogether
import moe.rukamori.archivetune.shared.listentogether.LtRole
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.settings.SettingsStore
import kotlin.math.roundToLong

enum class SponsorBlockCategory(
    val apiValue: String,
    val label: String,
) {
    MUSIC_OFF_TOPIC("music_offtopic", "Passages sans musique ou hors sujet"),
    SPONSOR("sponsor", "Sponsors"),
    INTRO("intro", "Intro"),
    OUTRO("outro", "Outro"),
    SELF_PROMOTION("selfpromo", "Autopromotions"),
    PREVIEW("preview", "Aperçus"),
    FILLER("filler", "Remplissage"),
    INTERACTION("interaction", "Rappels d'abonnement"),
    HOOK("hook", "Accroches et salutations"),
}

data class SponsorBlockSegment(
    val startMs: Long,
    val endMs: Long,
)

@Serializable
private data class SponsorBlockVideo(
    @SerialName("videoID") val videoId: String,
    val segments: List<SponsorBlockRaw> = emptyList(),
)

@Serializable
private data class SponsorBlockRaw(
    val segment: List<Double> = emptyList(),
    val category: String = "",
    val actionType: String = "",
)

object SponsorBlock {
    const val DEFAULT_API_URL = "https://sponsor.ajay.app"
    private const val MIN_SEGMENT_MS = 100L
    private const val END_TOLERANCE_MS = 50L
    private const val MIN_SEEK_MS = 100L
    private const val MAX_SECONDS = 1_000_000.0
    private const val MAX_CACHE = 64

    private val videoIdPattern = Regex("^[A-Za-z0-9_-]{11}$")
    private val apiUrlPattern = Regex("^https://[A-Za-z0-9.-]+(:[0-9]+)?(/[A-Za-z0-9._~/-]*)?$")
    private val json =
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    private val cache = LinkedHashMap<String, List<SponsorBlockSegment>>()

    private val client by lazy {
        HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 10_000
                connectTimeoutMillis = 8_000
            }
        }
    }

    fun normalizeApiUrl(value: String): String? {
        val candidate = value.trim().ifEmpty { DEFAULT_API_URL }
        return candidate.takeIf(apiUrlPattern::matches)?.trimEnd('/')
    }

    fun hashPrefix(videoId: String): String =
        sha256(videoId.encodeToByteArray())
            .take(2)
            .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    fun parse(
        body: String,
        videoId: String,
        categories: Set<String>,
    ): List<SponsorBlockSegment> {
        val raw = json.decodeFromString<List<SponsorBlockVideo>>(body).firstOrNull { it.videoId == videoId }?.segments.orEmpty()
        val segments =
            raw
                .mapNotNull { item ->
                    val start = item.segment.getOrNull(0) ?: return@mapNotNull null
                    val end = item.segment.getOrNull(1) ?: return@mapNotNull null
                    if (item.actionType != "skip" || item.category !in categories) return@mapNotNull null
                    if (!start.isFinite() || !end.isFinite() || start < 0.0 || end <= start || end > MAX_SECONDS) return@mapNotNull null
                    SponsorBlockSegment((start * 1000).roundToLong(), (end * 1000).roundToLong()).takeIf { it.endMs - it.startMs >= MIN_SEGMENT_MS }
                }.sortedWith(compareBy({ it.startMs }, { it.endMs }))
        return segments.fold(emptyList()) { merged, segment ->
            val previous = merged.lastOrNull()
            if (previous != null && segment.startMs <= previous.endMs) {
                merged.dropLast(1) + previous.copy(endMs = maxOf(previous.endMs, segment.endMs))
            } else {
                merged + segment
            }
        }
    }

    suspend fun segments(
        videoId: String,
        categories: Set<String>,
        apiUrl: String,
    ): List<SponsorBlockSegment> {
        if (!videoIdPattern.matches(videoId) || categories.isEmpty()) return emptyList()
        val base = normalizeApiUrl(apiUrl) ?: DEFAULT_API_URL
        val ordered = SponsorBlockCategory.entries.map { it.apiValue }.filter { it in categories }
        val key = "$base|$videoId|$ordered"
        cache[key]?.let { return it }
        val response =
            client.get("$base/api/skipSegments/${hashPrefix(videoId)}") {
                parameter("categories", ordered.joinToString(",", "[", "]") { "\"$it\"" })
                parameter("actionTypes", "[\"skip\"]")
                parameter("service", "YouTube")
            }
        val result =
            when {
                response.status == HttpStatusCode.NotFound -> emptyList()
                response.status.isSuccess() -> parse(response.bodyAsText(), videoId, categories)
                else -> return emptyList()
            }
        cache[key] = result
        while (cache.size > MAX_CACHE) cache.remove(cache.keys.first())
        return result
    }

    fun skipTarget(
        positionMs: Long,
        durationMs: Long,
        segments: List<SponsorBlockSegment>,
    ): Long? {
        val segment = segments.firstOrNull { positionMs >= it.startMs && positionMs < it.endMs - END_TOLERANCE_MS } ?: return null
        val target = if (durationMs > 0) segment.endMs.coerceAtMost(durationMs) else segment.endMs
        return target.takeIf { it - positionMs >= MIN_SEEK_MS }
    }

    fun start(
        scope: CoroutineScope,
        player: PlayerController,
        settings: SettingsStore,
    ) {
        scope.launch {
            combine(settings.settings, player.queue, player.currentIndex) { current, queue, index ->
                val categories = if (current.sponsorBlock) current.sponsorCategories.toSet() else emptySet()
                Triple(queue.getOrNull(index)?.id, categories, current.sponsorApiUrl)
            }.distinctUntilChanged()
                .collectLatest { (songId, categories, apiUrl) ->
                    if (songId == null || categories.isEmpty()) return@collectLatest
                    val segments =
                        try {
                            segments(songId, categories, apiUrl)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Throwable) {
                            emptyList()
                        }
                    if (segments.isNotEmpty()) monitor(player, songId, segments)
                }
        }
    }

    private suspend fun monitor(
        player: PlayerController,
        songId: String,
        segments: List<SponsorBlockSegment>,
    ) {
        var skippedTo: Long? = null
        while (player.currentSong?.id == songId) {
            if (!player.isPlaying.value || player.isBuffering.value || ListenTogether.shared?.role?.value == LtRole.GUEST) {
                delay(750)
                continue
            }
            val target = skipTarget(player.positionMs.value, player.durationMs.value, segments)
            if (target == null) {
                skippedTo = null
            } else if (target != skippedTo) {
                skippedTo = target
                player.seekTo(target)
            }
            delay(200)
        }
    }
}
