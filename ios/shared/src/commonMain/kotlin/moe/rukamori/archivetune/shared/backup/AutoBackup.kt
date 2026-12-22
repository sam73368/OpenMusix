/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.backup

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.platform.BackupCallback
import moe.rukamori.archivetune.shared.platform.NoPlatformServices
import moe.rukamori.archivetune.shared.platform.PlatformServices
import kotlin.time.Clock

enum class AutoBackupFrequency(
    val label: String,
    val days: Int,
) {
    DAILY("Chaque jour", 1),
    WEEKLY("Chaque semaine", 7),
    MONTHLY("Chaque mois", 30),
}

@Serializable
data class AutoBackupSettings(
    val folderName: String? = null,
    val frequency: AutoBackupFrequency = AutoBackupFrequency.WEEKLY,
    val overwrite: Boolean = true,
    val lastSuccessMs: Long? = null,
    val lastAttemptMs: Long? = null,
    val lastError: String? = null,
)

class AutoBackup(
    private val platform: PlatformServices,
    private val storage: KeyValueStorage,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var running = false

    private val _settings =
        MutableStateFlow(storage.get(KEY)?.let { runCatching { json.decodeFromString(AutoBackupSettings.serializer(), it) }.getOrNull() } ?: AutoBackupSettings())
    val settings: StateFlow<AutoBackupSettings> = _settings.asStateFlow()

    fun update(change: (AutoBackupSettings) -> AutoBackupSettings) {
        val updated = change(_settings.value)
        _settings.value = updated
        storage.set(KEY, json.encodeToString(AutoBackupSettings.serializer(), updated))
    }

    fun chooseFolder() =
        platform.pickBackupFolder(
            object : BackupCallback {
                override fun onDone(
                    content: String?,
                    error: String?,
                ) {
                    if (content != null) {
                        update { it.copy(folderName = content, lastSuccessMs = null, lastAttemptMs = null, lastError = null) }
                        runNow()
                    } else if (error != null) {
                        update { it.copy(lastError = error) }
                    }
                }
            },
        )

    fun stop() = update { it.copy(folderName = null, lastError = null) }

    fun runNow(nowMs: Long = Clock.System.now().toEpochMilliseconds()) {
        if (running || _settings.value.folderName == null) return
        running = true
        platform.writeToBackupFolder(
            if (_settings.value.overwrite) FIXED_NAME else Backup.fileName(nowMs),
            Backup.export(storage, nowMs),
            object : BackupCallback {
                override fun onDone(
                    content: String?,
                    error: String?,
                ) {
                    running = false
                    update { it.copy(lastAttemptMs = nowMs, lastSuccessMs = if (error == null) nowMs else it.lastSuccessMs, lastError = error) }
                }
            },
        )
    }

    fun start(scope: CoroutineScope) {
        scope.launch {
            delay(START_DELAY_MS)
            while (isActive) {
                val now = Clock.System.now().toEpochMilliseconds()
                if (isDue(_settings.value, now)) runNow(now)
                delay(CHECK_MS)
            }
        }
    }

    companion object {
        const val KEY = "openmusix.autobackup.v1"
        const val FIXED_NAME = "OpenMusix-iPhone-sauvegarde.json"
        private const val DAY_MS = 86_400_000L
        private const val RETRY_MS = 3_600_000L
        private const val START_DELAY_MS = 15_000L
        private const val CHECK_MS = 900_000L

        var shared = AutoBackup(NoPlatformServices, InMemoryStorage())

        fun isDue(
            settings: AutoBackupSettings,
            nowMs: Long,
        ): Boolean {
            if (settings.folderName == null) return false
            if (settings.lastError != null && settings.lastAttemptMs != null && nowMs - settings.lastAttemptMs < RETRY_MS) return false
            return settings.lastSuccessMs == null || nowMs - settings.lastSuccessMs >= settings.frequency.days * DAY_MS
        }
    }
}
