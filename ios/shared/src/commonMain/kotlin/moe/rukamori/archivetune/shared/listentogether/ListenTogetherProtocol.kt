/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.listentogether

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64

object LtTypes {
    const val CREATE_ROOM = "create_room"
    const val JOIN_ROOM = "join_room"
    const val LEAVE_ROOM = "leave_room"
    const val APPROVE_JOIN = "approve_join"
    const val REJECT_JOIN = "reject_join"
    const val PLAYBACK_ACTION = "playback_action"
    const val BUFFER_READY = "buffer_ready"
    const val KICK_USER = "kick_user"
    const val TRANSFER_HOST = "transfer_host"
    const val PING = "ping"
    const val CHAT = "chat"
    const val REQUEST_SYNC = "request_sync"
    const val RECONNECT = "reconnect"
    const val SUGGEST_TRACK = "suggest_track"
    const val APPROVE_SUGGESTION = "approve_suggestion"
    const val REJECT_SUGGESTION = "reject_suggestion"

    const val ROOM_CREATED = "room_created"
    const val JOIN_REQUEST = "join_request"
    const val JOIN_APPROVED = "join_approved"
    const val JOIN_REJECTED = "join_rejected"
    const val USER_JOINED = "user_joined"
    const val USER_LEFT = "user_left"
    const val SYNC_PLAYBACK = "sync_playback"
    const val BUFFER_WAIT = "buffer_wait"
    const val BUFFER_COMPLETE = "buffer_complete"
    const val ERROR = "error"
    const val PONG = "pong"
    const val HOST_CHANGED = "host_changed"
    const val KICKED = "kicked"
    const val SYNC_STATE = "sync_state"
    const val RECONNECTED = "reconnected"
    const val USER_RECONNECTED = "user_reconnected"
    const val USER_DISCONNECTED = "user_disconnected"
    const val SUGGESTION_RECEIVED = "suggestion_received"
    const val SUGGESTION_APPROVED = "suggestion_approved"
    const val SUGGESTION_REJECTED = "suggestion_rejected"
}

object LtActions {
    const val PLAY = "play"
    const val PAUSE = "pause"
    const val SEEK = "seek"
    const val SKIP_NEXT = "skip_next"
    const val SKIP_PREV = "skip_prev"
    const val CHANGE_TRACK = "change_track"
    const val QUEUE_ADD = "queue_add"
    const val QUEUE_REMOVE = "queue_remove"
    const val QUEUE_CLEAR = "queue_clear"
    const val SYNC_QUEUE = "sync_queue"
    const val SET_VOLUME = "set_volume"
}

@Serializable
data class LtMessage(
    val type: String,
    val payload: JsonElement? = null,
)

@Serializable
data class TrackInfo(
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val duration: Long,
    val thumbnail: String? = null,
    @SerialName("suggested_by") val suggestedBy: String? = null,
)

@Serializable
data class UserInfo(
    @SerialName("user_id") val userId: String,
    val username: String,
    @SerialName("is_host") val isHost: Boolean,
    @SerialName("is_connected") val isConnected: Boolean = true,
    @SerialName("avatar_index") val avatarIndex: Int = 0,
)

@Serializable
data class RoomState(
    @SerialName("room_code") val roomCode: String,
    @SerialName("host_id") val hostId: String,
    val users: List<UserInfo>,
    @SerialName("current_track") val currentTrack: TrackInfo? = null,
    @SerialName("is_playing") val isPlaying: Boolean,
    val position: Long,
    @SerialName("last_update") val lastUpdate: Long,
    val volume: Float = 1f,
    val queue: List<TrackInfo> = emptyList(),
)

@Serializable
data class CreateRoomPayload(
    val username: String,
    @SerialName("avatar_index") val avatarIndex: Int = 0,
)

@Serializable
data class JoinRoomPayload(
    @SerialName("room_code") val roomCode: String,
    val username: String,
    @SerialName("avatar_index") val avatarIndex: Int = 0,
)

@Serializable
data class UserIdPayload(
    @SerialName("user_id") val userId: String,
    val reason: String? = null,
)

