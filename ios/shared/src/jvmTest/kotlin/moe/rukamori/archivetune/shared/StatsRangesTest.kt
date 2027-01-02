/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.alarm.MusicAlarm
import moe.rukamori.archivetune.shared.alarm.MusicAlarms
import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.stats.ListenEvent
import moe.rukamori.archivetune.shared.stats.StatsData
import moe.rukamori.archivetune.shared.stats.StatsMode
import moe.rukamori.archivetune.shared.stats.StatsStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StatsRangesTest {
    // Saturday, January 2 2027, 15:30 UTC.
    private val now = 1_798_903_800L

    @Test
    fun cutsTheListeningsByDayAndHourOfThePhone() {
        val data = StatsData(mapOf("a" to SavedSong("a", "A", duration = 200)), listOf(ListenEvent("a", now, 100)))
        val here = StatsStore.summarizeBetween(data, Long.MIN_VALUE, Long.MAX_VALUE, 10, -5 * 3600)
        assertEquals(100L, here.byWeekday[6])
        assertEquals(100L, here.byHour[10])
        assertEquals(6, StatsStore.weekday(now, 0))
    }

    @Test
    fun listsWeeksMonthsAndYearsBackToTheFirstListening() {
        val data = StatsData(emptyMap(), listOf(ListenEvent("a", now - 40 * 86_400L, 100)))
        val months = StatsMode.MONTHS.ranges(data, now, 0)
        assertEquals(listOf("Janvier 2027", "Décembre 2026", "Novembre 2026"), months.map { it.label })
        assertEquals(31 * 86_400L, months[1].untilSec - months[1].fromSec + 1)
        assertEquals(listOf("2027", "2026"), StatsMode.YEARS.ranges(data, now, 0).map { it.label })
        val weeks = StatsMode.WEEKS.ranges(data, now, 0)
        assertEquals("Cette semaine", weeks.first().label)
        assertEquals(1, StatsStore.weekday(weeks.first().fromSec, 0))
        assertTrue(weeks.last().fromSec <= now - 40 * 86_400L)
    }

    @Test
    fun tellsWhenAnAlarmRings() {
        val seven = MusicAlarm("x", hour = 7)
        assertEquals("15 h 30 min", MusicAlarms.untilText(MusicAlarms.minutesUntil(seven, now)))
        assertEquals(15 * 60 + 30 + 1_440, MusicAlarms.minutesUntil(seven.copy(weekdays = listOf(1)), now))
        assertEquals(30, MusicAlarms.minutesUntil(seven.copy(hour = 16, weekdays = listOf(6)), now))
    }
}
