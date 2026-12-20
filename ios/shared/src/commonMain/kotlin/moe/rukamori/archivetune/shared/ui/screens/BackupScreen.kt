/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.backup.Backup
import moe.rukamori.archivetune.shared.backup.BackupException
import moe.rukamori.archivetune.shared.platform.BackupCallback
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import kotlin.time.Clock

@Composable
fun BackupScreen(
    navigator: Navigator,
    platform: PlatformServices,
    contentPadding: PaddingValues,
) {
    var pending by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<Pair<String, String>?>(null) }
    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = "Sauvegarde et restauration", onBack = navigator::back) }
        item {
            Text(
                "La sauvegarde garde tes favoris, albums et playlists enregistrés, l'historique, les statistiques, les réglages, les thèmes, l'égaliseur, les playlists intelligentes, les radios favorites et les pochettes choisies (liens). Les connexions (YouTube Music, Plex, Last.fm) et les chansons téléchargées ne sont pas incluses.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        item {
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
        item {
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