@Serializable
data class PlaybackActionPayload(
    val action: String,
    @SerialName("track_id") val trackId: String? = null,
    val position: Long? = null,
    @SerialName("track_info") val trackInfo: TrackInfo? = null,
    @SerialName("insert_next") val insertNext: Boolean? = null,
    val queue: List<TrackInfo>? = null,
    @SerialName("queue_title") val queueTitle: String? = null,
    val volume: Float? = null,
    @SerialName("server_time") val serverTime: Long? = null,
)

@Serializable
data class TrackIdPayload(
    @SerialName("track_id") val trackId: String,
)

@Serializable
data class TransferHostPayload(
    @SerialName("new_host_id") val newHostId: String,
)

@Serializable
data class RepliedMessage(
    val username: String,
    val message: String,
)

@Serializable
data class ChatPayload(
    val message: String,
    @SerialName("reply_to") val replyTo: RepliedMessage? = null,
)

@Serializable
data class SuggestTrackPayload(
    @SerialName("track_info") val trackInfo: TrackInfo,
)

@Serializable
data class SuggestionIdPayload(
    @SerialName("suggestion_id") val suggestionId: String,
    val reason: String? = null,
)

@Serializable
data class SuggestionReceivedPayload(
    @SerialName("suggestion_id") val suggestionId: String,
    @SerialName("from_user_id") val fromUserId: String,
    @SerialName("from_username") val fromUsername: String,
    @SerialName("track_info") val trackInfo: TrackInfo,
)

@Serializable
data class SuggestionApprovedPayload(
    @SerialName("suggestion_id") val suggestionId: String,
    @SerialName("track_info") val trackInfo: TrackInfo? = null,
)

@Serializable
data class RoomCreatedPayload(
    @SerialName("room_code") val roomCode: String,
    @SerialName("user_id") val userId: String,
    @SerialName("session_token") val sessionToken: String,
)

@Serializable
data class JoinRequestPayload(
    @SerialName("user_id") val userId: String,
    val username: String,
    @SerialName("avatar_index") val avatarIndex: Int = 0,
)

@Serializable
data class JoinApprovedPayload(
    @SerialName("room_code") val roomCode: String,
    @SerialName("user_id") val userId: String,
    @SerialName("session_token") val sessionToken: String,
    val state: RoomState,
)

@Serializable
data class ReasonPayload(
    val reason: String = "",
)

@Serializable
data class UserEventPayload(
    @SerialName("user_id") val userId: String,
    val username: String = "",
    @SerialName("avatar_index") val avatarIndex: Int = 0,
)

@Serializable
data class BufferWaitPayload(
    @SerialName("track_id") val trackId: String,
    @SerialName("waiting_for") val waitingFor: List<String> = emptyList(),
)

@Serializable
data class ErrorPayload(
    val code: String,
    val message: String = "",
)

@Serializable
data class ChatMessagePayload(
    @SerialName("user_id") val userId: String,
    val username: String,
    val message: String,
    val timestamp: Long = 0L,
    @SerialName("reply_to") val replyTo: RepliedMessage? = null,
    @SerialName("shared_track") val sharedTrack: TrackInfo? = null,
    @SerialName("gif_url") val gifUrl: String? = null,
    @SerialName("gif_width") val gifWidth: Int = 0,
    @SerialName("gif_height") val gifHeight: Int = 0,
)

@Serializable
data class ChatControlEvent(
    val action: String,
    @SerialName("target_timestamp") val targetTimestamp: Long? = null,
    @SerialName("target_user_id") val targetUserId: String? = null,
    val emoji: String? = null,
    val text: String? = null,
    val volume: Float? = null,
    val position: Long? = null,
    val track: TrackInfo? = null,
    val queue: List<TrackInfo>? = null,
    val users: List<String>? = null,
    val requests: List<JoinRequestPayload>? = null,
    val suggestions: List<SuggestionReceivedPayload>? = null,
) {
    companion object {
        const val TYPING = "typing"
        const val REACT = "react"
        const val UNREACT = "unreact"
        const val EDIT = "edit"
        const val DELETE = "delete"
        const val PIN = "pin"
        const val UNPIN = "unpin"
        const val ROOM_NAME = "room_name"
        const val VOLUME = "volume"
        const val SET_VOLUME = "set_volume"
        const val CO_HOSTS = "co_hosts"
        const val CO_HOST_INBOX = "co_host_inbox"
        const val HOST_COMMAND = "host_command"
    }
}

