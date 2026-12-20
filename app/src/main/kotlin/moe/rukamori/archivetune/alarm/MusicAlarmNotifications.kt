/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import moe.rukamori.archivetune.MainActivity
import moe.rukamori.archivetune.R
import java.text.DateFormat
import java.util.Date
import java.util.Locale

object MusicAlarmNotifications {
    const val CHANNEL_RINGING = "openmusix_alarm_ringing"
    const val CHANNEL_SNOOZED = "openmusix_alarm_snoozed"
    const val ACTION_CANCEL_SNOOZE = "moe.rukamori.archivetune.alarm.CANCEL_SNOOZE"
    private const val SNOOZE_NOTIFICATION_BASE = 7_800

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService<NotificationManager>() ?: return
        if (manager.getNotificationChannel(CHANNEL_RINGING) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_RINGING,
                    context.getString(R.string.alarm_channel_ringing),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setBypassDnd(true)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                },
            )
        }
        if (manager.getNotificationChannel(CHANNEL_SNOOZED) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_SNOOZED,
                    context.getString(R.string.alarm_channel_snoozed),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
    }

    fun showSnoozed(
        context: Context,
        alarm: MusicAlarm,
        until: Long,
    ) {
        ensureChannels(context)
        val manager = context.getSystemService<NotificationManager>() ?: return
        val time = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(until))
        val cancel =
            PendingIntent.getBroadcast(
                context,
                SNOOZE_NOTIFICATION_BASE + alarm.id,
                Intent(context, MusicAlarmReceiver::class.java)
                    .setAction(ACTION_CANCEL_SNOOZE)
                    .putExtra(MusicAlarmScheduler.EXTRA_ALARM_ID, alarm.id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val open =
            PendingIntent.getActivity(
                context,
                SNOOZE_NOTIFICATION_BASE,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra("navigate_to", MusicAlarmScheduler.ROUTE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_SNOOZED)
                .setSmallIcon(R.drawable.snooze)
                .setContentTitle(alarm.label.ifBlank { context.getString(R.string.alarm_ringing_title) })
                .setContentText(context.getString(R.string.alarm_snoozed_until, time))
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setOngoing(true)
                .setContentIntent(open)
                .addAction(R.drawable.alarm_off, context.getString(R.string.alarm_cancel_snooze), cancel)
                .build()
        runCatching { manager.notify(SNOOZE_NOTIFICATION_BASE + alarm.id, notification) }
    }

    fun cancelSnoozed(
        context: Context,
        id: Int,
    ) {
        context.getSystemService<NotificationManager>()?.cancel(SNOOZE_NOTIFICATION_BASE + id)
    }
}
