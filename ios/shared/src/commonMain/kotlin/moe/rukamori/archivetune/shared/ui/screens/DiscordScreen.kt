/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
                SwitchRow("Boutons sur le profil", "« Listen on YouTube Music » et « Go to OpenMusix »", settings.showButtons) { value ->
                    store.update { it.copy(showButtons = value) }
                }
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
