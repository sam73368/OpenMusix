/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.backup.AutoBackup
import moe.rukamori.archivetune.shared.backup.AutoBackupFrequency
import moe.rukamori.archivetune.shared.backup.AutoBackupSettings
import moe.rukamori.archivetune.shared.backup.Backup
import moe.rukamori.archivetune.shared.backup.BackupException
import moe.rukamori.archivetune.shared.platform.BackupCallback
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.ui.Navigator
import kotlin.time.Clock

@Composable
fun BackupScreen(
    navigator: Navigator,
    platform: PlatformServices,
    contentPadding: PaddingValues,
) {
    val auto by AutoBackup.shared.settings.collectAsState()
    var pending by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<Pair<String, String>?>(null) }
    SettingsLayout("Sauvegarde et restauration", navigator::back, contentPadding) {
        item {
            Text(
                "La sauvegarde garde tes favoris, albums et playlists enregistrés, l'historique, les statistiques, les réglages, les thèmes, l'égaliseur, les playlists intelligentes, les radios favorites et les pochettes choisies (liens). Les connexions (YouTube Music, Plex, Last.fm) et les chansons téléchargées ne sont pas incluses.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        settingsGroup {
            row {
                ActionRow("Sauvegarder", "Crée un fichier à garder dans Fichiers, iCloud Drive ou à t'envoyer.") {
                    val now = Clock.System.now().toEpochMilliseconds()
                    platform.exportBackup(
                        Backup.fileName(now),
                        Backup.export(Backup.storage, now),
                        object : BackupCallback {
                            override fun onDone(
                                content: String?,
                                error: String?,
                            ) {
                                if (content != null) message = "Sauvegarde créée" to "Garde ce fichier en lieu sûr pour pouvoir tout récupérer."
                            }
                        },
                    )
                }
            }
            row {
                ActionRow("Restaurer", "Choisis un fichier de sauvegarde OpenMusix pour iPhone. Ce qui est sur l'iPhone sera remplacé.") {
                    platform.importBackup(
                        object : BackupCallback {
                            override fun onDone(
                                content: String?,
                                error: String?,
                            ) {
                                when {
                                    content != null -> pending = content
                                    error != null -> message = "Restauration impossible" to error
                                }
                            }
                        },
                    )
                }
            }
        }
        settingsGroup("Sauvegarde automatique") {
            row {
                ActionRow(
                    auto.folderName?.let { "Dossier : $it" } ?: "Choisir un dossier",
                    autoBackupStatus(auto),
                ) { AutoBackup.shared.chooseFolder() }
            }
        }
        if (auto.folderName != null) {
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AutoBackupFrequency.entries) { option ->
                        FilterChip(
                            selected = auto.frequency == option,
                            onClick = { AutoBackup.shared.update { it.copy(frequency = option) } },
                            label = { Text(option.label) },
                        )
                    }
                }
            }
            settingsGroup {
                row {
                    SwitchRow(
                        title = "Remplacer la sauvegarde précédente",
                        subtitle = "Garde un seul fichier au lieu d'un nouveau à chaque fois.",
                        checked = auto.overwrite,
                        onChange = { value -> AutoBackup.shared.update { it.copy(overwrite = value) } },
                    )
                }
                row { ActionRow("Sauvegarder maintenant", "Écrit tout de suite dans ce dossier.") { AutoBackup.shared.runNow() } }
                row { ActionRow("Arrêter la sauvegarde automatique", "Les fichiers déjà créés restent dans le dossier.") { AutoBackup.shared.stop() } }
            }
        }
    }
    val toRestore = pending
    if (toRestore != null) {
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Restaurer cette sauvegarde ?") },
            text = { Text("Tes favoris, réglages et statistiques actuels seront remplacés par ceux du fichier.") },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    message =
                        try {
                            Backup.restore(Backup.storage, toRestore)
                            "Sauvegarde restaurée" to "Ferme complètement OpenMusix (balaie l'app vers le haut) puis rouvre-la pour tout retrouver."
                        } catch (failure: BackupException) {
                            "Restauration impossible" to (failure.message ?: "Fichier illisible.")
                        }
                }) { Text("Restaurer") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Annuler") } },
        )
    }
    val shown = message
    if (shown != null) {
        AlertDialog(
            onDismissRequest = { message = null },
            title = { Text(shown.first) },
            text = { Text(shown.second) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } },
        )
    }
}

private fun autoBackupStatus(settings: AutoBackupSettings): String {
    settings.lastError?.let { return "Dernière sauvegarde ratée : $it" }
    if (settings.folderName == null) return "Un dossier d'iCloud Drive ou d'une autre app de Fichiers. OpenMusix y sauvegarde tout seul quand l'app est ouverte."
    val last = settings.lastSuccessMs ?: return "Pas encore de sauvegarde."
    val days = (Clock.System.now().toEpochMilliseconds() - last) / 86_400_000L
    return when {
        days <= 0L -> "Dernière sauvegarde il y a moins d'un jour."
        days == 1L -> "Dernière sauvegarde il y a 1 jour."
        else -> "Dernière sauvegarde il y a $days jours."
    }
}
