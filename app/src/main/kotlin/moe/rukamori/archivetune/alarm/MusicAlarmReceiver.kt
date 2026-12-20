/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import timber.log.Timber

class MusicAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        when (intent.action) {
            MusicAlarmScheduler.ACTION_FIRE -> {
                val id = intent.getIntExtra(MusicAlarmScheduler.EXTRA_ALARM_ID, -1)
                if (id < 0) return
                Timber.tag("MusicAlarm").i("Alarm %d fired", id)
                runCatching {
                    ContextCompat.startForegroundService(context, AlarmRingService.ringIntent(context, id))
                }.onFailure { Timber.tag("MusicAlarm").e(it, "Could not start the alarm service") }
            }

            MusicAlarmNotifications.ACTION_CANCEL_SNOOZE -> {
                val id = intent.getIntExtra(MusicAlarmScheduler.EXTRA_ALARM_ID, -1)
                if (id < 0) return
                MusicAlarmNotifications.cancelSnoozed(context, id)
                MusicAlarmScheduler.finishRing(context, id)
            }

            else -> MusicAlarmScheduler.rescheduleAll(context)
        }
    }
}
