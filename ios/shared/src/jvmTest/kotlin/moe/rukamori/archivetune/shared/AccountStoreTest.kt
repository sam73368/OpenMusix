/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.isSignedIn
import moe.rukamori.archivetune.shared.account.AccountState
import moe.rukamori.archivetune.shared.account.AccountStore
import moe.rukamori.archivetune.shared.platform.NoPlatformServices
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
}
