/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.shazam

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlin.random.Random
import kotlin.time.Clock

class ShazamException(
    val noMatch: Boolean,
    message: String,
) : Exception(message)

object Shazam {
    private const val MAX_RETRIES = 3
    private const val MIN_REQUEST_INTERVAL_MS = 1_000L

    private val json =
        Json {
            isLenient = true
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    private val mutex = Mutex()
    private var lastRequestAt = 0L

    private val client by lazy {
        HttpClient {
            expectSuccess = false
            install(HttpTimeout) { requestTimeoutMillis = 30_000 }
        }
    }

    private val userAgents =
        listOf(
            "Dalvik/2.1.0 (Linux; U; Android 5.0.2; VS980 4G Build/LRX22G)",
            "Dalvik/1.6.0 (Linux; U; Android 4.4.2; SM-T210 Build/KOT49H)",
            "Dalvik/2.1.0 (Linux; U; Android 5.1.1; SM-P905V Build/LMY47X)",
            "Dalvik/2.1.0 (Linux; U; Android 6.0.1; SM-G920F Build/MMB29K)",
            "Dalvik/2.1.0 (Linux; U; Android 5.0; SM-G900F Build/LRX21T)",
        )

    private val timezones = listOf("Europe/Paris", "Europe/London", "America/New_York", "America/Los_Angeles", "Asia/Tokyo", "Asia/Dubai")

    private fun now(): Long = Clock.System.now().toEpochMilliseconds()

    private fun uuid(): String {
        val bytes = Random.nextBytes(16)
        bytes[6] = ((bytes[6].toInt() and 0x0f) or 0x40).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3f) or 0x80).toByte()
        val hex = bytes.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
    }

    suspend fun recognize(
        signature: String,
        sampleDurationMs: Long,
    ): Result<RecognitionResult> =
        mutex.withLock {
            var last: Exception? = null
            for (attempt in 0 until MAX_RETRIES) {
                val wait = MIN_REQUEST_INTERVAL_MS - (now() - lastRequestAt)
                if (wait > 0) delay(wait)
                lastRequestAt = now()
                try {
                    return@withLock Result.success(perform(signature, sampleDurationMs))
                } catch (e: ShazamException) {
                    return@withLock Result.failure(e)
                } catch (e: Exception) {
                    last = e
                    if (e.message?.contains("429") != true) return@withLock Result.failure(e)
                    delay(2_000L shl attempt)
                }
            }
            Result.failure(last ?: Exception("Reconnaissance impossible"))
        }

    private suspend fun perform(
        signature: String,
        sampleDurationMs: Long,
    ): RecognitionResult {
        val timestamp = now() / 1000
        val request =
            ShazamRequestJson(
                geolocation =
                    ShazamRequestJson.Geolocation(
                        altitude = Random.nextDouble() * 400 + 100,
                        latitude = Random.nextDouble() * 180 - 90,
                        longitude = Random.nextDouble() * 360 - 180,
                    ),
                signature = ShazamRequestJson.Signature(samplems = sampleDurationMs, timestamp = timestamp, uri = signature),
                timestamp = timestamp,
                timezone = timezones.random(),
            )
        val response =
            client.post("https://amp.shazam.com/discovery/v5/en/US/android/-/tag/${uuid().uppercase()}/${uuid()}") {
                parameter("sync", "true")
                parameter("webv3", "true")
                parameter("sampling", "true")
                parameter("connected", "")
                parameter("shazamapiversion", "v3")
                parameter("sharehub", "true")
                parameter("video", "v3")
                header("User-Agent", userAgents.random())
                header("Content-Language", "en_US")
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(ShazamRequestJson.serializer(), request))
            }
        val status = response.status.value
        if (!response.status.isSuccess()) {
            when (status) {
                404 -> throw ShazamException(true, "Aucune chanson reconnue")
                429 -> throw Exception("429")
                else -> throw Exception("Shazam ne répond pas (erreur $status)")
            }
        }
        val body = json.decodeFromString(ShazamResponseJson.serializer(), response.bodyAsText())
        return body.toResult() ?: throw ShazamException(true, "Aucune chanson reconnue")
    }

    fun ShazamResponseJson.toResult(): RecognitionResult? {
        val track = this.track ?: return null
        val metadata = track.sections?.find { it?.type == "SONG" }?.metadata
        val youtubeUri =
            track.hub
                ?.options
                ?.find { it?.type?.contains("video", ignoreCase = true) == true }
                ?.actions
                ?.firstOrNull()
                ?.uri
        return RecognitionResult(
            trackId = track.key ?: tagid ?: "",
            title = track.title ?: "",
            artist = track.subtitle ?: "",
            album = metadata?.find { it?.title == "Album" }?.text,
            coverArtUrl = track.images?.coverart,
            coverArtHqUrl = track.images?.coverarthq,
            genre = track.genres?.primary,
            releaseDate = metadata?.find { it?.title == "Released" }?.text,
            label = metadata?.find { it?.title == "Label" }?.text,
            lyrics = track.sections?.find { it?.type == "LYRICS" }?.text,
            shazamUrl = track.url,
            appleMusicUrl =
                track.hub
                    ?.options
                    ?.firstOrNull { it?.providername?.contains("apple", ignoreCase = true) == true }
                    ?.actions
                    ?.firstOrNull()
                    ?.uri,
            spotifyUrl = track.hub?.providers?.find { it?.caption?.contains("spotify", ignoreCase = true) == true }?.actions?.firstOrNull()?.uri,
            isrc = track.isrc,
            youtubeVideoId =
                youtubeUri?.let { uri ->
                    uri.substringAfterLast("v=", "").takeIf { it.isNotEmpty() }
                        ?: uri.substringAfterLast("/", "").takeIf { it.isNotEmpty() && it.length == 11 }
                },
        )
    }
}
