/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 *
 * Listen Together player bridge — ported from vivi-music (beta branch),
 * vivi-music's listentogether.ListenTogetherManager (GPL-3.0).
 *
 * Adaptations for ArchiveTune (all marked with PORT-NOTE below):
 *  - PlayerConnection exposes `player: Player` (the service's active player)
 *    instead of vivi's `player: ExoPlayer`; every member used here exists on
 *    the media3 Player interface, so no casts were needed.
 *  - vivi's PlayerConnection carried Listen-Together hooks
 *    (shouldBlockPlaybackChanges / allowInternalSync / onSkipPrevious /
 *    onSkipNext / onRestartSong / setMuted/isMuted). ArchiveTune's
 *    PlayerConnection has none of them yet, so the manager does not touch
 *    them; guest playback gating is left to the integration phase.
 */

package moe.rukamori.archivetune.listentogether

import android.content.Context
import android.widget.Toast
import androidx.datastore.preferences.core.edit
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.constants.ListenTogetherAvatarIndexKey
import moe.rukamori.archivetune.constants.ListenTogetherChatHistoryKey
import moe.rukamori.archivetune.constants.ListenTogetherRoomNamesKey
import moe.rukamori.archivetune.constants.ListenTogetherSyncVolumeKey
import moe.rukamori.archivetune.extensions.currentMetadata
import moe.rukamori.archivetune.extensions.getQueueWindows
import moe.rukamori.archivetune.extensions.metadata
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.models.MediaMetadata.Album
import moe.rukamori.archivetune.models.MediaMetadata.Artist
import moe.rukamori.archivetune.models.toMediaMetadata
import moe.rukamori.archivetune.playback.PlayerConnection
import moe.rukamori.archivetune.playback.queues.YouTubeQueue
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.utils.get
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ListenTogetherManager @Inject constructor(
    private val client: ListenTogetherClient,
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "ListenTogetherManager"

        private const val SYNC_DEBOUNCE_THRESHOLD_MS = 1000L

        private const val POSITION_TOLERANCE_MS = 2000L

        private const val PLAYBACK_POSITION_TOLERANCE_MS = 3000L

        private const val TYPING_TTL_MS = 4500L

        private const val QUEUE_WAIT_MS = 2_500L
        private const val QUEUE_POLL_MS = 100L

        private const val MAX_ADDED_SONGS = 100

        private const val TYPING_THROTTLE_MS = 2500L

        private const val MAX_PERSISTED_CHAT_MESSAGES = 150

        private const val TRACK_CHANGE_POSITION_CLAMP_MS = 2_000L

        private const val MAX_TRANSIT_ADJUSTMENT_MS = 5_000L
    }

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    // Before init: its coroutines read them.
    private val roomVolumes = RoomVolumes()
    private val coHosts = RoomCoHosts()

    init {
        initialize()
        observePreferences()
    }

    private var playerConnection: PlayerConnection? = null
    private var eventCollectorJob: Job? = null
    private var queueObserverJob: Job? = null
    private var volumeObserverJob: Job? = null
    private var playerListenerRegistered = false

    private val syncHostVolumeEnabled = MutableStateFlow(false)
    private var lastSyncedVolume: Float? = null

    private var lastRole: RoomRole = RoomRole.NONE

    @Volatile
    private var isSyncing = false

    private var lastSyncedIsPlaying: Boolean? = null
    private var lastSyncedTrackId: String? = null

    private var lastSyncActionTime: Long = 0L

    private var bufferingTrackId: String? = null

    private var activeSyncJob: Job? = null

    private var currentTrackGeneration: Int = 0

    private var pendingSyncState: SyncStatePayload? = null

    private var bufferCompleteReceivedForTrack: String? = null

    private var idleDisconnectJob: Job? = null

    val connectionState = client.connectionState
    val roomState = client.roomState
    val role = client.role
    val userId = client.userId
    val chatScreenVisible = client.chatScreenVisible
    val pendingJoinRequests = client.pendingJoinRequests
    val bufferingUsers = client.bufferingUsers
    val logs = client.logs
    val events = client.events
    val blockedUsernames = client.blockedUsernames
    val pendingSuggestions = client.pendingSuggestions

    val isInRoom: Boolean get() = client.isInRoom
    val isHost: Boolean get() = client.isHost
    val hasPersistedSession: Boolean get() = client.hasPersistedSession

    private val _chatMessages = MutableStateFlow<List<ChatMessagePayload>>(emptyList())
    val chatMessages = _chatMessages

    private val _chatSystemEvents = MutableStateFlow<List<ChatSystemEvent>>(emptyList())
    val chatSystemEvents: kotlinx.coroutines.flow.StateFlow<List<ChatSystemEvent>> = _chatSystemEvents

    private val _chatMessageEvents = MutableSharedFlow<ChatMessagePayload>(extraBufferCapacity = 16)
    val chatMessageEvents = _chatMessageEvents.asSharedFlow()

    private val _roomName = MutableStateFlow<String?>(null)
    val roomName: kotlinx.coroutines.flow.StateFlow<String?> = _roomName

    private var pendingRoomName: String? = null

    val myRoomVolume = roomVolumes.mine
    val memberVolumes = roomVolumes.others

    val coHostIds = coHosts.members

    private val _sharedJoinRequests = MutableStateFlow<List<JoinRequestPayload>>(emptyList())

    /** Requests waiting for the host, as told to a co-host. */
    val sharedJoinRequests: kotlinx.coroutines.flow.StateFlow<List<JoinRequestPayload>> = _sharedJoinRequests

    private val _sharedSuggestions = MutableStateFlow<List<SuggestionReceivedPayload>>(emptyList())
    val sharedSuggestions: kotlinx.coroutines.flow.StateFlow<List<SuggestionReceivedPayload>> = _sharedSuggestions

    val isCoHost: Boolean get() = !isHost && userId.value in coHosts

    val canControlMemberVolumes: Boolean get() = client.chatControlsSupported

    private val _typingUsers = MutableStateFlow<List<TypingUser>>(emptyList())
    val typingUsers: kotlinx.coroutines.flow.StateFlow<List<TypingUser>> = _typingUsers

    private var chatPersistJob: Job? = null
    private val chatHistoryJson = Json { ignoreUnknownKeys = true }
    private var lastTypingSentAt = 0L

    private fun hasOtherRoomMembers(): Boolean {
        val myId = userId.value ?: return false
        return (roomState.value?.users?.count { it.userId != myId } ?: 0) > 0
    }

    private val _unreadMessageCount = MutableStateFlow(0)
    val unreadMessageCount: kotlinx.coroutines.flow.StateFlow<Int> = _unreadMessageCount

    private val _mentionCount = MutableStateFlow(0)
    val mentionCount: kotlinx.coroutines.flow.StateFlow<Int> = _mentionCount

    fun markMentionsSeen() {
        _mentionCount.value = 0
    }

    fun markChatAsRead() {
        _unreadMessageCount.value = 0
        client.cancelChatNotification()
    }

    fun setChatScreenVisible(visible: Boolean) {
        client.setChatScreenVisible(visible)
    }

    private fun Player.playForSync() {
        if (playbackState == Player.STATE_IDLE) {
            prepare()
        }
        playWhenReady = true
    }

    private val playerListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            try {
                if (!isSyncing && isCoHost) {
                    if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) commandPlayState(playWhenReady)
                    return
                }
                if (isSyncing || !isHost || !isInRoom) return

                val connection = playerConnection ?: return
                val player = connection.player

                Timber.tag(TAG).d("Play state changed: $playWhenReady (reason: $reason)")

                val currentTrackId = player.currentMediaItem?.mediaId
                if (currentTrackId != null && currentTrackId != lastSyncedTrackId) {
                    Timber.tag(TAG)
                        .d("[SYNC] Sending track change before play state: track = $currentTrackId")
                    player.currentMetadata?.let { metadata ->
                        sendTrackChangeInternal(metadata)
                        lastSyncedTrackId = currentTrackId

                        lastSyncedIsPlaying = false
                    }

                    if (playWhenReady) {
                        Timber.tag(TAG).d("[SYNC] Host is playing, sending PLAY after track change")
                        lastSyncedIsPlaying = true
                        val position = player.currentPosition
                        client.sendPlaybackAction(PlaybackActions.PLAY, position = position)
                    }
                    return
                }

                sendPlayState(playWhenReady, player)
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Error in onPlayWhenReadyChanged")
            }
        }

        private fun sendPlayState(playWhenReady: Boolean, player: Player) {
            try {
                val position = player.currentPosition

                if (playWhenReady) {
                    Timber.tag(TAG).d("Host sending PLAY at position $position")
                    client.sendPlaybackAction(PlaybackActions.PLAY, position = position)
                    lastSyncedIsPlaying = true
                } else if (!playWhenReady && (lastSyncedIsPlaying == true)) {
                    Timber.tag(TAG).d("Host sending PAUSE at position $position")
                    client.sendPlaybackAction(PlaybackActions.PAUSE, position = position)
                    lastSyncedIsPlaying = false
                }
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Error in sendPlayState")
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            try {
                if (isSyncing || !isInRoom) return
                if (mediaItem == null) return

                val connection = playerConnection ?: return
                val player = connection.player

                val trackId = mediaItem.mediaId

                if (!isHost) {
                    // The end of a song: the host moves everybody to the next one.
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) return
                    if (isCoHost) commandTrack(trackId) else suggestLocalTrackChange(trackId, player)
                    return
                }

                if (trackId == lastSyncedTrackId) return

                lastSyncedTrackId = trackId

                lastSyncedIsPlaying = false

                player.currentMetadata?.let { metadata ->
                    Timber.tag(TAG).d("Host sending track change: ${metadata.title}")
                    sendTrackChange(metadata)

                    val actor = metadata.suggestedBy ?: client.currentUsername
                    addSystemEvent(ChatSystemEventKind.TRACK_CHANGED, actor ?: "host", metadata.title)

                    val isPlaying = player.playWhenReady
                    if (isPlaying) {
                        Timber.tag(TAG).d("Host is playing during track change, sending PLAY")
                        lastSyncedIsPlaying = true

                        val position = player.currentPosition.coerceAtMost(TRACK_CHANGE_POSITION_CLAMP_MS)
                        client.sendPlaybackAction(PlaybackActions.PLAY, position = position)
                    }
                }
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Error in onMediaItemTransition")
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            try {
                if (!isSyncing && isCoHost) {
                    if (reason == Player.DISCONTINUITY_REASON_SEEK) commandSeek(oldPosition, newPosition)
                    return
                }
                if (isSyncing || !isHost || !isInRoom) return

                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    Timber.tag(TAG).d("Host sending SEEK to ${newPosition.positionMs}")
                    client.sendPlaybackAction(PlaybackActions.SEEK, position = newPosition.positionMs)
                }
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Error in onPositionDiscontinuity")
            }
        }
    }

    fun setPlayerConnection(connection: PlayerConnection?) {
        Timber.tag(TAG).d("setPlayerConnection: ${connection != null}, isInRoom: $isInRoom")

        try {
            val oldConnection = playerConnection
            if (playerListenerRegistered && oldConnection != null) {
                try {
                    oldConnection.player.removeListener(playerListener)
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Error removing old player listener")
                }
                playerListenerRegistered = false
            }

            playerConnection = connection
            oldConnection?.onQueueAddition = null
            connection?.onQueueAddition = ::commandQueueAddition

            if (connection != null && isInRoom) {
                try {
                    connection.player.addListener(playerListener)
                    playerListenerRegistered = true
                    Timber.tag(TAG).d("Added player listener for room sync")
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Failed to add player listener")
                    playerListenerRegistered = false
                }
            }

            if (connection != null && isInRoom && isHost) {
                startQueueSyncObservation()
                startHeartbeat()
                startVolumeSyncObservation()
            } else {
                stopQueueSyncObservation()
                stopHeartbeat()
                stopVolumeSyncObservation()
            }
            updateGuestMuteState()
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in setPlayerConnection")
        }
    }

    private fun observePreferences() {
        scope.launch {
            context.dataStore.data
                .map { it[ListenTogetherSyncVolumeKey] ?: false }
                .distinctUntilChanged()
                .collect { enabled ->
                    syncHostVolumeEnabled.value = enabled
                }
        }
    }

    fun initialize() {
        Timber.tag(TAG).d("Initializing ListenTogetherManager")
        eventCollectorJob?.cancel()
        eventCollectorJob = scope.launch {
            client.events.collect { event ->
                try {
                    Timber.tag(TAG).d("Received event: $event")
                    handleEvent(event)
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Error handling event: $event")
                }
            }
        }

        scope.launch {
            while (true) {
                delay(1000)
                val now = System.currentTimeMillis()
                val fresh = _typingUsers.value.filter { it.expiresAt > now }
                if (fresh.size != _typingUsers.value.size) {
                    _typingUsers.value = fresh
                }
            }
        }

        scope.launch {
            combine(connectionState, client.roomState) { cState, rState ->
                cState to rState
            }.collect { (cState, rState) ->
                idleDisconnectJob?.cancel()
                if (cState == ConnectionState.CONNECTED && rState == null) {
                    idleDisconnectJob = scope.launch {
                        delay(15 * 60 * 1000L)
                        Timber.tag(TAG).w("Idle disconnect timeout reached (15m without joining a room). Disconnecting...")
                        disconnect()
                    }
                }
            }
        }

        scope.launch {
            combine(client.roomState.map { it?.roomCode }.distinctUntilChanged(), roomVolumes.mine, role) { code, _, myRole -> code to myRole }
                .collect { (code, myRole) ->
                    enterRoom(code)
                    RoomPlayback.inRoom.value = code != null
                    RoomPlayback.followsHost.value = code != null && myRole == RoomRole.GUEST
                    RoomPlayback.gain.value = if (code != null) RoomVolumes.gain(roomVolumes.mine.value) else 1f
                }
        }

        scope.launch {
            combine(client.pendingJoinRequests, client.pendingSuggestions, coHosts.members) { _, _, _ -> }
                .collect { broadcastInbox() }
        }

        scope.launch {
            role.collect { newRole ->
                try {
                    val previousRole = lastRole
                    lastRole = newRole

                    val wasHost = previousRole == RoomRole.HOST
                    if (newRole == RoomRole.HOST && !wasHost) {
                        val connection = playerConnection
                        if (connection != null) {
                            Timber.tag(TAG).d("Role changed to HOST, starting sync services")
                            startQueueSyncObservation()
                            startHeartbeat()
                            startVolumeSyncObservation()

                            if (!playerListenerRegistered) {
                                try {
                                    connection.player.addListener(playerListener)
                                    playerListenerRegistered = true
                                } catch (e: Exception) {
                                    Timber.tag(TAG).e(e, "Failed to add player listener on role change")
                                }
                            }
                        }
                    } else if (newRole != RoomRole.HOST && wasHost) {
                        Timber.tag(TAG).d("Role changed from HOST, stopping sync services")
                        stopQueueSyncObservation()
                        stopHeartbeat()
                        stopVolumeSyncObservation()
                    }

                    if (newRole != RoomRole.NONE && newRole != RoomRole.HOST && !playerListenerRegistered) {
                        val connection = playerConnection
                        if (connection != null) {
                            try {
                                connection.player.addListener(playerListener)
                                playerListenerRegistered = true
                                Timber.tag(TAG).d("Added player listener as guest on role change")
                            } catch (e: Exception) {
                                Timber.tag(TAG).e(e, "Failed to add player listener on role change")
                            }
                        }
                    }
                    updateGuestMuteState()
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Error in role change handler")
                }
            }
        }
    }

    private fun handleEvent(event: ListenTogetherEvent) {
        when (event) {
            is ListenTogetherEvent.Connected -> {
                Timber.tag(TAG).d("Connected to server with userId: ${event.userId}")
            }

            is ListenTogetherEvent.RoomCreated -> {
                Timber.tag(TAG).d("Room created: ${event.roomCode}")
                try {
                    val connection = playerConnection
                    val player = connection?.player
                    if (player != null && !playerListenerRegistered) {
                        try {
                            player.addListener(playerListener)
                            playerListenerRegistered = true
                            Timber.tag(TAG).d("Added player listener as host")
                        } catch (e: Exception) {
                            Timber.tag(TAG).e(e, "Failed to add player listener on room create")
                        }
                    }

                    lastSyncedIsPlaying = player?.playWhenReady
                    lastSyncedTrackId = player?.currentMediaItem?.mediaId

                    player?.currentMetadata?.let { metadata ->
                        Timber.tag(TAG).d("Room created with existing track: ${metadata.title}")

                        sendTrackChangeInternal(metadata)

                        val isPlaying = player.playWhenReady
                        if (isPlaying) {
                            lastSyncedIsPlaying = true
                            val position = player.currentPosition
                            Timber.tag(TAG).d("Host already playing on room create, sending PLAY at $position")
                            client.sendPlaybackAction(PlaybackActions.PLAY, position = position)
                        }
                    }
                    startQueueSyncObservation()
                    startHeartbeat()
                    startVolumeSyncObservation()
                    broadcastCustomAvatar()
                    enterRoom(event.roomCode)
                    broadcastRoomVolume()

                    pendingRoomName?.let { name ->
                        _roomName.value = name
                        persistRoomName(event.roomCode, name)
                        client.sendRoomName(name)
                    }
                    pendingRoomName = null

                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Error handling RoomCreated event")
                }
            }

            is ListenTogetherEvent.JoinApproved -> {
                Timber.tag(TAG).d("Join approved for room: ${event.roomCode}")

                runCatching {
                    val connection = playerConnection
                    if (connection != null && !playerListenerRegistered) {
                        connection.player.addListener(playerListener)
                        playerListenerRegistered = true
                        Timber.tag(TAG).d("Added player listener as guest")
                    }
                }.onFailure {
                    Timber.tag(TAG).e(it, "Failed to add player listener on join")
                }

                saveMuteStateOnJoin()
                broadcastCustomAvatar()
                enterRoom(event.roomCode)
                broadcastRoomVolume()
                restorePersistedChatHistory(
                    otherMembers = event.state.users.filterNot { it.userId == userId.value },
                )
                loadPersistedRoomName(event.roomCode)

                applyPlaybackState(
                    currentTrack = event.state.currentTrack,
                    isPlaying = event.state.isPlaying,
                    position = event.state.position,
                    queue = event.state.queue

                )
                applyHostVolumeIfNeeded(event.state.volume)
                updateGuestMuteState()
            }

            is ListenTogetherEvent.PlaybackSync -> {
                Timber.tag(TAG).d("PlaybackSync received: ${event.action.action}")

                val actionType = event.action.action
                val isQueueOp = actionType == PlaybackActions.QUEUE_ADD ||
                        actionType == PlaybackActions.QUEUE_REMOVE ||
                        actionType == PlaybackActions.QUEUE_CLEAR
                if (!isHost || isQueueOp) {
                    handlePlaybackSync(event.action)
                }
            }

            is ListenTogetherEvent.UserJoined -> {
                Timber.tag(TAG).d("[SYNC] User joined: ${event.username}")

                broadcastCustomAvatar()
                broadcastRoomVolume()
                broadcastCoHosts()

                if (isHost) {
                    _roomName.value?.let { client.sendRoomName(it) }
                }

                if (event.userId != userId.value) {
                    addSystemEvent(ChatSystemEventKind.USER_JOINED, event.username)
                }

                restorePersistedChatHistory(
                    otherMembers = (roomState.value?.users ?: emptyList())
                        .filterNot { it.userId == userId.value },
                )

                if (isHost) {
                    try {
                        val connection = playerConnection
                        val player = connection?.player
                        player?.currentMetadata?.let { metadata ->
                            Timber.tag(TAG).d("[SYNC] Sending current track to newly joined user: ${metadata.title}")
                            sendTrackChangeInternal(metadata)

                            if (player.playWhenReady) {
                                val pos = player.currentPosition
                                Timber.tag(TAG).d("[SYNC] Host playing, sending PLAY at $pos for new joiner")
                                client.sendPlaybackAction(PlaybackActions.PLAY, position = pos)
                            }

                        }
                    } catch (e: Exception) {
                        Timber.tag(TAG).e(e, "Error handling UserJoined event")
                    }
                }
            }

            is ListenTogetherEvent.BufferWait -> {
                Timber.tag(TAG).d("BufferWait: waiting for ${event.waitingFor.size} users")
            }

            is ListenTogetherEvent.BufferComplete -> {
                Timber.tag(TAG).d("BufferComplete for track: ${event.trackId}")
                if (!isHost && bufferingTrackId == event.trackId) {
                    bufferCompleteReceivedForTrack = event.trackId
                    applyPendingSyncIfReady()
                }
            }

            is ListenTogetherEvent.SyncStateReceived -> {
                Timber.tag(TAG).d("SyncStateReceived: playing=${event.state.isPlaying}, pos=${event.state.position}, track=${event.state.currentTrack?.id}")
                if (!isHost) {
                    handleSyncState(event.state)
                }
            }

            is ListenTogetherEvent.Kicked -> {
                Timber.tag(TAG).d("Kicked from room: ${event.reason}")
                cleanup()
            }

            is ListenTogetherEvent.Disconnected -> {
                Timber.tag(TAG).d("Disconnected from server")

            }

            is ListenTogetherEvent.Reconnecting -> {
                Timber.tag(TAG).d("Reconnecting: attempt ${event.attempt}/${event.maxAttempts}")
            }

            is ListenTogetherEvent.Reconnected -> {
                Timber.tag(TAG).d("Reconnected to room: ${event.roomCode}, isHost: ${event.isHost}")
                enterRoom(event.roomCode)
                broadcastRoomVolume()
                broadcastCoHosts()
                restorePersistedChatHistory(
                    otherMembers = event.state.users.filterNot { it.userId == userId.value },
                )
                try {
                    val connection = playerConnection
                    val player = connection?.player
                    if (player != null && !playerListenerRegistered) {
                        try {
                            player.addListener(playerListener)
                            playerListenerRegistered = true
                            Timber.tag(TAG).d("Re-added player listener after reconnect")
                        } catch (e: Exception) {
                            Timber.tag(TAG).e(e, "Failed to re-add player listener after reconnect")
                        }
                    }

                    if (event.isHost) {
                        lastSyncedIsPlaying = player?.playWhenReady
                        lastSyncedTrackId = player?.currentMediaItem?.mediaId

                        val currentMetadata = player?.currentMetadata
                        if (currentMetadata != null) {
                            val serverTrackId = event.state.currentTrack?.id
                            if (serverTrackId != currentMetadata.id) {
                                Timber.tag(TAG).d("Reconnected as host, server track ($serverTrackId) differs from local (${currentMetadata.id}), syncing")
                                sendTrackChangeInternal(currentMetadata)
                            } else {
                                Timber.tag(TAG).d("Reconnected as host, server already has current track $serverTrackId")
                            }

                            scope.launch {
                                delay(500)
                                try {
                                    val currentPlayer = playerConnection?.player
                                    if (currentPlayer?.playWhenReady == true) {
                                        val pos = currentPlayer.currentPosition
                                        Timber.tag(TAG)
                                            .d("Reconnected host is playing, sending PLAY at $pos")
                                        client.sendPlaybackAction(PlaybackActions.PLAY, position = pos)
                                    }
                                } catch (e: Exception) {
                                    Timber.tag(TAG).e(e, "Error sending play state after reconnect")
                                }
                            }
                        }
                    } else {
                        Timber.tag(TAG).d("Reconnected as guest, syncing to host's current state")
                        applyPlaybackState(
                            currentTrack = event.state.currentTrack,
                            isPlaying = event.state.isPlaying,
                            position = event.state.position,
                            queue = event.state.queue,
                            bypassBuffer = true
                        )
                        applyHostVolumeIfNeeded(event.state.volume)

                        scope.launch {
                            if (isInRoom && !isHost) {
                                Timber.tag(TAG).d("Requesting fresh sync after reconnect")
                                requestSync()
                            }
                        }
                    }
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Error handling Reconnected event")
                }
            }

            is ListenTogetherEvent.UserLeft -> {
                Timber.tag(TAG).d("User left: ${event.username}")
                roomVolumes.onLeft(event.userId)
                coHosts.remove(event.userId)
                if (event.userId != userId.value) {
                    addSystemEvent(ChatSystemEventKind.USER_LEFT, event.username)
                }
            }

            is ListenTogetherEvent.UserReconnected -> {
                Timber.tag(TAG).d("User reconnected: ${event.username}")
                broadcastRoomVolume()
                broadcastCoHosts()

                if (event.userId != userId.value) {
                    addSystemEvent(ChatSystemEventKind.USER_RECONNECTED, event.username)
                }
            }

            is ListenTogetherEvent.UserDisconnected -> {
                Timber.tag(TAG).d("User temporarily disconnected: ${event.username}")
                if (event.userId != userId.value) {
                    addSystemEvent(ChatSystemEventKind.USER_DISCONNECTED, event.username)
                }
            }

            is ListenTogetherEvent.HostChanged -> {
                Timber.tag(TAG).d("Host changed: new host is ${event.newHostName} (${event.newHostId})")
                addSystemEvent(ChatSystemEventKind.HOST_CHANGED, event.newHostName)
                val wasHost = isHost
                val nowIsHost = event.newHostId == userId.value
                coHosts.remove(event.newHostId)
                _sharedJoinRequests.value = emptyList()
                _sharedSuggestions.value = emptyList()
                if (nowIsHost) broadcastCoHosts()

                if (wasHost && !nowIsHost) {
                    Timber.tag(TAG).d("Local user lost host role")
                    stopQueueSyncObservation()
                    stopVolumeSyncObservation()
                    if (playerListenerRegistered) {
                        playerConnection?.player?.removeListener(playerListener)
                        playerListenerRegistered = false
                    }

                    updateGuestMuteState()
                } else if (!wasHost && nowIsHost) {
                    Timber.tag(TAG).d("Local user gained host role")
                    updateGuestMuteState()

                    val connection = playerConnection
                    val player = connection?.player
                    if (player != null && !playerListenerRegistered) {
                        try {
                            player.addListener(playerListener)
                            playerListenerRegistered = true
                            Timber.tag(TAG).d("Added player listener as new host")
                        } catch (e: Exception) {
                            Timber.tag(TAG).e(e, "Failed to add player listener on host transfer")
                        }
                    }

                    startQueueSyncObservation()
                    startVolumeSyncObservation()

                    val metadata = player?.currentMetadata
                    if (metadata != null) {
                        Timber.tag(TAG).d("New host sending current track: ${metadata.title}")
                        sendTrackChangeInternal(metadata)

                        if (player.playWhenReady) {
                            val position = player.currentPosition
                            Timber.tag(TAG).d("New host is playing, sending PLAY at $position")
                            client.sendPlaybackAction(PlaybackActions.PLAY, position = position)
                        }
                    }
                }
            }

            is ListenTogetherEvent.JoinRequestReceived -> {
                Timber.tag(TAG).d("Join request received from ${event.username}")

            }

            is ListenTogetherEvent.LocalSuggestionApproved -> {
                applyApprovedSuggestion(event.payload.trackInfo, event.playImmediately)
            }

            is ListenTogetherEvent.SuggestionRejected -> {
                lastSuggestedTrackId = null
            }

            is ListenTogetherEvent.ConnectionError -> {
                Timber.tag(TAG).e("Connection error: ${event.error}")
                cleanup()
            }

            is ListenTogetherEvent.ChatMessageReceived -> {
                Timber.tag(TAG).d("Chat message received from ${event.payload.username}")

                val payload =
                    if (event.payload.userId == userId.value && !hasOtherRoomMembers()) {
                        event.payload.copy(solo = true)
                    } else {
                        event.payload
                    }

                val exists = _chatMessages.value.any { it.timestamp == payload.timestamp && it.userId == payload.userId }
                if (!exists) {
                    _chatMessages.value = _chatMessages.value + payload
                    if (payload.userId != userId.value) {
                        _unreadMessageCount.value++
                        _chatMessageEvents.tryEmit(payload)

                        val myName = client.currentUsername
                        if (myName != null && payload.mentions.any { it.equals(myName, ignoreCase = true) }) {
                            _mentionCount.value++
                        }
                    }
                    scheduleChatPersist()
                } else {
                    Timber.tag(TAG).w("Ignoring duplicate chat message from ${payload.username}")
                }
            }

            is ListenTogetherEvent.RoomNameChanged -> {
                Timber.tag(TAG).d("Room name changed to \"${event.name}\" by ${event.username}")
                if (event.userId != userId.value) {
                    _roomName.value = event.name
                    roomState.value?.roomCode?.let { persistRoomName(it, event.name) }
                    addSystemEvent(ChatSystemEventKind.ROOM_RENAMED, event.username, event.name)
                }
            }

            is ListenTogetherEvent.ChatControlReceived -> {
                applyChatControl(event.userId, event.username, event.event)
            }

            else -> {  }
        }
    }

    private fun verifySeekApplied(player: androidx.media3.common.Player, targetPos: Long) {
        scope.launch {
            delay(600)
            try {
                if (player.playbackState != androidx.media3.common.Player.STATE_READY) {
                    withTimeoutOrNull(4000) {
                        while (player.playbackState != androidx.media3.common.Player.STATE_READY) delay(150)
                    }
                }
                val diff = kotlin.math.abs(player.currentPosition - targetPos)
                if (diff > PLAYBACK_POSITION_TOLERANCE_MS) {
                    Timber.tag(TAG).d("Sync seek landed short (${player.currentPosition} vs $targetPos) — re-seeking")
                    isSyncing = true
                    try {
                        player.seekTo(targetPos)
                        delay(200)
                    } finally {
                        isSyncing = false
                    }
                }
            } catch (e: Exception) {
                Timber.tag(TAG).d("Seek verification skipped: ${e.message}")
            }
        }
    }

    private fun addSystemEvent(kind: ChatSystemEventKind, actor: String, detail: String? = null) {
        val event = ChatSystemEvent(
            timestamp = System.currentTimeMillis(),
            kind = kind,
            actor = actor,
            detail = detail,
        )
        _chatSystemEvents.value = (_chatSystemEvents.value + event).takeLast(MAX_PERSISTED_CHAT_MESSAGES)
        scheduleChatPersist()
    }

    private fun persistRoomName(roomCode: String, name: String) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                context.dataStore.edit { prefs ->
                    prefs[ListenTogetherRoomNamesKey] =
                        chatHistoryJson.encodeToString(
                            RoomNameMap.serializer(),
                            RoomNameMap((chatHistoryJson.decodeFromString(
                                RoomNameMap.serializer(),
                                prefs[ListenTogetherRoomNamesKey] ?: "{}"
                            ).names + (roomCode to name))),
                        )
                }
            }.onFailure { Timber.tag(TAG).e(it, "Failed to persist room name") }
        }
    }

    private fun loadPersistedRoomName(roomCode: String) {
        scope.launch(Dispatchers.IO) {
            val stored = runCatching {
                context.dataStore.data.first()[ListenTogetherRoomNamesKey]
            }.getOrNull() ?: return@launch
            val name = runCatching {
                chatHistoryJson.decodeFromString(RoomNameMap.serializer(), stored).names[roomCode]
            }.getOrNull() ?: return@launch
            withContext(Dispatchers.Main) {
                if (_roomName.value == null && name.isNotBlank()) _roomName.value = name
            }
        }
    }

    private fun cleanup() {
        if (lastRole == RoomRole.GUEST) {
            restoreGuestMuteState()
        }
        if (playerListenerRegistered) {
            playerConnection?.player?.removeListener(playerListener)
            playerListenerRegistered = false
        }
        stopQueueSyncObservation()
        stopHeartbeat()
        stopVolumeSyncObservation()

        lastSyncedIsPlaying = null
        lastSyncedTrackId = null
        lastSuggestedTrackId = null
        bufferingTrackId = null
        isSyncing = false
        bufferCompleteReceivedForTrack = null
        lastRole = RoomRole.NONE
        lastSyncActionTime = 0L
        ++currentTrackGeneration
        _chatMessages.value = emptyList()
        _chatSystemEvents.value = emptyList()
        _roomName.value = null
        pendingRoomName = null
        _unreadMessageCount.value = 0
        _mentionCount.value = 0
        _typingUsers.value = emptyList()
    }

    private fun updateGuestMuteState() {
        restoreGuestMuteState()
    }

    private fun saveMuteStateOnJoin() {
    }

    private fun restoreGuestMuteState() {
    }

    private fun applyHostVolumeIfNeeded(volume: Float?) {
        if (!syncHostVolumeEnabled.value || isHost || !isInRoom) return
        val connection = playerConnection ?: return
        val target = volume?.coerceIn(0f, 1f) ?: return
        connection.service.playerVolume.value = target
    }

    private fun applyPendingSyncIfReady() {
        val pending = pendingSyncState ?: return
        val pendingTrackId = pending.currentTrack?.id ?: bufferingTrackId ?: return
        val completeForTrack = bufferCompleteReceivedForTrack

        if (completeForTrack != pendingTrackId) return

        val connection = playerConnection ?: return
        val player = connection.player

        Timber.tag(TAG).d("Applying pending sync: track=$pendingTrackId, pos=${pending.position}, play=${pending.isPlaying}")
        isSyncing = true

        val targetPos = pending.position
        val posDiff = kotlin.math.abs(player.currentPosition - targetPos)
        val willPlay = pending.isPlaying

        val tolerance = if (willPlay && player.playWhenReady) PLAYBACK_POSITION_TOLERANCE_MS else POSITION_TOLERANCE_MS

        if (posDiff > tolerance) {
            Timber.tag(TAG).d("Applying pending sync: seeking ${player.currentPosition} -> $targetPos (diff ${posDiff}ms > ${tolerance}ms)")
            player.seekTo(targetPos)

            verifySeekApplied(player, targetPos)
        } else {
            Timber.tag(TAG).d("Applying pending sync: skipping seek (diff ${posDiff}ms < ${tolerance}ms)")
        }

        if (willPlay && !player.playWhenReady) {
            Timber.tag(TAG).d("Applying pending sync: starting playback")
            player.playForSync()
        } else if (!willPlay && player.playWhenReady) {
            Timber.tag(TAG).d("Applying pending sync: pausing playback")
            player.pause()
        }

        scope.launch {
            delay(200)
            isSyncing = false
        }

        bufferingTrackId = null
        pendingSyncState = null
        bufferCompleteReceivedForTrack = null
    }

    private fun handlePlaybackSync(action: PlaybackActionPayload) {
        val connection = playerConnection
        if (connection == null) {
            Timber.tag(TAG).w("Cannot sync playback - no player connection")
            return
        }
        val player = connection.player

        Timber.tag(TAG).d("Handling playback sync: ${action.action}, position: ${action.position}")

        isSyncing = !isHost

        try {
            when (action.action) {
                PlaybackActions.PLAY -> {
                    val basePos = action.position ?: 0L
                    val now = System.currentTimeMillis()

                    val adjustedPos = action.serverTime?.let { serverTime ->
                        basePos + (now - serverTime).coerceIn(0L, MAX_TRANSIT_ADJUSTMENT_MS)
                    } ?: basePos

                    Timber.tag(TAG).d("Guest: PLAY at position $adjustedPos, currently playing=${player.playWhenReady}")

                    if (bufferingTrackId != null) {
                        pendingSyncState = (pendingSyncState ?: SyncStatePayload(
                            currentTrack = roomState.value?.currentTrack,
                            isPlaying = true,
                            position = adjustedPos,
                            lastUpdate = now
                        )).copy(
                            isPlaying = true,
                            position = adjustedPos,
                            lastUpdate = now
                        )
                        applyPendingSyncIfReady()
                        return
                    }

                    val posDiff = kotlin.math.abs(player.currentPosition - adjustedPos)
                    val alreadyPlaying = player.playWhenReady

                    if (alreadyPlaying && posDiff < POSITION_TOLERANCE_MS && (now - lastSyncActionTime) < SYNC_DEBOUNCE_THRESHOLD_MS) {
                        Timber.tag(TAG).d("Guest: PLAY debounced - already playing and in sync (diff ${posDiff}ms)")
                        return
                    }

                    if (alreadyPlaying) {
                        if (posDiff > PLAYBACK_POSITION_TOLERANCE_MS) {
                            Timber.tag(TAG).d("Guest: PLAY seeking during playback ${player.currentPosition} -> $adjustedPos (diff ${posDiff}ms)")
                            player.seekTo(adjustedPos)
                            verifySeekApplied(player, adjustedPos)
                        } else {
                            Timber.tag(TAG).d("Guest: PLAY skipping seek - already playing, drift acceptable (${posDiff}ms < ${PLAYBACK_POSITION_TOLERANCE_MS}ms)")
                        }
                    } else {
                        if (posDiff > POSITION_TOLERANCE_MS) {
                            Timber.tag(TAG).d("Guest: PLAY seeking while paused ${player.currentPosition} -> $adjustedPos (diff ${posDiff}ms)")
                            player.seekTo(adjustedPos)
                            verifySeekApplied(player, adjustedPos)
                        }

                        Timber.tag(TAG).d("Guest: Starting playback")
                        player.playForSync()
                    }
                    lastSyncActionTime = now
                }

                PlaybackActions.PAUSE -> {
                    val pos = action.position ?: 0L
                    val now = System.currentTimeMillis()

                    Timber.tag(TAG).d("Guest: PAUSE at position $pos, currently playing=${player.playWhenReady}")

                    if (bufferingTrackId != null) {
                        pendingSyncState = (pendingSyncState ?: SyncStatePayload(
                            currentTrack = roomState.value?.currentTrack,
                            isPlaying = false,
                            position = pos,
                            lastUpdate = now
                        )).copy(
                            isPlaying = false,
                            position = pos,
                            lastUpdate = now
                        )
                        applyPendingSyncIfReady()
                        return
                    }

                    val posDiff = kotlin.math.abs(player.currentPosition - pos)
                    val alreadyPaused = !player.playWhenReady

                    if (alreadyPaused && posDiff < POSITION_TOLERANCE_MS && (now - lastSyncActionTime) < SYNC_DEBOUNCE_THRESHOLD_MS) {
                        Timber.tag(TAG).d("Guest: PAUSE debounced - already paused and in sync (diff ${posDiff}ms)")
                        return
                    }

                    if (player.playWhenReady) {
                        Timber.tag(TAG).d("Guest: Pausing playback")
                        player.pause()
                    }

                    if (posDiff > POSITION_TOLERANCE_MS) {
                        Timber.tag(TAG).d("Guest: PAUSE seeking ${player.currentPosition} -> $pos (diff ${posDiff}ms)")
                        player.seekTo(pos)
                    } else {
                        Timber.tag(TAG).d("Guest: PAUSE skipping seek (diff ${posDiff}ms < ${POSITION_TOLERANCE_MS}ms)")
                    }
                    lastSyncActionTime = now
                }

                PlaybackActions.SEEK -> {
                    val pos = action.position ?: 0L
                    val now = System.currentTimeMillis()

                    if (now - lastSyncActionTime < SYNC_DEBOUNCE_THRESHOLD_MS) {
                        Timber.tag(TAG).d("Guest: SEEK debounced (only ${now - lastSyncActionTime}ms since last sync)")
                        return
                    }

                    if (kotlin.math.abs(player.currentPosition - pos) > POSITION_TOLERANCE_MS) {
                        Timber.tag(TAG).d("Guest: SEEK to $pos from ${player.currentPosition} (diff > ${POSITION_TOLERANCE_MS}ms)")
                        player.seekTo(pos)
                        lastSyncActionTime = now
                    } else {
                        Timber.tag(TAG).d("Guest: SEEK ignored (position diff < ${POSITION_TOLERANCE_MS}ms)")
                    }
                }

                PlaybackActions.CHANGE_TRACK -> {
                    action.trackInfo?.let { track ->
                        Timber.tag(TAG).d("Guest: CHANGE_TRACK to ${track.title}, queue size=${action.queue?.size}")

                        val hostName = roomState.value?.let { state ->
                            state.users.firstOrNull { it.userId == state.hostId }?.username
                        }
                        addSystemEvent(
                            ChatSystemEventKind.TRACK_CHANGED,
                            track.suggestedBy ?: hostName ?: "host",
                            track.title,
                        )

                        lastSyncActionTime = 0L

                        lastSuggestedTrackId = null

                        if (action.queue != null && action.queue.isNotEmpty()) {
                            val queueTitle = action.queueTitle
                            applyPlaybackState(
                                currentTrack = track,
                                isPlaying = false,
                                position = 0,
                                queue = action.queue,
                                queueTitle = queueTitle
                            )
                        } else {
                            bufferingTrackId = track.id
                            syncToTrack(track, false, 0)
                        }
                    }
                }

                PlaybackActions.SKIP_NEXT -> {
                    Timber.tag(TAG).d("Guest: SKIP_NEXT")
                    connection.seekToNext()
                }

                PlaybackActions.SKIP_PREV -> {
                    Timber.tag(TAG).d("Guest: SKIP_PREV")
                    connection.seekToPrevious()
                }

                PlaybackActions.QUEUE_ADD -> {
                    val track = action.trackInfo
                    if (track == null) {
                        Timber.tag(TAG).w("QUEUE_ADD missing trackInfo")
                    } else {
                        Timber.tag(TAG).d("Guest: QUEUE_ADD ${track.title}, insertNext=${action.insertNext == true}")
                        scope.launch(Dispatchers.IO) {
                            YouTube.queue(listOf(track.id)).onSuccess { list ->
                                val mediaItem = list.firstOrNull()?.toMediaMetadata()?.copy(
                                    suggestedBy = track.suggestedBy
                                )?.toMediaItem()
                                if (mediaItem != null) {
                                    launch(Dispatchers.Main) {
                                        // The host already put an accepted suggestion in the queue itself.
                                        if (player.indexInQueue(track) >= 0) return@launch
                                        if (action.insertNext == true) {
                                            connection.service.playNext(listOf(mediaItem), false)
                                        } else {
                                            connection.service.addToQueue(listOf(mediaItem), false)
                                        }
                                    }
                                } else {
                                    Timber.tag(TAG).w("QUEUE_ADD failed to resolve media item for ${track.id}")
                                }
                            }.onFailure {
                                Timber.tag(TAG).e(it, "QUEUE_ADD metadata fetch failed")
                            }
                        }
                    }
                }

                PlaybackActions.QUEUE_REMOVE -> {
                    val removeId = action.trackId
                    if (removeId.isNullOrEmpty()) {
                        Timber.tag(TAG).w("QUEUE_REMOVE missing trackId")
                    } else {
                        val startIndex = player.currentMediaItemIndex + 1
                        var removeIndex = -1
                        val total = player.mediaItemCount
                        for (i in startIndex until total) {
                            val id = player.getMediaItemAt(i).mediaId
                            if (id == removeId) { removeIndex = i; break }
                        }
                        if (removeIndex >= 0) {
                            Timber.tag(TAG).d("Guest: QUEUE_REMOVE index=$removeIndex id=$removeId")
                            player.removeMediaItem(removeIndex)
                        } else {
                            Timber.tag(TAG).w("QUEUE_REMOVE id not found in queue: $removeId")
                        }
                    }
                }

                PlaybackActions.QUEUE_CLEAR -> {
                    val currentIndex = player.currentMediaItemIndex
                    val count = player.mediaItemCount
                    val itemsAfter = count - (currentIndex + 1)
                    if (itemsAfter > 0) {
                        Timber.tag(TAG).d("Guest: QUEUE_CLEAR removing $itemsAfter items after current")
                        player.removeMediaItems(currentIndex + 1, count - (currentIndex + 1))
                    }
                }

                PlaybackActions.SET_VOLUME -> {
                    applyHostVolumeIfNeeded(action.volume)
                }

                PlaybackActions.SYNC_QUEUE -> {
                    val queue = action.queue
                    val queueTitle = action.queueTitle
                    if (queue != null) {
                        Timber.tag(TAG).d("Guest: SYNC_QUEUE size=${queue.size}")

                        activeSyncJob?.cancel()

                        scope.launch(Dispatchers.Main) {
                            if (playerConnection !== connection) return@launch
                            val player = connection.player

                            val mediaItems = queue.map { track ->
                                track.toMediaMetadata().toMediaItem()
                            }

                            val currentId = player.currentMediaItem?.mediaId
                            var newIndex = -1
                            if (currentId != null) {
                                newIndex = mediaItems.indexOfFirst { it.mediaId == currentId }
                            }

                            val currentPos = player.currentPosition
                            val wasPlaying = player.isPlaying
                            connection.service.prepareForRoomQueue()

                            if (newIndex != -1) {
                                player.setMediaItems(mediaItems, newIndex, currentPos)
                            } else {
                                player.setMediaItems(mediaItems)
                            }

                            if (wasPlaying && !player.isPlaying) {
                                player.playForSync()
                            }

                            try {
                                connection.service.queueTitle = queueTitle
                            } catch (e: Exception) {
                                Timber.tag(TAG).e(e, "Failed to set queue title during SYNC_QUEUE")
                            }
                        }
                    }
                }
            }
        } finally {
            scope.launch {
                delay(200)
                isSyncing = false
            }
        }
    }

    private fun handleSyncState(state: SyncStatePayload) {
        val now = System.currentTimeMillis()
        val adjustedPos = if (state.isPlaying) {
            state.position + kotlin.math.max(0L, now - state.lastUpdate)
        } else {
            state.position
        }

        Timber.tag(TAG).d("handleSyncState: playing=${state.isPlaying}, pos=${state.position} -> adj=$adjustedPos, track=${state.currentTrack?.id}")

        applyPlaybackState(
            currentTrack = state.currentTrack,
            isPlaying = state.isPlaying,
            position = adjustedPos,
            queue = state.queue,
            bypassBuffer = true
        )
        applyHostVolumeIfNeeded(state.volume)
    }

    private fun applyPlaybackState(
        currentTrack: TrackInfo?,
        isPlaying: Boolean,
        position: Long,
        queue: List<TrackInfo>?,
        queueTitle: String? = null,
        bypassBuffer: Boolean = false
    ) {
        val connection = playerConnection
        if (connection == null) {
            Timber.tag(TAG).w("Cannot apply playback state - no player")
            return
        }
        val player = connection.player

        Timber.tag(TAG).d("Applying playback state: track=${currentTrack?.id}, pos=$position, queue=${queue?.size}, bypassBuffer=$bypassBuffer")

        activeSyncJob?.cancel()

        if (currentTrack == null) {
            Timber.tag(TAG).d("No track in state, pausing")
            val generation = ++currentTrackGeneration
            scope.launch(Dispatchers.Main) {
                if (currentTrackGeneration != generation) {
                    Timber.tag(TAG).d("Skipping stale track generation: $generation vs current $currentTrackGeneration")
                    return@launch
                }

                if (playerConnection !== connection) return@launch
                isSyncing = true
                connection.service.prepareForRoomQueue()
                if (queue != null && queue.isNotEmpty()) {
                    val mediaItems = queue.map { it.toMediaMetadata().toMediaItem() }
                    player.setMediaItems(mediaItems)
                } else if (queue != null) {
                    player.clearMediaItems()
                }
                player.pause()
                try {
                    connection.service.queueTitle = queueTitle
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Failed to set queue title for empty state")
                }
                isSyncing = false
            }
            return
        }

        bufferingTrackId = currentTrack.id
        val generation = ++currentTrackGeneration

        scope.launch(Dispatchers.Main) {
            if (currentTrackGeneration != generation) {
                Timber.tag(TAG).d("Skipping stale track generation: $generation vs current $currentTrackGeneration (track ${currentTrack.id})")
                return@launch
            }

            if (playerConnection !== connection) return@launch
            isSyncing = true

            try {
                if (currentTrackGeneration != generation) {
                    Timber.tag(TAG).d("Stale generation detected before setMediaItems: $generation vs $currentTrackGeneration")
                    return@launch
                }
                connection.service.prepareForRoomQueue()

                if (queue != null && queue.isNotEmpty()) {
                    val mediaItems = queue.map { it.toMediaMetadata().toMediaItem() }

                    var startIndex = mediaItems.indexOfFirst { it.mediaId == currentTrack.id }
                    if (startIndex == -1) {
                        Timber.tag(TAG).w("Current track ${currentTrack.id} not found in queue, defaulting to 0")
                        val singleItem = currentTrack.toMediaMetadata().toMediaItem()

                        player.setMediaItems(listOf(singleItem), 0, position)
                    } else {
                        player.setMediaItems(mediaItems, startIndex, position)
                    }
                } else {
                    Timber.tag(TAG).d("No queue in state, loading single track")

                    val item = currentTrack.toMediaMetadata().toMediaItem()
                    player.setMediaItems(listOf(item), 0, position)
                }

                player.seekTo(position)

                try {
                    connection.service.queueTitle = queueTitle ?: "Listen Together"
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Failed to set queue title during applyPlaybackState")
                }

                if (bypassBuffer) {
                    Timber.tag(TAG).d("Bypass buffer: immediately applying play=$isPlaying at pos=$position")

                    var attempts = 0
                    while (player.playbackState != Player.STATE_READY && attempts < 100) {
                        delay(50)
                        attempts++
                    }
                    if (player.playbackState == Player.STATE_READY) {
                        Timber.tag(TAG).d("Player ready after ${attempts * 50}ms, seeking to $position")
                        player.seekTo(position)
                        if (isPlaying) {
                            player.playForSync()
                            Timber.tag(TAG).d("Bypass: PLAY issued")
                        } else {
                            player.pause()
                            Timber.tag(TAG).d("Bypass: PAUSE issued")
                        }
                    } else {
                        Timber.tag(TAG).w("Player not ready after 5s timeout during bypass sync")
                    }

                    pendingSyncState = null
                    bufferingTrackId = null
                    bufferCompleteReceivedForTrack = null
                } else {
                    player.pause()
                    pendingSyncState = SyncStatePayload(
                        currentTrack = currentTrack,
                        isPlaying = isPlaying,
                        position = position,
                        lastUpdate = System.currentTimeMillis()
                    )
                    applyPendingSyncIfReady()
                    client.sendBufferReady(currentTrack.id)
                }

            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Error applying playback state")
            } finally {
                delay(200)
                isSyncing = false
            }
        }
    }

    private fun syncToTrack(track: TrackInfo, shouldPlay: Boolean, position: Long) {
        Timber.tag(TAG).d("syncToTrack: ${track.title}, play: $shouldPlay, pos: $position")

        bufferingTrackId = track.id
        val generation = currentTrackGeneration

        activeSyncJob?.cancel()
        activeSyncJob = scope.launch(Dispatchers.IO) {
            try {
                if (currentTrackGeneration != generation) {
                    Timber.tag(TAG).d("Skipping stale syncToTrack for ${track.id} (generation $generation vs $currentTrackGeneration)")
                    isSyncing = false
                    return@launch
                }

                YouTube.queue(listOf(track.id)).onSuccess { queue ->
                    Timber.tag(TAG).d("Got queue for track ${track.id}")
                    launch(Dispatchers.Main) {
                        if (currentTrackGeneration != generation) {
                            Timber.tag(TAG).d("Skipping stale track application for ${track.id} (generation $generation vs $currentTrackGeneration)")
                            isSyncing = false
                            return@launch
                        }

                        val connection = playerConnection ?: run {
                            isSyncing = false
                            return@launch
                        }
                        if (playerConnection !== connection) {
                            isSyncing = false
                            return@launch
                        }
                        isSyncing = true

                        connection.playQueue(
                            YouTubeQueue(
                                endpoint = WatchEndpoint(videoId = track.id),
                                preloadItem = queue.firstOrNull()?.toMediaMetadata()
                            )
                        )
                        try {
                            connection.service.queueTitle = "Listen Together"
                        } catch (e: Exception) {
                            Timber.tag(TAG).e(e, "Failed to set queue title")
                        }

                        var waitCount = 0
                        while (waitCount < 40) {
                            if (currentTrackGeneration != generation) {
                                Timber.tag(TAG).d("Generation changed while waiting for player ready - aborting sync for ${track.id}")
                                isSyncing = false
                                return@launch
                            }
                            try {
                                val player = connection.player
                                if (player.playbackState == Player.STATE_READY) {
                                    Timber.tag(TAG).d("Player ready after ${waitCount * 50}ms")
                                    break
                                }
                            } catch (e: Exception) {
                                Timber.tag(TAG).e(e, "Error checking player state")
                                break
                            }
                            delay(50)
                            waitCount++
                        }

                        connection.player.pause()

                        pendingSyncState = SyncStatePayload(
                            currentTrack = track,
                            isPlaying = shouldPlay,
                            position = position,
                            lastUpdate = System.currentTimeMillis()
                        )

                        applyPendingSyncIfReady()

                        client.sendBufferReady(track.id)
                        Timber.tag(TAG).d("Sent buffer ready for ${track.id}, pending sync stored: pos=$position, play=$shouldPlay")

                        delay(100)
                        isSyncing = false
                    }
                }.onFailure { e ->
                    Timber.tag(TAG).e(e, "Failed to load track ${track.id}")
                    isSyncing = false
                }
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Error syncing to track")
                isSyncing = false
            }
        }
    }

    fun connect() {
        Timber.tag(TAG).d("Connecting to server")
        client.connect()
    }

    fun disconnect() {
        Timber.tag(TAG).d("Disconnecting from server")
        cleanup()
        client.disconnect()
    }

    fun createRoom(username: String, roomName: String? = null) {
        Timber.tag(TAG).d("Creating room with username: $username, name: $roomName")
        pendingRoomName = roomName?.trim()?.takeIf { it.isNotEmpty() }?.take(64)
        client.createRoom(username)
    }

    fun joinRoom(roomCode: String, username: String) {
        Timber.tag(TAG).d("Joining room $roomCode as $username")
        client.joinRoom(roomCode, username)
    }

    fun leaveRoom() {
        Timber.tag(TAG).d("Leaving room")
        cleanup()
        client.leaveRoom()
    }

    fun approveJoin(userId: String) {
        if (isCoHost) sendHostCommand(RoomCoHosts.ACCEPT_JOIN, targetUserId = userId) else client.approveJoin(userId)
    }

    fun rejectJoin(userId: String, reason: String? = null) {
        if (isCoHost) sendHostCommand(RoomCoHosts.REFUSE_JOIN, targetUserId = userId) else client.rejectJoin(userId, reason)
    }

    fun kickUser(userId: String, reason: String? = null) {
        if (isCoHost) sendHostCommand(RoomCoHosts.KICK, targetUserId = userId) else client.kickUser(userId, reason)
    }

    fun kickAndBlockUser(userId: String, username: String, reason: String) {
        if (isCoHost) {
            sendHostCommand(RoomCoHosts.BLOCK, targetUserId = userId)
        } else {
            client.blockUser(username)
            client.kickUser(userId, reason)
        }
    }

    fun blockUser(username: String) = client.blockUser(username)

    fun unblockUser(username: String) = client.unblockUser(username)

    fun getBlockedUsernames(): Set<String> = blockedUsernames.value

    fun transferHost(newHostId: String) = client.transferHost(newHostId)

    fun sendTrackChange(metadata: MediaMetadata) {
        if (!isHost || isSyncing) return
        sendTrackChangeInternal(metadata)
    }

    private fun sendTrackChangeInternal(metadata: MediaMetadata) {
        if (!isHost) return

        val durationMs = if (metadata.duration > 0) metadata.duration.toLong() * 1000 else 180000L

        val trackInfo = TrackInfo(
            id = metadata.id,
            title = metadata.title,
            artist = metadata.artists.joinToString(", ") { it.name },
            album = metadata.album?.title,
            duration = durationMs,
            thumbnail = metadata.thumbnailUrl,
            suggestedBy = metadata.suggestedBy
        )

        Timber.tag(TAG).d("Sending track change: ${trackInfo.title}, duration: $durationMs")

        val currentQueue = try {
            playerConnection?.player?.getQueueWindows()?.map { it.toTrackInfo() }
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Failed to get current queue")
            null
        }
        val currentTitle = try {
            playerConnection?.queueTitle?.value
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Failed to get current title")
            null
        }

        client.sendPlaybackAction(
            PlaybackActions.CHANGE_TRACK,
            queueTitle = currentTitle,
            trackInfo = trackInfo,
            queue = currentQueue
        )
    }

    private fun startQueueSyncObservation() {
        if (queueObserverJob?.isActive == true) return

        Timber.tag(TAG).d("Starting queue sync observation")
        queueObserverJob = scope.launch {
            playerConnection?.queueWindows
                ?.map { windows ->
                    windows.map { it.toTrackInfo() }
                }
                ?.distinctUntilChanged()
                ?.collectLatest { tracks ->
                    if (!isHost || !isInRoom) return@collectLatest

                    delay(500)

                    Timber.tag(TAG).d("Sending SYNC_QUEUE with ${tracks.size} items")
                    val queueTitle = try {
                        playerConnection?.queueTitle?.value
                    } catch (e: Exception) {
                        Timber.tag(TAG).e(e, "Failed to get queue title")
                        null
                    }
                    client.sendPlaybackAction(
                        PlaybackActions.SYNC_QUEUE,
                        queueTitle = queueTitle,
                        queue = tracks
                    )
                }
        }
    }

    private fun startVolumeSyncObservation() {
        if (volumeObserverJob?.isActive == true) return

        Timber.tag(TAG).d("Starting volume sync observation")
        volumeObserverJob = scope.launch {
            playerConnection?.service?.playerVolume
                ?.collectLatest { volume ->
                    if (!isHost || !isInRoom || !syncHostVolumeEnabled.value) return@collectLatest

                    val normalized = volume.coerceIn(0f, 1f)
                    val last = lastSyncedVolume
                    if (last != null && kotlin.math.abs(last - normalized) < 0.01f) return@collectLatest

                    lastSyncedVolume = normalized
                    client.sendPlaybackAction(PlaybackActions.SET_VOLUME, volume = normalized)
                }
        }
    }

    private fun stopVolumeSyncObservation() {
        volumeObserverJob?.cancel()
        volumeObserverJob = null
        lastSyncedVolume = null
    }

    private var lastSuggestedTrackId: String? = null

    fun broadcastCustomAvatar() {
        try {
            if (!isInRoom) return
            if (context.dataStore.get(ListenTogetherAvatarIndexKey, 0) != ListenTogetherAvatar.CUSTOM_AVATAR_INDEX) return
            val bytes = ListenTogetherAvatar.loadCustomAvatarBytes(context) ?: return
            scope.launch(Dispatchers.IO) {
                client.sendCustomAvatar(bytes)
            }
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error broadcasting custom avatar")
        }
    }

    private fun enterRoom(code: String?) {
        roomVolumes.onRoom(code)
        coHosts.onRoom(code)
        if (code == null) {
            _sharedJoinRequests.value = emptyList()
            _sharedSuggestions.value = emptyList()
        }
    }

    /** Lends the host's powers to a guest, or takes them back. */
    fun setCoHost(targetUserId: String, coHost: Boolean) {
        if (!isHost || targetUserId == userId.value) return
        coHosts.set(targetUserId, coHost)
        broadcastCoHosts()
    }

    fun canRemoveMember(targetUserId: String): Boolean =
        coHosts.canRemove(userId.value, targetUserId, roomState.value?.hostId)

    private fun broadcastCoHosts() {
        if (!isHost) return
        client.sendChatControl(
            ChatControlEvent(action = ChatControlEvent.ACTION_CO_HOSTS, users = coHosts.members.value.toList()),
        )
        broadcastInbox()
    }

    /** The server tells only the host who is waiting: pass it on to the co-hosts. */
    private fun broadcastInbox() {
        if (!isHost || coHosts.members.value.isEmpty()) return
        client.sendChatControl(
            ChatControlEvent(
                action = ChatControlEvent.ACTION_CO_HOST_INBOX,
                requests = client.pendingJoinRequests.value,
                suggestions = client.pendingSuggestions.value,
            ),
        )
    }

    private fun onCoHostList(fromUserId: String, userIds: List<String>?) {
        if (isHost) return
        val before = isCoHost
        coHosts.onList(fromUserId, roomState.value?.hostId, userIds)
        val now = isCoHost
        if (before == now) return
        if (!now) {
            _sharedJoinRequests.value = emptyList()
            _sharedSuggestions.value = emptyList()
        }
        toast(context.getString(if (now) R.string.co_host_granted else R.string.co_host_removed))
    }

    private fun onSharedInbox(fromUserId: String, control: ChatControlEvent) {
        if (!isCoHost || fromUserId != roomState.value?.hostId) return
        val known = _sharedJoinRequests.value.map { it.userId }
        val requests = control.requests.orEmpty()
        requests.filter { it.userId !in known }.forEach {
            toast(context.getString(R.string.co_host_join_request, it.username))
        }
        _sharedJoinRequests.value = requests
        _sharedSuggestions.value = control.suggestions.orEmpty()
    }

    private fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    private fun sendHostCommand(
        command: String,
        targetUserId: String? = null,
        id: String? = null,
        position: Long? = null,
        track: TrackInfo? = null,
        queue: List<TrackInfo>? = null,
    ) {
        client.sendChatControl(
            ChatControlEvent(
                action = ChatControlEvent.ACTION_HOST_COMMAND,
                emoji = id,
                text = command,
                targetUserId = targetUserId,
                position = position,
                track = track,
                queue = queue,
            ),
        )
    }

    private fun commandPlayState(playWhenReady: Boolean) {
        val room = roomState.value ?: return
        val connection = playerConnection ?: return
        if (bufferingTrackId != null || room.isPlaying == playWhenReady) return
        if (connection.player.currentMediaItem?.mediaId != room.currentTrack?.id) return
        // A phone call on the co-host's side is not a wish to stop everybody.
        if (!playWhenReady && !connection.service.hasAudioFocusForPlayback()) return
        sendHostCommand(
            if (playWhenReady) RoomCoHosts.PLAY else RoomCoHosts.PAUSE,
            position = connection.player.currentPosition,
        )
    }

    private fun commandSeek(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo) {
        if (bufferingTrackId != null || oldPosition.mediaItemIndex != newPosition.mediaItemIndex) return
        if (newPosition.mediaItem?.mediaId != roomState.value?.currentTrack?.id) return
        // Playback recovery seeks to where it already is.
        if (kotlin.math.abs(newPosition.positionMs - oldPosition.positionMs) < POSITION_TOLERANCE_MS) return
        sendHostCommand(RoomCoHosts.SEEK, position = newPosition.positionMs)
    }

    private fun commandTrack(trackId: String) {
        if (trackId == lastSuggestedTrackId || trackId == roomState.value?.currentTrack?.id) return
        lastSuggestedTrackId = trackId
        val connection = playerConnection ?: return
        scope.launch {
            // An album or a playlist first shows its first song alone, then the rest.
            withTimeoutOrNull(QUEUE_WAIT_MS) {
                while (connection.player.mediaItemCount <= 1) delay(QUEUE_POLL_MS)
            }
            if (!isCoHost || connection.player.currentMediaItem?.mediaId != trackId) return@launch
            val tracks = connection.player.getQueueWindows().map { it.toTrackInfo() }
            val index = tracks.indexOfFirst { it.id == trackId }
            val track = tracks.getOrNull(index) ?: connection.player.currentMetadata?.toTrackInfo() ?: return@launch
            sendHostCommand(
                RoomCoHosts.TRACK,
                track = track,
                queue = RoomCoHosts.window(tracks, index).takeIf { it.size > 1 && index >= 0 },
            )
        }
    }

    private fun commandQueueAddition(items: List<MediaItem>, next: Boolean) {
        if (!isCoHost) return
        val tracks = items.take(MAX_ADDED_SONGS).mapNotNull { it.metadata?.toTrackInfo() }
        if (tracks.isEmpty()) return
        sendHostCommand(if (next) RoomCoHosts.QUEUE_NEXT else RoomCoHosts.QUEUE_END, queue = tracks)
    }

    private fun MediaMetadata.toTrackInfo() =
        TrackInfo(
            id = id,
            title = title,
            artist = artists.joinToString(", ") { it.name },
            album = album?.title,
            duration = if (duration > 0) duration * 1000L else 180_000L,
            thumbnail = thumbnailUrl,
        )

    /** Carries out what a co-host asked: this player then tells the whole room, as if the host had done it. */
    private fun runHostCommand(fromUserId: String, control: ChatControlEvent) {
        val target = control.targetUserId
        when (control.text) {
            RoomCoHosts.ACCEPT_JOIN, RoomCoHosts.REFUSE_JOIN -> {
                if (client.pendingJoinRequests.value.none { it.userId == target }) return
                if (control.text == RoomCoHosts.ACCEPT_JOIN) client.approveJoin(target!!) else client.rejectJoin(target!!)
            }
            RoomCoHosts.ACCEPT_SONG -> control.emoji?.let { client.approveSuggestion(it) }
            RoomCoHosts.REFUSE_SONG -> control.emoji?.let { client.rejectSuggestion(it) }
            RoomCoHosts.KICK, RoomCoHosts.BLOCK -> {
                val user = roomState.value?.users?.firstOrNull { it.userId == target } ?: return
                if (!coHosts.canRemove(fromUserId, user.userId, roomState.value?.hostId)) return
                if (control.text == RoomCoHosts.BLOCK) client.blockUser(user.username)
                client.kickUser(user.userId, "Removed by co-host")
            }
            else -> runPlaybackCommand(control)
        }
    }

    private fun runPlaybackCommand(control: ChatControlEvent) {
        val connection = playerConnection ?: return
        val player = connection.player
        when (control.text) {
            RoomCoHosts.PLAY -> player.playForSync()
            RoomCoHosts.PAUSE -> player.pause()
            RoomCoHosts.SEEK -> control.position?.let { player.seekTo(it.coerceAtLeast(0L)) }
            RoomCoHosts.QUEUE_NEXT -> connection.playNext(control.queue.orEmpty().map { it.toMediaMetadata().toMediaItem() })
            RoomCoHosts.QUEUE_END -> connection.addToQueue(control.queue.orEmpty().map { it.toMediaMetadata().toMediaItem() })
            RoomCoHosts.TRACK -> {
                val track = control.track ?: return
                val queue = control.queue.orEmpty()
                val position = queue.indexOfFirst { it.id == track.id }
                if (position < 0) {
                    applyApprovedSuggestion(track, playImmediately = true)
                    return
                }
                val windows = player.getQueueWindows()
                val start = RoomCoHosts.locate(windows.map { it.mediaItem.mediaId }, queue.map { it.id })
                runCatching { connection.service.prepareForManualSkip() }
                if (start >= 0) {
                    player.seekToDefaultPosition(windows[start + position].firstPeriodIndex)
                } else {
                    connection.service.prepareForRoomQueue()
                    player.setMediaItems(queue.map { it.toMediaMetadata().toMediaItem() }, position, 0L)
                }
                player.prepare()
                player.playWhenReady = true
            }
        }
    }

    private fun broadcastRoomVolume() {
        client.sendChatControl(
            ChatControlEvent(action = ChatControlEvent.ACTION_VOLUME, volume = roomVolumes.mine.value),
        )
    }

    /** Volume of one person of the room, without touching anybody else's. */
    fun setMemberVolume(targetUserId: String, volume: Float) {
        if (!isInRoom) return
        if (targetUserId == userId.value) {
            roomVolumes.setMine(volume)
            broadcastRoomVolume()
        } else if (isHost || isCoHost) {
            roomVolumes.setOther(targetUserId, volume)
            client.sendChatControl(
                ChatControlEvent(
                    action = ChatControlEvent.ACTION_SET_VOLUME,
                    targetUserId = targetUserId,
                    volume = volume.coerceIn(0f, 1f),
                ),
            )
        }
    }

    val customAvatars: kotlinx.coroutines.flow.StateFlow<Map<String, ByteArray>> get() = client.customAvatars

    fun customAvatarFor(userId: String?): ByteArray? {
        val selfId = this.userId.value
        val isSelf = userId == null || userId == selfId
        if (isSelf) {
            if (context.dataStore.get(ListenTogetherAvatarIndexKey, 0) != ListenTogetherAvatar.CUSTOM_AVATAR_INDEX) return null
            return ListenTogetherAvatar.loadCustomAvatarBytes(context)
        }
        return client.customAvatars.value[userId]
    }

    private fun suggestLocalTrackChange(trackId: String, player: Player) {
        try {
            if (trackId == lastSuggestedTrackId) return
            val roomTrackId = roomState.value?.currentTrack?.id
            if (trackId == roomTrackId) return

            val metadata = player.currentMetadata ?: return
            lastSuggestedTrackId = trackId
            val durationMs = if (metadata.duration > 0) metadata.duration.toLong() * 1000 else 180000L
            val trackInfo =
                TrackInfo(
                    id = metadata.id,
                    title = metadata.title,
                    artist = metadata.artists.joinToString(", ") { it.name },
                    album = metadata.album?.title,
                    duration = durationMs,
                    thumbnail = metadata.thumbnailUrl,
                )
            Timber.tag(TAG).d("Guest track change sent as suggestion: ${metadata.title}")
            client.suggestTrack(trackInfo)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error suggesting local track change")
        }
    }

    private fun androidx.media3.common.Timeline.Window.toTrackInfo(): TrackInfo {
        val metadata = mediaItem.metadata ?: return TrackInfo("unknown", "Unknown", "Unknown", "", 0, "")
        val durationMs = if (metadata.duration > 0) metadata.duration.toLong() * 1000 else 180000L
        return TrackInfo(
            id = metadata.id,
            title = metadata.title,
            artist = metadata.artists.joinToString(", ") { it.name },
            album = metadata.album?.title,
            duration = durationMs,
            thumbnail = metadata.thumbnailUrl,
            suggestedBy = metadata.suggestedBy
        )
    }

    private fun stopQueueSyncObservation() {
        queueObserverJob?.cancel()
        queueObserverJob = null
    }

    private fun TrackInfo.toMediaMetadata(): MediaMetadata {
        return MediaMetadata(
            id = id,
            title = title,
            artists = listOf(Artist(id = "", name = artist)),
            album = if (album != null) Album(id = "", title = album) else null,
            duration = (duration / 1000).toInt(),
            thumbnailUrl = thumbnail,
            suggestedBy = suggestedBy
        )
    }

    fun requestSync() {
        if (!isInRoom || isHost) {
            Timber.tag(TAG).d("requestSync: not applicable (isInRoom=$isInRoom, isHost=$isHost)")
            return
        }
        Timber.tag(TAG).d("Requesting sync from server")
        client.requestSync()
    }

    fun clearLogs() = client.clearLogs()

    val currentUsername: String? get() = client.currentUsername

    fun suggestTrack(track: TrackInfo) = client.suggestTrack(track)

    fun currentLocalTrack(): TrackInfo? {
        if (!isInRoom) return null
        return try {
            val player = playerConnection?.player ?: return null
            val window = player.currentTimeline.getWindow(player.currentMediaItemIndex, androidx.media3.common.Timeline.Window())
            window.toTrackInfo()
        } catch (e: Exception) {
            Timber.tag(TAG).w(e, "Failed to read the current local track")
            null
        }
    }

    fun approveSuggestion(suggestionId: String) {
        if (isCoHost) sendHostCommand(RoomCoHosts.ACCEPT_SONG, id = suggestionId)
        if (!isHost) return

        client.approveSuggestion(suggestionId)
    }

    fun rejectSuggestion(suggestionId: String, reason: String? = null) {
        if (isCoHost) sendHostCommand(RoomCoHosts.REFUSE_SONG, id = suggestionId) else client.rejectSuggestion(suggestionId, reason)
    }

    fun forceReconnect() {
        Timber.tag(TAG).d("Forcing reconnection")
        client.forceReconnect()
    }

    fun getPersistedRoomCode(): String? = client.getPersistedRoomCode()

    fun getSessionAge(): Long = client.getSessionAge()

    private var heartbeatJob: Job? = null

    private fun startHeartbeat() {
        if (heartbeatJob?.isActive == true) return
        heartbeatJob = scope.launch {
            while (heartbeatJob?.isActive == true && isInRoom && isHost) {
                delay(10000L)
                playerConnection?.player?.let { player ->
                    if (player.playWhenReady && player.playbackState == Player.STATE_READY) {
                        val pos = player.currentPosition
                        Timber.tag(TAG).d("Host heartbeat: sending PLAY at pos $pos")
                        client.sendPlaybackAction(PlaybackActions.PLAY, position = pos)
                    }
                }
            }
        }
        Timber.tag(TAG).d("Host heartbeat started (10s interval)")
    }

    private fun stopHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = null
        Timber.tag(TAG).d("Host heartbeat stopped")
    }

    private fun Player.indexInQueue(track: TrackInfo): Int {
        val window = androidx.media3.common.Timeline.Window()
        val songs = (0 until mediaItemCount).map { currentTimeline.getWindow(it, window).toTrackInfo() }
        return RoomQueue.find(songs, track, currentMediaItemIndex)
    }

    private fun goToQueued(
        connection: PlayerConnection,
        index: Int,
        playImmediately: Boolean,
    ) {
        val player = connection.player
        if (!playImmediately) {
            connection.service.moveQueueItemToNext(index)
            return
        }
        if (index != player.currentMediaItemIndex) {
            runCatching { connection.service.prepareForManualSkip() }
            player.seekToDefaultPosition(index)
        }
        player.prepare()
        player.playWhenReady = true
    }

    private fun applyApprovedSuggestion(trackInfo: TrackInfo, playImmediately: Boolean) {
        try {
            val connection = playerConnection
            if (connection == null) {
                Timber.tag(TAG).w("Cannot apply approved suggestion - no player connection")
                return
            }
            val queued = connection.player.indexInQueue(trackInfo)
            if (queued >= 0) {
                goToQueued(connection, queued, playImmediately)
                return
            }
            val mediaMetadata = trackInfo.toMediaMetadata()
            val mediaItem = mediaMetadata.toMediaItem()
            connection.playNext(mediaItem)
            if (playImmediately) {
                val player = connection.player
                val nextIndex = player.currentMediaItemIndex + 1
                if (nextIndex < player.mediaItemCount &&
                    player.getMediaItemAt(nextIndex).mediaId == mediaItem.mediaId
                ) {
                    val wasPlaying = player.playWhenReady
                    runCatching { connection.service.prepareForManualSkip() }
                    player.seekToNext()
                    player.prepare()
                    player.playWhenReady = wasPlaying || playImmediately
                } else {
                    Timber.tag(TAG).w("Approved suggestion not adjacent after queue insert; leaving it queued")
                }
            }
            Timber.tag(TAG).d("Approved suggestion applied: ${mediaMetadata.title} (playImmediately=$playImmediately)")
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error applying approved suggestion")
        }
    }

    fun sendChatMessage(message: String, replyTo: RepliedMessage? = null) {
        if (message.isBlank()) return
        client.sendChatMessage(message, replyTo)
    }

    fun shareTrackToChat(track: TrackInfo, caption: String = "") {
        client.sendChatMessage(caption.trim(), null, sharedTrack = track)
    }

    fun shareGifToChat(gifUrl: String, caption: String = "", gifWidth: Int = 0, gifHeight: Int = 0) {
        client.sendChatMessage(caption.trim(), null, gifUrl = gifUrl, gifWidth = gifWidth, gifHeight = gifHeight)
    }

    fun playSharedTrack(track: TrackInfo) {
        if (!isInRoom) return
        if (isHost) {
            applyApprovedSuggestion(track, playImmediately = true)
        } else if (isCoHost) {
            sendHostCommand(RoomCoHosts.TRACK, track = track)
        } else {
            suggestTrack(track)
        }
    }

    private fun applyChatControl(fromUserId: String, fromUsername: String, control: ChatControlEvent) {
        when (control.action) {
            ChatControlEvent.ACTION_TYPING -> {
                if (fromUserId == userId.value) return
                val now = System.currentTimeMillis()
                _typingUsers.value =
                    _typingUsers.value.filter { it.userId != fromUserId } +
                        TypingUser(userId = fromUserId, username = fromUsername, expiresAt = now + TYPING_TTL_MS)
            }

            ChatControlEvent.ACTION_VOLUME -> {
                if (fromUserId != userId.value) roomVolumes.setOther(fromUserId, control.volume)
            }

            ChatControlEvent.ACTION_SET_VOLUME -> {
                val changed =
                    roomVolumes.onRequest(
                        allowed = fromUserId == roomState.value?.hostId || fromUserId in coHosts,
                        targetUserId = control.targetUserId,
                        volume = control.volume,
                        myUserId = userId.value,
                    )
                if (changed) broadcastRoomVolume()
            }

            ChatControlEvent.ACTION_CO_HOSTS -> onCoHostList(fromUserId, control.users)

            ChatControlEvent.ACTION_CO_HOST_INBOX -> onSharedInbox(fromUserId, control)

            ChatControlEvent.ACTION_HOST_COMMAND ->
                if (isHost && fromUserId in coHosts) runHostCommand(fromUserId, control)

            ChatControlEvent.ACTION_REACT,
            ChatControlEvent.ACTION_UNREACT -> {
                val emoji = control.emoji ?: return
                val targetTimestamp = control.targetTimestamp ?: return
                val targetUserId = control.targetUserId ?: return
                updateChatMessage(targetUserId, targetTimestamp) { message ->
                    val current = message.reactions[emoji].orEmpty()
                    val updated =
                        if (control.action == ChatControlEvent.ACTION_REACT) {
                            if (current.contains(fromUsername)) current else current + fromUsername
                        } else {
                            current - fromUsername
                        }
                    val newReactions =
                        if (updated.isEmpty()) message.reactions - emoji
                        else message.reactions + (emoji to updated)
                    message.copy(reactions = newReactions)
                }
            }

            ChatControlEvent.ACTION_EDIT -> {
                val targetTimestamp = control.targetTimestamp ?: return
                val targetUserId = control.targetUserId ?: return
                if (targetUserId != fromUserId) return
                val newText = control.text?.trim()?.takeIf { it.isNotEmpty() } ?: return
                updateChatMessage(targetUserId, targetTimestamp) { message ->
                    message.copy(message = newText, edited = true)
                }
            }

            ChatControlEvent.ACTION_DELETE -> {
                val targetTimestamp = control.targetTimestamp ?: return
                val targetUserId = control.targetUserId ?: return

                val senderIsRoomHost = roomState.value?.hostId == fromUserId || fromUserId in coHosts
                if (targetUserId != fromUserId && !senderIsRoomHost) return

                updateChatMessage(targetUserId, targetTimestamp) { message ->
                    message.copy(deleted = true, message = "", sharedTrack = null)
                }
            }

            ChatControlEvent.ACTION_PIN,
            ChatControlEvent.ACTION_UNPIN -> {
                val targetTimestamp = control.targetTimestamp ?: return
                val targetUserId = control.targetUserId ?: return
                val pinned = control.action == ChatControlEvent.ACTION_PIN
                updateChatMessage(targetUserId, targetTimestamp) { message ->

                    if (pinned) {
                        message.copy(pinned = true, pinnedAt = System.currentTimeMillis())
                    } else {
                        message.copy(pinned = false, pinnedAt = 0L)
                    }
                }
            }
        }
    }

    private inline fun updateChatMessage(
        targetUserId: String,
        targetTimestamp: Long,
        transform: (ChatMessagePayload) -> ChatMessagePayload,
    ) {
        val messages = _chatMessages.value
        val index = messages.indexOfFirst { it.userId == targetUserId && it.timestamp == targetTimestamp }
        if (index == -1) return
        val updated = messages.toMutableList()
        updated[index] = transform(updated[index])
        _chatMessages.value = updated
        scheduleChatPersist()
    }

    fun toggleReaction(message: ChatMessagePayload, emoji: String) {
        val me = client.currentUsername ?: return
        val action =
            if (message.reactions[emoji]?.contains(me) == true) ChatControlEvent.ACTION_UNREACT
            else ChatControlEvent.ACTION_REACT
        val control = ChatControlEvent(
            action = action,
            targetTimestamp = message.timestamp,
            targetUserId = message.userId,
            emoji = emoji,
        )
        client.sendChatControl(control)
        applyChatControl(userId.value ?: "", me, control)
    }

    fun setPinned(message: ChatMessagePayload, pinned: Boolean) {
        val control = ChatControlEvent(
            action = if (pinned) ChatControlEvent.ACTION_PIN else ChatControlEvent.ACTION_UNPIN,
            targetTimestamp = message.timestamp,
            targetUserId = message.userId,
        )
        client.sendChatControl(control)
        applyChatControl(userId.value ?: "", client.currentUsername ?: "", control)
    }

    fun editMessage(message: ChatMessagePayload, newText: String) {
        if (newText.isBlank() || message.userId != userId.value) return
        val control = ChatControlEvent(
            action = ChatControlEvent.ACTION_EDIT,
            targetTimestamp = message.timestamp,
            targetUserId = message.userId,
            text = newText,
        )
        client.sendChatControl(control)
        applyChatControl(userId.value ?: "", client.currentUsername ?: "", control)
    }

    fun deleteMessageForEveryone(message: ChatMessagePayload) {
        if (message.userId != userId.value && !isHost) return
        val control = ChatControlEvent(
            action = ChatControlEvent.ACTION_DELETE,
            targetTimestamp = message.timestamp,
            targetUserId = message.userId,
        )
        client.sendChatControl(control)
        applyChatControl(userId.value ?: "", client.currentUsername ?: "", control)
    }

    fun deleteMessageForMe(message: ChatMessagePayload) {
        val remaining =
            _chatMessages.value.filterNot {
                it.userId == message.userId && it.timestamp == message.timestamp
            }
        _chatMessages.value = remaining

        chatPersistJob?.cancel()
        scope.launch(Dispatchers.IO) {
            val username = client.currentUsername ?: return@launch
            val trimmed = remaining.takeLast(MAX_PERSISTED_CHAT_MESSAGES).filterNot { it.solo }
            runCatching {
                context.dataStore.edit { prefs ->
                    if (trimmed.isEmpty()) {
                        prefs.remove(ListenTogetherChatHistoryKey)
                    } else {
                        prefs[ListenTogetherChatHistoryKey] =
                            chatHistoryJson.encodeToString(
                                PersistedChatHistory.serializer(),
                                PersistedChatHistory(username = username, messages = trimmed),
                            )
                    }
                }
            }.onFailure { Timber.tag(TAG).e(it, "Failed to persist chat history") }
        }
    }

    fun notifyTyping() {
        if (!isInRoom) return
        val now = System.currentTimeMillis()
        if (now - lastTypingSentAt < TYPING_THROTTLE_MS) return
        lastTypingSentAt = now
        client.sendChatControl(ChatControlEvent(action = ChatControlEvent.ACTION_TYPING))
    }

    private fun scheduleChatPersist() {
        chatPersistJob?.cancel()
        chatPersistJob = scope.launch(Dispatchers.IO) {
            delay(600)
            val username = client.currentUsername ?: return@launch

            if (_chatMessages.value.isEmpty()) return@launch
            val trimmed =
                _chatMessages.value
                    .takeLast(MAX_PERSISTED_CHAT_MESSAGES)
                    .filterNot { it.solo }
            val trimmedEvents = _chatSystemEvents.value.takeLast(MAX_PERSISTED_CHAT_MESSAGES)
            runCatching {
                context.dataStore.edit { prefs ->
                    if (trimmed.isEmpty()) {
                        prefs.remove(ListenTogetherChatHistoryKey)
                    } else {
                        prefs[ListenTogetherChatHistoryKey] =
                            chatHistoryJson.encodeToString(
                                PersistedChatHistory.serializer(),
                                PersistedChatHistory(
                                    username = username,
                                    messages = trimmed,
                                    systemEvents = trimmedEvents,
                                ),
                            )
                    }
                }
            }.onFailure { Timber.tag(TAG).e(it, "Failed to persist chat history") }
        }
    }

    private fun restorePersistedChatHistory(otherMembers: List<UserInfo>) {
        if (otherMembers.isEmpty()) return
        val username = client.currentUsername
        if (username.isNullOrBlank()) return
        val myId = userId.value
        val memberIdByName = otherMembers.associate { it.username to it.userId }
        scope.launch(Dispatchers.IO) {
            val raw = runCatching { context.dataStore.data.first()[ListenTogetherChatHistoryKey] }.getOrNull()
                ?: return@launch
            val stored = runCatching {
                chatHistoryJson.decodeFromString(PersistedChatHistory.serializer(), raw)
            }.getOrNull() ?: return@launch
            if (stored.username != username) return@launch
            if (stored.version != PersistedChatHistory.CURRENT_VERSION) {
                Timber.tag(TAG).d("Discarding chat history from an older persistence scheme")
                runCatching {
                    context.dataStore.edit { it.remove(ListenTogetherChatHistoryKey) }
                }
                return@launch
            }

            val memberNames = otherMembers.map { it.username }.toSet()
            val restored = stored.messages
                .filter { it.username == username || it.username in memberNames }
                .map { message ->
                    val currentId =
                        if (message.username == username) myId
                        else memberIdByName[message.username]
                    if (currentId != null && currentId != message.userId) {
                        message.copy(userId = currentId, restored = true)
                    } else {
                        message.copy(restored = true)
                    }
                }
            if (restored.isEmpty()) return@launch

            withContext(Dispatchers.Main) {
                val existing = _chatMessages.value
                val existingKeys = existing.map { it.username to it.timestamp }.toHashSet()
                val fresh = restored.filterNot { (it.username to it.timestamp) in existingKeys }
                if (fresh.isEmpty()) return@withContext

                _chatMessages.value = (fresh + existing).sortedBy { it.timestamp }

                if (stored.systemEvents.isNotEmpty()) {
                    val existingEventKeys = _chatSystemEvents.value.map { it.timestamp }.toHashSet()
                    val freshEvents = stored.systemEvents
                        .filterNot {
                            it.kind == ChatSystemEventKind.USER_JOINED && it.actor == username
                        }
                        .filterNot { it.timestamp in existingEventKeys }
                    if (freshEvents.isNotEmpty()) {
                        _chatSystemEvents.value = (_chatSystemEvents.value + freshEvents).sortedBy { it.timestamp }
                    }
                }
                Timber.tag(TAG)
                    .d("Restored ${fresh.size} chat messages for $username with ${otherMembers.map { it.username }}")
            }
        }
    }
}

@kotlinx.serialization.Serializable
data class TypingUser(
    val userId: String,
    val username: String,
    val expiresAt: Long,
)

@kotlinx.serialization.Serializable
data class ChatSystemEvent(
    val timestamp: Long,
    val kind: ChatSystemEventKind,

    val actor: String,

    val detail: String? = null,
)

@kotlinx.serialization.Serializable
enum class ChatSystemEventKind {
    TRACK_CHANGED,
    USER_JOINED,
    USER_LEFT,
    USER_RECONNECTED,
    USER_DISCONNECTED,
    HOST_CHANGED,
    ROOM_RENAMED,
}

@kotlinx.serialization.Serializable
data class RoomNameMap(
    val names: Map<String, String> = emptyMap(),
)

@kotlinx.serialization.Serializable
data class PersistedChatHistory(
    val version: Int = CURRENT_VERSION,
    val username: String,
    val messages: List<ChatMessagePayload>,

    val systemEvents: List<ChatSystemEvent> = emptyList(),
) {
    companion object {
        const val CURRENT_VERSION = 3
    }
}
