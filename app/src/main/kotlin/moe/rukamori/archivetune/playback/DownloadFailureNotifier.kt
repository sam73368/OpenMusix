/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import moe.rukamori.archivetune.MainActivity
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.utils.isTelevision
import timber.log.Timber

/**
 * Tells the user that a download gave up, once its automatic retries are spent.
 *
 * All failures share one notification, updated in place, so a failing playlist does not flood the
 * shade. TV launchers hide app notifications: a short message is shown there instead.
 * Called from the DownloadManager listener, on the main thread.
 */
internal object DownloadFailureNotifier {
    private const val NOTIFICATION_ID = 2
    private const val DOWNLOADS_ROUTE = "auto_playlist/downloaded?tab=progress"

    /** Download id to song title, in the order they failed. */
    private val failed = LinkedHashMap<String, String>()

    fun onFailed(
        context: Context,
        downloadId: String,
        title: String,
    ) {
        val isNew = failed.put(downloadId, title) == null
        if (context.isTelevision()) {
            if (isNew) Toast.makeText(context, message(context), Toast.LENGTH_LONG).show()
            return
        }
        show(context, alert = isNew && failed.size == 1)
    }

    /** The song was downloaded after all, or removed. */
    fun onResolved(
        context: Context,
        downloadId: String,
    ) {
        if (failed.remove(downloadId) == null || context.isTelevision()) return
        if (failed.isEmpty()) {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        } else {
            show(context, alert = false)
        }
    }

    private fun message(context: Context): String {
        val single = failed.values.singleOrNull()?.takeIf { it.isNotBlank() }
        return if (single != null) {
            "${context.getString(R.string.download_failed_notification_title)}: $single"
        } else {
            context.resources.getQuantityString(R.plurals.downloads_failed_count, failed.size, failed.size)
        }
    }

    private fun show(
        context: Context,
        alert: Boolean,
    ) {
        val open =
            PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra("navigate_to", DOWNLOADS_ROUTE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val single = failed.values.singleOrNull()?.takeIf { it.isNotBlank() }
        val notification =
            NotificationCompat
                .Builder(context, ExoDownloadService.CHANNEL_ID)
                .setSmallIcon(R.drawable.error)
                .setContentTitle(context.getString(R.string.download_failed_notification_title))
                .setContentText(
                    single
                        ?: context.resources.getQuantityString(
                            R.plurals.downloads_failed_count,
                            failed.size,
                            failed.size,
                        ),
                ).setContentIntent(open)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setSilent(!alert)
                .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (security: SecurityException) {
            Timber.w(security, "Notifications are not allowed")
        }
    }
}
