/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.alarm

import androidx.compose.runtime.Immutable
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

enum class AlarmSourceType {
    SONG,
    PLAYLIST,
    ONLINE_PLAYLIST,
    ALBUM,
    ARTIST,
    RADIO,
    LIKED,
    DOWNLOADED,
    LIBRARY_MIX,
    QUICK_PICKS,
    RESUME,
    SEARCH,
}

enum class AlarmArtistMode { TOP_SONGS, SHUFFLE, RADIO }

enum class AlarmSongEnd { CONTINUE_RADIO, REPEAT, STOP }

enum class AlarmDismissMode { STOP_MUSIC, KEEP_PLAYING }

enum class AlarmTimeoutAction { SNOOZE, STOP }

enum class AlarmChallenge { NONE, HOLD, MATH }

@Immutable
data class AlarmSource(
    val type: AlarmSourceType,
    val id: String = "",
    val title: String = "",
    val subtitle: String? = null,
    val thumbnailUrl: String? = null,
) {
    fun toJson(): JSONObject =
        JSONObject()
            .put("type", type.name)
            .put("id", id)
            .put("title", title)
            .put("subtitle", subtitle.orEmpty())
            .put("thumb", thumbnailUrl.orEmpty())

    companion object {
        val Default = AlarmSource(AlarmSourceType.LIKED)

        fun fromJson(json: JSONObject?): AlarmSource {
            if (json == null) return Default
            val type = enumOr(json.optString("type"), AlarmSourceType.LIKED)
            return AlarmSource(
                type = type,
                id = json.optString("id"),
                title = json.optString("title"),
                subtitle = json.optString("subtitle").takeIf { it.isNotBlank() },
                thumbnailUrl = json.optString("thumb").takeIf { it.isNotBlank() },
            )
        }
    }
}

