/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.scrobble

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.platform.NoPlatformServices
import moe.rukamori.archivetune.shared.platform.PlatformServices
import kotlin.coroutines.cancellation.CancellationException

enum class ScrobbleService {
    LASTFM,
    LISTENBRAINZ,
    LIBREFM,
}

@Serializable
data class PendingScrobble(
    val service: ScrobbleService,
    val track: ScrobbleTrack,
    val timestampSec: Long,
)

@Serializable
data class ScrobbleSettings(
    val lastFmUser: String? = null,
    val lastFmEnabled: Boolean = true,
    val listenBrainzUser: String? = null,
    val listenBrainzEnabled: Boolean = true,
    val libreFmUser: String? = null,
    val libreFmEnabled: Boolean = true,
    val timing: ScrobbleTiming = ScrobbleTiming(),
    val pending: List<PendingScrobble> = emptyList(),
    val scrobbledCount: Int = 0,
)

fun SongItem.toScrobbleTrack(): ScrobbleTrack? {
    val names = artists.map { it.name }.filter { it.isNotBlank() }
    if (names.isEmpty() || title.isBlank()) return null
    return ScrobbleTrack(
        artist = names.first(),
        allArtists = names.joinToString(" & "),
        title = title,
        album = album?.name?.takeIf { it.isNotBlank() },
        durationSec = duration?.takeIf { it > 0 },
    )
}

