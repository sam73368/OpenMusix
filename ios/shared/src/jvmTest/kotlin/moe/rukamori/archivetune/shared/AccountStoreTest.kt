/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.isSignedIn
import moe.rukamori.archivetune.innertube.signIn
import moe.rukamori.archivetune.shared.account.AccountState
import moe.rukamori.archivetune.shared.account.AccountStore
import moe.rukamori.archivetune.shared.platform.NoPlatformServices
import moe.rukamori.archivetune.shared.platform.PlatformServices
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AccountStoreTest {
    @Test
    fun cookieWithoutLoginIsRejectedAndNothingIsStored() {
        val store = AccountStore(NoPlatformServices, CoroutineScope(Dispatchers.Default))
        assertFalse(store.signInWithCookie("VISITOR_INFO1_LIVE=abc; PREF=f6=8"))
        assertEquals(AccountState.SignedOut, store.state.value)
        assertNotNull(store.message.value)
        assertNull(NoPlatformServices.readSecret(AccountStore.COOKIE_KEY))
        assertFalse(YouTube.isSignedIn)
    }

    private class Secrets : PlatformServices by NoPlatformServices {
        val kept = mutableMapOf<String, String>()

        override fun readSecret(key: String): String? = kept[key]

        override fun writeSecret(
            key: String,
            value: String?,
        ) {
            if (value == null) kept -= key else kept[key] = value
        }
    }

    @Test
    fun savedAccountsCanBeSwitchedAndRemoved() {
        val secrets = Secrets()
        secrets.kept[AccountStore.SAVED_KEY] = """[{"name":"A","cookie":"SAPISID=aaaaaaaa; SID=a"},{"name":"B","cookie":"SAPISID=bbbbbbbb; SID=b"}]"""
        val offline = CoroutineScope(Dispatchers.Default).also { it.cancel() }
        try {
            val store = AccountStore(secrets, offline)
            val (first, second) = store.saved.value
            store.switchTo(second)
            assertEquals(second.cookie, store.activeCookie.value)
            assertEquals(second.cookie, secrets.readSecret(AccountStore.COOKIE_KEY))
            store.removeSaved(first)
            assertEquals(listOf("B"), AccountStore(secrets, offline).saved.value.map { it.name })
            store.signOut()
            assertNull(store.activeCookie.value)
        } finally {
            YouTube.signIn(null)
        }
    }
}
