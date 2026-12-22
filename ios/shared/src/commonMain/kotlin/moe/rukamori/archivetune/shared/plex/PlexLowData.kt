/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.plex

import io.ktor.http.encodeURLParameter
import kotlin.random.Random

/** A track's file on the server. */
data class PlexFile(
    val partKey: String,
    val bitrateKbps: Int?,
)

/** What happened to the last song asked in reduced quality. */
enum class PlexReducedOutcome {
    NONE,
    USED,
    REFUSED,
}

/**
 * Lighter version of a Plex song, for the low-data mode on mobile data. The server converts it to
 * AAC over HLS, which AVPlayer reads and seeks natively (Android asks for MP3 instead).
 */
object PlexLowData {
    const val TARGET_KBPS = 128

    /** Under this, the file is already light: a conversion would only lose quality. */
    private const val WORTHWHILE_KBPS = 170

    fun isWorthwhile(file: PlexFile): Boolean = (file.bitrateKbps ?: 0) >= WORTHWHILE_KBPS

    fun newSession(): String = buildString { repeat(24) { append("0123456789abcdef"[Random.nextInt(16)]) } }

    /** Query shared by the decision and the stream. It carries the token: never log it. */
    fun query(
        clientId: String,
        token: String,
        ratingKey: String,
        session: String,
    ): String {
        val profile =
            "add-transcode-target(type=musicProfile&context=streaming&protocol=hls&container=mpegts&audioCodec=aac)" +
                "+add-limitation(scope=musicCodec&scopeName=aac&type=upperBound&name=audio.bitrate" +
                "&value=$TARGET_KBPS&isRequired=false)"
        return listOf(
            "path" to "/library/metadata/$ratingKey",
            "mediaIndex" to "0",
            "partIndex" to "0",
            "protocol" to "hls",
            "directPlay" to "0",
            "directStream" to "0",
            "location" to "cellular",
            "fastSeek" to "1",
            "offset" to "0",
            "session" to session,
            "X-Plex-Session-Identifier" to session,
            "X-Plex-Client-Identifier" to clientId,
            "X-Plex-Product" to PlexApi.PRODUCT,
            "X-Plex-Platform" to "iOS",
            "X-Plex-Client-Profile-Name" to "Generic",
            "X-Plex-Client-Profile-Extra" to profile,
            "X-Plex-Token" to token,
        ).joinToString("&") { (name, value) -> "$name=${value.encodeURLParameter()}" }
    }
}
