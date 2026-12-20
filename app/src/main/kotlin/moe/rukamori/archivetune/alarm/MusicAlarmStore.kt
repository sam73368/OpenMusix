/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.alarm

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

object MusicAlarmStore {
    private const val PREFS = "openmusix_music_alarms"
    private const val KEY_ALARMS = "alarms"
    private const val KEY_DEFAULT_SOURCE = "default_source"
    private const val KEY_SAVED_VOLUME = "saved_media_volume"
    private const val KEY_SAVED_PLAYER_VOLUME = "saved_player_volume"

    private val lock = Any()
    private val state = MutableStateFlow<List<MusicAlarm>>(emptyList())
    private val defaultSourceState = MutableStateFlow(AlarmSource.Default)
    @Volatile private var loaded = false

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun alarms(context: Context): StateFlow<List<MusicAlarm>> {
        ensureLoaded(context)
        return state.asStateFlow()
    }

    fun defaultSource(context: Context): StateFlow<AlarmSource> {
        ensureLoaded(context)
        return defaultSourceState.asStateFlow()
    }

    fun current(context: Context): List<MusicAlarm> {
        ensureLoaded(context)
        return state.value
    }

    fun get(
        context: Context,
        id: Int,
    ): MusicAlarm? = current(context).firstOrNull { it.id == id }

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val prefs = prefs(context)
            state.value = decode(prefs.getString(KEY_ALARMS, null))
            defaultSourceState.value =
                runCatching {
                    AlarmSource.fromJson(org.json.JSONObject(prefs.getString(KEY_DEFAULT_SOURCE, null) ?: "{}"))
                }.getOrDefault(AlarmSource.Default)
            loaded = true
        }
    }

    private fun decode(json: String?): List<MusicAlarm> =
        runCatching {
            if (json.isNullOrBlank()) return emptyList()
            val array = JSONArray(json)
            (0 until array.length())
                .mapNotNull { index -> array.optJSONObject(index)?.let(MusicAlarm::fromJson) }
                .distinctBy { it.id }
                .sortedWith(compareBy({ it.hour }, { it.minute }, { it.id }))
        }.getOrDefault(emptyList())

    private fun persist(
        context: Context,
        alarms: List<MusicAlarm>,
    ) {
        val sorted = alarms.sortedWith(compareBy({ it.hour }, { it.minute }, { it.id }))
        state.value = sorted
        val array = JSONArray()
        sorted.forEach { array.put(it.toJson()) }
        prefs(context).edit { putString(KEY_ALARMS, array.toString()) }
    }

    fun newId(context: Context): Int = (current(context).maxOfOrNull { it.id } ?: 0) + 1

    fun upsert(
        context: Context,
        alarm: MusicAlarm,
    ) {
        synchronized(lock) {
            ensureLoaded(context)
            persist(context, state.value.filterNot { it.id == alarm.id } + alarm)
        }
    }

    fun update(
        context: Context,
        id: Int,
        transform: (MusicAlarm) -> MusicAlarm,
    ): MusicAlarm? =
        synchronized(lock) {
            ensureLoaded(context)
            val existing = state.value.firstOrNull { it.id == id } ?: return null
            val updated = transform(existing)
            persist(context, state.value.map { if (it.id == id) updated else it })
            updated
        }

    fun delete(
        context: Context,
        id: Int,
    ) {
        synchronized(lock) {
            ensureLoaded(context)
            persist(context, state.value.filterNot { it.id == id })
        }
    }

    fun setDefaultSource(
        context: Context,
        source: AlarmSource,
    ) {
        ensureLoaded(context)
        defaultSourceState.value = source
        prefs(context).edit { putString(KEY_DEFAULT_SOURCE, source.toJson().toString()) }
    }

    fun saveVolumes(
        context: Context,
        mediaVolume: Int,
        playerVolume: Float,
    ) {
        prefs(context).edit {
            putInt(KEY_SAVED_VOLUME, mediaVolume)
            putFloat(KEY_SAVED_PLAYER_VOLUME, playerVolume)
        }
    }

    fun savedMediaVolume(context: Context): Int? =
        prefs(context).getInt(KEY_SAVED_VOLUME, -1).takeIf { it >= 0 }

    fun savedPlayerVolume(context: Context): Float? =
        prefs(context).getFloat(KEY_SAVED_PLAYER_VOLUME, -1f).takeIf { it >= 0f }

    fun clearSavedVolumes(context: Context) {
        prefs(context).edit {
            remove(KEY_SAVED_VOLUME)
            remove(KEY_SAVED_PLAYER_VOLUME)
        }
    }
}