@Serializable
data class SharedGif(
    @SerialName("gif_url") val url: String,
    @SerialName("gif_width") val width: Int = 0,
    @SerialName("gif_height") val height: Int = 0,
    val mentions: List<String> = emptyList(),
)

@Serializable
data class MentionEnvelope(
    val mentions: List<String>,
)

@Serializable
data class HostChangedPayload(
    @SerialName("new_host_id") val newHostId: String,
    @SerialName("new_host_name") val newHostName: String = "",
)

@Serializable
data class SyncStatePayload(
    @SerialName("current_track") val currentTrack: TrackInfo? = null,
    @SerialName("is_playing") val isPlaying: Boolean,
    val position: Long,
    @SerialName("last_update") val lastUpdate: Long = 0L,
    val queue: List<TrackInfo>? = null,
    val volume: Float? = null,
)

@Serializable
data class ReconnectPayload(
    @SerialName("session_token") val sessionToken: String,
)

@Serializable
data class ReconnectedPayload(
    @SerialName("room_code") val roomCode: String,
    @SerialName("user_id") val userId: String,
    val state: RoomState,
    @SerialName("is_host") val isHost: Boolean,
)

@Serializable
data class LtServer(
    val name: String,
    val url: String,
    val location: String,
    val protobuf: Boolean = false,
)

object LtServers {
    val servers: List<LtServer> =
        listOf(
            LtServer("Hugging Face Sync", "wss://devilmi-vivi-music-listen-together.hf.space", "Global"),
            LtServer("ViviMusic Sync Server", "wss://vivimusic-listen-together.onrender.com", "USA"),
            LtServer("The Meowery", "wss://metroserverx.meowery.eu/ws", "Pologne", protobuf = true),
        )

    val defaultUrl: String = servers.first().url

    /** The page that opens a room, null when the server has none. */
    fun inviteLink(
        url: String,
        code: String,
    ): String? = if (usesProtobuf(url)) null else "https://${url.substringAfter("://").substringBefore('/')}/listen?code=$code"

    fun usesProtobuf(url: String): Boolean = servers.firstOrNull { it.url == url }?.protobuf == true
}

