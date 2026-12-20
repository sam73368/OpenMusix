/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.equalizer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage

@Serializable
data class EqualizerSettings(
    val enabled: Boolean = false,
    val gainsDb: List<Float> = Equalizer.flat,
    val preampDb: Float = 0f,
    val bassBoost: Int = 0,
    val balance: Float = 0f,
    val autoHeadroom: Boolean = true,
    val presetId: String = Equalizer.FLAT,
)

@Serializable
data class EqualizerProfile(
    val id: String,
    val name: String,
    val gainsDb: List<Float>,
    val preampDb: Float = 0f,
    val bassBoost: Int = 0,
)

data class EqualizerPreset(
    val id: String,
    val name: String,
    val gainsDb: List<Float>,
)

data class EngineEqualizer(
    val enabled: Boolean,
    val gainsDb: FloatArray,
    val preampDb: Float,
    val bassBoostDb: Float,
    val balance: Float,
)

object Equalizer {
    const val FLAT = "flat"
    const val MANUAL = "manual"
    const val MIN_DB = -12f
    const val MAX_DB = 12f

    val frequencies: List<Int> = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    val flat: List<Float> = List(10) { 0f }

    val presets: List<EqualizerPreset> =
        listOf(
            EqualizerPreset(FLAT, "Plat", flat),
            EqualizerPreset("bass", "Basses+", listOf(6f, 5f, 4f, 2.5f, 1f, 0f, 0f, 0f, 0f, 0f)),
            EqualizerPreset("pop", "Pop", listOf(-1f, 0f, 1.5f, 3f, 4f, 3f, 1.5f, 0f, -0.5f, -1f)),
            EqualizerPreset("rock", "Rock", listOf(4.5f, 3.5f, 2f, 0f, -1f, -0.5f, 1.5f, 3f, 4f, 4.5f)),
            EqualizerPreset("hiphop", "Hip-hop", listOf(5f, 4.5f, 2f, 3f, -1f, -1f, 1f, -0.5f, 1.5f, 2.5f)),
            EqualizerPreset("dance", "Dance", listOf(4f, 6f, 4.5f, 0f, 0f, -2f, -2.5f, -2.5f, 0f, 0f)),
            EqualizerPreset("jazz", "Jazz", listOf(3f, 2f, 1f, 2f, -1.5f, -1.5f, 0f, 1f, 2f, 3f)),
            EqualizerPreset("classical", "Classique", listOf(4f, 3f, 2.5f, 1.5f, -1f, -1f, 0f, 2f, 3f, 3.5f)),
            EqualizerPreset("metal", "Métal", listOf(4f, 3f, 3f, 1.5f, 0f, -1f, 1f, 3f, 4f, 4.5f)),
            EqualizerPreset("folk", "Folk", listOf(2.5f, 1.5f, 0.5f, 1f, 2f, 2f, 1f, 1.5f, 2f, 1f)),
            EqualizerPreset("vocal", "Voix", listOf(-2f, -2f, -1f, 1f, 3f, 4f, 3.5f, 2f, 0.5f, -1f)),
            EqualizerPreset("treble", "Aigus+", listOf(0f, 0f, 0f, 0f, 0f, 1f, 2.5f, 4f, 5f, 6f)),
            EqualizerPreset("loudness", "Loudness", listOf(5f, 4f, 1.5f, 0f, -1f, 0f, 0f, 1f, 4f, 5f)),
            EqualizerPreset("night", "Écoute de nuit", listOf(-3f, -2f, -1f, 0f, 1f, 2f, 2f, 1f, -1f, -2f)),
        )

    fun frequencyLabel(hz: Int): String = if (hz >= 1000) "${hz / 1000}k" else "$hz"

    fun normalizedGains(gains: List<Float>): List<Float> = List(10) { index -> (gains.getOrNull(index) ?: 0f).coerceIn(MIN_DB, MAX_DB) }

    fun bassBoostDb(strength: Int): Float = strength.coerceIn(0, 100) * 0.12f

