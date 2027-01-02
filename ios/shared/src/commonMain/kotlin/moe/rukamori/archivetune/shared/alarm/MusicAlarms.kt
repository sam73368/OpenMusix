/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.alarm

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.library.SavedSong
import kotlin.random.Random

@Serializable
data class MusicAlarm(
    val id: String,
    val hour: Int = 7,
    val minute: Int = 0,
    val weekdays: List<Int> = emptyList(),
    val song: SavedSong? = null,
    val label: String = "",
    val enabled: Boolean = true,
    val continueWithRadio: Boolean = true,
) {
    val timeLabel: String get() = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

    val daysLabel: String
        get() =
            when {
                weekdays.isEmpty() -> "Une seule fois"
                weekdays.toSet() == (1..7).toSet() -> "Tous les jours"
                weekdays.toSet() == (1..5).toSet() -> "En semaine"
                weekdays.toSet() == setOf(6, 7) -> "Le week-end"
                else -> weekdays.sorted().joinToString(" ") { MusicAlarms.dayShort[it - 1] }
            }

    val title: String get() = label.ifBlank { song?.title?.let { "Réveil : $it" } ?: "Réveil OpenMusix" }
}

object MusicAlarms {
    val dayShort = listOf("lun", "mar", "mer", "jeu", "ven", "sam", "dim")
    val dayLetters = listOf("L", "M", "M", "J", "V", "S", "D")

    /** Minutes before [alarm] rings; [localNowSec] is the epoch second already shifted to the phone's time zone. */
    fun minutesUntil(
        alarm: MusicAlarm,
        localNowSec: Long,
    ): Int {
        val minuteOfDay = (localNowSec.mod(86_400L) / 60L).toInt()
        val today = (localNowSec.floorDiv(86_400L) + 3).mod(7) + 1
        val wait = alarm.hour * 60 + alarm.minute - minuteOfDay
        return (0..7)
            .filter { ahead -> (ahead > 0 || wait > 0) && (alarm.weekdays.isEmpty() || (today - 1 + ahead) % 7 + 1 in alarm.weekdays) }
            .minOf { ahead -> ahead * 1_440 + wait }
    }

    fun untilText(minutes: Int): String {
        val days = minutes / 1_440
        val hours = minutes % 1_440 / 60
        return listOfNotNull("$days j".takeIf { days > 0 }, "$hours h".takeIf { hours > 0 }, "${minutes % 60} min".takeIf { days == 0 }).joinToString(" ")
    }

    fun newId(random: Random = Random.Default): String {
        val bytes = ByteArray(16) { random.nextInt(256).toByte() }
        bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x40).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()
        val hex = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }.uppercase()
        return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
    }
}

class AlarmStore(
    private val storage: KeyValueStorage,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(MusicAlarm.serializer())

    private val _alarms =
        MutableStateFlow(storage.get(KEY)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() } ?: emptyList())
    val alarms: StateFlow<List<MusicAlarm>> = _alarms.asStateFlow()

    fun alarm(id: String): MusicAlarm? = _alarms.value.firstOrNull { it.id == id }

    fun save(alarm: MusicAlarm) {
        val list = _alarms.value
        persist(if (list.any { it.id == alarm.id }) list.map { if (it.id == alarm.id) alarm else it } else list + alarm)
    }

    fun delete(id: String) = persist(_alarms.value.filterNot { it.id == id })

    fun markFired(id: String) {
        val alarm = alarm(id) ?: return
        if (alarm.weekdays.isEmpty()) save(alarm.copy(enabled = false))
    }

    private fun persist(next: List<MusicAlarm>) {
        val sorted = next.sortedWith(compareBy({ it.hour }, { it.minute }, { it.id }))
        _alarms.value = sorted
        storage.set(KEY, json.encodeToString(serializer, sorted))
    }

    companion object {
        const val KEY = "openmusix.alarms.v1"

        var shared: AlarmStore = AlarmStore(InMemoryStorage())
    }
}
