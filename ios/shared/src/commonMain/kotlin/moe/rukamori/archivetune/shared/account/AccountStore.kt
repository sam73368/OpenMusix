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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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

class AccountStore(
    private val platform: PlatformServices,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<AccountState>(AccountState.SignedOut)
    val state: StateFlow<AccountState> = _state.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var refreshJob: Job? = null

    init {
        platform.readSecret(COOKIE_KEY)?.takeIf(::isLoginCookie)?.let { cookie ->
            YouTube.signIn(cookie)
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
        _message.value = null
        _state.value = AccountState.SignedOut
    }

    fun dismissMessage() {
        _message.value = null
    }

    private fun isLoginCookie(cookie: String): Boolean = youtubeLoginCookieValue(cookie) != null

    companion object {
        const val COOKIE_KEY = "openmusix.youtube.cookie"
    }
}

val LocalAccount = staticCompositionLocalOf { AccountStore(NoPlatformServices, MainScope()) }
