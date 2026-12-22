/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.sponsorblock.SponsorBlock
import moe.rukamori.archivetune.shared.sponsorblock.SponsorBlockCategory
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.ScreenHeader

@Composable
fun SponsorBlockScreen(
    navigator: Navigator,
    contentPadding: PaddingValues,
) {
    val store = LocalSettings.current
    val settings by store.settings.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = "SponsorBlock", onBack = navigator::back) }
        item {
            Text(
                "Saute les passages sans musique signalés par la communauté SponsorBlock. L'app n'envoie que le début d'une empreinte de l'identifiant de la chanson.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        item {
            SwitchRow("Utiliser SponsorBlock", "Pour les chansons YouTube Music", settings.sponsorBlock) { value ->
                store.update { it.copy(sponsorBlock = value) }
            }
        }
        if (settings.sponsorBlock) {
            item { SettingsSection("Passages à sauter") }
            items(SponsorBlockCategory.entries) { category ->
                val checked = category.apiValue in settings.sponsorCategories
                SwitchRow(category.label, if (checked) "Sauté" else "Gardé", checked) { value ->
                    store.update {
                        val others = it.sponsorCategories - category.apiValue
                        it.copy(sponsorCategories = if (value) others + category.apiValue else others)
                    }
                }
            }
            item { SettingsSection("Serveur") }
            item {
                SavedField("Adresse du serveur", settings.sponsorApiUrl) { value ->
                    val url = SponsorBlock.normalizeApiUrl(value)
                    error = if (url == null) "Entre une adresse qui commence par https://." else null
                    if (url != null) store.update { it.copy(sponsorApiUrl = url) }
                }
            }
            error?.let { text ->
                item {
                    Text(
                        text,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}