class ScrobbleStore(
    private val platform: PlatformServices,
    private val storage: KeyValueStorage,
    private val scope: CoroutineScope,
    val lastFm: LastFmApi = LastFmApi(),
    private val listenBrainz: ListenBrainzApi = ListenBrainzApi(),
    private val libreFm: LastFmApi = LastFmApi(endpoint = LastFmApi.LIBREFM_ENDPOINT, name = "Libre.fm"),
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<ScrobbleSettings> = _settings.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private fun load(): ScrobbleSettings =
        storage.get(KEY)?.let { runCatching { json.decodeFromString(ScrobbleSettings.serializer(), it) }.getOrNull() }
            ?: ScrobbleSettings()

    private fun update(change: (ScrobbleSettings) -> ScrobbleSettings) {
        val updated = change(_settings.value)
        if (updated == _settings.value) return
        _settings.value = updated
        storage.set(KEY, json.encodeToString(ScrobbleSettings.serializer(), updated))
    }

    private val lastFmSession: String?
        get() = platform.readSecret(LASTFM_SESSION_KEY)?.takeIf { _settings.value.lastFmUser != null }

    private val listenBrainzToken: String?
        get() = platform.readSecret(LISTENBRAINZ_TOKEN_KEY)?.takeIf { _settings.value.listenBrainzUser != null }

    private val libreFmSession: String?
        get() = platform.readSecret(LIBREFM_SESSION_KEY)?.takeIf { _settings.value.libreFmUser != null }

    fun signInLibreFm(
        username: String,
        password: String,
    ) {
        if (username.isBlank() || password.isBlank()) return
        scope.launch {
            _busy.value = true
            runCatching { libreFm.tokenSession(username.trim(), password) }
                .onSuccess { (name, key) ->
                    platform.writeSecret(LIBREFM_SESSION_KEY, key)
                    update { it.copy(libreFmUser = name, libreFmEnabled = true) }
                    _message.value = "Connecté à Libre.fm comme $name."
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    _message.value =
                        if ((error as? ScrobbleException)?.code == 4) {
                            "Nom d'utilisateur ou mot de passe Libre.fm incorrect."
                        } else {
                            "Connexion Libre.fm impossible : ${error.message}"
                        }
                }
            _busy.value = false
        }
    }

    fun signOutLibreFm() {
        platform.writeSecret(LIBREFM_SESSION_KEY, null)
        update { settings -> settings.copy(libreFmUser = null, pending = settings.pending.filterNot { it.service == ScrobbleService.LIBREFM }) }
    }

    fun setTiming(timing: ScrobbleTiming) = update { it.copy(timing = timing) }

    fun setLibreFmEnabled(enabled: Boolean) = update { it.copy(libreFmEnabled = enabled) }

    fun clearMessage() {
        _message.value = null
    }

    fun signInLastFm(
        username: String,
        password: String,
    ) {
        if (username.isBlank() || password.isBlank()) return
        scope.launch {
            _busy.value = true
            runCatching { lastFm.mobileSession(username.trim(), password) }
                .onSuccess { (name, key) ->
                    platform.writeSecret(LASTFM_SESSION_KEY, key)
                    update { it.copy(lastFmUser = name, lastFmEnabled = true) }
                    _message.value = "Connecté à Last.fm comme $name."
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    _message.value =
                        if ((error as? ScrobbleException)?.code == 4) {
                            "Nom d'utilisateur ou mot de passe Last.fm incorrect."
                        } else {
                            "Connexion Last.fm impossible : ${error.message}"
                        }
                }
            _busy.value = false
        }
    }

    fun signOutLastFm() {
        platform.writeSecret(LASTFM_SESSION_KEY, null)
        update { settings -> settings.copy(lastFmUser = null, pending = settings.pending.filterNot { it.service == ScrobbleService.LASTFM }) }
    }

    fun signInListenBrainz(token: String) {
        val cleaned = token.trim()
        if (cleaned.isBlank()) return
        scope.launch {
            _busy.value = true
            runCatching { listenBrainz.validate(cleaned) }
                .onSuccess { name ->
                    platform.writeSecret(LISTENBRAINZ_TOKEN_KEY, cleaned)
                    update { it.copy(listenBrainzUser = name, listenBrainzEnabled = true) }
                    _message.value = "Connecté à ListenBrainz comme $name."
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    _message.value = "ListenBrainz a refusé ce jeton. Copie-le depuis listenbrainz.org/settings."
                }
            _busy.value = false
        }
    }

    fun signOutListenBrainz() {
        platform.writeSecret(LISTENBRAINZ_TOKEN_KEY, null)
        update { settings -> settings.copy(listenBrainzUser = null, pending = settings.pending.filterNot { it.service == ScrobbleService.LISTENBRAINZ }) }
    }

    fun setLastFmEnabled(enabled: Boolean) = update { it.copy(lastFmEnabled = enabled) }

    fun setListenBrainzEnabled(enabled: Boolean) = update { it.copy(listenBrainzEnabled = enabled) }

    private fun activeServices(): List<Pair<ScrobbleService, String>> {
        val settings = _settings.value
        return buildList {
            if (settings.lastFmEnabled) lastFmSession?.let { add(ScrobbleService.LASTFM to it) }
            if (settings.listenBrainzEnabled) listenBrainzToken?.let { add(ScrobbleService.LISTENBRAINZ to it) }
            if (settings.libreFmEnabled) libreFmSession?.let { add(ScrobbleService.LIBREFM to it) }
        }
    }

    fun nowPlaying(song: SongItem) {
        val track = song.toScrobbleTrack() ?: return
        val services = activeServices()
        if (services.isEmpty()) return
        scope.launch {
            services.forEach { (service, secret) ->
                runCatching {
                    when (service) {
                        ScrobbleService.LASTFM -> lastFm.nowPlaying(secret, track)
                        ScrobbleService.LISTENBRAINZ -> listenBrainz.submit(secret, track, null)
                        ScrobbleService.LIBREFM -> libreFm.nowPlaying(secret, track)
                    }
                }.onFailure { if (it is CancellationException) throw it }
            }
        }
    }

    fun scrobble(
        song: SongItem,
        startedAtSec: Long,
    ) {
        val track = song.toScrobbleTrack() ?: return
        val services = activeServices()
        if (services.isEmpty()) return
        scope.launch {
            val delivered = services.map { (service, secret) -> send(PendingScrobble(service, track, startedAtSec), secret) }
            if (delivered.all { it }) flushPending()
        }
    }

    private suspend fun send(
        item: PendingScrobble,
        secret: String,
    ): Boolean {
        val result =
            runCatching {
                when (item.service) {
                    ScrobbleService.LASTFM -> lastFm.scrobble(secret, item.track, item.timestampSec)
                    ScrobbleService.LISTENBRAINZ -> listenBrainz.submit(secret, item.track, item.timestampSec)
                    ScrobbleService.LIBREFM -> libreFm.scrobble(secret, item.track, item.timestampSec)
                }
            }
        result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        if (result.isSuccess) {
            update { it.copy(scrobbledCount = it.scrobbledCount + 1, pending = it.pending - item) }
            return true
        }
        val error = result.exceptionOrNull()
        if (isAuthError(item.service, error)) {
            _message.value =
                when (item.service) {
                    ScrobbleService.LASTFM -> "Last.fm a refusé la session. Reconnecte-toi dans les réglages."
                    ScrobbleService.LISTENBRAINZ -> "ListenBrainz a refusé le jeton. Reconnecte-toi dans les réglages."
                    ScrobbleService.LIBREFM -> "Libre.fm a refusé la session. Reconnecte-toi dans les réglages."
                }
            return false
        }
        update { settings ->
            if (item in settings.pending) settings else settings.copy(pending = (settings.pending + item).takeLast(MAX_PENDING))
        }
        return false
    }

    fun flushPending() {
        val pending = _settings.value.pending
        if (pending.isEmpty()) return
        val secrets = activeServices().toMap()
        scope.launch {
            for (item in pending.take(FLUSH_BATCH)) {
                val secret = secrets[item.service] ?: continue
                if (!send(item, secret)) break
            }
        }
    }

    private fun isAuthError(
        service: ScrobbleService,
        error: Throwable?,
    ): Boolean {
        val code = (error as? ScrobbleException)?.code ?: return false
        return when (service) {
            ScrobbleService.LASTFM, ScrobbleService.LIBREFM -> code == 4 || code == 9 || code == 10 || code == 26
            ScrobbleService.LISTENBRAINZ -> code == 401
        }
    }

    companion object {
        const val KEY = "openmusix.scrobble.v1"
        const val LASTFM_SESSION_KEY = "openmusix.lastfm.session"
        const val LIBREFM_SESSION_KEY = "openmusix.librefm.session"
        const val LISTENBRAINZ_TOKEN_KEY = "openmusix.listenbrainz.token"
        const val MAX_PENDING = 500
        const val FLUSH_BATCH = 50
    }
}

val LocalScrobble = staticCompositionLocalOf { ScrobbleStore(NoPlatformServices, InMemoryStorage(), MainScope()) }
