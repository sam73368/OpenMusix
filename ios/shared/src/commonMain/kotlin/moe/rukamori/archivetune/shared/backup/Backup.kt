/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.shared.covers.CoverStore
import moe.rukamori.archivetune.shared.equalizer.EqualizerStore
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.library.LibraryStore
import moe.rukamori.archivetune.shared.listentogether.ListenTogether
import moe.rukamori.archivetune.shared.podcast.PodcastLibrary
import moe.rukamori.archivetune.shared.shazam.MusicRecognitionStore
import moe.rukamori.archivetune.shared.podcast.PodcastStore
import moe.rukamori.archivetune.shared.radio.RadioFavoritesStore
import moe.rukamori.archivetune.shared.settings.SettingsStore
import moe.rukamori.archivetune.shared.smart.SmartPlaylistStore
import moe.rukamori.archivetune.shared.stats.StatsStore

@Serializable
data class BackupFile(
    val app: String = APP,
    val format: Int = FORMAT,
    val createdAt: Long = 0L,
    val entries: Map<String, String> = emptyMap(),
) {
    companion object {
        const val APP = "OpenMusix-iOS"
        const val FORMAT = 1
    }
}

class BackupException(
    message: String,
) : Exception(message)

object Backup {
    val keys: List<String> =
        listOf(
            LibraryStore.KEY,
            SettingsStore.KEY,
            RadioFavoritesStore.KEY,
            RadioFavoritesStore.RECENTS_KEY,
            StatsStore.KEY,
            SmartPlaylistStore.KEY,
            EqualizerStore.KEY,
            EqualizerStore.PROFILES_KEY,
            CoverStore.KEY,
            PodcastStore.PROGRESS_KEY,
            PodcastStore.SPEEDS_KEY,
            PodcastLibrary.FOLLOWS_KEY,
            PodcastLibrary.RECENTS_KEY,
            PodcastLibrary.AREA_KEY,
            PodcastLibrary.PLACE_KEY,
            PodcastLibrary.LATER_KEY,
            PodcastLibrary.HIDDEN_KEY,
            ListenTogether.KEY,
            MusicRecognitionStore.KEY,
        )

    var storage: KeyValueStorage = InMemoryStorage()

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = false
        }

    fun fileName(nowMs: Long): String = "OpenMusix-iPhone-sauvegarde-$nowMs.json"

    fun export(
        source: KeyValueStorage,
        nowMs: Long,
    ): String {
        val entries = keys.mapNotNull { key -> source.get(key)?.let { key to it } }.toMap()
        return json.encodeToString(BackupFile.serializer(), BackupFile(createdAt = nowMs, entries = entries))
    }

    fun restore(
        target: KeyValueStorage,
        content: String,
    ): Int {
        val file =
            try {
                json.decodeFromString(BackupFile.serializer(), content)
            } catch (error: Throwable) {
                throw BackupException("Ce fichier n'est pas une sauvegarde OpenMusix pour iPhone.")
            }
        if (file.app != BackupFile.APP) throw BackupException("Ce fichier n'est pas une sauvegarde OpenMusix pour iPhone.")
        if (file.format > BackupFile.FORMAT) throw BackupException("Cette sauvegarde vient d'une version plus récente d'OpenMusix. Mets l'app à jour d'abord.")
        val restored = file.entries.filterKeys { it in keys }
        restored.forEach { (key, value) -> target.set(key, value) }
        return restored.size
    }
}
