/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.plex.LocalPlex
import moe.rukamori.archivetune.shared.plex.PlexReducedOutcome
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.Tab
import kotlin.math.roundToInt

private val scales = listOf(0.85f, 0.9f, 1f, 1.1f, 1.2f)

private val tabLabels = mapOf(Tab.HOME to "Accueil", Tab.SEARCH to "Recherche", Tab.LIBRARY to "Bibliothèque", Tab.RADIO to "Radio")

private fun lowDataText(
    enabled: Boolean,
    outcome: PlexReducedOutcome,
): String {
    val base = "Sur données mobiles, ton serveur Plex convertit les fichiers lourds en 128 kbit/s."
    if (!enabled) return base
    return when (outcome) {
        PlexReducedOutcome.NONE -> base
        PlexReducedOutcome.USED -> "$base Dernière chanson convertie : réussi."
        PlexReducedOutcome.REFUSED -> "$base Ton serveur a refusé la dernière chanson : l'original a été joué."
    }
}

@Composable
fun PlaybackSettingsScreen(
    navigator: Navigator,
    contentPadding: PaddingValues,
) {
    val store = LocalSettings.current
    val settings by store.settings.collectAsState()
    var fade by remember { mutableFloatStateOf(settings.crossfadeSeconds.toFloat()) }

    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = "Lecture et navigation", onBack = navigator::back) }
        item { SettingsSection("Enchaînement") }
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Fondu entre les chansons", style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (fade < 1f) "Désactivé" else "${fade.roundToInt()} secondes. Sans effet avant une chanson Plex ou une radio.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = fade,
                    onValueChange = { fade = it },
                    onValueChangeFinished = { store.update { it.copy(crossfadeSeconds = fade.roundToInt()) } },
                    valueRange = 0f..12f,
                    steps = 11,
                )
            }
        }
        item {
            SwitchRow("Automix", "Analyse les chansons et les enchaîne comme un DJ, au bon moment. Remplace le fondu et télécharge chaque chanson pour l'analyser.", settings.autoMix) { value ->
                store.update { it.copy(autoMix = value) }
            }
        }
        item {
            SwitchRow("Passer le silence", "Saute les silences de plus d'une seconde. Télécharge aussi la chanson pour l'analyser.", settings.skipSilence) { value ->
                store.update { it.copy(skipSilence = value) }
            }
        }
        item {
            SwitchRow("Préparer la chanson suivante", "Elle démarre plus vite. Utilise un peu plus de données.", settings.preloadNext) { value ->
                store.update { it.copy(preloadNext = value) }
            }
        }
        item {
            SwitchRow("Passer une chanson illisible", "Sinon, la lecture s'arrête sur l'erreur.", settings.skipOnError) { value ->
                store.update { it.copy(skipOnError = value) }
            }
        }
        item { SettingsSection("Données et Plex") }
        item {
            val outcome by LocalPlex.current.reducedOutcome.collectAsState()
            SwitchRow("Mode faible consommation de données", lowDataText(settings.lowDataMode, outcome), settings.lowDataMode) { value ->
                store.update { it.copy(lowDataMode = value) }
            }
        }
        item {
            SwitchRow("Signaler les écoutes à Plex", "Les chansons écoutées ici comptent dans les écoutes et l'historique de ton serveur.", settings.plexReportPlays) { value ->
                store.update { it.copy(plexReportPlays = value) }
            }
        }
        item { SettingsSection("File d'attente") }
        item {
            SwitchRow("Garder la file d'attente", "Retrouve ta file et ta position en rouvrant l'app.", settings.keepQueue) { value ->
                store.update { it.copy(keepQueue = value) }
            }
        }
        item {
            SwitchRow("Toujours en aléatoire", "Mélange chaque album ou playlist que tu lances.", settings.permanentShuffle) { value ->
                store.update { it.copy(permanentShuffle = value) }
            }
        }
        item {
            SwitchRow("Smart Shuffle", "En mode aléatoire, glisse une chanson similaire toutes les quelques pistes", settings.smartShuffle) { value ->
                store.update { it.copy(smartShuffle = value) }
            }
        }
        if (settings.smartShuffle) {
            item {
                ChoiceChips("Fréquence des suggestions", (2..8).map { it to "Tous les $it titres" }, settings.smartShuffleEvery) { value ->
                    store.update { it.copy(smartShuffleEvery = value) }
                }
            }
        }
        item { SettingsSection("Gestes") }
        item {
            SwitchRow("Balayer une chanson", "Vers la droite : lire ensuite. Vers la gauche : ajouter à la file.", settings.swipeToQueue) { value ->
                store.update { it.copy(swipeToQueue = value) }
            }
        }
        item {
            SwitchRow("Balayer la pochette du lecteur", "Change de chanson.", settings.swipePlayer) { value ->
                store.update { it.copy(swipePlayer = value) }
            }
        }
        item { SettingsSection("Interface") }
        item {
            ChoiceChips("Onglet de départ", tabLabels.entries.map { it.key.name to it.value }, settings.startTab) { value ->
                store.update { it.copy(startTab = value) }
            }
        }
        item {
            ChoiceChips("Taille de l'interface", scales.map { it to "${(it * 100).roundToInt()} %" }, settings.uiScale) { value ->
                store.update { it.copy(uiScale = value) }
            }
        }
    }
}
