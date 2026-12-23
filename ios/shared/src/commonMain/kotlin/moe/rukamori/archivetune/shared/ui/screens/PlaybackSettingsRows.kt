/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import moe.rukamori.archivetune.shared.karaoke.Karaoke
import moe.rukamori.archivetune.shared.platform.fileSize
import moe.rukamori.archivetune.shared.plex.LocalPlex
import moe.rukamori.archivetune.shared.plex.PlexReducedOutcome
import moe.rukamori.archivetune.shared.settings.AppSettings
import moe.rukamori.archivetune.shared.settings.SettingsStore
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.Tab
import kotlin.math.roundToInt

internal val tabChoices = listOf(Tab.HOME.name to "Accueil", Tab.SEARCH.name to "Recherche", Tab.LIBRARY.name to "Bibliothèque", Tab.RADIO.name to "Radio")

internal val scaleChoices = listOf(0.85f, 0.9f, 1f, 1.1f, 1.2f).map { it to "${(it * 100).roundToInt()} %" }

private fun lowDataText(
    enabled: Boolean,
    outcome: PlexReducedOutcome,
): String {
    val base = "Sur données mobiles, ton serveur Plex convertit les fichiers lourds en 128 kbit/s et les nombres de vues ne se chargent pas."
    if (!enabled) return base
    return when (outcome) {
        PlexReducedOutcome.NONE -> base
        PlexReducedOutcome.USED -> "$base Dernière chanson convertie : réussi."
        PlexReducedOutcome.REFUSED -> "$base Ton serveur a refusé la dernière chanson : l'original a été joué."
    }
}

@Composable
private fun CrossfadeRow(
    seconds: Int,
    onChange: (Int) -> Unit,
) {
    var fade by remember { mutableFloatStateOf(seconds.toFloat()) }
    ContentRow(
        "Fondu enchaîné",
        if (fade < 1f) "Désactivé" else "${fade.roundToInt()} secondes. Sans effet avant une chanson Plex ou une radio.",
        AppIcons.Animation,
    ) {
        Slider(value = fade, onValueChange = { fade = it }, onValueChangeFinished = { onChange(fade.roundToInt()) }, valueRange = 0f..12f, steps = 11)
    }
}

@Composable
private fun KaraokeQualityRow(
    quality: String,
    onChange: (String) -> Unit,
) {
    val status by Karaoke.status.collectAsState()
    ChoiceRow(
        "Retrait de la voix",
        if (quality == Karaoke.HIGH && !status.highSuited) "Cet appareil n'a pas assez de mémoire pour la meilleure qualité : la version rapide est utilisée." else "La meilleure qualité garde les chœurs",
        listOf(Karaoke.AUTO to "Automatique", Karaoke.FAST to "Rapide (tous les appareils)", Karaoke.HIGH to "Meilleure (garde les chœurs)"),
        quality,
        AppIcons.Tune,
        onChange,
    )
}

@Composable
private fun KaraokeStorageRow() {
    val status by Karaoke.status.collectAsState()
    val percent = status.downloadPercent
    when {
        percent != null -> InfoRow("IA du karaoké", "Téléchargement : $percent %", AppIcons.Download)
        status.storedBytes > 0 -> ActionRow("IA du karaoké", "${fileSize(status.storedBytes)} utilisés. Touche pour supprimer.", icon = AppIcons.Delete, onClick = Karaoke::deleteModels)
        else -> InfoRow("IA du karaoké", "Pas encore téléchargée", AppIcons.Download)
    }
}

