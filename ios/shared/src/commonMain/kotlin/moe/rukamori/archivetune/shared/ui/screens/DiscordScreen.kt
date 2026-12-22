/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.discord.DiscordButton
import moe.rukamori.archivetune.shared.discord.DiscordChoices
import moe.rukamori.archivetune.shared.discord.DiscordImage
import moe.rukamori.archivetune.shared.discord.DiscordLink
import moe.rukamori.archivetune.shared.discord.DiscordSettings
import moe.rukamori.archivetune.shared.discord.DiscordSource
import moe.rukamori.archivetune.shared.discord.DiscordStore
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.OpenMusixCyan
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.Thumbnail

@Composable
fun DiscordScreen(
    navigator: Navigator,
    contentPadding: PaddingValues,
) {
    val store = DiscordStore.shared
    if (store == null) {
        LazyColumn(contentPadding = contentPadding) {
            item { ScreenHeader(title = "Discord", onBack = navigator::back) }
            item { EmptyText("Discord n'est pas disponible.") }
        }
        return
    }
    val settings by store.settings.collectAsState()
    val busy by store.busy.collectAsState()
    val message by store.message.collectAsState()
    val live by store.live.collectAsState()
    val account = settings.account
    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = "Discord", onBack = navigator::back) }
        item {
            Text(
                "Affiche ce que tu écoutes sur ton profil Discord (« Écoute OpenMusix »), avec la pochette, l'artiste et le temps restant, comme sur l'APK. La mise à jour se fait tant qu'OpenMusix joue de la musique.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        message?.let { text ->
            item {
                Text(
                    text,
                    color = if (account != null) OpenMusixCyan else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
        if (account == null) {
            item {
                Button(
                    onClick = store::login,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                ) { Text(if (busy) "Connexion…" else "Se connecter à Discord") }
            }
            item {
                Text(
                    "La connexion passe par la page officielle de Discord. OpenMusix ne voit jamais ton mot de passe.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        } else {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Thumbnail(account.avatarUrl, 56.dp, shape = CircleShape)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(account.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("@${account.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            if (live) "Statut affiché en ce moment" else "Aucun statut affiché pour l'instant",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (live) OpenMusixCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item {
                SwitchRow("Afficher ce que j'écoute", "Met à jour ton statut Discord à chaque chanson", settings.enabled) { value ->
                    store.update { it.copy(enabled = value) }
                }
            }
            item {
                SwitchRow("Garder le statut en pause", "Laisse la chanson affichée avec l'icône pause quand tu arrêtes", settings.showWhenPaused) { value ->
                    store.update { it.copy(showWhenPaused = value) }
                }
            }
            item {
                SwitchRow("Boutons sur le profil", "Deux boutons sous la chanson, à personnaliser plus bas", settings.showButtons) { value ->
                    store.update { it.copy(showButtons = value) }
                }
            }
            item { SettingsSection("Présentation") }
            item { ChoiceChips("Type d'activité", DiscordChoices.types, settings.activityType) { value -> store.update { it.copy(activityType = value) } } }
            item { ChoiceChips("Statut en ligne", DiscordChoices.statuses, settings.status) { value -> store.update { it.copy(status = value) } } }
            item { ChoiceChips("Nom de l'activité", DiscordChoices.sources, settings.nameSource) { value -> store.update { it.copy(nameSource = value) } } }
            item { ChoiceChips("Première ligne", DiscordChoices.sources, settings.detailsSource) { value -> store.update { it.copy(detailsSource = value) } } }
            item { ChoiceChips("Deuxième ligne", DiscordChoices.sources, settings.stateSource) { value -> store.update { it.copy(stateSource = value) } } }
            item { SettingsSection("Images") }
            item { ChoiceChips("Grande image", DiscordChoices.images, settings.largeImage) { value -> store.update { it.copy(largeImage = value) } } }
            if (settings.largeImage == DiscordImage.CUSTOM) {
                item { SavedField("Lien de la grande image", settings.largeImageUrl) { value -> store.update { it.copy(largeImageUrl = value) } } }
            }
            item { ChoiceChips("Texte de la grande image", DiscordChoices.largeTexts, settings.largeText) { value -> store.update { it.copy(largeText = value) } } }
            if (settings.largeText == DiscordSource.CUSTOM) {
                item { SavedField("Texte libre", settings.largeTextCustom) { value -> store.update { it.copy(largeTextCustom = value) } } }
            }
            item { ChoiceChips("Petite image", DiscordChoices.images, settings.smallImage) { value -> store.update { it.copy(smallImage = value) } } }
            if (settings.smallImage == DiscordImage.CUSTOM) {
                item { SavedField("Lien de la petite image", settings.smallImageUrl) { value -> store.update { it.copy(smallImageUrl = value) } } }
            }
            if (settings.showButtons) {
                item { ButtonEditor("Bouton 1", settings.button1) { value -> store.update { it.copy(button1 = value) } } }
                item { ButtonEditor("Bouton 2", settings.button2) { value -> store.update { it.copy(button2 = value) } } }
            }
            item {
                OutlinedButton(
                    onClick = { store.update { DiscordSettings(account = it.account, enabled = it.enabled) } },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                ) { Text("Remettre la présentation d'origine") }
            }
            item {
                OutlinedButton(
                    onClick = store::logout,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                ) { Text("Se déconnecter de Discord") }
            }
        }
    }
}

@Composable
internal fun <T> ChoiceChips(
    title: String,
    choices: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            choices.forEach { (value, label) ->
                FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(label) })
            }
        }
    }
}

@Composable
internal fun SavedField(
    label: String,
    value: String,
    onSave: (String) -> Unit,
) {
    var draft by remember(value) { mutableStateOf(value) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it.take(256) },
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { onSave(draft.trim()) }, enabled = draft.trim() != value) { Text("OK") }
    }
}

@Composable
private fun ButtonEditor(
    title: String,
    button: DiscordButton,
    onChange: (DiscordButton) -> Unit,
) {
    Column {
        SettingsSection(title)
        SwitchRow("Afficher ce bouton", button.label.ifBlank { "Sans texte" }, button.enabled) { onChange(button.copy(enabled = it)) }
        if (button.enabled) {
            SavedField("Texte du bouton", button.label) { onChange(button.copy(label = it.take(32))) }
            ChoiceChips("Ouvre", DiscordChoices.links, button.link) { onChange(button.copy(link = it)) }
            if (button.link == DiscordLink.CUSTOM) SavedField("Lien du bouton", button.customUrl) { onChange(button.copy(customUrl = it)) }
        }
    }
}