object LtCodec {
    val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
            encodeDefaults = true
        }

    private val envelopeJson =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
            explicitNulls = false
        }

    fun <T> encode(
        type: String,
        serializer: KSerializer<T>,
        payload: T,
    ): String = json.encodeToString(LtMessage.serializer(), LtMessage(type, json.encodeToJsonElement(serializer, payload)))

    fun encode(type: String): String = json.encodeToString(LtMessage.serializer(), LtMessage(type, null))

    fun decode(text: String): LtMessage? =
        runCatching {
            val obj = json.parseToJsonElement(text).jsonObject
            LtMessage(obj["type"]?.jsonPrimitive?.content ?: return null, obj["payload"])
        }.getOrNull()

    fun <T> payload(
        message: LtMessage,
        serializer: KSerializer<T>,
    ): T? = message.payload?.takeIf { it is JsonObject }?.let { runCatching { json.decodeFromJsonElement(serializer, it) }.getOrNull() }

    const val CONTROL_PREFIX = "\u200B[LTC:"
    const val TRACK_PREFIX = "\u200B[LTS:"
    const val GIF_PREFIX = "\u200B[LTG:"
    const val AVATAR_PREFIX = "\u200B[LTA:"
    const val REPLY_PREFIX = "\u200B[RPLY:"
    const val SUFFIX = "]\u200B"
    const val MAX_AVATAR_BYTES = 96 * 1024
    const val CUSTOM_AVATAR_INDEX = 14

    private fun envelope(
        message: String,
        prefix: String,
    ): Pair<String, String>? {
        if (!message.startsWith(prefix)) return null
        val end = message.indexOf(SUFFIX, prefix.length)
        if (end <= prefix.length) return null
        val decoded = runCatching { Base64.decode(message.substring(prefix.length, end)).decodeToString() }.getOrNull() ?: return null
        return decoded to message.substring(end + SUFFIX.length)
    }

    private fun wrap(
        prefix: String,
        content: String,
    ): String = prefix + Base64.encode(content.encodeToByteArray()) + SUFFIX

    fun isHidden(message: String): Boolean = message.startsWith(AVATAR_PREFIX) || message.startsWith(CONTROL_PREFIX)

    fun controlOf(message: String): ChatControlEvent? =
        envelope(message, CONTROL_PREFIX)?.let { (body, _) -> runCatching { envelopeJson.decodeFromString(ChatControlEvent.serializer(), body) }.getOrNull() }

    fun control(event: ChatControlEvent): String = wrap(CONTROL_PREFIX, envelopeJson.encodeToString(ChatControlEvent.serializer(), event))

    fun avatar(base64: String): String = AVATAR_PREFIX + base64 + SUFFIX

    fun avatarOf(message: String): ByteArray? {
        if (!message.startsWith(AVATAR_PREFIX)) return null
        val end = message.indexOf(SUFFIX, AVATAR_PREFIX.length)
        if (end <= AVATAR_PREFIX.length) return null
        return avatarBytes(message.substring(AVATAR_PREFIX.length, end))
    }

    fun avatarBytes(base64: String): ByteArray? = runCatching { Base64.decode(base64) }.getOrNull()?.takeIf { it.size in 1..MAX_AVATAR_BYTES }

    fun unwrapChat(raw: ChatMessagePayload): ChatMessagePayload {
        var payload = raw
        envelope(payload.message, REPLY_PREFIX)?.let { (body, rest) ->
            val parts = body.split("|", limit = 2)
            if (parts.size == 2) payload = payload.copy(message = rest, replyTo = RepliedMessage(parts[0], parts[1]))
        }
        envelope(payload.message, TRACK_PREFIX)?.let { (body, rest) ->
            runCatching { envelopeJson.decodeFromString(TrackInfo.serializer(), body) }.getOrNull()?.let { track ->
                payload = payload.copy(message = rest, sharedTrack = track)
            }
        }
        envelope(payload.message, GIF_PREFIX)?.let { (body, rest) ->
            val gif = runCatching { envelopeJson.decodeFromString(SharedGif.serializer(), body) }.getOrNull()
            payload = payload.copy(message = rest, gifUrl = gif?.url, gifWidth = gif?.width ?: 0, gifHeight = gif?.height ?: 0)
        }
        return payload.copy(gifUrl = payload.gifUrl?.takeIf { it.startsWith("https://") })
    }

    private const val MENTION_LONGEST = 32

    private fun isMentionLetter(char: Char): Boolean = char.isLetterOrDigit() || char == '_' || char == '-'

    fun mentionRanges(text: String): List<IntRange> =
        text.indices
            .filter { text[it] == '@' }
            .mapNotNull { at ->
                val length = text.substring(at + 1).takeWhile(::isMentionLetter).length.coerceAtMost(MENTION_LONGEST)
                if (length >= 2) at..(at + length) else null
            }

    fun mentionsIn(text: String): List<String> = mentionRanges(text).map { text.substring(it.first + 1, it.last + 1) }.distinct()

    fun isMentioned(
        text: String,
        username: String,
    ): Boolean = username.isNotBlank() && mentionsIn(text).any { it.equals(username.trim(), ignoreCase = true) }

    fun mentionBeingTyped(draft: String): String? {
        val start = draft.lastIndexOf('@')
        if (start < 0 || (start > 0 && !draft[start - 1].isWhitespace())) return null
        return draft.substring(start + 1).takeIf { token -> token.all(::isMentionLetter) }
    }

    fun wrapChat(
        text: String,
        replyTo: RepliedMessage?,
        sharedTrack: TrackInfo?,
        gif: SharedGif? = null,
    ): String {
        var message = text
        val mentions = mentionsIn(text)
        if (gif != null) {
            message = wrap(GIF_PREFIX, envelopeJson.encodeToString(SharedGif.serializer(), gif.copy(mentions = mentions))) + message
        } else if (mentions.isNotEmpty()) {
            message = wrap(GIF_PREFIX, envelopeJson.encodeToString(MentionEnvelope.serializer(), MentionEnvelope(mentions))) + message
        }
        if (sharedTrack != null) message = wrap(TRACK_PREFIX, envelopeJson.encodeToString(TrackInfo.serializer(), sharedTrack)) + message
        if (replyTo != null) message = wrap(REPLY_PREFIX, "${replyTo.username}|${replyTo.message}") + message
        return message
    }
}
