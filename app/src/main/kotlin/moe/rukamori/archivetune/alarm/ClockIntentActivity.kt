/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.alarm

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.AlarmClock
import android.widget.Toast
import androidx.core.content.ContextCompat
import moe.rukamori.archivetune.MainActivity
import moe.rukamori.archivetune.R
import java.time.DayOfWeek
import java.util.Calendar
import java.util.Locale

class ClockIntentActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { handle(intent) }
        finish()
    }

    private fun handle(intent: Intent?) {
        when (intent?.action) {
            AlarmClock.ACTION_SET_ALARM -> setAlarm(intent)
            AlarmClock.ACTION_DISMISS_ALARM ->
                if (AlarmRingService.state.value != null) {
                    AlarmRingService.command(this, AlarmRingService.ACTION_DISMISS)
                } else {
                    openAlarms(null)
                }
            AlarmClock.ACTION_SNOOZE_ALARM ->
                if (AlarmRingService.state.value != null) AlarmRingService.command(this, AlarmRingService.ACTION_SNOOZE) else openAlarms(null)
            ACTION_WAKE_WITH_MUSIC -> ringNow(intent)
            else -> openAlarms(null)
        }
    }

    private fun setAlarm(intent: Intent) {
        if (!intent.hasExtra(AlarmClock.EXTRA_HOUR)) {
            openAlarms(EDIT_NEW)
            return
        }
        val hour = intent.getIntExtra(AlarmClock.EXTRA_HOUR, 7).coerceIn(0, 23)
        val minute = intent.getIntExtra(AlarmClock.EXTRA_MINUTES, 0).coerceIn(0, 59)
        val days =
            intent
                .getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS)
                .orEmpty()
                .mapNotNull(::calendarDayToDayOfWeek)
                .fold(0) { mask, day -> mask or (1 shl (day.value - 1)) }
        val existing =
            MusicAlarmStore.current(this).firstOrNull { it.hour == hour && it.minute == minute && it.days == days }
        val alarm =
            (existing ?: MusicAlarm(id = MusicAlarmStore.newId(this), source = MusicAlarmStore.defaultSource(this).value))
                .copy(
                    hour = hour,
                    minute = minute,
                    days = days,
                    enabled = true,
                    label = intent.getStringExtra(AlarmClock.EXTRA_MESSAGE)?.trim().orEmpty().ifBlank { existing?.label.orEmpty() },
                    vibrate = intent.getBooleanExtra(AlarmClock.EXTRA_VIBRATE, existing?.vibrate ?: false),
                    snoozedUntil = 0L,
                    snoozeCount = 0,
                    skippedTrigger = 0L,
                )
        MusicAlarmScheduler.save(this, alarm)
        Toast
            .makeText(
                this,
                getString(R.string.alarm_set_toast, String.format(Locale.getDefault(), "%02d:%02d", hour, minute)),
                Toast.LENGTH_LONG,
            ).show()
        if (!intent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false)) openAlarms(alarm.id)
    }

    private fun ringNow(intent: Intent) {
        val requested = intent.getIntExtra(EXTRA_ALARM_ID, -1)
        val alarm =
            MusicAlarmStore.get(this, requested)
                ?: MusicAlarmScheduler.nextAlarm(this)?.first
                ?: MusicAlarmStore.current(this).firstOrNull()
        if (alarm == null) {
            Toast.makeText(this, R.string.alarm_none_yet, Toast.LENGTH_LONG).show()
            openAlarms(EDIT_NEW)
            return
        }
        ContextCompat.startForegroundService(this, AlarmRingService.ringIntent(this, alarm.id, test = true))
    }

    private fun openAlarms(editId: Int?) {
        val route = if (editId != null) "${MusicAlarmScheduler.ROUTE}?edit=$editId" else MusicAlarmScheduler.ROUTE
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("navigate_to", route),
        )
    }

    private fun calendarDayToDayOfWeek(day: Int): DayOfWeek? =
        when (day) {
            Calendar.MONDAY -> DayOfWeek.MONDAY
            Calendar.TUESDAY -> DayOfWeek.TUESDAY
            Calendar.WEDNESDAY -> DayOfWeek.WEDNESDAY
            Calendar.THURSDAY -> DayOfWeek.THURSDAY
            Calendar.FRIDAY -> DayOfWeek.FRIDAY
            Calendar.SATURDAY -> DayOfWeek.SATURDAY
            Calendar.SUNDAY -> DayOfWeek.SUNDAY
            else -> null
        }

    companion object {
        const val ACTION_WAKE_WITH_MUSIC = "moe.rukamori.archivetune.action.WAKE_WITH_MUSIC"
        const val EXTRA_ALARM_ID = "alarm_id"
        const val EDIT_NEW = -1
    }
}
