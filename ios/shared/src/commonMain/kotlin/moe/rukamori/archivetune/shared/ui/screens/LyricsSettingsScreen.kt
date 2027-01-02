/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import moe.rukamori.archivetune.shared.lyrics.LyricsScript
import moe.rukamori.archivetune.shared.lyrics.LyricsSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.ai.AiProvider
import moe.rukamori.archivetune.shared.ai.TranslationLanguages
import moe.rukamori.archivetune.shared.lyrics.LyricsExtras
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.ui.Navigator

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LyricsSettingsScreen(
    navigator: Navigator,
    contentPadding: PaddingValues,
) {
    val store = LocalSettings.current
    val settings by store.settings.collectAsState()
    val provider = AiProvider.from(settings.aiProvider)
    var key by remember { mutableStateOf("") }
    var hasKey by remember { mutableStateOf(LyricsExtras.shared.hasKey()) }
    var model by remember(settings.aiProvider) { mutableStateOf(settings.aiModel) }
    var endpoint by remember { mutableStateOf(settings.aiEndpoint) }

    SettingsLayout("Paroles", navigator::back, contentPadding) {
        item {
            Text(
                "Les paroles viennent de LrcLib, lrc.red, BiniLyrics, BetterLyrics, YouLyPlus, Unison, SimpMusic, KuGou et YouTube Music.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        settingsGroup("Préchargement") {
            row {
                ChoiceChips("Paroles des prochaines chansons", listOf(0 to "Non", 1 to "1", 3 to "3", 5 to "5", 10 to "10"), settings.lyricsPreload) { value ->
                    store.update { it.copy(lyricsPreload = value) }
                }
            }
        }
        settingsGroup("Affichage") {
            row {
                SwitchRow("Mot à mot", "Allume chaque mot quand il est chanté, si la chanson le permet.", settings.lyricsWordByWord) { value ->
                    store.update { it.copy(lyricsWordByWord = value) }
                }
            }
            row {
                SwitchRow("Lignes de paroles floues", "Floute les lignes qui ne sont pas chantées.", settings.lyricsBlur) { value ->
                    store.update { it.copy(lyricsBlur = value) }
                }
            }
            row {
                SwitchRow("Centrer les paroles", "Sinon, elles sont alignées à gauche.", settings.lyricsCentered) { value ->
                    store.update { it.copy(lyricsCentered = value) }
                }
            }
            row {
                ChoiceChips("Taille du texte", listOf(0.8f to "Petite", 1f to "Normale", 1.25f to "Grande", 1.5f to "Très grande"), settings.lyricsTextScale) { value ->
                    store.update { it.copy(lyricsTextScale = value) }
                }
            }
            row {
                SwitchRow(
                    title = "Romanisation",
                    subtitle = "Sous les paroles en japonais, coréen, chinois, russe, hindi... afficher leur prononciation en lettres latines.",
                    checked = settings.lyricsRomanize,
                    onChange = { value -> store.update { it.copy(lyricsRomanize = value) } },
                )
            }
            if (settings.lyricsRomanize) {
                LyricsScript.entries.forEach { script ->
                    row {
                        SwitchRow(
                            title = script.label,
                            subtitle = "",
                            checked = script !in settings.lyricsNotRomanized,
                            onChange = { value -> store.update { it.copy(lyricsNotRomanized = if (value) it.lyricsNotRomanized - script else it.lyricsNotRomanized + script) } },
                        )
                    }
                }
            }
            row {
                SwitchRow(
                    title = "Traduction",
                    subtitle = "Afficher la traduction sous chaque ligne. Demande un service d'IA ou DeepL ci-dessous.",
                    checked = settings.lyricsTranslate,
                    onChange = { value -> store.update { it.copy(lyricsTranslate = value) } },
                )
            }
        }
        settingsGroup("Lecture") {
            row {
                SwitchRow("Toucher une ligne pour y aller", "Lit la chanson à partir de la ligne touchée.", settings.lyricsTapToSeek) { value -> store.update { it.copy(lyricsTapToSeek = value) } }
            }
            row {
                SwitchRow("Défilement automatique", "Les paroles suivent la chanson.", settings.lyricsAutoScroll) { value -> store.update { it.copy(lyricsAutoScroll = value) } }
            }
            row {
                ChoiceChips("Espacement des lignes", listOf(0.5f to "Serré", 1f to "Normal", 1.6f to "Aéré", 2.2f to "Très aéré"), settings.lyricsSpacing) { value ->
                    store.update { it.copy(lyricsSpacing = value) }
                }
            }
        }
        settingsGroup("Fournisseurs") {
            row {
                ChoiceRow(
                    "Fournisseur préféré",
                    "Demandé avant les autres. Ses paroles sont gardées si elles sont synchronisées.",
                    listOf("" to "Automatique") + LyricsSource.entries.map { it.name to it.label },
                    settings.lyricsFirstSource,
                ) { value -> store.update { it.copy(lyricsFirstSource = value) } }
            }
            LyricsSource.entries.forEach { source ->
                row {
                    SwitchRow(source.label, "", source.name !in settings.lyricsOffSources) { value ->
                        store.update { it.copy(lyricsOffSources = if (value) it.lyricsOffSources - source.name else it.lyricsOffSources + source.name) }
                    }
                }
            }
        }
        item { SettingsSection("Langue de traduction") }
        item {
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TranslationLanguages.all.forEach { (code, label) ->
                    FilterChip(
                        selected = settings.translationLanguage == code,
                        onClick = { store.update { it.copy(translationLanguage = code) } },
                        label = { Text(label) },
                    )
                }
            }
        }
        item { SettingsSection("Service de traduction") }
        item {
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AiProvider.entries.forEach { entry ->
                    FilterChip(
                        selected = provider == entry,
                        onClick = { store.update { it.copy(aiProvider = entry.name, aiModel = "") } },
                        label = { Text(entry.label) },
                    )
                }
            }
        }
        if (provider != AiProvider.NONE) {
            item {
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    singleLine = true,
                    label = { Text(if (hasKey) "Clé d'API (enregistrée, tape pour la remplacer)" else "Clé d'API") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (provider != AiProvider.DEEPL) {
                item {
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        singleLine = true,
                        label = { Text("Modèle") },
                        placeholder = { Text(provider.defaultModel.ifBlank { "nom du modèle" }) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            if (provider == AiProvider.CUSTOM) {
                item {
                    OutlinedTextField(
                        value = endpoint,
                        onValueChange = { endpoint = it },
                        singleLine = true,
                        label = { Text("Adresse (…/v1/chat/completions)") },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            item {
                Button(
                    onClick = {
                        if (key.isNotBlank()) {
                            LyricsExtras.shared.saveKey(key)
                            key = ""
                            hasKey = LyricsExtras.shared.hasKey()
                        }
                        store.update { it.copy(aiModel = model.trim(), aiEndpoint = endpoint.trim()) }
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                ) { Text("Enregistrer") }
            }
            if (hasKey) {
                settingsGroup {
                    row {
                        ActionRow("Oublier la clé", "Retire la clé d'API gardée dans le trousseau de l'iPhone.") {
                            LyricsExtras.shared.saveKey("")
                            hasKey = false
                        }
                    }
                }
            }
        }
    }
}
