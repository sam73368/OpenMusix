/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.alarm

import android.content.Context
import android.text.format.DateFormat
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.alarm.MusicAlarm
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

fun orderedWeekDays(locale: Locale = Locale.getDefault()): List<DayOfWeek> {
    val first = WeekFields.of(locale).firstDayOfWeek
    return (0L until 7L).map { first.plus(it) }
}

fun formatAlarmTime(
    context: Context,
    hour: Int,
    minute: Int,
): String {
    val time = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    return time.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}

fun formatTriggerMoment(millis: Long): String =
    java.time.Instant
        .ofEpochMilli(millis)
        .atZone(java.time.ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(Locale.getDefault()))

fun formatTimeUntil(
    context: Context,
    triggerMillis: Long,
    nowMillis: Long = System.currentTimeMillis(),
): String {
    val totalMinutes = ((triggerMillis - nowMillis + 59_999L) / 60_000L).coerceAtLeast(0L)
    val days = totalMinutes / (60 * 24)
    val hours = (totalMinutes / 60) % 24
    val minutes = totalMinutes % 60
    return when {
        totalMinutes < 1 -> context.getString(R.string.alarm_in_less_than_minute)
        days > 0 -> context.getString(R.string.alarm_in_days_hours, days, hours)
        hours > 0 -> context.getString(R.string.alarm_in_hours_minutes, hours, minutes)
        else -> context.getString(R.string.alarm_in_minutes, minutes)
    }
}

fun daysSummary(
    context: Context,
    alarm: MusicAlarm,
): String =
    when (alarm.days) {
        0 -> context.getString(R.string.alarm_days_once)
        MusicAlarm.EVERY_DAY -> context.getString(R.string.alarm_days_every_day)
        MusicAlarm.WEEKDAYS -> context.getString(R.string.alarm_days_weekdays)
        MusicAlarm.WEEKEND -> context.getString(R.string.alarm_days_weekend)
        else ->
            orderedWeekDays()
                .filter { alarm.ringsOn(it) }
                .joinToString(", ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()).trimEnd('.') }
    }
