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
        client.webSocket(urlString = url) {
            val session = this
            onOpen(
                object : LtConnection {
                    override suspend fun send(text: String) = session.send(Frame.Binary(true, text.encodeToByteArray()))

                    override fun close() = session.cancel()
                },
            )
            for (frame in incoming) {
                when (frame) {
                    is Frame.Text -> onText(frame.readText())
                    is Frame.Binary -> frame.data.takeIf { it.isNotEmpty() && it[0] == '{'.code.toByte() }?.let { onText(it.decodeToString()) }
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

    fun next()

    fun previous()

    fun playNow(track: TrackInfo)
}

enum class LtConnectionState { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

enum class LtRole { NONE, HOST, GUEST }

@Serializable
data class LtSettings(
    val username: String = "",
    val serverUrl: String = LtServers.defaultUrl,
    val autoApproveJoins: Boolean = false,
    val autoApproveSuggestions: Boolean = true,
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

    private val _bufferingUsers = MutableStateFlow<List<String>>(emptyList())
    val bufferingUsers: StateFlow<List<String>> = _bufferingUsers.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    val inRoom: Boolean
        get() = _room.value != null

    private var socket: LtConnection? = null
    private var connectJob: Job? = null
    private var tickJob: Job? = null
    private var pendingAction: String? = null
    private var sessionToken: String? = null
    private var roomCode: String? = null
    private var chatCounter = 0L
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

    fun createRoom(username: String) {
        prepareSession(username)
        pendingAction = LtCodec.encode(LtTypes.CREATE_ROOM, CreateRoomPayload.serializer(), CreateRoomPayload(username.trim()))
        sendOrConnect()
    }

    fun joinRoom(
        code: String,
        username: String,
    ) {
        prepareSession(username)
        pendingAction = LtCodec.encode(LtTypes.JOIN_ROOM, JoinRoomPayload.serializer(), JoinRoomPayload(code.trim().uppercase(), username.trim()))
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
        _joinRequests.value = _joinRequests.value.filterNot { it.userId == userId }
        send(LtCodec.encode(LtTypes.APPROVE_JOIN, UserIdPayload.serializer(), UserIdPayload(userId)))
    }

    fun rejectJoin(userId: String) {
        _joinRequests.value = _joinRequests.value.filterNot { it.userId == userId }
        send(LtCodec.encode(LtTypes.REJECT_JOIN, UserIdPayload.serializer(), UserIdPayload(userId, "Refusé par l'hôte")))
    }

    fun kick(userId: String) = send(LtCodec.encode(LtTypes.KICK_USER, UserIdPayload.serializer(), UserIdPayload(userId)))

    fun transferHost(userId: String) = send(LtCodec.encode(LtTypes.TRANSFER_HOST, TransferHostPayload.serializer(), TransferHostPayload(userId)))

    fun requestSync() = send(LtCodec.encode(LtTypes.REQUEST_SYNC))

    fun suggestCurrent(): Boolean {
        val track = player.currentTrack() ?: return false
        send(LtCodec.encode(LtTypes.SUGGEST_TRACK, SuggestTrackPayload.serializer(), SuggestTrackPayload(track)))
        return true
    }

    fun approveSuggestion(suggestion: SuggestionReceivedPayload) {
        _suggestions.value = _suggestions.value.filterNot { it.suggestionId == suggestion.suggestionId }
        send(LtCodec.encode(LtTypes.APPROVE_SUGGESTION, SuggestionIdPayload.serializer(), SuggestionIdPayload(suggestion.suggestionId)))
        player.playNow(suggestion.trackInfo.copy(suggestedBy = suggestion.fromUsername))
    }

    fun rejectSuggestion(suggestion: SuggestionReceivedPayload) {
        _suggestions.value = _suggestions.value.filterNot { it.suggestionId == suggestion.suggestionId }
        send(LtCodec.encode(LtTypes.REJECT_SUGGESTION, SuggestionIdPayload.serializer(), SuggestionIdPayload(suggestion.suggestionId)))
    }

    fun sendChat(
        text: String,
        replyTo: RepliedMessage? = null,
        shareCurrent: Boolean = false,
    ) {
        val track = if (shareCurrent) player.currentTrack() else null
        if (text.isBlank() && track == null) return
        send(LtCodec.encode(LtTypes.CHAT, ChatPayload.serializer(), ChatPayload(LtCodec.wrapChat(text.trim(), replyTo, track), replyTo)))
    }

    fun playShared(track: TrackInfo) {
        when (_role.value) {
            LtRole.HOST -> player.playNow(track)
            LtRole.GUEST -> send(LtCodec.encode(LtTypes.SUGGEST_TRACK, SuggestTrackPayload.serializer(), SuggestTrackPayload(track)))
            LtRole.NONE -> Unit
        }
    }

    private fun prepareSession(username: String) {
        resetRoom()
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
        _room.value = null
        _role.value = LtRole.NONE
        _userId.value = null
        _joinRequests.value = emptyList()
        _suggestions.value = emptyList()
        _bufferingUsers.value = emptyList()
        _chat.value = emptyList()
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
                        users = listOf(UserInfo(payload.userId, _settings.value.username, isHost = true)),
                        isPlaying = player.isPlaying,
                        position = player.positionMs,
                        lastUpdate = now(),
                    )
                sentTrackId = null
                sentPlaying = null
                system("Salon ${payload.roomCode} créé. Partage ce code avec tes amis.")
            }
            LtTypes.JOIN_REQUEST -> {
                val payload = LtCodec.payload(message, JoinRequestPayload.serializer()) ?: return
                if (_role.value != LtRole.HOST) return
                if (_settings.value.autoApproveJoins) {
                    approveJoin(payload.userId)
                } else {
                    _joinRequests.value = _joinRequests.value.filterNot { it.userId == payload.userId } + payload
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
                if (payload.userId != _userId.value) system("${payload.username} a rejoint le salon.")
                if (_role.value == LtRole.HOST) {
                    sentTrackId = null
                    sentPlaying = null
                }
            }
            LtTypes.USER_LEFT -> {
                val payload = LtCodec.payload(message, UserEventPayload.serializer()) ?: return
                val name = payload.username.ifBlank { nameOf(payload.userId) }
                _room.value = _room.value?.let { room -> room.copy(users = room.users.filterNot { it.userId == payload.userId }) }
                system("$name a quitté le salon.")
            }
            LtTypes.USER_DISCONNECTED, LtTypes.USER_RECONNECTED -> {
                val payload = LtCodec.payload(message, UserEventPayload.serializer()) ?: return
                val connected = message.type == LtTypes.USER_RECONNECTED
                _room.value =
                    _room.value?.let { room ->
                        room.copy(users = room.users.map { if (it.userId == payload.userId) it.copy(isConnected = connected) else it })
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
                    _room.value?.let { room -> applyRoomState(room.copy(currentTrack = payload.currentTrack, isPlaying = payload.isPlaying, position = payload.position, queue = payload.queue ?: room.queue)) }
                }
            }
            LtTypes.RECONNECTED -> {
                val payload = LtCodec.payload(message, ReconnectedPayload.serializer()) ?: return
                roomCode = payload.roomCode
                _userId.value = payload.userId
                _role.value = if (payload.isHost) LtRole.HOST else LtRole.GUEST
                _room.value = payload.state
                if (payload.isHost) {
                    sentTrackId = null
                    sentPlaying = null
                } else {
                    applyRoomState(payload.state)
                }
            }
            LtTypes.SUGGESTION_RECEIVED -> {
                val payload = LtCodec.payload(message, SuggestionReceivedPayload.serializer()) ?: return
                if (_role.value != LtRole.HOST) return
                if (_settings.value.autoApproveSuggestions) {
                    approveSuggestion(payload)
                    system("${payload.fromUsername} a proposé « ${payload.trackInfo.title} ».")
                } else {
                    _suggestions.value = _suggestions.value + payload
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
                    LtCodec.controlOf(raw.message)?.takeIf { it.action == "room_name" }?.text?.takeIf { it.isNotBlank() }?.let { system("Salon renommé « $it ».") }
                    return
                }
                val chat = LtCodec.unwrapChat(raw)
                addChat(
                    LtChatEntry(
                        ++chatCounter,
                        chat.username,
                        chat.message,
                        mine = chat.userId == _userId.value,
                        replyTo = chat.replyTo,
                        sharedTrack = chat.sharedTrack,
                        gifUrl = chat.gifUrl,
                    ),
                )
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
        if (socket != null && at - lastPingAt >= PING_MS) {
            lastPingAt = at
            send(LtCodec.encode(LtTypes.PING))
        }
        when (_role.value) {
            LtRole.HOST -> hostTick(at)
            LtRole.GUEST -> guestTick(at)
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
        const val HEARTBEAT_MS = 10_000L
        const val SEEK_DETECT_MS = 3_000L
        const val POSITION_TOLERANCE_MS = 2_000L
        const val PLAYING_TOLERANCE_MS = 3_000L
        const val MAX_TRANSIT_MS = 5_000L
        const val BUFFER_TIMEOUT_MS = 8_000L
        const val PENDING_TIMEOUT_MS = 6_000L
        const val MAX_QUEUE = 200
        const val MAX_ATTEMPTS = 8
        const val MAX_CHAT = 200

        var shared: ListenTogether? = null
    }
}
