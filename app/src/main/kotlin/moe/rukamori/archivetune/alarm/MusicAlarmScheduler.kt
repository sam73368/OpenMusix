/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.getSystemService
import moe.rukamori.archivetune.MainActivity
import timber.log.Timber

object MusicAlarmScheduler {
    const val ACTION_FIRE = "moe.rukamori.archivetune.alarm.FIRE"
    const val EXTRA_ALARM_ID = "moe.rukamori.archivetune.alarm.ALARM_ID"
    const val ROUTE = "alarms"
    private const val TAG = "MusicAlarm"
    private const val SHOW_REQUEST_CODE = 7_700_000

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val manager = context.getSystemService<AlarmManager>() ?: return false
        return runCatching { manager.canScheduleExactAlarms() }.getOrDefault(false)
    }

    fun rescheduleAll(context: Context) {
        val now = System.currentTimeMillis()
        MusicAlarmStore.current(context).forEach { alarm ->
            val cleaned =
                if (alarm.snoozedUntil in 1 until now) {
                    MusicAlarmStore.update(context, alarm.id) { it.copy(snoozedUntil = 0L, snoozeCount = 0) } ?: alarm
                } else {
                    alarm
                }
            schedule(context, cleaned)
        }
    }

    fun schedule(
        context: Context,
        alarm: MusicAlarm,
    ) {
        val manager = context.getSystemService<AlarmManager>() ?: return
        val operation = firePendingIntent(context, alarm.id)
        val trigger = alarm.nextTriggerMillis()
        if (trigger == null) {
            manager.cancel(operation)
            return
        }
        val showIntent = showPendingIntent(context)
        val scheduled =
            runCatching {
                manager.setAlarmClock(AlarmManager.AlarmClockInfo(trigger, showIntent), operation)
            }.onFailure { Timber.tag(TAG).w(it, "setAlarmClock refused for alarm %d", alarm.id) }
                .isSuccess
        if (!scheduled) {
            runCatching { manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation) }
                .onFailure { Timber.tag(TAG).e(it, "Could not schedule alarm %d", alarm.id) }
        }
        Timber.tag(TAG).i("Alarm %d scheduled at %d (exact=%s)", alarm.id, trigger, scheduled)
    }

    fun cancel(
        context: Context,
        id: Int,
    ) {
        context.getSystemService<AlarmManager>()?.cancel(firePendingIntent(context, id))
    }

    fun save(
        context: Context,
        alarm: MusicAlarm,
    ) {
        MusicAlarmStore.upsert(context, alarm)
        schedule(context, alarm)
    }

    fun delete(
        context: Context,
        id: Int,
    ) {
        cancel(context, id)
        MusicAlarmStore.delete(context, id)
    }

    fun setEnabled(
        context: Context,
        id: Int,
        enabled: Boolean,
    ) {
        MusicAlarmStore
            .update(context, id) {
                it.copy(enabled = enabled, snoozedUntil = 0L, snoozeCount = 0, skippedTrigger = 0L)
            }?.let { schedule(context, it) }
    }

    fun toggleSkipNext(
        context: Context,
        id: Int,
    ) {
        MusicAlarmStore
            .update(context, id) { alarm ->
                if (alarm.skippedTrigger != 0L) {
                    alarm.copy(skippedTrigger = 0L)
                } else {
                    alarm.copy(skippedTrigger = alarm.upcomingRegularTrigger() ?: 0L, snoozedUntil = 0L, snoozeCount = 0)
                }
            }?.let { schedule(context, it) }
    }

    fun snooze(
        context: Context,
        id: Int,
        minutes: Int,
    ) {
        val until = System.currentTimeMillis() + minutes.coerceAtLeast(1) * 60_000L
        MusicAlarmStore
            .update(context, id) { it.copy(snoozedUntil = until, snoozeCount = it.snoozeCount + 1) }
            ?.let { schedule(context, it) }
    }

    fun finishRing(
        context: Context,
        id: Int,
    ) {
        val alarm = MusicAlarmStore.get(context, id) ?: return
        if (!alarm.repeats && alarm.deleteAfterRing) {
            delete(context, id)
            return
        }
        val now = System.currentTimeMillis()
        val updated =
            MusicAlarmStore.update(context, id) {
                it.copy(
                    enabled = it.repeats,
                    snoozedUntil = 0L,
                    snoozeCount = 0,
                    skippedTrigger = it.skippedTrigger.takeIf { skipped -> skipped > now } ?: 0L,
                )
            }
        updated?.let { schedule(context, it) }
    }

    fun nextAlarm(context: Context): Pair<MusicAlarm, Long>? =
        MusicAlarmStore
            .current(context)
            .mapNotNull { alarm -> alarm.nextTriggerMillis()?.let { alarm to it } }
            .minByOrNull { it.second }

    private fun firePendingIntent(
        context: Context,
        id: Int,
    ): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            id,
            Intent(context, MusicAlarmReceiver::class.java)
                .setAction(ACTION_FIRE)
                .putExtra(EXTRA_ALARM_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun showPendingIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            SHOW_REQUEST_CODE,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("navigate_to", ROUTE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}
