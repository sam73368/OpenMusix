/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.alarm.AlarmStore
import moe.rukamori.archivetune.shared.alarm.MusicAlarm
import moe.rukamori.archivetune.shared.alarm.MusicAlarms
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.SavedSong
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MusicAlarmTest {
    @Test
    fun idsAreUuids() {
        val id = MusicAlarms.newId(Random(1))
        assertTrue(Regex("^[0-9A-F]{8}-[0-9A-F]{4}-4[0-9A-F]{3}-[89AB][0-9A-F]{3}-[0-9A-F]{12}$").matches(id), id)
    }

    @Test
    fun labelsAndFiring() {
        val song = SavedSong(id = "v", title = "Les autres c'est nous")
        assertEquals("07:05", MusicAlarm("a", hour = 7, minute = 5).timeLabel)
        assertEquals("En semaine", MusicAlarm("a", weekdays = listOf(1, 2, 3, 4, 5)).daysLabel)
        assertEquals("lun jeu", MusicAlarm("a", weekdays = listOf(4, 1)).daysLabel)
        assertEquals("Réveil : Les autres c'est nous", MusicAlarm("a", song = song).title)
        val storage = InMemoryStorage()
        val store = AlarmStore(storage)
        store.save(MusicAlarm("b", hour = 9))
        store.save(MusicAlarm("a", hour = 6, weekdays = listOf(1)))
        assertEquals(listOf("a", "b"), AlarmStore(storage).alarms.value.map { it.id })
        store.markFired("b")
        store.markFired("a")
        assertFalse(store.alarm("b")!!.enabled)
        assertTrue(store.alarm("a")!!.enabled)
    }
}
