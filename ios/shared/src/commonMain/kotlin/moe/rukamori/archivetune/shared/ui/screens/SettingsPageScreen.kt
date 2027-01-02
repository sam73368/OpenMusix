/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import kotlin.time.Clock
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.equalizer.EqualizerStore
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.platform.authenticate
import moe.rukamori.archivetune.shared.scrobble.LocalScrobble
import moe.rukamori.archivetune.shared.settings.AiContentFilter
import moe.rukamori.archivetune.shared.settings.ContentPreferences
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.theme.ThemeCatalog
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.SettingsPage
import moe.rukamori.archivetune.shared.ui.SigningInfoCard
import moe.rukamori.archivetune.shared.ui.SigningStatus

@Composable
fun SettingsPageScreen(
    page: SettingsPage,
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
    var lockMessage by remember { mutableStateOf<String?>(null) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val aiLists by AiContentFilter.shared.size.collectAsState()
    var aiMessage by remember { mutableStateOf<String?>(null) }

    SettingsLayout(page.title, navigator::back, contentPadding) {
        when (page) {
            SettingsPage.ACCOUNT -> {
                item { AccountCard() }
                item { PlexAccountCard() }
            }
            SettingsPage.APPEARANCE -> {
                settingsGroup("Sections") {
                    row { ActionRow("Thème", "${ThemeCatalog.label(settings.themeId)} · ${ThemeCatalog.darkMode(settings.darkMode).label}", icon = AppIcons.Swatches) { navigator.push(Screen.Themes) } }
                    row { ActionRow("Lecteur", "Style du lecteur, arrière-plan et curseurs", icon = AppIcons.MusicNote) { navigator.push(Screen.PlayerLook) } }
                }
                settingsGroup("Accueil") {
                    row {
                        SwitchRow(
                            title = "Mode minimal",
                            subtitle = "Masque toutes les sections de l'accueil sauf Écoutés récemment, Continuez à écouter et Performances en direct.",
                            checked = settings.minimalHome,
                            icon = AppIcons.Home,
                        ) { value -> settingsStore.update { it.copy(minimalHome = value) } }
                    }
                    row {
                        ChoiceRow("Onglet ouvert par défaut", "", tabChoices, settings.startTab, AppIcons.NavBar) { value ->
                            settingsStore.update { it.copy(startTab = value) }
                        }
                    }
                }
                settingsGroup("Divers") {
                    row {
                        SwitchRow(
                            title = "Afficher le nombre de vues",
                            subtitle = "Affiche le nombre de vues YouTube Music à côté de l'artiste de chaque chanson. Les nombres sont chargés en arrière-plan puis gardés ; en mode faible consommation, seulement en Wi-Fi.",
                            checked = settings.showViewCounts,
                            icon = AppIcons.TrendingUp,
                        ) { value -> settingsStore.update { it.copy(showViewCounts = value) } }
                    }
                    row {
                        ChoiceRow("Échelle de l'interface", "Ajuste la taille de tous les éléments.", scaleChoices, settings.uiScale, AppIcons.TextFields) { value ->
                            settingsStore.update { it.copy(uiScale = value) }
                        }
                    }
                    row {
                        SwitchRow(
                            title = "Bouton des paroles",
                            subtitle = "Afficher le bouton des paroles dans le lecteur.",
                            checked = settings.showLyricsButton,
                            icon = AppIcons.Lyrics,
                        ) { value -> settingsStore.update { it.copy(showLyricsButton = value) } }
                    }
                    row {
                        SwitchRow("Masquer les libellés de la barre de navigation", "Seules les icônes restent en bas de l'écran.", settings.hideNavLabels, AppIcons.NavBar) { value ->
                            settingsStore.update { it.copy(hideNavLabels = value) }
                        }
                    }
                }
                settingsGroup("Extras de la bibliothèque") {
                    LibraryCard.entries.forEach { card ->
                        row {
                            SwitchRow(card.hideLabel, "", card.name in settings.hiddenLibraryCards, AppIcons.Library) { value ->
                                settingsStore.update { it.copy(hiddenLibraryCards = if (value) it.hiddenLibraryCards + card.name else it.hiddenLibraryCards - card.name) }
                            }
                        }
                    }
                }
            }
            SettingsPage.PLAYBACK -> {
                settingsGroup("Son et sources") {
                    row { ActionRow("Paroles", "Fournisseurs de paroles, affichage et traduction", icon = AppIcons.Lyrics) { navigator.push(Screen.LyricsSettings) } }
                    row {
                        ActionRow("Égaliseur", if (EqualizerStore.shared.settings.value.enabled) "Activé" else "Préréglages, basses et balance", icon = AppIcons.GraphicEq) {
                            navigator.push(Screen.Equalizer)
                        }
                    }
                }
                settingsGroup("Sections") {
                    row { ActionRow("Lecture et transitions", "Fondu enchaîné, Automix, silences et SponsorBlock", icon = AppIcons.MusicNote) { navigator.push(Screen.SettingsSection(SettingsPage.TRANSITIONS)) } }
                    row { ActionRow("Pochettes", "Canvas et pochettes animées", icon = AppIcons.Image) { navigator.push(Screen.SettingsSection(SettingsPage.ARTWORK)) } }
                    row { ActionRow("File d'attente", "File enregistrée, lecture aléatoire et gestes de balayage", icon = AppIcons.Queue) { navigator.push(Screen.SettingsSection(SettingsPage.QUEUE)) } }
                    row { ActionRow("Divers", "Données mobiles, Plex et mode voiture", icon = AppIcons.Tune) { navigator.push(Screen.SettingsSection(SettingsPage.PLAYBACK_MISC)) } }
                }
            }
            SettingsPage.TRANSITIONS -> transitionRows(settings, settingsStore, navigator)
            SettingsPage.ARTWORK ->
                settingsGroup("Pochettes") {
                    row {
                        SwitchRow(
                            title = "Canvas",
                            subtitle = "Remplace la pochette du lecteur immersif par la vidéo de l'album, quand Apple Music en a une. Utilise plus de données.",
                            checked = settings.canvas,
                            icon = AppIcons.MotionPhotos,
                        ) { value -> settingsStore.update { it.copy(canvas = value) } }
                    }
                }
            SettingsPage.QUEUE -> queueRows(settings, settingsStore)
            SettingsPage.PLAYBACK_MISC -> playbackMiscRows(settings, settingsStore, navigator)
            SettingsPage.CONTENT -> {
                settingsGroup("Contenu") {
                    row {
                        ChoiceRow("Langue du contenu", "Langue des titres de sections et des descriptions.", ContentPreferences.languages, settings.contentLanguage, AppIcons.Language) { value ->
                            settingsStore.update { it.copy(contentLanguage = value) }
                        }
                    }
                    row {
                        ChoiceRow("Pays du contenu", "Change l'accueil et les classements. Rouvre l'accueil pour voir le résultat.", ContentPreferences.countries, settings.contentCountry, AppIcons.Place) { value ->
                            settingsStore.update { it.copy(contentCountry = value) }
                        }
                    }
                    row {
                        SwitchRow("Masquer le contenu explicite", "Retire les titres explicites de l'accueil, de la recherche, des artistes et de la radio.", settings.hideExplicit, AppIcons.Explicit) { value ->
                            settingsStore.update { it.copy(hideExplicit = value) }
                        }
                    }
                    row {
                        ChoiceRow("Longueur de la liste Mon top", "", listOf(25, 50, 100, 200).map { it to "$it titres" }, settings.topLength, AppIcons.TrendingUp) { value ->
                            settingsStore.update { it.copy(topLength = value) }
                        }
                    }
                }
                settingsGroup("Recommandations intelligentes") {
                    row {
                        SwitchRow(
                            "Recommandations intelligentes",
                            "Les suggestions de l'accueil sont calculées sur l'iPhone à partir de ton historique, de tes titres aimés et de tes playlists. Rien n'est envoyé.",
                            settings.recommendations,
                            AppIcons.AutoAwesome,
                        ) { value -> settingsStore.update { it.copy(recommendations = value) } }
                    }
                    if (settings.recommendations) {
                        row {
                            ChoiceRow(
                                "Favoriser les écoutes récentes",
                                "Influence des écoutes récentes sur les recommandations.",
                                listOf(0f to "Aucune", 0.25f to "Faible", 0.5f to "Moyenne", 0.75f to "Forte", 1f to "Très forte"),
                                settings.recommendationRecency,
                                AppIcons.History,
                            ) { value -> settingsStore.update { it.copy(recommendationRecency = value) } }
                        }
                        row { ActionRow("Oublier mes avis", "Supprime les « pas pour moi » et les titres à ne plus recommander.", icon = AppIcons.Delete) { library.clearRecommendationFeedback() } }
                    }
                }
                settingsGroup("Filtre de contenu IA") {
                    row {
                        SwitchRow(
                            "Masquer le contenu généré par IA",
                            "Retire de la recherche, de l'accueil et de la radio les chaînes de la liste communautaire AiSList.",
                            settings.hideAiContent,
                            AppIcons.AutoAwesome,
                        ) { value ->
                            settingsStore.update { it.copy(hideAiContent = value) }
                            if (value) scope.launch { AiContentFilter.shared.refresh(Clock.System.now().toEpochMilliseconds()) }
                        }
                    }
                    if (settings.hideAiContent) {
                        row {
                            SwitchRow("Inclure les chaînes à confiance modérée", "Masque aussi les chaînes soupçonnées, avec plus de risques d'erreur.", settings.hideAiModerate, AppIcons.Info) { value ->
                                settingsStore.update { it.copy(hideAiModerate = value) }
                            }
                        }
                        row {
                            val (sure, unsure) = aiLists
                            ActionRow("Mettre à jour les listes de chaînes", aiMessage ?: "$sure chaînes sûres, $unsure à confiance modérée", icon = AppIcons.Refresh) {
                                aiMessage = "Mise à jour…"
                                scope.launch {
                                    val done = AiContentFilter.shared.refresh(Clock.System.now().toEpochMilliseconds(), force = true)
                                    aiMessage = if (done) null else "Les listes n'ont pas pu être mises à jour."
                                }
                            }
                        }
                        row { ActionRow("À propos d'AiSList", "aisloplist.com", icon = AppIcons.Link) { uriHandler.openUri("https://aisloplist.com") } }
                    }
                }
                settingsGroup("Recherche") {
                    row {
                        SwitchRow(
                            title = "Clips dans la recherche",
                            subtitle = "Montrer les vidéoclips (onglet Vidéos). Ailleurs dans l'app, ce sont toujours les versions studio.",
                            checked = settings.showVideosInSearch,
                            icon = AppIcons.Video,
                        ) { value -> settingsStore.update { it.copy(showVideosInSearch = value) } }
                    }
                    row { ActionRow("Effacer les recherches récentes", "Vide la liste sous la barre de recherche.", icon = AppIcons.Delete) { library.clearSearches() } }
                }
            }
            SettingsPage.BEHAVIOR -> {
                settingsGroup("Historique d'écoute") {
                    row {
                        SwitchRow(
                            title = "Garder l'historique d'écoute",
                            subtitle = "Les chansons écoutées s'ajoutent à l'onglet Historique.",
                            checked = settings.recordHistory,
                            icon = AppIcons.History,
                        ) { value -> settingsStore.update { it.copy(recordHistory = value) } }
                    }
                    row {
                        ChoiceRow("Durée de l'historique", "Temps d'écoute avant qu'une chanson compte comme écoutée.", historyChoices, settings.historySeconds, AppIcons.Timer) { value ->
                            settingsStore.update { it.copy(historySeconds = value) }
                        }
                    }
                    row { ActionRow("Effacer l'historique", "Vide la liste des chansons écoutées.", icon = AppIcons.Delete) { confirmClearHistory = true } }
                }
                settingsGroup("Historique de recherche") {
                    row {
                        SwitchRow("Garder l'historique de recherche", "Les recherches récentes s'affichent sous la barre de recherche.", settings.recordSearches, AppIcons.Search) { value ->
                            settingsStore.update { it.copy(recordSearches = value) }
                        }
                    }
                }
                settingsGroup("Verrou de l'application") {
                    row {
                        SwitchRow("Verrou de l'application", lockMessage ?: "Demander Face ID, Touch ID ou le code de l'iPhone à l'ouverture.", settings.appLock, AppIcons.Lock) { value ->
                            platform.authenticate("Protéger OpenMusix") { error ->
                                lockMessage = error
                                if (error == null) settingsStore.update { it.copy(appLock = value) }
                            }
                        }
                    }
                    if (settings.appLock) {
                        row {
                            ChoiceRow("Délai de verrouillage", "Temps passé hors de l'app avant de redemander le déverrouillage.", lockDelays, settings.appLockDelaySeconds, AppIcons.Timer) { value ->
                                settingsStore.update { it.copy(appLockDelaySeconds = value) }
                            }
                        }
                    }
                }
            }
            SettingsPage.INTEGRATION -> {
                settingsGroup("Général") {
                    row { ActionRow("Discord", "Affiche ce que tu écoutes sur ton profil.", icon = AppIcons.Discord) { navigator.push(Screen.Discord) } }
                    if (scrobble.lastFmUser != null) {
                        row { ActionRow("Tableau de bord Last.fm", "Tes titres récents et tes favoris de toujours.", icon = AppIcons.BarChart) { navigator.push(Screen.LastFmDashboard) } }
                    }
                }
                item { ScrobbleCards() }
                settingsGroup("Options de scrobbling") {
                    row {
                        SwitchRow("Mise à jour de la lecture en cours", "Montre la chanson sur ton profil dès qu'elle commence.", settings.scrobbleNowPlaying, AppIcons.MusicNote) { value ->
                            settingsStore.update { it.copy(scrobbleNowPlaying = value) }
                        }
                    }
                }
            }
            SettingsPage.STORAGE -> item { StorageSettings { confirmDeleteDownloads = true } }
            SettingsPage.DOWNLOADS ->
                settingsGroup("Titres téléchargés") {
                    row {
                        SwitchRow("Télécharger les titres aimés", "Chaque chanson ajoutée aux favoris est téléchargée.", settings.downloadLiked, AppIcons.Favorite) { value ->
                            settingsStore.update { it.copy(downloadLiked = value) }
                        }
                    }
                    row {
                        SwitchRow("Seulement en Wi-Fi", "Sur données mobiles, les téléchargements attendent le Wi-Fi.", settings.downloadOnWifiOnly, AppIcons.Network) { value ->
                            settingsStore.update { it.copy(downloadOnWifiOnly = value) }
                        }
                    }
                    row {
                        ActionRow(
                            title = "Supprimer tous les téléchargements",
                            subtitle =
                                if (downloadedSongs.isEmpty()) {
                                    "Aucune chanson téléchargée."
                                } else {
                                    "${downloadedSongs.size} chansons gardées sur l'iPhone pour l'écoute hors ligne."
                                },
                            enabled = downloadedSongs.isNotEmpty(),
                            icon = AppIcons.Delete,
                        ) { confirmDeleteDownloads = true }
                    }
                }
            SettingsPage.UPDATES -> {
                settingsGroup("Application") {
                    row { InfoRow("Version", platform.appVersion(), AppIcons.Info) }
                    row { ActionRow("Ouvrir SideStore", "Pour actualiser la signature ou installer une mise à jour.", icon = AppIcons.Refresh) { platform.openSideStore() } }
                }
                settingsGroup("Nouveautés") {
                    row { ActionRow("Notes de version", "Ce qui a changé dans chaque version.", icon = AppIcons.Newspaper) { navigator.push(Screen.ReleaseNotes) } }
                }
                item { SigningInfoCard(signingStatus, platform) }
            }
            SettingsPage.ABOUT ->
                settingsGroup("OpenMusix") {
                    row {
                        InfoRow(
                            "OpenMusix",
                            "Créé par Samy. Largement inspiré d'ArchiveTune, dont l'équipe reste créditée. Logiciel libre sous licence GPL-3.0.",
                            AppIcons.Info,
                        )
                    }
                    row { ActionRow("Code source", "github.com/sam73368/OpenMusix", icon = AppIcons.Link) { uriHandler.openUri("https://github.com/sam73368/OpenMusix") } }
                    row {
                        ActionRow("Paroles", "Fournies par LrcLib, SimpMusic, BetterLyrics, KuGou et YouTube Music.", icon = AppIcons.Lyrics) {
                            uriHandler.openUri("https://lrclib.net")
                        }
                    }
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

/** Cards of the library page that can be taken off, as in Android's extras. */
internal enum class LibraryCard(
    val hideLabel: String,
) {
    LIKED("Masquer la carte Titres aimés"),
    OFFLINE("Masquer la carte Hors ligne"),
    PLEX("Masquer la carte Plex"),
    TOP("Masquer la carte Mon top"),
}

private val lockDelays = listOf(0 to "Immédiatement", 30 to "Après 30 secondes", 60 to "Après 1 min", 300 to "Après 5 min", 900 to "Après 15 min")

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

private val historyChoices = listOf(0 to "Dès le début") + listOf(10, 20, 30, 45, 60).map { it to "$it s" }
