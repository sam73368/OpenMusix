/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

@file:OptIn(UnstableApi::class)

package moe.rukamori.archivetune.cast

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.SystemClock
import android.webkit.MimeTypeMap
import androidx.core.net.toUri
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.DefaultMediaItemConverter
import androidx.media3.cast.MediaItemConverter
import androidx.media3.cast.RemoteCastPlayer
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.PlayerTransferState
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import com.google.android.gms.cast.CastStatusCodes
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaQueueItem
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.MediaQueue
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.header
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondOutputStream
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.PushbackInputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.playback.CastStreamSniffer
import timber.log.Timber
import com.google.android.gms.cast.MediaMetadata as CastMetadata

private const val MAX_FETCHED_QUEUE_ITEMS = 500
private const val MAX_REMEMBERED_SENT_ITEMS = 2_000
private const val RECEIVER_PRELOAD_SECONDS = 20.0

class DefaultCastPlaybackRepository(
    context: Context,
) : CastPlaybackRepository {
    private val appContext = context.applicationContext
    private val localMediaServer = LocalCastMediaServer(appContext)
    private val mutableScreenState =
        MutableStateFlow<CastScreenState>(
            CastScreenState.Success(
                CastUiState(
                    isAvailable = true,
                    isConnected = false,
                    device = null,
                    volume = 1f,
                ),
            ),
        )
    private var castContext: CastContext? = null
    private var listenerRegistered = false
    private var queueConverter: GmsCastMediaItemConverter? = null
    private var queueClient: RemoteMediaClient? = null
    private val queueCallback =
        object : MediaQueue.Callback() {
            override fun itemsReloaded() = fetchQueueItems()

            override fun mediaQueueChanged() = fetchQueueItems()

            override fun itemsInsertedInRange(
                insertIndex: Int,
                insertCount: Int,
            ) = fetchQueueItems()

            override fun itemsUpdatedAtIndexes(indexes: IntArray) = fetchQueueItems()
        }

    private fun fetchQueueItems() {
        val queue = queueClient?.mediaQueue ?: return
        val converter = queueConverter ?: return
        for (index in 0 until minOf(queue.itemCount, MAX_FETCHED_QUEUE_ITEMS)) {
            val itemId = queue.itemIdAtIndex(index)
            if (itemId == MediaQueueItem.INVALID_ITEM_ID || CastQueueItems.has(itemId)) continue
            val item = queue.getItemAtIndex(index, true) ?: continue
            runCatching { converter.toMediaItem(item) }
                .onSuccess { CastQueueItems.put(item.itemId, it) }
        }
    }

    private fun attachQueue(session: CastSession?) {
        val client = session?.remoteMediaClient
        if (client === queueClient) return
        queueClient?.mediaQueue?.unregisterCallback(queueCallback)
        queueClient = client
        client?.mediaQueue?.registerCallback(queueCallback)
        fetchQueueItems()
    }

    private fun detachQueue() {
        queueClient?.mediaQueue?.unregisterCallback(queueCallback)
        queueClient = null
        CastQueueItems.clear()
    }
    private val remotePlayersBySessionPlayer = ConcurrentHashMap<Player, RemotePlayers>()

    override val screenState: StateFlow<CastScreenState> = mutableScreenState

    override fun createPlayer(
        context: Context,
        localPlayer: ExoPlayer,
        mediaItemResolver: CastMediaItemResolver,
    ): Player {
        val contextResult = castContext(context)
        if (contextResult == null) {
            mutableScreenState.value = CastScreenState.Empty
            return localPlayer
        }
        registerSessionListener(contextResult)
        val converter =
            GmsCastMediaItemConverter(
                mediaItemResolver = mediaItemResolver,
                localMediaServer = localMediaServer,
            )
        queueConverter = converter
        attachQueue(contextResult.sessionManager.currentCastSession)
        fetchQueueItems()
        val remotePlayer =
            RemoteCastPlayer
                .Builder(context.applicationContext)
                .setMediaItemConverter(converter)
                .build()
        val feeder = CastQueueFeeder { remotePlayer.isCastSessionAvailable }
        val transferCallback = SafeCastTransferCallback(localPlayer, feeder)
        remotePlayer.addListener(
            object : Player.Listener {
                override fun onEvents(
                    player: Player,
                    events: Player.Events,
                ) {
                    transferCallback.rememberReceiverState(player)
                }
            },
        )
        val castPlayer =
            CastPlayer
                .Builder(context.applicationContext)
                .setLocalPlayer(localPlayer)
                .setRemotePlayer(remotePlayer)
                .setTransferCallback(transferCallback)
                .build()
        return CastQueueForwardingPlayer(
            castPlayer = castPlayer,
            isRemoteActive = { remotePlayer.isCastSessionAvailable },
            feeder = feeder,
        ).also { sessionPlayer -> remotePlayersBySessionPlayer[sessionPlayer] = RemotePlayers(remotePlayer, feeder) }
    }

    override fun releasePlayer(player: Player) {
        remotePlayersBySessionPlayer.remove(player)?.let { players ->
            players.feeder.cancel()
            runCatching { players.remote.release() }
                .onFailure { Timber.tag("Cast").w(it, "Unable to release remote Cast player") }
        }
    }

    private class RemotePlayers(
        val remote: RemoteCastPlayer,
        val feeder: CastQueueFeeder,
    )

    override fun disconnect() {
        castContext?.sessionManager?.endCurrentSession(true)
    }

    override fun setVolume(volume: Float) {
        castContext?.sessionManager?.currentCastSession?.let { session ->
            runCatching { session.setVolume(volume.coerceIn(0f, 1f).toDouble()) }
                .onFailure { Timber.tag("Cast").w(it, "Unable to set Cast volume") }
        }
    }

    private fun castContext(context: Context): CastContext? =
        castContext ?: runCatching {
            CastContext.getSharedInstance(context.applicationContext)
        }.onFailure {
            Timber.tag("Cast").w(it, "Unable to initialize CastContext")
        }.getOrNull()
            ?.also { castContext = it }

    private fun registerSessionListener(context: CastContext) {
        if (listenerRegistered) return
        context.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
        listenerRegistered = true
        updateState(context.sessionManager.currentCastSession)
    }

    private val sessionListener =
        object : SessionManagerListener<CastSession> {
            override fun onSessionStarting(session: CastSession) {
                Timber.tag("Cast").i("Session starting on %s", session.castDevice?.friendlyName)
                localMediaServer.warmUp()
                updateState(session)
            }

            override fun onSessionStarted(
                session: CastSession,
                sessionId: String,
            ) {
                Timber.tag("Cast").i("Session started on %s", session.castDevice?.friendlyName)
                attachQueue(session)
                updateState(session)
            }

            override fun onSessionStartFailed(
                session: CastSession,
                error: Int,
            ) {
                Timber.tag("Cast").w("Session start failed: %s", CastStatusCodes.getStatusCodeString(error))
                localMediaServer.stop()
                detachQueue()
                updateState(null)
            }

            override fun onSessionEnding(session: CastSession) {
                Timber.tag("Cast").i("Session ending")
                updateState(session)
            }

            override fun onSessionEnded(
                session: CastSession,
                error: Int,
            ) {
                Timber.tag("Cast").i("Session ended: %s", CastStatusCodes.getStatusCodeString(error))
                localMediaServer.stop()
                detachQueue()
                updateState(null)
            }

            override fun onSessionResuming(
                session: CastSession,
                sessionId: String,
            ) {
                Timber.tag("Cast").i("Session resuming")
                localMediaServer.warmUp()
                updateState(session)
            }

            override fun onSessionResumed(
                session: CastSession,
                wasSuspended: Boolean,
            ) {
                Timber.tag("Cast").i("Session resumed (wasSuspended=%s)", wasSuspended)
                attachQueue(session)
                updateState(session)
            }

            override fun onSessionResumeFailed(
                session: CastSession,
                error: Int,
            ) {
                Timber.tag("Cast").w("Session resume failed: %s", CastStatusCodes.getStatusCodeString(error))
                localMediaServer.stop()
                detachQueue()
                updateState(null)
            }

            override fun onSessionSuspended(
                session: CastSession,
                reason: Int,
            ) {
                Timber.tag("Cast").w("Session suspended (reason=%d)", reason)
                updateState(session)
            }
        }

    private fun updateState(session: CastSession?) {
        val device = session?.castDevice
        mutableScreenState.value =
            CastScreenState.Success(
                CastUiState(
                    isAvailable = true,
                    isConnected = session?.isConnected == true,
                    device =
                        device?.friendlyName?.let { name ->
                            CastDeviceUiModel(
                                id = device.deviceId ?: name,
                                name = name,
                            )
                        },
                    volume = session?.volume?.toFloat()?.coerceIn(0f, 1f) ?: 1f,
                ),
            )
    }
}

