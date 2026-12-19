/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.plex

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.innertube.models.Album
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.platform.NoPlatformServices
import moe.rukamori.archivetune.shared.platform.PlatformServices
import kotlin.random.Random

const val PLEX_ID_PREFIX = "plex:"

fun String?.isPlexId(): Boolean = this?.startsWith(PLEX_ID_PREFIX) == true

sealed interface PlexState {
    data object SignedOut : PlexState

    data class Linking(
        val code: String,
        val authUrl: String,
    ) : PlexState

    data object Connecting : PlexState

    data class Connected(
        val server: PlexServerInfo,
    ) : PlexState

    data class Failed(
        val message: String,
    ) : PlexState
}

class PlexStore(
    private val platform: PlatformServices,
    private val storage: KeyValueStorage,
    private val scope: CoroutineScope,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val clientId: String =
        storage.get(CLIENT_KEY) ?: buildString {
            append("openmusix-ios-")
            repeat(16) { append("0123456789abcdef"[Random.nextInt(16)]) }
        }.also { storage.set(CLIENT_KEY, it) }
    val api = PlexApi(clientId)

    private val _state = MutableStateFlow<PlexState>(PlexState.SignedOut)
    val state: StateFlow<PlexState> = _state.asStateFlow()

    private val partKeys = mutableMapOf<String, String>()
    private var linkJob: Job? = null

    init {
        val saved = storage.get(SERVER_KEY)?.let { runCatching { json.decodeFromString(PlexServerInfo.serializer(), it) }.getOrNull() }
        val token = platform.readSecret(TOKEN_KEY)
        if (saved != null && token != null) {
            _state.value = PlexState.Connected(saved.copy(token = platform.readSecret(SERVER_TOKEN_KEY) ?: saved.token))
        }
    }

    val server: PlexServerInfo?
        get() = (_state.value as? PlexState.Connected)?.server

    fun startLinking() {
        linkJob?.cancel()
        linkJob =
            scope.launch {
                val pin =
                    runCatching { api.createPin() }.getOrElse {
                        _state.value = PlexState.Failed("Impossible de joindre plex.tv : ${it.message}")
                        return@launch
                    }
                _state.value = PlexState.Linking(pin.code, api.authUrl(pin.code))
                repeat(150) {
                    delay(2000)
                    val token = runCatching { api.pinToken(pin.id) }.getOrNull()
                    if (token != null) {
                        platform.writeSecret(TOKEN_KEY, token)
                        connect(token)
                        return@launch
                    }
                }
                _state.value = PlexState.Failed("Le lien Plex a expiré. Réessaie.")
            }
    }

    fun reconnect() {
        val token = platform.readSecret(TOKEN_KEY) ?: return signOut()
        scope.launch { connect(token) }
    }

    private suspend fun connect(accountToken: String) {
        _state.value = PlexState.Connecting
        val result =
            runCatching {
                val servers = api.servers(accountToken)
                if (servers.isEmpty()) error("Aucun serveur Plex trouvé sur ce compte.")
                for (candidate in servers) {
                    val baseUri = api.firstReachable(candidate) ?: continue
                    val sections = api.musicSections(baseUri, candidate.accessToken)
                    if (sections.isEmpty()) continue
                    return@runCatching PlexServerInfo(candidate.name, baseUri, candidate.accessToken, sections)
                }
                error("Aucun serveur Plex avec de la musique n'a répondu.")
            }
        result
            .onSuccess { info ->
                platform.writeSecret(SERVER_TOKEN_KEY, info.token)
                storage.set(SERVER_KEY, json.encodeToString(PlexServerInfo.serializer(), info.copy(token = "")))
                _state.value = PlexState.Connected(info)
            }.onFailure { _state.value = PlexState.Failed(it.message ?: "Erreur Plex") }
    }

    fun signOut() {
        linkJob?.cancel()
        platform.writeSecret(TOKEN_KEY, null)
        platform.writeSecret(SERVER_TOKEN_KEY, null)
        storage.set(SERVER_KEY, "")
        partKeys.clear()
        _state.value = PlexState.SignedOut
    }

    fun toSongItem(track: PlexTrack): SongItem {
        val info = server
        track.partKey?.let { partKeys[track.ratingKey] = it }
        return SongItem(
            id = PLEX_ID_PREFIX + track.ratingKey,
            title = track.title,
            artists = listOf(Artist(track.artist, null)),
            album = if (track.album != null && track.albumKey != null) Album(track.album, PLEX_ID_PREFIX + track.albumKey) else null,
            duration = track.durationMs?.let { (it / 1000).toInt() },
            thumbnail = info?.let { PlexApi.thumbUrl(it, track.thumb) }.orEmpty(),
        )
    }

    suspend fun streamUrl(songId: String): String? {
        val info = server ?: return null
        val ratingKey = songId.removePrefix(PLEX_ID_PREFIX)
        val partKey =
            partKeys[ratingKey]
                ?: runCatching { api.track(info, ratingKey)?.partKey }.getOrNull()?.also { partKeys[ratingKey] = it }
                ?: return null
        return PlexApi.streamUrl(info, partKey)
    }

    companion object {
        const val CLIENT_KEY = "openmusix.plex.client"
        const val SERVER_KEY = "openmusix.plex.server"
        const val TOKEN_KEY = "openmusix.plex.token"
        const val SERVER_TOKEN_KEY = "openmusix.plex.server.token"
    }
}

val LocalPlex = staticCompositionLocalOf { PlexStore(NoPlatformServices, InMemoryStorage(), MainScope()) }
