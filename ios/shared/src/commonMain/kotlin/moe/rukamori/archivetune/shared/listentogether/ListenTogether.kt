/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.listentogether

import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import kotlin.math.abs
import kotlin.time.Clock

interface LtConnection {
    suspend fun send(text: String)

    fun close()
}

interface LtConnector {
    suspend fun connect(
        url: String,
        onOpen: suspend (LtConnection) -> Unit,
        onText: suspend (String) -> Unit,
    )
}

class KtorLtConnector(
    private val client: HttpClient = HttpClient { install(WebSockets) },
) : LtConnector {
    override suspend fun connect(
        url: String,
        onOpen: suspend (LtConnection) -> Unit,
        onText: suspend (String) -> Unit,
    ) {
        var protobuf = LtServers.usesProtobuf(url)
        client.webSocket(urlString = url) {
            val session = this
            onOpen(
                object : LtConnection {
                    override suspend fun send(text: String) {
                        val data = if (protobuf) LtProto.encode(text) ?: return else text.encodeToByteArray()
                        session.send(Frame.Binary(true, data))
                    }

                    override fun close() = session.cancel()
                },
            )
            for (frame in incoming) {
                when (frame) {
                    is Frame.Text -> onText(frame.readText())
                    is Frame.Binary -> {
                        val data = frame.data
                        when {
                            data.isEmpty() -> Unit
                            data[0] == '{'.code.toByte() -> onText(data.decodeToString())
                            else ->
                                LtProto.decode(data)?.let {
                                    protobuf = true
                                    onText(it)
                                }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

interface LtPlayer {
    val trackId: String?
    val isPlaying: Boolean
    val isBuffering: Boolean
    val positionMs: Long

    fun currentTrack(): TrackInfo?

    fun currentQueue(): List<TrackInfo>

    fun queueTitle(): String?

    fun load(
        queue: List<TrackInfo>,
        index: Int,
        title: String?,
    )

    fun play()

    fun pause()

    fun seek(positionMs: Long)

    fun setRoomGain(gain: Float)

    fun queueNext(tracks: List<TrackInfo>)

    fun queueLast(tracks: List<TrackInfo>)

    fun next()

    fun previous()

    fun playNow(track: TrackInfo)

    /** Goes to a song that is already in the queue. */
    fun playQueued(trackId: String)
}

enum class LtConnectionState { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

enum class LtRole { NONE, HOST, GUEST }

@Serializable
data class LtSettings(
    val username: String = "",
    val serverUrl: String = LtServers.defaultUrl,
    val autoApproveJoins: Boolean = false,
    val autoApproveSuggestions: Boolean = true,
    val avatar: String? = null,
    val chatNotifications: Boolean = true,
    val blockedUsers: List<String> = emptyList(),
    val customServerUrl: String = "",
)

data class LtTypingUser(
    val userId: String,
    val username: String,
    val expiresAt: Long,
)

data class LtChatEntry(
    val id: Long,
    val username: String,
    val text: String,
    val mine: Boolean,
    val system: Boolean = false,
    val replyTo: RepliedMessage? = null,
    val sharedTrack: TrackInfo? = null,
    val gifUrl: String? = null,
    val gifWidth: Int = 0,
    val gifHeight: Int = 0,
    val userId: String = "",
    val timestamp: Long = 0L,
    val reactions: Map<String, List<String>> = emptyMap(),
    val pinned: Boolean = false,
    val edited: Boolean = false,
    val deleted: Boolean = false,
)

class ListenTogether(
    private val scope: CoroutineScope,
    private val player: LtPlayer,
    private val storage: KeyValueStorage = InMemoryStorage(),
    private val connector: LtConnector = KtorLtConnector(),
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val _settings =
        MutableStateFlow(storage.get(KEY)?.let { runCatching { LtCodec.json.decodeFromString(LtSettings.serializer(), it) }.getOrNull() } ?: LtSettings())
    val settings: StateFlow<LtSettings> = _settings.asStateFlow()

    private val _connection = MutableStateFlow(LtConnectionState.DISCONNECTED)
    val connection: StateFlow<LtConnectionState> = _connection.asStateFlow()

    private val _role = MutableStateFlow(LtRole.NONE)
    val role: StateFlow<LtRole> = _role.asStateFlow()

    private val _room = MutableStateFlow<RoomState?>(null)
    val room: StateFlow<RoomState?> = _room.asStateFlow()

    private val _userId = MutableStateFlow<String?>(null)
    val userId: StateFlow<String?> = _userId.asStateFlow()

    private val _joinRequests = MutableStateFlow<List<JoinRequestPayload>>(emptyList())
    val joinRequests: StateFlow<List<JoinRequestPayload>> = _joinRequests.asStateFlow()

    private val _suggestions = MutableStateFlow<List<SuggestionReceivedPayload>>(emptyList())
    val suggestions: StateFlow<List<SuggestionReceivedPayload>> = _suggestions.asStateFlow()

    private val _chat = MutableStateFlow<List<LtChatEntry>>(emptyList())
    val chat: StateFlow<List<LtChatEntry>> = _chat.asStateFlow()

    private val _typing = MutableStateFlow<List<LtTypingUser>>(emptyList())
    val typing: StateFlow<List<LtTypingUser>> = _typing.asStateFlow()

    private val _avatars = MutableStateFlow<Map<String, ByteArray>>(emptyMap())
    val avatars: StateFlow<Map<String, ByteArray>> = _avatars.asStateFlow()

    private val _roomName = MutableStateFlow<String?>(null)
    val roomName: StateFlow<String?> = _roomName.asStateFlow()

    /** Name typed before the room exists. */
    private var newRoomName: String? = null

    private val volumes = RoomVolumes()
    val myVolume: StateFlow<Float> = volumes.mine
    val memberVolumes: StateFlow<Map<String, Float>> = volumes.others

    private val coHosts = RoomCoHosts()
    val coHostIds: StateFlow<Set<String>> = coHosts.members

    val isCoHost: Boolean
        get() = _role.value == LtRole.GUEST && _userId.value in coHosts

    // What the player and the room last agreed on: a co-host's own moves are told from the room's.
    private var agreedTrackId: String? = null
    private var agreedPlaying: Boolean? = null
    private var agreedQueueIds: List<String> = emptyList()
    private var roomPositionAt = 0L
    private var sharedInbox: ChatControlEvent? = null

    private val _bufferingUsers = MutableStateFlow<List<String>>(emptyList())
    val bufferingUsers: StateFlow<List<String>> = _bufferingUsers.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _openRequested = MutableStateFlow(false)
    val openRequested: StateFlow<Boolean> = _openRequested.asStateFlow()

    var notifier: LtNotifier? = null
    private var roomVisible = false

    val inRoom: Boolean
        get() = _room.value != null

    val chatSupported: Boolean
        get() = !LtServers.usesProtobuf(_settings.value.serverUrl)

    private var socket: LtConnection? = null
    private var connectJob: Job? = null
    private var tickJob: Job? = null
    private var pendingAction: String? = null
    private var sessionToken: String? = null
    private var roomCode: String? = null
    private var chatCounter = 0L
    private var lastTypingSentAt = 0L
    private var lastPingAt = 0L

    private var sentTrackId: String? = null
    private var sentPlaying: Boolean? = null
    private var sentQueueIds: List<String> = emptyList()
    private var lastHeartbeatAt = 0L
    private var lastTickAt = 0L
    private var lastTickPosition = 0L

    private var pending: SyncStatePayload? = null
    private var pendingAt = 0L
    private var bufferingTrackId: String? = null
    private var bufferReadySent = false
    private var bufferCompleteFor: String? = null
    private var readySentAt = 0L

    fun updateSettings(transform: (LtSettings) -> LtSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        storage.set(KEY, LtCodec.json.encodeToString(LtSettings.serializer(), next))
    }

    fun setRoomVisible(visible: Boolean) {
        roomVisible = visible
        if (visible) notifier?.cancel(LtNotifications.PREFIX)
    }

    fun openHandled() {
        _openRequested.value = false
    }

    private fun notify(notification: LtNotification) {
        val target = notifier ?: return
        if (roomVisible && target.inForeground()) return
        target.show(notification)
    }

    fun onNotificationAction(
        action: String,
        kind: LtNoticeKind,
        target: String,
        text: String?,
    ) {
        when (action) {
            LtNotifications.OPEN -> _openRequested.value = true
            LtNotifications.REPLY -> {
                val reply = text?.trim().orEmpty()
                if (reply.isEmpty()) return
                if (inRoom && chatSupported && socket != null) {
                    sendChat(reply)
                } else {
                    notifier?.show(
                        LtNotification(
                            LtNotifications.CHAT_PREFIX + "failed",
                            LtNoticeKind.CHAT,
                            LtNotifications.TITLE,
                            "Réponse non envoyée. Ouvre l'application pour te reconnecter.",
                        ),
                    )
                }
            }
            LtNotifications.APPROVE, LtNotifications.REJECT -> {
                val approve = action == LtNotifications.APPROVE
                if (kind == LtNoticeKind.JOIN) {
                    if (_joinRequests.value.none { it.userId == target }) return
                    if (approve) approveJoin(target) else rejectJoin(target)
                } else {
                    val suggestion = _suggestions.value.firstOrNull { it.suggestionId == target } ?: return
                    if (approve) approveSuggestion(suggestion) else rejectSuggestion(suggestion)
                }
            }
        }
    }

    fun dismissNotice() {
        _notice.value = null
    }

    fun start() {
        if (tickJob?.isActive == true) return
        tickJob =
            scope.launch {
                while (isActive) {
                    tick()
                    delay(TICK_MS)
                }
            }
    }

    private val avatarIndex: Int
        get() = if (_settings.value.avatar != null) LtCodec.CUSTOM_AVATAR_INDEX else 0

    fun createRoom(
        username: String,
        name: String = "",
    ) {
        newRoomName = name.trim().take(64).ifEmpty { null }
        prepareSession(username)
        pendingAction = LtCodec.encode(LtTypes.CREATE_ROOM, CreateRoomPayload.serializer(), CreateRoomPayload(username.trim(), avatarIndex))
        sendOrConnect()
    }

    fun joinRoom(
        code: String,
        username: String,
    ) {
        prepareSession(username)
        pendingAction = LtCodec.encode(LtTypes.JOIN_ROOM, JoinRoomPayload.serializer(), JoinRoomPayload(code.trim().uppercase(), username.trim(), avatarIndex))
        sendOrConnect()
    }

    fun leaveRoom() {
        val open = socket.takeIf { inRoom }
        resetRoom()
        pendingAction = null
        sessionToken = null
        roomCode = null
        scope.launch {
            if (open != null) runCatching { open.send(LtCodec.encode(LtTypes.LEAVE_ROOM)) }
            if (pendingAction == null && sessionToken == null) disconnect()
        }
    }

    fun approveJoin(userId: String) {
        if (isCoHost) sendCommand(RoomCoHosts.ACCEPT_JOIN, targetUserId = userId)
        _joinRequests.value = _joinRequests.value.filterNot { it.userId == userId }
        notifier?.cancel(LtNotifications.joinId(userId))
        if (_role.value == LtRole.HOST) send(LtCodec.encode(LtTypes.APPROVE_JOIN, UserIdPayload.serializer(), UserIdPayload(userId)))
    }

    fun rejectJoin(userId: String) {
        if (isCoHost) sendCommand(RoomCoHosts.REFUSE_JOIN, targetUserId = userId)
        _joinRequests.value = _joinRequests.value.filterNot { it.userId == userId }
        notifier?.cancel(LtNotifications.joinId(userId))
        if (_role.value == LtRole.HOST) send(LtCodec.encode(LtTypes.REJECT_JOIN, UserIdPayload.serializer(), UserIdPayload(userId, "Refusé par l'hôte")))
    }

    fun isBlocked(username: String): Boolean = username in _settings.value.blockedUsers

    fun block(username: String) {
        updateSettings { it.copy(blockedUsers = (it.blockedUsers + username).distinct()) }
        _joinRequests.value.filter { it.username == username }.forEach { rejectJoin(it.userId) }
        _suggestions.value.filter { it.fromUsername == username }.forEach(::rejectSuggestion)
    }

    fun unblock(username: String) = updateSettings { it.copy(blockedUsers = it.blockedUsers - username) }

    fun kick(userId: String) {
        if (!canRemove(userId)) return
        if (isCoHost) sendCommand(RoomCoHosts.KICK, targetUserId = userId) else send(LtCodec.encode(LtTypes.KICK_USER, UserIdPayload.serializer(), UserIdPayload(userId)))
    }

    fun canRemove(userId: String): Boolean = coHosts.canRemove(_userId.value, userId, _room.value?.hostId)

    /** Lends the host's powers to a guest, or takes them back. */
    fun setCoHost(
        userId: String,
        coHost: Boolean,
    ) {
        if (_role.value != LtRole.HOST || userId == _userId.value) return
        coHosts.set(userId, coHost)
        broadcastCoHosts()
    }

    private fun broadcastCoHosts() {
        if (_role.value != LtRole.HOST) return
        sendChatRaw(LtCodec.control(ChatControlEvent(ChatControlEvent.CO_HOSTS, users = coHosts.members.value.toList())))
        sharedInbox = null
        shareInbox()
    }

    /** The server tells only the host who is waiting: pass it on to the co-hosts. */
    private fun shareInbox() {
        if (_role.value != LtRole.HOST || coHosts.members.value.isEmpty()) return
        val inbox = ChatControlEvent(ChatControlEvent.CO_HOST_INBOX, requests = _joinRequests.value, suggestions = _suggestions.value)
        if (inbox == sharedInbox) return
        sharedInbox = inbox
        sendChatRaw(LtCodec.control(inbox))
    }

    private fun sendCommand(
        command: String,
        targetUserId: String? = null,
        id: String? = null,
        position: Long? = null,
        track: TrackInfo? = null,
        queue: List<TrackInfo>? = null,
    ) = sendChatRaw(LtCodec.control(ChatControlEvent(ChatControlEvent.HOST_COMMAND, targetUserId = targetUserId, emoji = id, text = command, position = position, track = track, queue = queue)))

    /** Carries out what a co-host asked: the next tick tells the whole room, as if the host had done it. */
    private fun runCommand(
        fromUserId: String,
        event: ChatControlEvent,
    ) {
        val target = event.targetUserId
        when (event.text) {
            RoomCoHosts.PLAY -> player.play()
            RoomCoHosts.PAUSE -> player.pause()
            RoomCoHosts.SEEK -> event.position?.let { player.seek(it.coerceAtLeast(0L)) }
            RoomCoHosts.QUEUE_NEXT -> player.queueNext(event.queue.orEmpty())
            RoomCoHosts.QUEUE_END -> player.queueLast(event.queue.orEmpty())
            RoomCoHosts.TRACK -> {
                val track = event.track ?: return
                val part = event.queue.orEmpty()
                val position = part.indexOfFirst { it.id == track.id }
                if (position < 0) {
                    playNow(track)
                } else {
                    val mine = player.currentQueue()
                    val start = RoomCoHosts.locate(mine.map { it.id }, part.map { it.id })
                    if (start >= 0) player.load(mine, start + position, player.queueTitle()) else player.load(part, position, "Écoute partagée")
                }
                player.play()
            }
            RoomCoHosts.ACCEPT_JOIN -> if (_joinRequests.value.any { it.userId == target }) approveJoin(target!!)
            RoomCoHosts.REFUSE_JOIN -> if (_joinRequests.value.any { it.userId == target }) rejectJoin(target!!)
            RoomCoHosts.ACCEPT_SONG -> _suggestions.value.firstOrNull { it.suggestionId == event.emoji }?.let(::approveSuggestion)
            RoomCoHosts.REFUSE_SONG -> _suggestions.value.firstOrNull { it.suggestionId == event.emoji }?.let(::rejectSuggestion)
            RoomCoHosts.KICK, RoomCoHosts.BLOCK ->
                if (target != null && coHosts.canRemove(fromUserId, target, _room.value?.hostId)) kick(target)
        }
    }

    /** Sends the co-host's own play, pause, seek, song and queue moves to the host. */
    private fun coHostTick(at: Long) {
        val room = _room.value ?: return
        if (bufferingTrackId != null || pending != null || player.isBuffering) return
        val roomTrackId = room.currentTrack?.id
        val trackId = player.trackId ?: return
        val queue = player.currentQueue()
        val queueIds = queue.map { it.id }
        if (trackId == roomTrackId) {
            val sameTrack = agreedTrackId == trackId
            agreedTrackId = trackId
            val added = if (sameTrack && agreedQueueIds.isNotEmpty()) queue.filter { it.id !in agreedQueueIds } else emptyList()
            agreedQueueIds = queueIds
            if (added.isNotEmpty()) {
                val next = queueIds.indexOf(added.first().id) == queueIds.indexOf(trackId) + 1 && queueIds.last() != added.last().id
                sendCommand(if (next) RoomCoHosts.QUEUE_NEXT else RoomCoHosts.QUEUE_END, queue = added.take(MAX_ADDED))
            }
        } else {
            // Same song in the room as before: it is this player that moved.
            if (roomTrackId == null || agreedTrackId != roomTrackId) return
            agreedTrackId = null
            val duration = room.currentTrack?.duration ?: 0L
            val songEnded = duration > 0 && lastTickPosition > duration - END_OF_SONG_MS
            if (songEnded) return
            val track = player.currentTrack() ?: return
            sendCommand(RoomCoHosts.TRACK, track = track, queue = RoomCoHosts.window(queue, queueIds.indexOf(trackId)).takeIf { it.size > 1 })
            return
        }
        val playing = player.isPlaying
        if (playing == room.isPlaying) {
            agreedPlaying = playing
        } else if (agreedPlaying == room.isPlaying) {
            agreedPlaying = null
            sendCommand(if (playing) RoomCoHosts.PLAY else RoomCoHosts.PAUSE, position = player.positionMs)
            return
        }
        val position = player.positionMs
        val moved = abs(position - lastTickPosition - if (playing) at - lastTickAt else 0L) > SEEK_DETECT_MS
        val roomPosition = room.position + if (room.isPlaying) at - roomPositionAt else 0L
        if (lastTickAt > 0 && roomPositionAt > 0 && moved && abs(position - roomPosition) > SEEK_DETECT_MS) {
            sendCommand(RoomCoHosts.SEEK, position = position)
        }
    }

    fun transferHost(userId: String) = send(LtCodec.encode(LtTypes.TRANSFER_HOST, TransferHostPayload.serializer(), TransferHostPayload(userId)))

    fun requestSync() = send(LtCodec.encode(LtTypes.REQUEST_SYNC))

    fun suggestCurrent(): Boolean {
        val track = player.currentTrack() ?: return false
        send(LtCodec.encode(LtTypes.SUGGEST_TRACK, SuggestTrackPayload.serializer(), SuggestTrackPayload(track)))
        return true
    }

    fun approveSuggestion(suggestion: SuggestionReceivedPayload) {
        if (isCoHost) {
            _suggestions.value = _suggestions.value.filterNot { it.suggestionId == suggestion.suggestionId }
            sendCommand(RoomCoHosts.ACCEPT_SONG, id = suggestion.suggestionId)
            return
        }
        _suggestions.value = _suggestions.value.filterNot { it.suggestionId == suggestion.suggestionId }
        notifier?.cancel(LtNotifications.suggestionId(suggestion.suggestionId))
        send(LtCodec.encode(LtTypes.APPROVE_SUGGESTION, SuggestionIdPayload.serializer(), SuggestionIdPayload(suggestion.suggestionId)))
        playNow(suggestion.trackInfo.copy(suggestedBy = suggestion.fromUsername))
    }

    private fun playNow(track: TrackInfo) {
        val queue = player.currentQueue()
        val queued = RoomQueue.find(queue, track, queue.indexOfFirst { it.id == player.trackId })
        when {
            queued < 0 -> player.playNow(track)
            queue[queued].id == player.trackId -> player.play()
            else -> player.playQueued(queue[queued].id)
        }
    }

    fun rejectSuggestion(suggestion: SuggestionReceivedPayload) {
        if (isCoHost) {
            _suggestions.value = _suggestions.value.filterNot { it.suggestionId == suggestion.suggestionId }
            sendCommand(RoomCoHosts.REFUSE_SONG, id = suggestion.suggestionId)
            return
        }
        _suggestions.value = _suggestions.value.filterNot { it.suggestionId == suggestion.suggestionId }
        notifier?.cancel(LtNotifications.suggestionId(suggestion.suggestionId))
        send(LtCodec.encode(LtTypes.REJECT_SUGGESTION, SuggestionIdPayload.serializer(), SuggestionIdPayload(suggestion.suggestionId)))
    }

    fun sendChat(
        text: String,
        replyTo: RepliedMessage? = null,
        shareCurrent: Boolean = false,
    ) {
        val track = if (shareCurrent) player.currentTrack() else null
        if (text.isBlank() && track == null) return
        sendChatRaw(LtCodec.wrapChat(text.trim(), replyTo, track), replyTo)
    }

    fun sendGif(
        gif: SharedGif,
        caption: String = "",
        replyTo: RepliedMessage? = null,
    ) = sendChatRaw(LtCodec.wrapChat(caption.trim(), replyTo, null, gif), replyTo)

    private fun sendChatRaw(
        message: String,
        replyTo: RepliedMessage? = null,
    ) {
        if (!inRoom || !chatSupported) return
        send(LtCodec.encode(LtTypes.CHAT, ChatPayload.serializer(), ChatPayload(message, replyTo)))
    }

    private fun sendControl(event: ChatControlEvent) {
        sendChatRaw(LtCodec.control(event))
        applyControl(_userId.value.orEmpty(), _settings.value.username, event)
    }

    fun toggleReaction(
        entry: LtChatEntry,
        emoji: String,
    ) {
        val reacted = _settings.value.username in entry.reactions[emoji].orEmpty()
        val action = if (reacted) ChatControlEvent.UNREACT else ChatControlEvent.REACT
        sendControl(ChatControlEvent(action, entry.timestamp, entry.userId, emoji = emoji))
    }

    fun setPinned(
        entry: LtChatEntry,
        pinned: Boolean,
    ) = sendControl(ChatControlEvent(if (pinned) ChatControlEvent.PIN else ChatControlEvent.UNPIN, entry.timestamp, entry.userId))

    fun editMessage(
        entry: LtChatEntry,
        text: String,
    ) {
        if (text.isBlank() || !entry.mine) return
        sendControl(ChatControlEvent(ChatControlEvent.EDIT, entry.timestamp, entry.userId, text = text.trim()))
    }

    fun deleteMessage(entry: LtChatEntry) {
        if (!entry.mine && _role.value != LtRole.HOST && !isCoHost) return
        sendControl(ChatControlEvent(ChatControlEvent.DELETE, entry.timestamp, entry.userId))
    }

    fun renameRoom(name: String) {
        val trimmed = name.trim().take(64)
        if (trimmed.isEmpty() || (_role.value != LtRole.HOST && !isCoHost)) return
        sendControl(ChatControlEvent(ChatControlEvent.ROOM_NAME, text = trimmed))
    }

    private fun enterRoom(code: String?) {
        volumes.onRoom(code)
        coHosts.onRoom(code)
        agreedTrackId = null
        agreedPlaying = null
        agreedQueueIds = emptyList()
        roomPositionAt = 0L
        sharedInbox = null
        player.setRoomGain(RoomVolumes.gain(volumes.mine.value))
        if (code != null) {
            broadcastVolume()
            broadcastCoHosts()
        }
    }

    private fun broadcastVolume() = sendChatRaw(LtCodec.control(ChatControlEvent(ChatControlEvent.VOLUME, volume = volumes.mine.value)))

    /** Volume of one person of the room, without touching anybody else's. */
    fun setMemberVolume(
        targetUserId: String,
        volume: Float,
    ) {
        if (!inRoom) return
        if (targetUserId == _userId.value) {
            volumes.setMine(volume)
            player.setRoomGain(RoomVolumes.gain(volumes.mine.value))
            broadcastVolume()
        } else if (_role.value == LtRole.HOST || isCoHost) {
            volumes.setOther(targetUserId, volume)
            sendChatRaw(LtCodec.control(ChatControlEvent(ChatControlEvent.SET_VOLUME, targetUserId = targetUserId, volume = volume.coerceIn(0f, 1f))))
        }
    }

    fun notifyTyping() {
        val at = now()
        if (at - lastTypingSentAt < TYPING_THROTTLE_MS) return
        lastTypingSentAt = at
        sendChatRaw(LtCodec.control(ChatControlEvent(ChatControlEvent.TYPING)))
    }

    fun setAvatar(base64: String?) {
        if (base64 != null && LtCodec.avatarBytes(base64) == null) {
            _notice.value = "Cette photo est trop lourde pour servir d'avatar."
            return
        }
        updateSettings { it.copy(avatar = base64) }
        broadcastAvatar()
    }

    private fun broadcastAvatar() {
        val avatar = _settings.value.avatar ?: return
        sendChatRaw(LtCodec.avatar(avatar))
    }

    private fun applyControl(
        fromUserId: String,
        fromUsername: String,
        event: ChatControlEvent,
    ) {
        val targetUserId = event.targetUserId
        when (event.action) {
            ChatControlEvent.TYPING -> {
                if (fromUserId == _userId.value) return
                _typing.value = _typing.value.filterNot { it.userId == fromUserId } + LtTypingUser(fromUserId, fromUsername, now() + TYPING_TTL_MS)
            }
            ChatControlEvent.REACT, ChatControlEvent.UNREACT -> {
                val emoji = event.emoji?.takeIf { it.isNotBlank() && it.length <= MAX_EMOJI } ?: return
                updateEntry(event) { entry ->
                    val without = entry.reactions[emoji].orEmpty() - fromUsername
                    val names = if (event.action == ChatControlEvent.REACT) without + fromUsername else without
                    entry.copy(reactions = if (names.isEmpty()) entry.reactions - emoji else entry.reactions + (emoji to names))
                }
            }
            ChatControlEvent.EDIT -> {
                val text = event.text?.trim()?.takeIf { it.isNotEmpty() } ?: return
                if (targetUserId == fromUserId) updateEntry(event) { if (it.deleted) it else it.copy(text = text, edited = true) }
            }
            ChatControlEvent.DELETE ->
                if (targetUserId == fromUserId || _room.value?.hostId == fromUserId || fromUserId in coHosts) {
                    updateEntry(event) { it.copy(deleted = true, pinned = false, text = "", sharedTrack = null, gifUrl = null, reactions = emptyMap()) }
                }
            ChatControlEvent.VOLUME -> if (fromUserId != _userId.value) volumes.setOther(fromUserId, event.volume)
            ChatControlEvent.SET_VOLUME ->
                if (volumes.onRequest(fromUserId == _room.value?.hostId || fromUserId in coHosts, targetUserId, event.volume, _userId.value)) {
                    player.setRoomGain(RoomVolumes.gain(volumes.mine.value))
                    broadcastVolume()
                }
            ChatControlEvent.CO_HOSTS -> {
                if (_role.value != LtRole.GUEST) return
                val before = isCoHost
                coHosts.onList(fromUserId, _room.value?.hostId, event.users)
                if (before == isCoHost) return
                if (!isCoHost) {
                    _joinRequests.value = emptyList()
                    _suggestions.value = emptyList()
                }
                system(if (isCoHost) "Tu es maintenant co-hôte : tu peux contrôler la musique du salon." else "Tu n'es plus co-hôte.")
            }
            ChatControlEvent.CO_HOST_INBOX -> {
                if (!isCoHost || fromUserId != _room.value?.hostId) return
                val known = _joinRequests.value.map { it.userId }
                _joinRequests.value = event.requests.orEmpty()
                _suggestions.value = event.suggestions.orEmpty()
                _joinRequests.value.filter { it.userId !in known }.forEach { notify(LtNotifications.forJoin(it)) }
            }
            ChatControlEvent.HOST_COMMAND -> if (_role.value == LtRole.HOST && fromUserId in coHosts) runCommand(fromUserId, event)
            ChatControlEvent.PIN -> updateEntry(event) { it.copy(pinned = !it.deleted) }
            ChatControlEvent.UNPIN -> updateEntry(event) { it.copy(pinned = false) }
            ChatControlEvent.ROOM_NAME -> {
                val name = event.text?.trim()?.takeIf { it.isNotEmpty() } ?: return
                if (name == _roomName.value) return
                _roomName.value = name
                system("Salon renommé « $name ».")
            }
        }
    }

    private fun updateEntry(
        event: ChatControlEvent,
        change: (LtChatEntry) -> LtChatEntry,
    ) {
        _chat.value =
            _chat.value.map { entry ->
                if (!entry.system && entry.userId == event.targetUserId && entry.timestamp == event.targetTimestamp) change(entry) else entry
            }
    }

    fun playShared(track: TrackInfo) {
        when (_role.value) {
            LtRole.HOST -> playNow(track)
            LtRole.GUEST ->
                if (isCoHost) {
                    sendCommand(RoomCoHosts.TRACK, track = track)
                } else {
                    send(LtCodec.encode(LtTypes.SUGGEST_TRACK, SuggestTrackPayload.serializer(), SuggestTrackPayload(track)))
                }
            LtRole.NONE -> Unit
        }
    }

    private fun prepareSession(username: String) {
        resetRoom()
        notifier?.prepare()
        sessionToken = null
        roomCode = null
        updateSettings { it.copy(username = username.trim()) }
    }

    private fun sendOrConnect() {
        val action = pendingAction ?: return
        val open = socket
        if (open != null && _connection.value == LtConnectionState.CONNECTED) {
            pendingAction = null
            sendRaw(open, action)
        } else {
            connect()
        }
    }

    private fun connect() {
        if (connectJob?.isActive == true) return
        connectJob =
            scope.launch {
                var attempt = 0
                while (isActive && (pendingAction != null || sessionToken != null)) {
                    _connection.value = LtConnectionState.CONNECTING
                    runCatching {
                        connector.connect(
                            _settings.value.serverUrl,
                            onOpen = { connection ->
                                socket = connection
                                _connection.value = LtConnectionState.CONNECTED
                                attempt = 0
                                lastPingAt = now()
                                val token = sessionToken
                                if (token != null && roomCode != null) {
                                    connection.send(LtCodec.encode(LtTypes.RECONNECT, ReconnectPayload.serializer(), ReconnectPayload(token)))
                                } else {
                                    pendingAction?.let {
                                        pendingAction = null
                                        connection.send(it)
                                    }
                                }
                            },
                            onText = { text -> scope.launch { handle(text) } },
                        )
                    }
                    socket = null
                    if (pendingAction == null && sessionToken == null) break
                    attempt++
                    if (attempt > MAX_ATTEMPTS) {
                        _connection.value = LtConnectionState.ERROR
                        _notice.value = "Impossible de joindre le serveur d'écoute partagée."
                        return@launch
                    }
                    _connection.value = LtConnectionState.CONNECTING
                    delay((1000L shl (attempt - 1).coerceAtMost(6)).coerceAtMost(60_000L))
                }
                _connection.value = LtConnectionState.DISCONNECTED
            }
    }

    private fun disconnect() {
        pendingAction = null
        sessionToken = null
        roomCode = null
        socket?.close()
        socket = null
        connectJob?.cancel()
        connectJob = null
        _connection.value = LtConnectionState.DISCONNECTED
    }

    private fun send(text: String) {
        val open = socket ?: return
        sendRaw(open, text)
    }

    private fun sendRaw(
        connection: LtConnection,
        text: String,
    ) {
        scope.launch { runCatching { connection.send(text) } }
    }

    private fun resetRoom() {
        if (inRoom) notifier?.cancel(LtNotifications.PREFIX)
        _room.value = null
        _role.value = LtRole.NONE
        _userId.value = null
        _joinRequests.value = emptyList()
        _suggestions.value = emptyList()
        _bufferingUsers.value = emptyList()
        _chat.value = emptyList()
        _typing.value = emptyList()
        _avatars.value = emptyMap()
        _roomName.value = null
        enterRoom(null)
        sentTrackId = null
        sentPlaying = null
        sentQueueIds = emptyList()
        pending = null
        bufferingTrackId = null
        bufferCompleteFor = null
        bufferReadySent = false
    }

    private fun system(text: String) = addChat(LtChatEntry(++chatCounter, "", text, mine = false, system = true))

    private fun addChat(entry: LtChatEntry) {
        _chat.value = (_chat.value + entry).takeLast(MAX_CHAT)
    }

    private fun nameOf(userId: String): String = _room.value?.users?.firstOrNull { it.userId == userId }?.username ?: "Quelqu'un"

    fun handle(text: String) {
        val message = LtCodec.decode(text) ?: return
        when (message.type) {
            LtTypes.ROOM_CREATED -> {
                val payload = LtCodec.payload(message, RoomCreatedPayload.serializer()) ?: return
                sessionToken = payload.sessionToken
                roomCode = payload.roomCode
                _userId.value = payload.userId
                _role.value = LtRole.HOST
                _room.value =
                    RoomState(
                        roomCode = payload.roomCode,
                        hostId = payload.userId,
                        users = listOf(UserInfo(payload.userId, _settings.value.username, isHost = true, avatarIndex = avatarIndex)),
                        isPlaying = player.isPlaying,
                        position = player.positionMs,
                        lastUpdate = now(),
                    )
                sentTrackId = null
                sentPlaying = null
                enterRoom(payload.roomCode)
                // The people who join receive it with their welcome.
                _roomName.value = newRoomName
                newRoomName = null
                system("Salon ${payload.roomCode} créé. Partage ce code avec tes amis.")
            }
            LtTypes.JOIN_REQUEST -> {
                val payload = LtCodec.payload(message, JoinRequestPayload.serializer()) ?: return
                if (_role.value != LtRole.HOST) return
                if (isBlocked(payload.username)) {
                    send(LtCodec.encode(LtTypes.REJECT_JOIN, UserIdPayload.serializer(), UserIdPayload(payload.userId, "Refusé par l'hôte")))
                    return
                }
                if (_settings.value.autoApproveJoins) {
                    approveJoin(payload.userId)
                } else {
                    _joinRequests.value = _joinRequests.value.filterNot { it.userId == payload.userId } + payload
                    notify(LtNotifications.forJoin(payload))
                }
            }
            LtTypes.JOIN_APPROVED -> {
                val payload = LtCodec.payload(message, JoinApprovedPayload.serializer()) ?: return
                sessionToken = payload.sessionToken
                roomCode = payload.roomCode
                _userId.value = payload.userId
                _role.value = LtRole.GUEST
                _room.value = payload.state
                system("Tu as rejoint le salon ${payload.roomCode}.")
                broadcastAvatar()
                enterRoom(payload.roomCode)
                applyRoomState(payload.state)
            }
            LtTypes.JOIN_REJECTED -> {
                val payload = LtCodec.payload(message, ReasonPayload.serializer())
                _notice.value = "L'hôte a refusé ta demande" + (payload?.reason?.takeIf { it.isNotBlank() }?.let { " : $it" } ?: ".")
                resetRoom()
                disconnect()
            }
            LtTypes.USER_JOINED -> {
                val payload = LtCodec.payload(message, UserEventPayload.serializer()) ?: return
                _room.value =
                    _room.value?.let { room ->
                        room.copy(users = room.users.filterNot { it.userId == payload.userId } + UserInfo(payload.userId, payload.username, isHost = false, avatarIndex = payload.avatarIndex))
                    }
                _joinRequests.value = _joinRequests.value.filterNot { it.userId == payload.userId }
                if (payload.userId != _userId.value) {
                    system("${payload.username} a rejoint le salon.")
                    broadcastAvatar()
                    broadcastVolume()
                    broadcastCoHosts()
                }
                if (_role.value == LtRole.HOST) {
                    _roomName.value?.let { sendChatRaw(LtCodec.control(ChatControlEvent(ChatControlEvent.ROOM_NAME, text = it))) }
                    sentTrackId = null
                    sentPlaying = null
                }
            }
            LtTypes.USER_LEFT -> {
                val payload = LtCodec.payload(message, UserEventPayload.serializer()) ?: return
                val name = payload.username.ifBlank { nameOf(payload.userId) }
                _room.value = _room.value?.let { room -> room.copy(users = room.users.filterNot { it.userId == payload.userId }) }
                volumes.onLeft(payload.userId)
                coHosts.remove(payload.userId)
                system("$name a quitté le salon.")
            }
            LtTypes.USER_DISCONNECTED, LtTypes.USER_RECONNECTED -> {
                val payload = LtCodec.payload(message, UserEventPayload.serializer()) ?: return
                val connected = message.type == LtTypes.USER_RECONNECTED
                _room.value =
                    _room.value?.let { room ->
                        room.copy(users = room.users.map { if (it.userId == payload.userId) it.copy(isConnected = connected) else it })
                    }
                if (connected) {
                    broadcastVolume()
                    broadcastCoHosts()
                }
            }
            LtTypes.HOST_CHANGED -> {
                val payload = LtCodec.payload(message, HostChangedPayload.serializer()) ?: return
                _room.value =
                    _room.value?.let { room ->
                        room.copy(hostId = payload.newHostId, users = room.users.map { it.copy(isHost = it.userId == payload.newHostId) })
                    }
                val wasHost = _role.value == LtRole.HOST
                _role.value = if (payload.newHostId == _userId.value) LtRole.HOST else LtRole.GUEST
                coHosts.remove(payload.newHostId)
                _joinRequests.value = emptyList()
                _suggestions.value = emptyList()
                broadcastCoHosts()
                if (_role.value == LtRole.HOST && !wasHost) {
                    sentTrackId = null
                    sentPlaying = null
                    pending = null
                    bufferingTrackId = null
                }
                system("${payload.newHostName.ifBlank { nameOf(payload.newHostId) }} est maintenant l'hôte.")
            }
            LtTypes.KICKED -> {
                val payload = LtCodec.payload(message, ReasonPayload.serializer())
                _notice.value = "Tu as été retiré du salon" + (payload?.reason?.takeIf { it.isNotBlank() }?.let { " : $it" } ?: ".")
                resetRoom()
                disconnect()
            }
            LtTypes.SYNC_PLAYBACK -> {
                val payload = LtCodec.payload(message, PlaybackActionPayload.serializer()) ?: return
                updateRoomFrom(payload)
                if (_role.value == LtRole.GUEST) applyAction(payload)
            }
            LtTypes.BUFFER_WAIT -> {
                _bufferingUsers.value = LtCodec.payload(message, BufferWaitPayload.serializer())?.waitingFor.orEmpty()
            }
            LtTypes.BUFFER_COMPLETE -> {
                val payload = LtCodec.payload(message, TrackIdPayload.serializer()) ?: return
                _bufferingUsers.value = emptyList()
                if (_role.value == LtRole.GUEST && bufferingTrackId == payload.trackId) {
                    bufferCompleteFor = payload.trackId
                    applyPendingIfReady()
                }
            }
            LtTypes.SYNC_STATE -> {
                val payload = LtCodec.payload(message, SyncStatePayload.serializer()) ?: return
                if (_role.value == LtRole.GUEST) {
                    _room.value = _room.value?.copy(currentTrack = payload.currentTrack, isPlaying = payload.isPlaying, position = payload.position)
                    roomPositionAt = now()
                    _room.value?.let { room -> applyRoomState(room.copy(currentTrack = payload.currentTrack, isPlaying = payload.isPlaying, position = payload.position, queue = payload.queue ?: room.queue)) }
                }
            }
            LtTypes.RECONNECTED -> {
                val payload = LtCodec.payload(message, ReconnectedPayload.serializer()) ?: return
                roomCode = payload.roomCode
                _userId.value = payload.userId
                _role.value = if (payload.isHost) LtRole.HOST else LtRole.GUEST
                _room.value = payload.state
                enterRoom(payload.roomCode)
                if (payload.isHost) {
                    sentTrackId = null
                    sentPlaying = null
                } else {
                    applyRoomState(payload.state)
                }
            }
            LtTypes.SUGGESTION_RECEIVED -> {
                val payload = LtCodec.payload(message, SuggestionReceivedPayload.serializer()) ?: return
                if (_role.value != LtRole.HOST || isBlocked(payload.fromUsername)) return
                if (_settings.value.autoApproveSuggestions) {
                    approveSuggestion(payload)
                    system("${payload.fromUsername} a proposé « ${payload.trackInfo.title} ».")
                } else {
                    _suggestions.value = _suggestions.value + payload
                    notify(LtNotifications.forSuggestion(payload))
                }
            }
            LtTypes.SUGGESTION_APPROVED -> {
                val track = LtCodec.payload(message, SuggestionApprovedPayload.serializer())?.trackInfo
                _notice.value = track?.let { "L'hôte a accepté « ${it.title} »." } ?: "L'hôte a accepté ta proposition."
            }
            LtTypes.SUGGESTION_REJECTED -> {
                _notice.value = "L'hôte a refusé ta proposition."
            }
            LtTypes.CHAT -> {
                val raw = LtCodec.payload(message, ChatMessagePayload.serializer()) ?: return
                if (LtCodec.isHidden(raw.message)) {
                    LtCodec.avatarOf(raw.message)?.let { _avatars.value = _avatars.value + (raw.userId to it) }
                    LtCodec.controlOf(raw.message)?.let { applyControl(raw.userId, raw.username, it) }
                    return
                }
                if (isBlocked(raw.username)) return
                val chat = LtCodec.unwrapChat(raw)
                _typing.value = _typing.value.filterNot { it.userId == raw.userId }
                val mine = chat.userId == _userId.value
                val mentioned = !mine && LtCodec.isMentioned(chat.message, _settings.value.username)
                if (mentioned) {
                    _notice.value = "${chat.username} t'a mentionné dans la discussion."
                }
                val entry =
                    LtChatEntry(
                        ++chatCounter,
                        chat.username,
                        chat.message,
                        mine = mine,
                        replyTo = chat.replyTo,
                        sharedTrack = chat.sharedTrack,
                        gifUrl = chat.gifUrl,
                        gifWidth = chat.gifWidth,
                        gifHeight = chat.gifHeight,
                        userId = chat.userId,
                        timestamp = chat.timestamp,
                    )
                addChat(entry)
                if (!mine && inRoom && _settings.value.chatNotifications) notify(LtNotifications.forChat(entry, mentioned))
            }
            LtTypes.ERROR -> {
                val payload = LtCodec.payload(message, ErrorPayload.serializer()) ?: return
                when (payload.code) {
                    "session_not_found", "session_expired", "invalid_session", "room_not_found", "room_closed" -> {
                        _notice.value = "Le salon n'existe plus."
                        resetRoom()
                        disconnect()
                    }
                    else -> _notice.value = payload.message.ifBlank { payload.code }
                }
            }
            else -> Unit
        }
    }

    private fun updateRoomFrom(action: PlaybackActionPayload) {
        val room = _room.value ?: return
        if (action.position != null || action.action == LtActions.CHANGE_TRACK) roomPositionAt = now()
        _room.value =
            when (action.action) {
                LtActions.PLAY -> room.copy(isPlaying = true, position = action.position ?: room.position)
                LtActions.PAUSE -> room.copy(isPlaying = false, position = action.position ?: room.position)
                LtActions.SEEK -> room.copy(position = action.position ?: room.position)
                LtActions.CHANGE_TRACK -> room.copy(currentTrack = action.trackInfo, isPlaying = false, position = 0, queue = action.queue ?: room.queue)
                LtActions.SYNC_QUEUE -> room.copy(queue = action.queue ?: room.queue)
                else -> room
            }
    }

    private fun applyRoomState(state: RoomState) {
        val track = state.currentTrack
        if (track == null) {
            player.pause()
            return
        }
        loadForSync(track, state.queue, null, SyncStatePayload(track, state.isPlaying, state.position))
    }

    private fun loadForSync(
        track: TrackInfo,
        queue: List<TrackInfo>?,
        title: String?,
        target: SyncStatePayload,
    ) {
        if (player.trackId == track.id && !player.isBuffering) {
            pending = null
            bufferingTrackId = null
            bufferCompleteFor = null
            align(target.position, target.isPlaying)
            return
        }
        val list = queue?.takeIf { q -> q.any { it.id == track.id } } ?: listOf(track)
        if (player.trackId != track.id) player.load(list, list.indexOfFirst { it.id == track.id }.coerceAtLeast(0), title ?: "Écoute partagée")
        player.pause()
        bufferingTrackId = track.id
        bufferReadySent = false
        bufferCompleteFor = null
        pending = target
        pendingAt = now()
        readySentAt = 0L
    }

    private fun applyAction(action: PlaybackActionPayload) {
        val at = now()
        when (action.action) {
            LtActions.CHANGE_TRACK -> {
                val track = action.trackInfo ?: return
                loadForSync(track, action.queue, action.queueTitle, SyncStatePayload(track, false, 0))
            }
            LtActions.PLAY, LtActions.PAUSE -> {
                val playing = action.action == LtActions.PLAY
                val base = action.position ?: 0L
                val target = if (playing) base + (action.serverTime?.let { (at - it).coerceIn(0L, MAX_TRANSIT_MS) } ?: 0L) else base
                if (bufferingTrackId != null) {
                    pending = (pending ?: SyncStatePayload(null, playing, target)).copy(isPlaying = playing, position = target)
                    pendingAt = at
                    applyPendingIfReady()
                    return
                }
                align(target, playing)
            }
            LtActions.SEEK -> {
                val target = action.position ?: return
                if (bufferingTrackId != null) {
                    pending = pending?.copy(position = target)
                    pendingAt = at
                    return
                }
                if (abs(player.positionMs - target) > POSITION_TOLERANCE_MS) player.seek(target)
            }
            LtActions.SKIP_NEXT -> player.next()
            LtActions.SKIP_PREV -> player.previous()
            else -> Unit
        }
    }

    private fun align(
        target: Long,
        playing: Boolean,
    ) {
        val tolerance = if (playing && player.isPlaying) PLAYING_TOLERANCE_MS else POSITION_TOLERANCE_MS
        if (abs(player.positionMs - target) > tolerance) player.seek(target)
        if (playing && !player.isPlaying) player.play()
        if (!playing && player.isPlaying) player.pause()
    }

    private fun applyPendingIfReady(force: Boolean = false) {
        val target = pending ?: return
        val trackId = bufferingTrackId ?: return
        if (!force && bufferCompleteFor != trackId) return
        val elapsed = if (target.isPlaying) (now() - pendingAt).coerceIn(0L, MAX_TRANSIT_MS) else 0L
        pending = null
        bufferingTrackId = null
        bufferCompleteFor = null
        align(target.position + elapsed, target.isPlaying)
    }

    fun tick() {
        val at = now()
        if (_typing.value.any { it.expiresAt <= at }) _typing.value = _typing.value.filter { it.expiresAt > at }
        if (socket != null && at - lastPingAt >= PING_MS) {
            lastPingAt = at
            send(LtCodec.encode(LtTypes.PING))
        }
        when (_role.value) {
            LtRole.HOST -> {
                shareInbox()
                hostTick(at)
            }
            LtRole.GUEST -> {
                guestTick(at)
                if (isCoHost) coHostTick(at)
            }
            LtRole.NONE -> Unit
        }
        lastTickAt = at
        lastTickPosition = player.positionMs
    }

    private fun guestTick(at: Long) {
        val trackId = bufferingTrackId ?: return
        val loaded = player.trackId == trackId && !player.isBuffering
        if (!bufferReadySent && (loaded || at - pendingAt > BUFFER_TIMEOUT_MS)) {
            bufferReadySent = true
            readySentAt = at
            send(LtCodec.encode(LtTypes.BUFFER_READY, TrackIdPayload.serializer(), TrackIdPayload(trackId)))
        }
        if (bufferReadySent && at - readySentAt > PENDING_TIMEOUT_MS) applyPendingIfReady(force = true)
    }

    private fun hostTick(at: Long) {
        val track = player.currentTrack()
        if (track == null) return
        if (track.id != sentTrackId) {
            sentTrackId = track.id
            sentPlaying = null
            val queue = player.currentQueue().take(MAX_QUEUE)
            sentQueueIds = queue.map { it.id }
            sendAction(PlaybackActionPayload(LtActions.CHANGE_TRACK, trackInfo = track, queue = queue, queueTitle = player.queueTitle()))
            _room.value = _room.value?.copy(currentTrack = track, queue = queue, position = 0)
            return
        }
        if (player.isBuffering) return
        val playing = player.isPlaying
        val position = player.positionMs
        if (playing != sentPlaying) {
            sentPlaying = playing
            lastHeartbeatAt = at
            sendAction(PlaybackActionPayload(if (playing) LtActions.PLAY else LtActions.PAUSE, position = position))
            _room.value = _room.value?.copy(isPlaying = playing, position = position)
            return
        }
        val expected = lastTickPosition + if (playing) at - lastTickAt else 0L
        if (lastTickAt > 0 && abs(position - expected) > SEEK_DETECT_MS) {
            lastHeartbeatAt = at
            sendAction(PlaybackActionPayload(LtActions.SEEK, position = position))
            if (playing) sendAction(PlaybackActionPayload(LtActions.PLAY, position = position))
            return
        }
        val queue = player.currentQueue().take(MAX_QUEUE)
        val queueIds = queue.map { it.id }
        if (queueIds != sentQueueIds) {
            sentQueueIds = queueIds
            sendAction(PlaybackActionPayload(LtActions.SYNC_QUEUE, queue = queue, queueTitle = player.queueTitle()))
        }
        if (playing && at - lastHeartbeatAt >= HEARTBEAT_MS) {
            lastHeartbeatAt = at
            sendAction(PlaybackActionPayload(LtActions.PLAY, position = position))
        }
    }

    private fun sendAction(payload: PlaybackActionPayload) = send(LtCodec.encode(LtTypes.PLAYBACK_ACTION, PlaybackActionPayload.serializer(), payload))

    companion object {
        const val KEY = "openmusix.listentogether.v1"
        const val TICK_MS = 500L
        const val PING_MS = 25_000L
        const val TYPING_TTL_MS = 4_500L
        const val TYPING_THROTTLE_MS = 2_500L
        const val MAX_EMOJI = 32
        const val HEARTBEAT_MS = 10_000L
        const val SEEK_DETECT_MS = 3_000L
        const val POSITION_TOLERANCE_MS = 2_000L
        const val PLAYING_TOLERANCE_MS = 3_000L
        const val MAX_TRANSIT_MS = 5_000L
        const val BUFFER_TIMEOUT_MS = 8_000L
        const val PENDING_TIMEOUT_MS = 6_000L
        const val MAX_QUEUE = 200
        const val MAX_ADDED = 100
        const val END_OF_SONG_MS = 5_000L
        const val MAX_ATTEMPTS = 8
        const val MAX_CHAT = 200

        var shared: ListenTogether? = null
    }
}
