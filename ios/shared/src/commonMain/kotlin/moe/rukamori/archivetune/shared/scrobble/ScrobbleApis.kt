/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.scrobble

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Parameters
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

@kotlinx.serialization.Serializable
data class ScrobbleTrack(
    val artist: String,
    val allArtists: String,
    val title: String,
    val album: String?,
    val durationSec: Int?,
)

class ScrobbleException(
    val code: Int,
    message: String,
) : Exception(message)

class LastFmApi(
    private val apiKey: String = LASTFM_API_KEY,
    private val secret: String = LASTFM_SECRET,
    private val endpoint: String = "https://ws.audioscrobbler.com/2.0/",
) {
    private val client =
        HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 20_000
                connectTimeoutMillis = 10_000
            }
            expectSuccess = false
        }

    fun signedParams(
        method: String,
        sessionKey: String? = null,
        extra: Map<String, String> = emptyMap(),
    ): Map<String, String> {
        val params =
            buildMap {
                put("method", method)
                put("api_key", apiKey)
                sessionKey?.let { put("sk", it) }
                putAll(extra)
            }
        val toSign = params.entries.sortedBy { it.key }.joinToString("") { it.key + it.value } + secret
        return params + ("api_sig" to md5Hex(toSign))
    }

    private suspend fun call(
        method: String,
        sessionKey: String? = null,
        extra: Map<String, String> = emptyMap(),
    ): JsonObject {
        val params = signedParams(method, sessionKey, extra)
        val response =
            client.submitForm(
                url = endpoint,
                formParameters =
                    Parameters.build {
                        params.forEach { (key, value) -> append(key, value) }
                        append("format", "json")
                    },
            ) {
                header("User-Agent", "OpenMusix iOS (https://github.com/sam73368/OpenMusix)")
            }
        val text = response.bodyAsText()
        val body = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
        val error = body?.get("error")?.jsonPrimitive?.intOrNull
        if (error != null) {
            throw ScrobbleException(error, body["message"]?.jsonPrimitive?.contentOrNull ?: "Erreur Last.fm $error")
        }
        if (!response.status.isSuccess() || body == null) {
            throw ScrobbleException(response.status.value, "Last.fm a répondu ${response.status.value}")
        }
        return body
    }

    suspend fun mobileSession(
        username: String,
        password: String,
    ): Pair<String, String> {
        val session = call("auth.getMobileSession", extra = mapOf("username" to username, "password" to password))["session"]?.jsonObject
        val name = session?.get("name")?.jsonPrimitive?.contentOrNull
        val key = session?.get("key")?.jsonPrimitive?.contentOrNull
        if (name == null || key == null) throw ScrobbleException(0, "Réponse Last.fm inattendue")
        return name to key
    }

    suspend fun nowPlaying(
        sessionKey: String,
        track: ScrobbleTrack,
    ) {
        call(
            "track.updateNowPlaying",
            sessionKey,
            buildMap {
                put("artist", track.artist)
                put("track", track.title)
                track.album?.let { put("album", it) }
                track.durationSec?.let { put("duration", it.toString()) }
            },
        )
    }

    suspend fun scrobble(
        sessionKey: String,
        track: ScrobbleTrack,
        timestampSec: Long,
    ) {
        call(
            "track.scrobble",
            sessionKey,
            buildMap {
                put("artist[0]", track.artist)
                put("track[0]", track.title)
                put("timestamp[0]", timestampSec.toString())
                track.album?.let { put("album[0]", it) }
                track.durationSec?.let { put("duration[0]", it.toString()) }
            },
        )
    }

    companion object {
        const val LASTFM_API_KEY = "e2c8e7a67eaeb0fe5a71ee539a34641a"
        const val LASTFM_SECRET = "94b5c6aa634e459defedbf8180625e8a"
    }
}

class ListenBrainzApi(
    private val baseUrl: String = "https://api.listenbrainz.org",
) {
    private val client =
        HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 20_000
                connectTimeoutMillis = 10_000
            }
            expectSuccess = false
        }

    suspend fun validate(token: String): String {
        val response = client.get("$baseUrl/1/validate-token") { header("Authorization", "Token $token") }
        val body = runCatching { Json.parseToJsonElement(response.bodyAsText()).jsonObject }.getOrNull()
        val valid = body?.get("valid")?.jsonPrimitive?.booleanOrNull == true
        val user = body?.get("user_name")?.jsonPrimitive?.contentOrNull
        if (!valid || user == null) throw ScrobbleException(response.status.value, "Jeton ListenBrainz refusé")
        return user
    }

    fun listenBody(
        track: ScrobbleTrack,
        listenedAtSec: Long?,
    ): String =
        buildJsonObject {
            put("listen_type", if (listenedAtSec == null) "playing_now" else "single")
            put(
                "payload",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            listenedAtSec?.let { put("listened_at", it) }
                            put(
                                "track_metadata",
                                buildJsonObject {
                                    put("artist_name", track.allArtists)
                                    put("track_name", track.title)
                                    track.album?.let { put("release_name", it) }
                                    put(
                                        "additional_info",
                                        buildJsonObject {
                                            track.durationSec?.let { put("duration_ms", it * 1000L) }
                                            put("submission_client", JsonPrimitive("OpenMusix iOS"))
                                        },
                                    )
                                },
                            )
                        },
                    )
                },
            )
        }.toString()

    suspend fun submit(
        token: String,
        track: ScrobbleTrack,
        listenedAtSec: Long?,
    ) {
        val response =
            client.post("$baseUrl/1/submit-listens") {
                header("Authorization", "Token $token")
                contentType(ContentType.Application.Json)
                setBody(listenBody(track, listenedAtSec))
            }
        if (!response.status.isSuccess()) {
            throw ScrobbleException(response.status.value, "ListenBrainz a répondu ${response.status.value}")
        }
    }
}
