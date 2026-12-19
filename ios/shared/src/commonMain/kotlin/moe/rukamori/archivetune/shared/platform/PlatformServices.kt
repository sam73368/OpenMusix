/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.platform

/** Small platform hooks the shared UI needs (implemented in Swift on iOS). */
interface PlatformServices {
    /**
     * When the app's code signature stops being valid, in epoch milliseconds; 0 when unknown.
     * For a sideloaded build this is the expiry of the provisioning profile SideStore signed it with.
     */
    fun signingExpiryEpochMs(): Long

    /** Opens SideStore (or AltStore) so the user can refresh the app; false if neither is installed. */
    fun openSideStore(): Boolean

    fun startYouTubeLogin(callback: YouTubeLoginCallback)

    fun clearYouTubeLogin()

    fun readSecret(key: String): String?

    fun writeSecret(
        key: String,
        value: String?,
    )
}

interface YouTubeLoginCallback {
    fun onLoginFinished(cookie: String?)
}

/** Used where no platform implementation exists (JVM tests). */
object NoPlatformServices : PlatformServices {
    override fun signingExpiryEpochMs(): Long = 0L

    override fun openSideStore(): Boolean = false

    private val secrets = HashMap<String, String>()

    override fun startYouTubeLogin(callback: YouTubeLoginCallback) = callback.onLoginFinished(null)

    override fun clearYouTubeLogin() = Unit

    override fun readSecret(key: String): String? = secrets[key]

    override fun writeSecret(
        key: String,
        value: String?,
    ) {
        if (value == null) secrets.remove(key) else secrets[key] = value
    }
}
