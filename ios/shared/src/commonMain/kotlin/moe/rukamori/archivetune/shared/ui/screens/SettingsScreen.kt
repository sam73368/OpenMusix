/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import moe.rukamori.archivetune.shared.equalizer.EqualizerStore
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.theme.ThemeCatalog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.scrobble.LocalScrobble
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.SigningInfoCard
import moe.rukamori.archivetune.shared.ui.SigningStatus

@Composable
fun SettingsScreen(
    navigator: Navigator,
    contentPadding: PaddingValues,
    signingStatus: SigningStatus,
    platform: PlatformServices,
) {
    val settingsStore = LocalSettings.current
    val settings by settingsStore.settings.collectAsState()
    val downloads = LocalDownloads.current
    val downloadedSongs by downloads.songs.collectAsState()
    val library = LocalLibrary.current
    val scrobble by LocalScrobble.current.settings.collectAsState()
    val uriHandler = LocalUriHandler.current
    var confirmDeleteDownloads by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }

    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = "Réglages", onBack = navigator::back) }

        item { SettingsSection("Apparence") }
        item { ActionRow("Thème", "${ThemeCatalog.label(settings.themeId)} · ${ThemeCatalog.darkMode(settings.darkMode).label}") { navigator.push(Screen.Themes) } }

        item { SettingsSection("Lecture") }
        item { ActionRow("Lecture et navigation", "Fondu, file d'attente, balayages, onglet de départ et taille de l'interface.") { navigator.push(Screen.PlaybackSettings) } }
        item { ActionRow("Égaliseur", if (EqualizerStore.shared.settings.value.enabled) "Activé" else "Désactivé") { navigator.push(Screen.Equalizer) } }
        item {
            SwitchRow(
                title = "Lecteur immersif",
                subtitle = "La pochette remplit l'écran du lecteur, avec les commandes en blanc par-dessus.",
                checked = settings.immersivePlayer,
                onChange = { value -> settingsStore.update { it.copy(immersivePlayer = value) } },
            )
        }
        item {
            SwitchRow(
                title = "Pochettes animées (Canvas)",
                subtitle = "Remplace la pochette du lecteur immersif par la vidéo de l'album, quand Apple Music en a une. Utilise plus de données.",
                checked = settings.canvas,
                onChange = { value -> settingsStore.update { it.copy(canvas = value) } },
            )
        }
        item {
            SwitchRow(
                title = "Continuer avec la radio",
                subtitle = "Quand la file se termine, enchaîner avec des chansons semblables.",
                checked = settings.radioWhenQueueEnds,
                onChange = { value -> settingsStore.update { it.copy(radioWhenQueueEnds = value) } },
            )
        }
        item {
            SwitchRow(
                title = "Bouton des paroles",
                subtitle = "Afficher le bouton des paroles dans le lecteur.",
                checked = settings.showLyricsButton,
                onChange = { value -> settingsStore.update { it.copy(showLyricsButton = value) } },
            )
        }
        item { ActionRow("Paroles", "Romanisation, traduction et service d'IA.") { navigator.push(Screen.LyricsSettings) } }

        item { ActionRow("SponsorBlock", if (settings.sponsorBlock) "Saute les passages sans musique" else "Désactivé") { navigator.push(Screen.SponsorBlock) } }
        item { ActionRow("Mode voiture", "Grandes commandes, et l'écran reste allumé.") { navigator.push(Screen.CarMode) } }

        item { SettingsSection("Recherche") }
        item {
            SwitchRow(
                title = "Clips dans la recherche",
                subtitle = "Montrer les vidéoclips (onglet Vidéos). Ailleurs dans l'app, ce sont toujours les versions studio.",
                checked = settings.showVideosInSearch,
                onChange = { value -> settingsStore.update { it.copy(showVideosInSearch = value) } },
            )
        }
        item { ActionRow("Effacer les recherches récentes", "Vide la liste sous la barre de recherche.") { library.clearSearches() } }

        item { SettingsSection("Bibliothèque") }
        item {
            SwitchRow(
                title = "Garder l'historique d'écoute",
                subtitle = "Les chansons écoutées s'ajoutent à l'onglet Historique.",
                checked = settings.recordHistory,
                onChange = { value -> settingsStore.update { it.copy(recordHistory = value) } },
            )
        }
        item { ActionRow("Effacer l'historique", "Vide la liste des chansons écoutées.") { confirmClearHistory = true } }

        item { SettingsSection("Téléchargements") }
        item {
            ActionRow(
                title = "Supprimer tous les téléchargements",
                subtitle =
                    if (downloadedSongs.isEmpty()) {
                        "Aucune chanson téléchargée."
                    } else {
                        "${downloadedSongs.size} chansons gardées sur l'iPhone pour l'écoute hors ligne."
                    },
                enabled = downloadedSongs.isNotEmpty(),
            ) { confirmDeleteDownloads = true }
        }

        item { SettingsSection("Compte") }
        item { AccountCard() }

        item { SettingsSection("Scrobbling") }
        item { ScrobbleCards() }
        if (scrobble.lastFmUser != null) {
            item { ActionRow("Tableau de bord Last.fm", "Tes titres récents et tes favoris de toujours.") { navigator.push(Screen.LastFmDashboard) } }
        }

        item { SettingsSection("Sauvegarde") }
        item { ActionRow("Sauvegarde et restauration", "Garde tes favoris, réglages et statistiques dans un fichier, ou récupère-les.") { navigator.push(Screen.Backup) } }

        item { SettingsSection("Application") }
        item { InfoRow("Version", platform.appVersion()) }
        item { SigningInfoCard(signingStatus, platform) }
        item {
            ActionRow("Ouvrir SideStore", "Pour actualiser la signature ou installer une mise à jour.") {
                platform.openSideStore()
            }
        }

        item { SettingsSection("À propos") }
        item {
            InfoRow(
                "OpenMusix",
                "Créé par Samy. Largement inspiré d'ArchiveTune, dont l'équipe reste créditée. Logiciel libre sous licence GPL-3.0.",
            )
        }
        item {
            ActionRow("Code source", "github.com/sam73368/OpenMusix") {
                uriHandler.openUri("https://github.com/sam73368/OpenMusix")
            }
        }
        item {
            ActionRow("Paroles", "Fournies par LrcLib, SimpMusic, BetterLyrics, KuGou et YouTube Music.") {
                uriHandler.openUri("https://lrclib.net")
            }
        }
    }

    if (confirmDeleteDownloads) {
        ConfirmDialog(
            title = "Supprimer les téléchargements ?",
            text = "Les ${downloadedSongs.size} chansons téléchargées seront retirées de l'iPhone.",
            confirm = "Supprimer",
            onConfirm = {
                downloads.deleteAll()
                confirmDeleteDownloads = false
            },
            onDismiss = { confirmDeleteDownloads = false },
        )
    }
    if (confirmClearHistory) {
        ConfirmDialog(
            title = "Effacer l'historique ?",
            text = "La liste des chansons écoutées sera vidée.",
            confirm = "Effacer",
            onConfirm = {
                library.clearHistory()
                confirmClearHistory = false
            },
            onDismiss = { confirmClearHistory = false },
        )
    }
}

@Composable
internal fun SettingsSection(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
internal fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
internal fun ActionRow(
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun InfoRow(
    title: String,
    value: String,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
}

@Composable
private fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