internal fun LazyListScope.transitionRows(
    settings: AppSettings,
    store: SettingsStore,
    navigator: Navigator,
) {
    settingsGroup("Lecteur") {
        row { CrossfadeRow(settings.crossfadeSeconds) { value -> store.update { it.copy(crossfadeSeconds = value) } } }
        row {
            SwitchRow(
                "Automix",
                "Analyse les chansons et les enchaîne comme un DJ, au bon moment. Remplace le fondu et télécharge chaque chanson pour l'analyser.",
                settings.autoMix,
                AppIcons.AutoAwesome,
            ) { value -> store.update { it.copy(autoMix = value) } }
        }
        row {
            SwitchRow("Passer le silence", "Saute les silences de plus d'une seconde. Télécharge aussi la chanson pour l'analyser.", settings.skipSilence, AppIcons.FastForward) { value ->
                store.update { it.copy(skipSilence = value) }
            }
        }
        row {
            SwitchRow("Préchargement des titres", "La chanson suivante démarre plus vite. Consomme des données supplémentaires.", settings.preloadNext, AppIcons.FastForward) { value ->
                store.update { it.copy(preloadNext = value) }
            }
        }
        row {
            ActionRow("SponsorBlock", if (settings.sponsorBlock) "Saute les passages sans musique" else "Désactivé", icon = AppIcons.Next) { navigator.push(Screen.SponsorBlock) }
        }
    }
    settingsGroup("Karaoké") {
        row {
            SwitchRow(
                "Mode karaoké",
                "Retire la voix principale grâce à une IA qui tourne sur ton iPhone, en gardant la musique. Elle se télécharge à la première utilisation (environ 40 Mo, jusqu'à 95 Mo pour la meilleure qualité).",
                settings.karaoke,
                AppIcons.Mic,
            ) { value -> store.update { it.copy(karaoke = value) } }
        }
        row {
            ChoiceRow(
                "Niveau de la voix",
                "Garde un peu de la voix d'origine pour te guider",
                (listOf(0, 10, 20, 30, 40, 50, 75, 100) + settings.karaokeVoice).distinct().sorted().map { it to if (it == 0) "Retirée" else "$it %" },
                settings.karaokeVoice,
                AppIcons.VolumeMax,
            ) { value -> store.update { it.copy(karaokeVoice = value) } }
        }
        row { KaraokeQualityRow(settings.karaokeQuality) { value -> store.update { it.copy(karaokeQuality = value) } } }
        row { KaraokeStorageRow() }
    }
}

internal fun LazyListScope.queueRows(
    settings: AppSettings,
    store: SettingsStore,
) {
    settingsGroup("File d'attente") {
        row {
            SwitchRow("File d'attente persistante", "Retrouve ta file et ta position en rouvrant l'app.", settings.keepQueue, AppIcons.Queue) { value ->
                store.update { it.copy(keepQueue = value) }
            }
        }
        row {
            SwitchRow("Continuer avec la radio", "Quand la file se termine, enchaîner avec des chansons semblables.", settings.radioWhenQueueEnds, AppIcons.Infinite) { value ->
                store.update { it.copy(radioWhenQueueEnds = value) }
            }
        }
        row {
            SwitchRow("Lecture aléatoire permanente", "Mélange chaque album ou playlist que tu lances.", settings.permanentShuffle, AppIcons.Shuffle) { value ->
                store.update { it.copy(permanentShuffle = value) }
            }
        }
        row {
            SwitchRow("Smart Shuffle", "En mode aléatoire, glisse une chanson similaire toutes les quelques pistes.", settings.smartShuffle, AppIcons.Shuffle) { value ->
                store.update { it.copy(smartShuffle = value) }
            }
        }
        if (settings.smartShuffle) {
            row {
                ChoiceRow("Fréquence des suggestions", "", (2..8).map { it to "Tous les $it titres" }, settings.smartShuffleEvery, AppIcons.Shuffle) { value ->
                    store.update { it.copy(smartShuffleEvery = value) }
                }
            }
        }
        row {
            SwitchRow("Balayer une chanson", "Vers la droite : lire ensuite. Vers la gauche : ajouter à la file.", settings.swipeToQueue, AppIcons.Swipe) { value ->
                store.update { it.copy(swipeToQueue = value) }
            }
        }
        row {
            SwitchRow("Balayer la pochette du lecteur", "Change de chanson.", settings.swipePlayer, AppIcons.Swipe) { value ->
                store.update { it.copy(swipePlayer = value) }
            }
        }
        row {
            SwitchRow("Passer une chanson illisible", "Sinon, la lecture s'arrête sur l'erreur.", settings.skipOnError, AppIcons.Next) { value ->
                store.update { it.copy(skipOnError = value) }
            }
        }
    }
}

internal fun LazyListScope.playbackMiscRows(
    settings: AppSettings,
    store: SettingsStore,
    navigator: Navigator,
) {
    settingsGroup("Divers") {
        row {
            val outcome by LocalPlex.current.reducedOutcome.collectAsState()
            SwitchRow("Mode faible consommation de données", lowDataText(settings.lowDataMode, outcome), settings.lowDataMode, AppIcons.Network) { value ->
                store.update { it.copy(lowDataMode = value) }
            }
        }
        row {
            SwitchRow("Signaler les écoutes à Plex", "Les chansons écoutées ici comptent dans les écoutes et l'historique de ton serveur.", settings.plexReportPlays, AppIcons.BarChart) { value ->
                store.update { it.copy(plexReportPlays = value) }
            }
        }
        row { ActionRow("Mode voiture", "Grandes commandes, et l'écran reste allumé.", icon = AppIcons.Car) { navigator.push(Screen.CarMode) } }
    }
}