@Immutable
data class MusicAlarm(
    val id: Int,
    val enabled: Boolean = true,
    val hour: Int = 7,
    val minute: Int = 0,
    val days: Int = 0,
    val label: String = "",
    val source: AlarmSource = AlarmSource.Default,
    val shuffle: Boolean = false,
    val randomStart: Boolean = false,
    val artistMode: AlarmArtistMode = AlarmArtistMode.TOP_SONGS,
    val songEnd: AlarmSongEnd = AlarmSongEnd.CONTINUE_RADIO,
    val startOffsetSec: Int = 0,
    val offlineFallback: Boolean = true,
    val backupTone: Boolean = true,
    val volumePercent: Int = 60,
    val fadeInSec: Int = 30,
    val restoreVolume: Boolean = true,
    val vibrate: Boolean = false,
    val announceTime: Boolean = false,
    val snoozeMin: Int = 9,
    val maxSnoozes: Int = 3,
    val autoStopMin: Int = 20,
    val timeoutAction: AlarmTimeoutAction = AlarmTimeoutAction.STOP,
    val dismissMode: AlarmDismissMode = AlarmDismissMode.KEEP_PLAYING,
    val challenge: AlarmChallenge = AlarmChallenge.NONE,
    val sunrise: Boolean = true,
    val deleteAfterRing: Boolean = false,
    val skippedTrigger: Long = 0L,
    val snoozedUntil: Long = 0L,
    val snoozeCount: Int = 0,
) {
    val repeats: Boolean get() = days != 0

    fun ringsOn(day: DayOfWeek): Boolean = days and (1 shl (day.value - 1)) != 0

    fun withDay(day: DayOfWeek, on: Boolean): MusicAlarm =
        copy(days = if (on) days or (1 shl (day.value - 1)) else days and (1 shl (day.value - 1)).inv())

    fun nextOccurrence(now: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime? {
        val time = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        val today: LocalDate = now.toLocalDate()
        for (offset in 0..14L) {
            val date = today.plusDays(offset)
            if (repeats && !ringsOn(date.dayOfWeek)) continue
            val candidate = ZonedDateTime.of(date, time, now.zone)
            if (!candidate.isAfter(now)) continue
            if (skippedTrigger != 0L && candidate.toInstant().toEpochMilli() == skippedTrigger) continue
            return candidate
        }
        return null
    }

    fun nextTriggerMillis(nowMillis: Long = System.currentTimeMillis()): Long? {
        if (!enabled) return null
        if (snoozedUntil > nowMillis) return snoozedUntil
        val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), ZoneId.systemDefault())
        return nextOccurrence(now)?.toInstant()?.toEpochMilli()
    }

    fun upcomingRegularTrigger(nowMillis: Long = System.currentTimeMillis()): Long? =
        copy(skippedTrigger = 0L)
            .nextOccurrence(ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), ZoneId.systemDefault()))
            ?.toInstant()
            ?.toEpochMilli()

    fun toJson(): JSONObject =
        JSONObject()
            .put("id", id)
            .put("enabled", enabled)
            .put("hour", hour)
            .put("minute", minute)
            .put("days", days)
            .put("label", label)
            .put("source", source.toJson())
            .put("shuffle", shuffle)
            .put("randomStart", randomStart)
            .put("artistMode", artistMode.name)
            .put("songEnd", songEnd.name)
            .put("startOffsetSec", startOffsetSec)
            .put("offlineFallback", offlineFallback)
            .put("backupTone", backupTone)
            .put("volumePercent", volumePercent)
            .put("fadeInSec", fadeInSec)
            .put("restoreVolume", restoreVolume)
            .put("vibrate", vibrate)
            .put("announceTime", announceTime)
            .put("snoozeMin", snoozeMin)
            .put("maxSnoozes", maxSnoozes)
            .put("autoStopMin", autoStopMin)
            .put("timeoutAction", timeoutAction.name)
            .put("dismissMode", dismissMode.name)
            .put("challenge", challenge.name)
            .put("sunrise", sunrise)
            .put("deleteAfterRing", deleteAfterRing)
            .put("skippedTrigger", skippedTrigger)
            .put("snoozedUntil", snoozedUntil)
            .put("snoozeCount", snoozeCount)

    companion object {
        fun fromJson(json: JSONObject): MusicAlarm? {
            if (!json.has("id")) return null
            val d = MusicAlarm(id = json.optInt("id"))
            return MusicAlarm(
                id = json.optInt("id"),
                enabled = json.optBoolean("enabled", d.enabled),
                hour = json.optInt("hour", d.hour).coerceIn(0, 23),
                minute = json.optInt("minute", d.minute).coerceIn(0, 59),
                days = json.optInt("days", d.days) and 0x7F,
                label = json.optString("label"),
                source = AlarmSource.fromJson(json.optJSONObject("source")),
                shuffle = json.optBoolean("shuffle", d.shuffle),
                randomStart = json.optBoolean("randomStart", d.randomStart),
                artistMode = enumOr(json.optString("artistMode"), d.artistMode),
                songEnd = enumOr(json.optString("songEnd"), d.songEnd),
                startOffsetSec = json.optInt("startOffsetSec", d.startOffsetSec).coerceAtLeast(0),
                offlineFallback = json.optBoolean("offlineFallback", d.offlineFallback),
                backupTone = json.optBoolean("backupTone", d.backupTone),
                volumePercent = json.optInt("volumePercent", d.volumePercent).coerceIn(0, 100),
                fadeInSec = json.optInt("fadeInSec", d.fadeInSec).coerceAtLeast(0),
                restoreVolume = json.optBoolean("restoreVolume", d.restoreVolume),
                vibrate = json.optBoolean("vibrate", d.vibrate),
                announceTime = json.optBoolean("announceTime", d.announceTime),
                snoozeMin = json.optInt("snoozeMin", d.snoozeMin).coerceAtLeast(0),
                maxSnoozes = json.optInt("maxSnoozes", d.maxSnoozes).coerceAtLeast(0),
                autoStopMin = json.optInt("autoStopMin", d.autoStopMin).coerceAtLeast(0),
                timeoutAction = enumOr(json.optString("timeoutAction"), d.timeoutAction),
                dismissMode = enumOr(json.optString("dismissMode"), d.dismissMode),
                challenge = enumOr(json.optString("challenge"), d.challenge),
                sunrise = json.optBoolean("sunrise", d.sunrise),
                deleteAfterRing = json.optBoolean("deleteAfterRing", d.deleteAfterRing),
                skippedTrigger = json.optLong("skippedTrigger", 0L),
                snoozedUntil = json.optLong("snoozedUntil", 0L),
                snoozeCount = json.optInt("snoozeCount", 0),
            )
        }

        const val WEEKDAYS = 0b0011111
        const val WEEKEND = 0b1100000
        const val EVERY_DAY = 0b1111111
    }
}

internal inline fun <reified T : Enum<T>> enumOr(
    name: String?,
    fallback: T,
): T = enumValues<T>().firstOrNull { it.name == name } ?: fallback