    fun toEngine(settings: EqualizerSettings): EngineEqualizer {
        val gains = normalizedGains(settings.gainsDb)
        val bass = bassBoostDb(settings.bassBoost)
        val peak = maxOf(0f, gains.maxOrNull() ?: 0f) + bass * 0.6f
        val headroom = if (settings.autoHeadroom) peak else 0f
        val active =
            settings.enabled &&
                (gains.any { it != 0f } || bass > 0f || settings.preampDb != 0f || settings.balance != 0f)
        return EngineEqualizer(
            enabled = active,
            gainsDb = gains.toFloatArray(),
            preampDb = (settings.preampDb - headroom).coerceIn(-24f, 12f),
            bassBoostDb = bass,
            balance = settings.balance.coerceIn(-1f, 1f),
        )
    }
}

class EqualizerStore(
    private val storage: KeyValueStorage,
) {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    private val profileSerializer = ListSerializer(EqualizerProfile.serializer())

    private val _settings =
        MutableStateFlow(storage.get(KEY)?.let { runCatching { json.decodeFromString(EqualizerSettings.serializer(), it) }.getOrNull() } ?: EqualizerSettings())
    val settings: StateFlow<EqualizerSettings> = _settings.asStateFlow()

    private val _profiles =
        MutableStateFlow(storage.get(PROFILES_KEY)?.let { runCatching { json.decodeFromString(profileSerializer, it) }.getOrNull() } ?: emptyList())
    val profiles: StateFlow<List<EqualizerProfile>> = _profiles.asStateFlow()

    fun update(change: (EqualizerSettings) -> EqualizerSettings) {
        val next = change(_settings.value)
        if (next == _settings.value) return
        _settings.value = next
        storage.set(KEY, json.encodeToString(EqualizerSettings.serializer(), next))
    }

    fun setBand(
        index: Int,
        db: Float,
    ) = update { current ->
        val gains = Equalizer.normalizedGains(current.gainsDb).toMutableList()
        gains[index] = db.coerceIn(Equalizer.MIN_DB, Equalizer.MAX_DB)
        current.copy(gainsDb = gains, presetId = Equalizer.MANUAL, enabled = true)
    }

    fun applyPreset(id: String) {
        val preset = Equalizer.presets.firstOrNull { it.id == id }
        if (preset != null) {
            update { it.copy(gainsDb = preset.gainsDb, presetId = id, enabled = true) }
            return
        }
        val profile = _profiles.value.firstOrNull { it.id == id } ?: return
        update { it.copy(gainsDb = profile.gainsDb, preampDb = profile.preampDb, bassBoost = profile.bassBoost, presetId = id, enabled = true) }
    }

    fun saveProfile(
        id: String,
        name: String,
    ) {
        val current = _settings.value
        val profile = EqualizerProfile(id, name.trim().ifEmpty { "Mon réglage" }, Equalizer.normalizedGains(current.gainsDb), current.preampDb, current.bassBoost)
        persistProfiles(_profiles.value.filterNot { it.id == id } + profile)
        update { it.copy(presetId = id) }
    }

    fun deleteProfile(id: String) {
        persistProfiles(_profiles.value.filterNot { it.id == id })
        if (_settings.value.presetId == id) update { it.copy(presetId = Equalizer.MANUAL) }
    }

    fun replaceAll(
        settings: EqualizerSettings,
        profiles: List<EqualizerProfile>,
    ) {
        persistProfiles(profiles)
        _settings.value = settings
        storage.set(KEY, json.encodeToString(EqualizerSettings.serializer(), settings))
    }

    private fun persistProfiles(next: List<EqualizerProfile>) {
        _profiles.value = next
        storage.set(PROFILES_KEY, json.encodeToString(profileSerializer, next))
    }

    companion object {
        const val KEY = "openmusix.equalizer.v1"
        const val PROFILES_KEY = "openmusix.equalizer.profiles.v1"

        var shared: EqualizerStore = EqualizerStore(InMemoryStorage())
    }
}
