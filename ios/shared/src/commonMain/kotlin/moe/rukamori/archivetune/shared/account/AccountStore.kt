/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.account

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.accountInfo
import moe.rukamori.archivetune.innertube.models.AccountInfo
import moe.rukamori.archivetune.innertube.signIn
import moe.rukamori.archivetune.innertube.utils.youtubeLoginCookieValue
import moe.rukamori.archivetune.shared.platform.NoPlatformServices
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.platform.YouTubeLoginCallback

sealed interface AccountState {
    data object SignedOut : AccountState

    data object Checking : AccountState

    data class SignedIn(
        val info: AccountInfo?,
        val error: String? = null,
    ) : AccountState
}

/** An account kept on this phone, to go back to it without typing the password again. */
@Serializable
data class SavedAccount(
    val name: String,
    val detail: String? = null,
    val picture: String? = null,
    val cookie: String,
)

class AccountStore(
    private val platform: PlatformServices,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<AccountState>(AccountState.SignedOut)
    val state: StateFlow<AccountState> = _state.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _saved = MutableStateFlow(readSaved())

    /** In the order they were added; the secrets stay in the Keychain. */
    val saved: StateFlow<List<SavedAccount>> = _saved.asStateFlow()

    private val _activeCookie = MutableStateFlow<String?>(null)
    val activeCookie: StateFlow<String?> = _activeCookie.asStateFlow()

    private var refreshJob: Job? = null

    init {
        platform.readSecret(COOKIE_KEY)?.takeIf(::isLoginCookie)?.let { cookie ->
            YouTube.signIn(cookie)
            _activeCookie.value = cookie
            _state.value = AccountState.SignedIn(info = null)
            refresh()
        }
    }

    fun startWebLogin() {
        _message.value = null
        platform.startYouTubeLogin(
            object : YouTubeLoginCallback {
                override fun onLoginFinished(cookie: String?) {
                    if (cookie != null) signInWithCookie(cookie)
                }
            },
        )
    }

    fun signInWithCookie(rawCookie: String): Boolean {
        val cookie = rawCookie.trim().removePrefix("Cookie:").removePrefix("cookie:").trim()
        if (!isLoginCookie(cookie)) {
            _message.value = "Ce cookie ne contient pas de connexion YouTube (SAPISID manquant)."
            return false
        }
        _message.value = null
        platform.writeSecret(COOKIE_KEY, cookie)
        YouTube.signIn(cookie)
        _activeCookie.value = cookie
        _state.value = AccountState.Checking
        refresh()
        return true
    }

    fun refresh() {
        refreshJob?.cancel()
        refreshJob =
            scope.launch {
                YouTube
                    .accountInfo()
                    .onSuccess { _state.value = AccountState.SignedIn(it) }
                    .onFailure {
                        _state.value =
                            AccountState.SignedIn(
                                info = null,
                                error = "Impossible de lire le compte. Reconnecte-toi si tes playlists ne s'affichent pas.",
                            )
                    }
            }
    }

    fun signOut() {
        refreshJob?.cancel()
        platform.writeSecret(COOKIE_KEY, null)
        platform.clearYouTubeLogin()
        YouTube.signIn(null)
        _activeCookie.value = null
        _message.value = null
        _state.value = AccountState.SignedOut
    }

    /** Keeps the account in use in the list; the same account is replaced, not doubled. */
    fun saveCurrent(): Boolean {
        val cookie = _activeCookie.value ?: return false
        val info = (_state.value as? AccountState.SignedIn)?.info ?: return false
        val account = SavedAccount(info.name, info.email ?: info.channelHandle, info.thumbnailUrl, cookie)
        val place = _saved.value.indexOfFirst { it.cookie == cookie || (it.name == account.name && it.detail == account.detail) }
        write(if (place < 0) _saved.value + account else _saved.value.mapIndexed { index, old -> if (index == place) account else old })
        return true
    }

    fun switchTo(account: SavedAccount) {
        if (account.cookie == _activeCookie.value) return
        saveCurrent()
        signInWithCookie(account.cookie)
    }

    fun removeSaved(account: SavedAccount) = write(_saved.value - account)

    /** Google only offers another account once its page has forgotten the first one. */
    fun addAnother() {
        saveCurrent()
        platform.clearYouTubeLogin()
        scope.launch {
            delay(FORGET_MS)
            startWebLogin()
        }
    }

    private fun write(accounts: List<SavedAccount>) {
        _saved.value = accounts
        platform.writeSecret(SAVED_KEY, if (accounts.isEmpty()) null else Json.encodeToString(savedList, accounts))
    }

    private fun readSaved(): List<SavedAccount> = platform.readSecret(SAVED_KEY)?.let { runCatching { Json.decodeFromString(savedList, it) }.getOrNull() }.orEmpty()

    fun dismissMessage() {
        _message.value = null
    }

    private fun isLoginCookie(cookie: String): Boolean = youtubeLoginCookieValue(cookie) != null

    companion object {
        const val COOKIE_KEY = "openmusix.youtube.cookie"
        const val SAVED_KEY = "openmusix.youtube.accounts"
        private const val FORGET_MS = 700L
        private val savedList = ListSerializer(SavedAccount.serializer())
    }
}

val LocalAccount = staticCompositionLocalOf { AccountStore(NoPlatformServices, MainScope()) }