private class SafeCastTransferCallback(
    private val localPlayer: Player,
    private val feeder: CastQueueFeeder,
) : CastPlayer.TransferCallback {
    private var lastReceiverState: PlayerTransferState? = null
    private var lastReceiverStateAt = 0L

    fun rememberReceiverState(player: Player) {
        if (player.mediaItemCount == 0 || player.currentTimeline.isEmpty) return
        lastReceiverState = runCatching { PlayerTransferState.fromPlayer(player) }.getOrNull() ?: return
        lastReceiverStateAt = SystemClock.elapsedRealtime()
    }

    private fun lostSessionState(): PlayerTransferState? {
        val saved = lastReceiverState ?: return null
        val elapsed = if (saved.playWhenReady) SystemClock.elapsedRealtime() - lastReceiverStateAt else 0L
        Timber.tag("Cast").w(
            "The receiver left without its queue; restoring %d songs on the phone (current=%d), paused",
            saved.mediaItems.size,
            saved.currentMediaItemIndex,
        )
        return saved
            .buildUpon()
            .setCurrentPosition((saved.currentPosition + elapsed).coerceAtLeast(0L))
            .setPlayWhenReady(false)
            .build()
    }

    override fun transferState(
        sourcePlayer: Player,
        targetPlayer: Player,
    ) {
        val sourceState = PlayerTransferState.fromPlayer(sourcePlayer)
        val fullState =
            if (targetPlayer === localPlayer && sourceState.mediaItems.isEmpty()) {
                lostSessionState() ?: sourceState
            } else {
                sourceState
            }
        if (targetPlayer === localPlayer) lastReceiverState = null
        if (targetPlayer !== localPlayer) {
            feeder.cancel()
            val plan = CastQueuePlan.inPlayOrder(sourcePlayer, fullState.mediaItems, fullState.currentMediaItemIndex)
            val windowState =
                fullState
                    .buildUpon()
                    .setMediaItems(plan.window)
                    .setCurrentMediaItemIndex(plan.currentIndex)
                    .build()
            CastQueueItems.expect(plan.window)
            windowState.setToPlayer(targetPlayer)
            if (plan.window.isNotEmpty()) {
                feeder.start(targetPlayer, plan) { windowState.setToPlayer(targetPlayer) }
            }
            return
        }

        val (pendingBefore, pendingAfter) = feeder.drainBacklog()
        val transferState =
            if (pendingBefore.isEmpty() && pendingAfter.isEmpty()) {
                fullState
            } else {
                Timber.tag("Cast").i(
                    "Restoring %d songs the receiver had not received yet",
                    pendingBefore.size + pendingAfter.size,
                )
                fullState
                    .buildUpon()
                    .setMediaItems(pendingBefore + fullState.mediaItems + pendingAfter)
                    .setCurrentMediaItemIndex(fullState.currentMediaItemIndex + pendingBefore.size)
                    .build()
            }
        Timber.tag("Cast").i(
            "Transfer back to the phone: %d songs, current=%d",
            transferState.mediaItems.size,
            transferState.currentMediaItemIndex,
        )

        val localItems = localPlayer.mediaItems()
        val sourceCurrentIndex = transferState.currentMediaItemIndex
        val repairedItems = ArrayList<MediaItem>(transferState.mediaItems.size)
        var repairedCurrentIndex = 0

        transferState.mediaItems.forEachIndexed { sourceIndex, mediaItem ->
            val repairedItem =
                localItems.firstOrNull {
                    it.localConfiguration != null &&
                        mediaItem.mediaId.isNotBlank() &&
                        mediaItem.mediaId != MediaItem.DEFAULT_MEDIA_ID &&
                        it.mediaId == mediaItem.mediaId
                }
                    ?: localItems.getOrNull(sourceIndex)?.takeIf {
                        it.localConfiguration != null &&
                            (mediaItem.mediaId.isBlank() || mediaItem.mediaId == MediaItem.DEFAULT_MEDIA_ID)
                    }
                    ?: mediaItem.takeIf { it.localConfiguration != null && !it.isLocalCastProxy() }
                    ?: mediaItem
                        .mediaId
                        .takeIf { it.isNotBlank() && it != MediaItem.DEFAULT_MEDIA_ID }
                        ?.let { mediaId -> mediaItem.buildUpon().setUri(mediaId).build() }

            if (repairedItem != null) {
                if (sourceIndex == sourceCurrentIndex) {
                    repairedCurrentIndex = repairedItems.size
                }
                repairedItems += repairedItem
            }
        }

        val playableItems =
            repairedItems.ifEmpty {
                localItems.filter { it.localConfiguration != null }
            }
        if (repairedItems.isEmpty()) {
            repairedCurrentIndex = sourceCurrentIndex
        }
        val safeCurrentIndex =
            if (playableItems.isEmpty()) {
                0
            } else {
                repairedCurrentIndex.coerceIn(playableItems.indices)
            }

        transferState
            .buildUpon()
            .setMediaItems(playableItems)
            .setCurrentMediaItemIndex(safeCurrentIndex)
            .build()
            .setToPlayer(targetPlayer)
    }

    private fun Player.mediaItems(): List<MediaItem> = List(mediaItemCount) { index -> getMediaItemAt(index) }

    private fun MediaItem.isLocalCastProxy(): Boolean {
        val uri = localConfiguration?.uri ?: return false
        return uri.scheme.equals("http", ignoreCase = true) && uri.path?.startsWith("/cast/local/") == true
    }
}

