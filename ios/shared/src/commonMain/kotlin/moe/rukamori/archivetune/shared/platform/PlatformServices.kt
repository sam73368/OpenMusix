/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.platform

import androidx.compose.runtime.staticCompositionLocalOf
import moe.rukamori.archivetune.shared.download.DownloadCallback
import moe.rukamori.archivetune.shared.download.SongFiles

/** Small platform hooks the shared UI needs (implemented in Swift on iOS). */
interface PlatformServices : SongFiles {
    /**
     * When the app's code signature stops being valid, in epoch milliseconds; 0 when unknown.
     * For a sideloaded build this is the expiry of the provisioning profile SideStore signed it with.
     */
    fun signingExpiryEpochMs(): Long

    /** Opens SideStore (or AltStore) so the user can refresh the app; false if neither is installed. */
    fun openSideStore(): Boolean

    fun appVersion(): String

    fun startYouTubeLogin(callback: YouTubeLoginCallback)

    fun clearYouTubeLogin()

    fun readSecret(key: String): String?

    fun writeSecret(
        key: String,
        value: String?,
    )

    fun loadArtworkPixels(
        url: String,
        callback: ArtworkPixelsCallback,
    )

    fun applyInterfaceStyle(style: Int)

    fun keepScreenAwake(enabled: Boolean)

    fun pickCoverImage(callback: CoverImageCallback)

    fun coverDirectoryUrl(): String?

    fun pickAvatar(callback: AvatarCallback)

    fun shareGifFromPhotos(callback: GifUploadCallback)

    fun exportBackup(
        fileName: String,
        content: String,
        callback: BackupCallback,
    )

    fun importBackup(callback: BackupCallback)

    fun pickBackupFolder(callback: BackupCallback)

    fun writeToBackupFolder(
        fileName: String,
        content: String,
        callback: BackupCallback,
    )

    fun prepareRoomNotifications(listener: RoomNotificationListener) = Unit

    fun requestNotificationPermission() = Unit

    fun showRoomNotification(
        id: String,
        kind: String,
        title: String,
        body: String,
        target: String,
    ) = Unit

    fun cancelRoomNotifications(idPrefix: String) = Unit

    fun isInForeground(): Boolean = true

    /** Mobile data, a personal hotspot, or iOS's own Low Data Mode. */
    fun isMeteredNetwork(): Boolean = false

    fun isOnline(): Boolean = true

    /** Asks for Face ID, Touch ID or the phone's code. */
    fun authenticateOwner(
        reason: String,
        callback: AuthenticationCallback,
    ) = callback.onResult("Déverrouillage indisponible")

    /** When the app last left the screen, in epoch milliseconds; 0 if it never did. */
    fun lastLeftAtMs(): Long = 0L

    fun alarmsSupported(): Boolean

    fun scheduleAlarm(
        id: String,
        hour: Int,
        minute: Int,
        weekdays: IntArray,
        title: String,
        songId: String?,
        callback: AlarmCallback,
    )

    fun cancelAlarm(id: String)

    fun consumeTriggeredAlarm(): String?

    fun romanize(text: String): String?

    fun recordMicrophone(
        durationMs: Long,
        callback: MicrophoneCallback,
    )

    fun cancelMicrophone()

    fun startDiscordLogin(
        authorizeUrl: String,
        callbackScheme: String,
        callback: DiscordLoginCallback,
    )
}

interface MicrophoneCallback {
    fun onRecorded(
        samples: ShortArray?,
        error: String?,
    )
}

interface DiscordLoginCallback {
    fun onFinished(
        redirectUrl: String?,
        error: String?,
    )
}

interface RoomNotificationListener {
    fun onAction(
        action: String,
        kind: String,
        target: String,
        text: String?,
    )
}

interface AuthenticationCallback {
    fun onResult(error: String?)
}

fun PlatformServices.authenticate(
    reason: String,
    finished: (error: String?) -> Unit,
) = authenticateOwner(
    reason,
    object : AuthenticationCallback {
        override fun onResult(error: String?) = finished(error)
    },
)

interface AlarmCallback {
    fun onResult(error: String?)
}

interface BackupCallback {
    fun onDone(
        content: String?,
        error: String?,
    )
}

interface CoverImageCallback {
    fun onPicked(fileUrl: String?)
}

interface AvatarCallback {
    fun onPicked(base64: String?)
}

interface GifUploadCallback {
    fun onUploaded(
        url: String?,
        width: Int,
        height: Int,
        error: String?,
    )
}

interface ArtworkPixelsCallback {
    fun onPixels(pixels: IntArray?)
}

interface YouTubeLoginCallback {
    fun onLoginFinished(cookie: String?)
}

/** Used where no platform implementation exists (JVM tests). */
object NoPlatformServices : PlatformServices {
    override fun signingExpiryEpochMs(): Long = 0L

    override fun openSideStore(): Boolean = false

    override fun appVersion(): String = "dev"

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

    override fun downloadSong(
        videoId: String,
        callback: DownloadCallback,
    ) = callback.onFinished(videoId, "Téléchargement indisponible")

    override fun deleteDownload(videoId: String) = Unit

    override fun loadArtworkPixels(
        url: String,
        callback: ArtworkPixelsCallback,
    ) = callback.onPixels(null)

    override fun applyInterfaceStyle(style: Int) = Unit

    override fun keepScreenAwake(enabled: Boolean) = Unit

    override fun pickCoverImage(callback: CoverImageCallback) = callback.onPicked(null)

    override fun coverDirectoryUrl(): String? = null

    override fun pickAvatar(callback: AvatarCallback) = callback.onPicked(null)

    override fun shareGifFromPhotos(callback: GifUploadCallback) = callback.onUploaded(null, 0, 0, "Envoi de GIF indisponible")

    override fun exportBackup(
        fileName: String,
        content: String,
        callback: BackupCallback,
    ) = callback.onDone(null, "Sauvegarde indisponible")

    override fun importBackup(callback: BackupCallback) = callback.onDone(null, "Restauration indisponible")

    override fun pickBackupFolder(callback: BackupCallback) = callback.onDone(null, "Choix de dossier indisponible")

    override fun writeToBackupFolder(
        fileName: String,
        content: String,
        callback: BackupCallback,
    ) = callback.onDone(null, "Sauvegarde indisponible")

    override fun alarmsSupported(): Boolean = false

    override fun scheduleAlarm(
        id: String,
        hour: Int,
        minute: Int,
        weekdays: IntArray,
        title: String,
        songId: String?,
        callback: AlarmCallback,
    ) = callback.onResult("Réveils indisponibles")

    override fun cancelAlarm(id: String) = Unit

    override fun consumeTriggeredAlarm(): String? = null

    override fun romanize(text: String): String? = null

    override fun recordMicrophone(
        durationMs: Long,
        callback: MicrophoneCallback,
    ) = callback.onRecorded(null, "Micro indisponible")

    override fun cancelMicrophone() = Unit

    override fun startDiscordLogin(
        authorizeUrl: String,
        callbackScheme: String,
        callback: DiscordLoginCallback,
    ) = callback.onFinished(null, "Connexion Discord indisponible")

    override fun downloadedSongIds(): List<String> = emptyList()
}

val LocalPlatform = staticCompositionLocalOf<PlatformServices> { NoPlatformServices }
