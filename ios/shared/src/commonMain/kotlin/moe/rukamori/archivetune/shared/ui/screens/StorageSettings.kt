/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.platform.DeviceStorage
import moe.rukamori.archivetune.shared.platform.fileSize
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.ui.AppIcons

private val imageCacheSizes = listOf(128 to "128 Mo", 256 to "256 Mo", 512 to "512 Mo", 1024 to "1 Go", 2048 to "2 Go")

private data class StorageUse(
    val free: Long?,
    val downloads: Long,
    val images: Long,
)

private enum class CacheToClear(
    val title: String,
    val text: String,
) {
    IMAGES("Vider le cache d'images", "Es-tu sûr de vouloir effacer toutes les images mises en cache ?"),
    LYRICS("Vider le cache des paroles", "Es-tu sûr de vouloir vider tout le cache des paroles ?"),
}

@Composable
internal fun StorageSettings(onDeleteDownloads: () -> Unit) {
    val store = LocalSettings.current
    val settings by store.settings.collectAsState()
    val songs by LocalDownloads.current.songs.collectAsState()
    val context = LocalPlatformContext.current
    val images = remember(context) { SingletonImageLoader.get(context) }
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var clearing by remember { mutableStateOf<CacheToClear?>(null) }
    val use by produceState(StorageUse(null, 0L, 0L), refresh, songs.size) {
        value =
            withContext(Dispatchers.Default) {
                StorageUse(DeviceStorage.freeBytes(), DeviceStorage.downloadsBytes(), images.diskCache?.size ?: 0L)
            }
    }
    val limit = settings.imageCacheMb * 1_048_576L

    Column {
        SettingsGroup(
            "Dossier de stockage",
            listOf(
                { InfoRow("Mémoire interne", use.free?.let { "${fileSize(it)} libres" } ?: "Sur l'iPhone", AppIcons.Folder) },
            ),
        )
        SettingsGroup(
            "Titres téléchargés",
            listOf(
                { InfoRow("Téléchargements", if (songs.isEmpty()) "Aucune chanson téléchargée." else "${songs.size} chansons · ${fileSize(use.downloads)}", AppIcons.Download) },
                { ActionRow("Supprimer tous les téléchargements", "", enabled = songs.isNotEmpty(), onClick = onDeleteDownloads) },
            ),
        )
        SettingsGroup(
            "Cache d'images",
            listOf(
                {
                    ChoiceRow(
                        "Taille maximale du cache d'images",
                        "${fileSize(use.images)} / ${fileSize(limit)}. Un changement s'applique à la prochaine ouverture de l'app.",
                        imageCacheSizes,
                        settings.imageCacheMb,
                        AppIcons.Image,
                    ) { value -> store.update { it.copy(imageCacheMb = value) } }
                },
                {
                    val part = (use.images.toFloat() / limit).coerceIn(0f, 1f)
                    ContentRow("${(part * 100).toInt()} % utilisés", "") {
                        LinearProgressIndicator(progress = { part }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    }
                },
                { ActionRow("Vider le cache d'images", "") { clearing = CacheToClear.IMAGES } },
            ),
        )
        SettingsGroup("Paroles", listOf({ ActionRow("Vider le cache des paroles", "") { clearing = CacheToClear.LYRICS } }))
    }

    clearing?.let { cache ->
        AlertDialog(
            onDismissRequest = { clearing = null },
            title = { Text("${cache.title} ?") },
            text = { Text(cache.text) },
            confirmButton = {
                TextButton(onClick = {
                    clearing = null
                    scope.launch {
                        withContext(Dispatchers.Default) {
                            when (cache) {
                                CacheToClear.IMAGES -> {
                                    images.memoryCache?.clear()
                                    images.diskCache?.clear()
                                }
                                CacheToClear.LYRICS -> DeviceStorage.clearLyrics()
                            }
                        }
                        refresh++
                    }
                }) { Text("Vider") }
            },
            dismissButton = { TextButton(onClick = { clearing = null }) { Text("Annuler") } },
        )
    }
}