private class GmsCastMediaItemConverter(
    private val mediaItemResolver: CastMediaItemResolver,
    private val localMediaServer: LocalCastMediaServer,
) : MediaItemConverter {
    private val delegate = DefaultMediaItemConverter()
    private val sentItems =
        object : LinkedHashMap<String, MediaItem>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MediaItem>?): Boolean = size > MAX_REMEMBERED_SENT_ITEMS
        }

    override fun toMediaQueueItem(mediaItem: MediaItem): MediaQueueItem {
        val castMediaItem = mediaItem.resolveForReceiver()
        val queueItem =
            MediaQueueItem
                .Builder(delegate.toMediaQueueItem(castMediaItem))
                .setPreloadTime(RECEIVER_PRELOAD_SECONDS)
                .build()
        val contentId = queueItem.media?.contentId
        if (!contentId.isNullOrBlank() && mediaItem.localConfiguration?.tag != null) {
            synchronized(sentItems) { sentItems[contentId] = mediaItem }
        }
        return queueItem
    }

    override fun toMediaItem(mediaQueueItem: MediaQueueItem): MediaItem {
        val contentId = mediaQueueItem.media?.contentId
        if (!contentId.isNullOrBlank()) {
            synchronized(sentItems) { sentItems[contentId] }?.let { return it }
        }
        if (mediaQueueItem.media == null) return mediaQueueItem.toFallbackMediaItem()
        return convertReceiverItem(mediaQueueItem)
    }

    private fun convertReceiverItem(mediaQueueItem: MediaQueueItem): MediaItem =
        try {
            delegate
                .toMediaItem(mediaQueueItem)
                .enrichWithAppMetadata(mediaQueueItem)
        } catch (error: RuntimeException) {
            Timber.tag("Cast").w(error, "Falling back to manual Cast media item conversion")
            mediaQueueItem.toFallbackMediaItem()
        }

    private fun MediaItem.enrichWithAppMetadata(mediaQueueItem: MediaQueueItem): MediaItem {
        val mediaInfo = mediaQueueItem.media
        val appMetadata = (localConfiguration?.tag as? moe.rukamori.archivetune.models.MediaMetadata)
            ?: mediaInfo.toAppMediaMetadata(mediaId)
        val media3Metadata = mediaMetadata
        val enrichedMedia3Metadata =
            if (media3Metadata.title == null || media3Metadata.artist == null) {
                val castMetadata = mediaInfo?.metadata
                media3Metadata
                    .buildUpon()
                    .apply {
                        if (media3Metadata.title == null) {
                            castMetadata?.stringValue(CastMetadata.KEY_TITLE)?.let { title ->
                                setTitle(title)
                            }
                        }
                        if (media3Metadata.artist == null) {
                            castMetadata?.stringValue(CastMetadata.KEY_ARTIST)?.let { artist ->
                                setArtist(artist)
                            }
                        }
                    }.build()
            } else {
                media3Metadata
            }
        return buildUpon()
            .setTag(appMetadata)
            .setMediaMetadata(enrichedMedia3Metadata)
            .build()
    }

    private fun MediaItem.resolveForReceiver(): MediaItem {
        val uri = localConfiguration?.uri ?: return this
        if (uri.isHttpUrl()) return this.asMusicTrack()
        if (uri.isLocalFileUrl()) {
            localMediaServer.prepare(this)?.let { return it.asMusicTrack() }
        }
        localMediaServer.prepare(this, mediaItemResolver)?.let { return it.asMusicTrack() }
        Timber.tag("Cast").w("No local network address for the Cast proxy, %s cannot be cast", mediaId)
        return this.asMusicTrack()
    }

    private fun MediaItem.asMusicTrack(): MediaItem {
        if (mediaMetadata.mediaType != null) return this
        return buildUpon()
            .setMediaMetadata(
                mediaMetadata
                    .buildUpon()
                    .setMediaType(androidx.media3.common.MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build(),
            ).build()
    }

    private fun Uri.isHttpUrl(): Boolean {
        val normalizedScheme = scheme?.lowercase(Locale.US)
        return normalizedScheme == "http" || normalizedScheme == "https"
    }

    private fun Uri.isLocalFileUrl(): Boolean {
        val normalizedScheme = scheme?.lowercase(Locale.US)
        return normalizedScheme == "content" ||
            normalizedScheme == "file" ||
            normalizedScheme == "android.resource"
    }

    private fun MediaQueueItem.toFallbackMediaItem(): MediaItem {
        val mediaInfo = media
        val mediaId =
            mediaInfo?.contentId?.trim().takeUnless { it.isNullOrEmpty() }
                ?: mediaInfo?.contentUrl?.trim().takeUnless { it.isNullOrEmpty() }
                ?: itemId.toString()
        return MediaItem
            .Builder()
            .setMediaId(mediaId)
            .setUri(mediaInfo.resolveFallbackUri(mediaId))
            .setMimeType(mediaInfo?.contentType?.trim()?.takeIf { it.isNotEmpty() })
            .setTag(mediaInfo?.toAppMediaMetadata(mediaId))
            .setMediaMetadata(mediaInfo.toMedia3Metadata(mediaId))
            .build()
    }

    private fun MediaInfo?.resolveFallbackUri(mediaId: String): Uri {
        val contentId = this?.contentId?.trim()
        if (!contentId.isNullOrEmpty()) return contentId.toUri()
        val contentUrl = this?.contentUrl?.trim()
        if (!contentUrl.isNullOrEmpty()) return contentUrl.toUri()
        return mediaId.toUri()
    }

    private fun MediaInfo?.toMedia3Metadata(mediaId: String): androidx.media3.common.MediaMetadata {
        val castMetadata = this?.metadata
        val title = castMetadata?.stringValue(CastMetadata.KEY_TITLE) ?: mediaId
        val subtitle = castMetadata?.stringValue(CastMetadata.KEY_SUBTITLE)
        val artist = castMetadata?.stringValue(CastMetadata.KEY_ARTIST) ?: subtitle
        return androidx.media3.common.MediaMetadata
            .Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setArtist(artist)
            .setAlbumArtist(castMetadata?.stringValue(CastMetadata.KEY_ALBUM_ARTIST))
            .setAlbumTitle(castMetadata?.stringValue(CastMetadata.KEY_ALBUM_TITLE))
            .setComposer(castMetadata?.stringValue(CastMetadata.KEY_COMPOSER))
            .setArtworkUri(castMetadata?.images?.firstOrNull()?.url)
            .apply {
                if (castMetadata?.containsKey(CastMetadata.KEY_DISC_NUMBER) == true) {
                    setDiscNumber(castMetadata.getInt(CastMetadata.KEY_DISC_NUMBER))
                }
                if (castMetadata?.containsKey(CastMetadata.KEY_TRACK_NUMBER) == true) {
                    setTrackNumber(castMetadata.getInt(CastMetadata.KEY_TRACK_NUMBER))
                }
            }.setIsPlayable(true)
            .build()
    }

    private fun MediaInfo?.toAppMediaMetadata(mediaId: String): moe.rukamori.archivetune.models.MediaMetadata {
        val castMetadata = this?.metadata
        val title = castMetadata?.stringValue(CastMetadata.KEY_TITLE) ?: mediaId
        val artistText =
            castMetadata?.stringValue(CastMetadata.KEY_ARTIST)
                ?: castMetadata?.stringValue(CastMetadata.KEY_SUBTITLE)
        val albumTitle = castMetadata?.stringValue(CastMetadata.KEY_ALBUM_TITLE)
        return moe.rukamori.archivetune.models.MediaMetadata(
            id = mediaId,
            title = title,
            artists =
                artistText
                    ?.split(",")
                    ?.mapNotNull { it.trim().takeIf(String::isNotBlank) }
                    ?.map {
                        moe.rukamori.archivetune.models.MediaMetadata
                            .Artist(id = null, name = it)
                    }.orEmpty(),
            duration = -1,
            thumbnailUrl =
                castMetadata
                    ?.images
                    ?.firstOrNull()
                    ?.url
                    ?.toString(),
            album =
                albumTitle?.let {
                    moe.rukamori.archivetune.models.MediaMetadata.Album(
                        id = it,
                        title = it,
                    )
                },
        )
    }

    private fun CastMetadata.stringValue(key: String): String? =
        if (containsKey(key)) {
            getString(key)?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
}

private class LocalCastMediaServer(
    private val context: Context,
) {
    private companion object {
        const val HTTP_REQUESTED_RANGE_NOT_SATISFIABLE = 416
        const val REMOTE_CONNECT_TIMEOUT_MS = 15_000
        const val REMOTE_READ_TIMEOUT_MS = 45_000
        const val FALLBACK_AUDIO_MIME_TYPE = "audio/mp4"
        const val DEFAULT_IMAGE_MIME_TYPE = "image/jpeg"
    }

    private val servedItems = ConcurrentHashMap<String, ServedItem>()
    private val servedArtwork = ConcurrentHashMap<String, ServedAsset>()
    private val connectivityManager = requireNotNull(context.getSystemService(ConnectivityManager::class.java))
    @Volatile private var engine: EmbeddedServer<*, *>? = null
    @Volatile private var port: Int = 0
    @Volatile private var hostAddress: String? = null

    fun warmUp() {
        Thread({
            runCatching { ensureStarted() }
                .onFailure { Timber.tag("Cast").w(it, "Unable to warm up the local Cast media server") }
        }, "CastServerWarmUp").apply { isDaemon = true }.start()
    }

    @Synchronized
    fun prepare(
        mediaItem: MediaItem,
        mediaItemResolver: CastMediaItemResolver? = null,
    ): MediaItem? {
        val uri = mediaItem.localConfiguration?.uri ?: return null
        val host = ensureStarted() ?: return null
        val token = UUID.randomUUID().toString()
        val resolvedMimeType =
            mediaItem.localConfiguration?.mimeType
                ?.substringBefore(";")
                ?.takeIf { it.isNotBlank() && !it.endsWith("/*") }
                ?: mimeType(uri)
        servedItems[token] =
            ServedItem(
                mediaItem = mediaItem,
                uri = uri,
                mimeType = resolvedMimeType,
                mediaItemResolver = mediaItemResolver,
                cacheKey = mediaItem.localConfiguration?.customCacheKey ?: mediaItem.mediaId,
            )
        return mediaItem
            .withReceiverArtwork(host)
            .buildUpon()
            .setUri("http://$host:$port/cast/local/$token".toUri())
            .apply { resolvedMimeType?.let(::setMimeType) }
            .build()
    }

    @Synchronized
    fun stop() {
        servedItems.clear()
        servedArtwork.clear()
        val currentEngine = engine
        engine = null
        port = 0
        hostAddress = null
        currentEngine?.let {
            Thread({
                runCatching { it.stop(500, 1500) }
                    .onFailure { error -> Timber.tag("Cast").w(error, "Unable to stop local Cast media server") }
            }, "CastServerStop").apply { isDaemon = true }.start()
        }
    }

    @Synchronized
    private fun ensureStarted(): String? {
        val currentEngine = engine
        val currentHostAddress = hostAddress
        if (currentEngine != null && currentHostAddress != null) return currentHostAddress
        val address = lanAddress() ?: return null
        val selectedPort = randomFreePort()
        val startedEngine =
            runCatching {
                embeddedServer(CIO, port = selectedPort, host = "0.0.0.0") {
                    routing {
                        get("/cast/local/{token}") {
                            val token = call.parameters["token"]
                            val item = token?.let(servedItems::get)
                            if (item == null) {
                                Timber.tag("Cast").w("Receiver asked for an unknown stream %s", token?.take(8))
                                call.respond(HttpStatusCode.NotFound)
                                return@get
                            }
                            val range = call.request.header(HttpHeaders.Range)
                            val startedAt = SystemClock.elapsedRealtime()
                            val source = withContext(Dispatchers.IO) { openSource(item, range) }
                            val elapsed = SystemClock.elapsedRealtime() - startedAt
                            if (source == null) {
                                Timber.tag("Cast").w("Stream for %s failed to open after %d ms (range=%s)", item.cacheKey, elapsed, range)
                                call.respond(HttpStatusCode.NotFound)
                                return@get
                            }
                            Timber.tag("Cast").i(
                                "Serving %s to the receiver: %s %s range=%s length=%s in %d ms",
                                item.cacheKey,
                                source.status.value,
                                source.mimeType,
                                range,
                                source.length,
                                elapsed,
                            )
                            call.respondSource(source)
                        }
                        get("/cast/artwork/{token}") {
                            val token = call.parameters["token"]
                            val artwork = token?.let(servedArtwork::get)
                            if (artwork == null) {
                                call.respond(HttpStatusCode.NotFound)
                                return@get
                            }
                            val source = openSource(artwork, call.request.header(HttpHeaders.Range))
                            if (source == null) {
                                call.respond(HttpStatusCode.NotFound)
                                return@get
                            }
                            call.respondSource(source)
                        }
                    }
                }.also { it.start(wait = false) }
            }.onFailure {
                Timber.tag("Cast").w(it, "Unable to start local Cast media server")
            }.getOrNull() ?: return null
        engine = startedEngine
        port = selectedPort
        hostAddress = address
        return address
    }

    private fun MediaItem.withReceiverArtwork(host: String): MediaItem {
        val artworkUri = mediaMetadata.artworkUri ?: return this
        if (!artworkUri.isLocalFileUrl()) return this
        val token = UUID.randomUUID().toString()
        val artworkMimeType = mimeType(artworkUri) ?: DEFAULT_IMAGE_MIME_TYPE
        servedArtwork[token] = ServedAsset(uri = artworkUri, mimeType = artworkMimeType)
        return buildUpon()
            .setMediaMetadata(
                mediaMetadata
                    .buildUpon()
                    .setArtworkUri("http://$host:$port/cast/artwork/$token".toUri())
                    .build(),
            ).build()
    }

    private suspend fun ApplicationCall.respondSource(source: OpenSource) {
        if (source.status == HttpStatusCode.RequestedRangeNotSatisfiable) {
            source.contentRange?.let { response.header(HttpHeaders.ContentRange, it) }
            source.close()
            respond(HttpStatusCode.RequestedRangeNotSatisfiable)
            return
        }
        source.use { nonNullSource ->
            response.header(HttpHeaders.AcceptRanges, "bytes")
            nonNullSource.length?.let { response.header(HttpHeaders.ContentLength, it.toString()) }
            nonNullSource.contentRange?.let { response.header(HttpHeaders.ContentRange, it) }
            respondOutputStream(
                contentType = ContentType.parse(nonNullSource.mimeType),
                status = nonNullSource.status,
            ) {
                nonNullSource.input.copyTo(this)
            }
        }
    }

    private fun openSource(
        item: ServedItem,
        rangeHeader: String?,
    ): OpenSource? {
        val asset = ServedAsset(uri = item.uri, mimeType = item.mimeType)
        val resolver = item.mediaItemResolver ?: return openSource(asset, rangeHeader)
        val normalizedScheme = item.uri.scheme?.lowercase(Locale.US)
        if (normalizedScheme == "file" || normalizedScheme == "content" || normalizedScheme == "android.resource") {
            return openSource(asset, rangeHeader)
        }
        val playbackFactory = resolver.castDataSourceFactory() ?: return openResolvedRemoteSource(item, rangeHeader)
        return openPlaybackSource(item, resolver, playbackFactory, rangeHeader)
    }

    private fun openSource(
        asset: ServedAsset,
        rangeHeader: String?,
    ): OpenSource? {
        val uri = asset.uri
        val normalizedScheme = uri.scheme?.lowercase(Locale.US)
        return when (normalizedScheme) {
            "file" -> openLocalFileSource(uri, asset.mimeType, rangeHeader)
            "content", "android.resource" -> openContentSource(uri, asset.mimeType, rangeHeader)
            else -> null
        }
    }

    private fun openLocalFileSource(
        uri: Uri,
        mimeType: String?,
        rangeHeader: String?,
    ): OpenSource? {
        val file = File(uri.path ?: return null).takeIf { it.isFile } ?: return null
        val length = file.length()
        val range = parseRange(rangeHeader, length)
        if (range == ParsedRange.Unsatisfiable) {
            return OpenSource.unsatisfiable(length)
        }
        val validRange = range as? ParsedRange.Valid
        val start = validRange?.start ?: 0L
        val end = validRange?.end ?: (length - 1L).coerceAtLeast(-1L)
        val contentLength = if (end >= start) end - start + 1L else 0L
        return OpenSource(
            input = file.inputStream().apply { skipFully(start) },
            length = contentLength,
            mimeType = mimeType ?: FALLBACK_AUDIO_MIME_TYPE,
            status = if (validRange == null) HttpStatusCode.OK else HttpStatusCode.PartialContent,
            contentRange = validRange?.let { "bytes $start-$end/$length" },
        )
    }

    private fun openContentSource(
        uri: Uri,
        mimeType: String?,
        rangeHeader: String?,
    ): OpenSource? {
        val length = contentLength(uri)
        val range = parseRange(rangeHeader, length)
        if (range == ParsedRange.Unsatisfiable) {
            return OpenSource.unsatisfiable(length)
        }
        val validRange = range as? ParsedRange.Valid
        val start = validRange?.start ?: 0L
        val end = validRange?.end ?: length?.minus(1L)
        val contentLength = end?.let { it - start + 1L }
        val input = context.contentResolver.openInputStream(uri) ?: return null
        input.skipFully(start)
        return OpenSource(
            input = BoundedInputStream(input, contentLength),
            length = contentLength ?: length,
            mimeType = mimeType ?: FALLBACK_AUDIO_MIME_TYPE,
            status = if (validRange == null) HttpStatusCode.OK else HttpStatusCode.PartialContent,
            contentRange = if (validRange != null && end != null && length != null) "bytes $start-$end/$length" else null,
        )
    }

    private fun openResolvedRemoteSource(
        item: ServedItem,
        rangeHeader: String?,
    ): OpenSource? {
        val resolved =
            item.resolvedMediaItem
                ?: item.mediaItemResolver?.let { resolver ->
                    runCatching { resolver.resolveForCast(item.mediaItem) }
                        .onFailure { Timber.tag("Cast").w(it, "Unable to resolve media item for Cast") }
                        .getOrNull()
                }?.also { item.resolvedMediaItem = it }
        val resolvedUri = resolved?.localConfiguration?.uri ?: return null
        if (!resolvedUri.isHttpUrl()) {
            val resolvedItem =
                item.copy(
                    uri = resolvedUri,
                    mimeType = resolved.localConfiguration?.mimeType ?: item.mimeType,
                    mediaItemResolver = null,
                )
            return openSource(resolvedItem, rangeHeader)
        }
        val connection =
            (URL(resolvedUri.toString()).openConnection() as HttpURLConnection).apply {
                connectTimeout = REMOTE_CONNECT_TIMEOUT_MS
                readTimeout = REMOTE_READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "ArchiveTune Cast")
                rangeHeader?.let { setRequestProperty(HttpHeaders.Range, it) }
            }
        return runCatching {
            val responseCode = connection.responseCode
            if (responseCode == HTTP_REQUESTED_RANGE_NOT_SATISFIABLE) {
                return@runCatching OpenSource.unsatisfiable(null, connection::disconnect)
            }
            if (responseCode >= HttpURLConnection.HTTP_BAD_REQUEST) {
                connection.disconnect()
                return@runCatching null
            }
            val responseLength = connection.getHeaderFieldLong(HttpHeaders.ContentLength, -1L).takeIf { it >= 0L }
            val responseMimeType =
                resolved.localConfiguration?.mimeType
                    ?.substringBefore(";")
                    ?.takeIf { it.isNotBlank() && !it.endsWith("/*") }
                    ?: item.mimeType
                    ?: connection.contentType
                        ?.trim()
                        ?.substringBefore(";")
                        ?.takeIf(String::isNotEmpty)
                    ?: FALLBACK_AUDIO_MIME_TYPE
            OpenSource(
                input = connection.inputStream,
                length = responseLength,
                mimeType = responseMimeType,
                status =
                    if (responseCode == HttpURLConnection.HTTP_PARTIAL) {
                        HttpStatusCode.PartialContent
                    } else {
                        HttpStatusCode.OK
                    },
                contentRange = connection.getHeaderField(HttpHeaders.ContentRange),
                onClose = connection::disconnect,
            )
        }.getOrElse {
            connection.disconnect()
            Timber.tag("Cast").w(it, "Unable to open remote Cast stream proxy")
            null
        }
    }

    private fun openPlaybackSource(
        item: ServedItem,
        resolver: CastMediaItemResolver,
        factory: DataSource.Factory,
        rangeHeader: String?,
    ): OpenSource? {
        val requested = parseRange(rangeHeader, item.totalLength) as? ParsedRange.Valid
        val start = requested?.start ?: 0L
        val dataSource = factory.createDataSource()
        val dataSpec =
            DataSpec
                .Builder()
                .setUri(item.uri)
                .setKey(item.cacheKey)
                .setPosition(start)
                .build()
        val opened =
            try {
                dataSource.open(dataSpec)
            } catch (error: Exception) {
                runCatching { dataSource.close() }
                if (error is DataSourceException && error.reason == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE) {
                    return OpenSource.unsatisfiable(null)
                }
                Timber.tag("Cast").w(error, "Unable to open %s for the receiver", item.cacheKey)
                return null
            }
        val upstreamTotal =
            dataSource.responseHeaders
                .headerValue(HttpHeaders.ContentRange)
                ?.substringAfterLast('/')
                ?.trim()
                ?.toLongOrNull()
        val knownTotal = item.totalLength ?: upstreamTotal
        val available =
            when {
                opened == C.LENGTH_UNSET.toLong() -> knownTotal?.minus(start)
                knownTotal != null -> min(opened, knownTotal - start)
                else -> opened
            }?.takeIf { it >= 0L }
        val total = knownTotal ?: available?.let { start + it }
        if (start == 0L && total != null) item.totalLength = total
        val requestedEnd = requested?.end
        val end =
            when {
                requestedEnd != null && total != null -> min(requestedEnd, total - 1L)
                requestedEnd != null -> requestedEnd
                else -> total?.minus(1L)
            }
        val contentLength = end?.let { it - start + 1L }
        val input = PushbackInputStream(DataSourceStream(dataSource, contentLength), CastStreamSniffer.PEEK_BYTES)
        if (start == 0L) {
            val head = ByteArray(CastStreamSniffer.PEEK_BYTES)
            var peeked = 0
            runCatching {
                while (peeked < head.size) {
                    val read = input.read(head, peeked, head.size - peeked)
                    if (read <= 0) break
                    peeked += read
                }
            }.onFailure { Timber.tag("Cast").w(it, "Unable to read the start of %s", item.cacheKey) }
            if (peeked > 0) input.unread(head, 0, peeked)
            CastStreamSniffer.mimeTypeOf(head, peeked)?.let { sniffed ->
                if (item.mimeType != null && item.mimeType != sniffed) {
                    Timber.tag("Cast").w("%s was announced to the receiver as %s but the stream is %s", item.cacheKey, item.mimeType, sniffed)
                }
                item.sniffedMimeType = sniffed
            }
        }
        val mimeType =
            item.sniffedMimeType
                ?: dataSource.responseHeaders.headerValue(HttpHeaders.ContentType)
                    ?.substringBefore(";")
                    ?.trim()
                    ?.takeIf { it.startsWith("audio/") || it.startsWith("video/") }
                ?: item.mimeType
                ?: resolver.castMimeType(item.mediaItem)
                ?: FALLBACK_AUDIO_MIME_TYPE
        val partial = rangeHeader != null && (start > 0L || requestedEnd != null)
        return OpenSource(
            input = input,
            length = contentLength,
            mimeType = mimeType,
            status = if (partial || (rangeHeader != null && total != null)) HttpStatusCode.PartialContent else HttpStatusCode.OK,
            contentRange =
                if (rangeHeader != null && end != null) {
                    "bytes $start-$end/${total ?: "*"}"
                } else {
                    null
                },
        )
    }

    private fun Map<String, List<String>>.headerValue(name: String): String? =
        entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()

    private class DataSourceStream(
        private val dataSource: DataSource,
        private var remaining: Long?,
    ) : InputStream() {
        private val single = ByteArray(1)

        override fun read(): Int {
            val read = read(single, 0, 1)
            return if (read <= 0) -1 else single[0].toInt() and 0xFF
        }

        override fun read(
            buffer: ByteArray,
            offset: Int,
            length: Int,
        ): Int {
            if (length == 0) return 0
            val bounded = remaining?.let { min(length.toLong(), it).toInt() } ?: length
            if (bounded <= 0) return -1
            val read = dataSource.read(buffer, offset, bounded)
            if (read == C.RESULT_END_OF_INPUT) return -1
            remaining = remaining?.minus(read)
            return read
        }

        override fun close() {
            runCatching { dataSource.close() }
        }
    }

    private fun contentLength(uri: Uri): Long? =
        runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                descriptor.statSize.takeIf { it >= 0L }
            }
        }.getOrNull()

    private fun Uri.isHttpUrl(): Boolean {
        val normalizedScheme = scheme?.lowercase(Locale.US)
        return normalizedScheme == "http" || normalizedScheme == "https"
    }

    private fun Uri.isLocalFileUrl(): Boolean {
        val normalizedScheme = scheme?.lowercase(Locale.US)
        return normalizedScheme == "content" ||
            normalizedScheme == "file" ||
            normalizedScheme == "android.resource"
    }

    private fun mimeType(
        uri: Uri,
    ): String? =
        runCatching { context.contentResolver.getType(uri) }
            .getOrNull()
            ?.substringBefore(";")
            ?: uri.path
                ?.substringAfterLast('.', "")
                ?.takeIf { it.isNotBlank() }
                ?.lowercase(Locale.US)
                ?.let(MimeTypeMap.getSingleton()::getMimeTypeFromExtension)

    private fun parseRange(
        header: String?,
        length: Long?,
    ): ParsedRange? {
        if (header.isNullOrBlank() || !header.startsWith("bytes=")) return null
        val range = header.removePrefix("bytes=").substringBefore(",")
        val startText = range.substringBefore("-")
        val endText = range.substringAfter("-", "")
        val start =
            if (startText.isBlank()) {
                val suffixLength = endText.toLongOrNull()?.takeIf { it > 0L } ?: return null
                val knownLength = length ?: return null
                (knownLength - suffixLength).coerceAtLeast(0L)
            } else {
                max(0L, startText.toLongOrNull() ?: return null)
            }
        val end =
            if (startText.isBlank()) {
                length?.minus(1L)
            } else {
                endText
                    .toLongOrNull()
                    ?.let { requestedEnd -> length?.let { min(requestedEnd, it - 1L) } ?: requestedEnd }
                    ?: length?.minus(1L)
            }
        if (length != null && start >= length) return ParsedRange.Unsatisfiable
        if (end != null && end < start) return ParsedRange.Unsatisfiable
        return ParsedRange.Valid(start, end)
    }

    private fun lanAddress(): String? {
        val activeNetwork = connectivityManager.activeNetwork
        val networkAddress =
            runCatching {
                connectivityManager.allNetworks
                    .asSequence()
                    .sortedWith(
                        compareBy<android.net.Network> {
                            val capabilities = connectivityManager.getNetworkCapabilities(it)
                            when {
                                capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> 0
                                capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> 1
                                capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true -> 3
                                capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> 4
                                else -> 2
                            }
                        }.thenByDescending { it == activeNetwork },
                    ).flatMap { network ->
                        connectivityManager
                            .getLinkProperties(network)
                            ?.linkAddresses
                            .orEmpty()
                            .asSequence()
                            .map { it.address }
                    }.filterIsInstance<Inet4Address>()
                    .filterNot { it.isLoopbackAddress }
                    .filter { it.isSiteLocalAddress }
                    .mapNotNull { it.hostAddress }
                    .firstOrNull()
            }.getOrNull()
        if (networkAddress != null) return networkAddress

        val interfaces = NetworkInterface.getNetworkInterfaces().toList()
        return interfaces
            .asSequence()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { networkInterface -> networkInterface.inetAddresses.toList().asSequence() }
            .filterIsInstance<Inet4Address>()
            .filterNot { it.isLoopbackAddress }
            .sortedByDescending { it.isSiteLocalAddress }
            .map { it.hostAddress }
            .firstOrNull()
    }

    private fun randomFreePort(): Int =
        ServerSocket(0).use { socket ->
            socket.reuseAddress = true
            socket.localPort
        }

    private data class ServedItem(
        val mediaItem: MediaItem,
        val uri: Uri,
        val mimeType: String?,
        val mediaItemResolver: CastMediaItemResolver?,
        val cacheKey: String,
        @Volatile var resolvedMediaItem: MediaItem? = null,
        @Volatile var sniffedMimeType: String? = null,
        @Volatile var totalLength: Long? = null,
    )

    private data class ServedAsset(
        val uri: Uri,
        val mimeType: String?,
    )

    private sealed interface ParsedRange {
        data class Valid(
            val start: Long,
            val end: Long?,
        ) : ParsedRange

        data object Unsatisfiable : ParsedRange
    }

    private data class OpenSource(
        val input: InputStream,
        val length: Long?,
        val mimeType: String,
        val status: HttpStatusCode,
        val contentRange: String?,
        val onClose: () -> Unit = {},
    ) : AutoCloseable {
        override fun close() {
            runCatching { input.close() }
            onClose()
        }

        companion object {
            fun unsatisfiable(
                length: Long?,
                onClose: () -> Unit = {},
            ) = OpenSource(
                input = ByteArrayInputStream(ByteArray(0)),
                length = 0L,
                mimeType = FALLBACK_AUDIO_MIME_TYPE,
                status = HttpStatusCode.RequestedRangeNotSatisfiable,
                contentRange = length?.let { "bytes */$it" },
                onClose = onClose,
            )
        }
    }

    private class BoundedInputStream(
        private val source: InputStream,
        private var remaining: Long?,
    ) : InputStream() {
        override fun read(): Int {
            val nonNullRemaining = remaining ?: return source.read()
            if (nonNullRemaining <= 0L) return -1
            val value = source.read()
            if (value >= 0) remaining = nonNullRemaining - 1L
            return value
        }

        override fun read(
            buffer: ByteArray,
            offset: Int,
            length: Int,
        ): Int {
            val nonNullRemaining = remaining ?: return source.read(buffer, offset, length)
            if (nonNullRemaining <= 0L) return -1
            val boundedLength = min(length.toLong(), nonNullRemaining).toInt()
            val read = source.read(buffer, offset, boundedLength)
            if (read > 0) remaining = nonNullRemaining - read
            return read
        }

        override fun close() = source.close()
    }

    private fun InputStream.skipFully(bytes: Long) {
        var remaining = bytes
        while (remaining > 0L) {
            val skipped = skip(remaining)
            if (skipped <= 0L) {
                if (read() == -1) return
                remaining--
            } else {
                remaining -= skipped
            }
        }
    }
}
