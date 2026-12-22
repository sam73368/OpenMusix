/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.settings.PlayerBackdrop
import moe.rukamori.archivetune.shared.settings.PlayerDesign
import moe.rukamori.archivetune.shared.settings.SliderLook
import moe.rukamori.archivetune.shared.settings.backdrop
import moe.rukamori.archivetune.shared.settings.design
import moe.rukamori.archivetune.shared.settings.slider
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.ScreenHeader

@Composable
fun PlayerLookScreen(
    navigator: Navigator,
    contentPadding: PaddingValues,
) {
    val store = LocalSettings.current
    val settings by store.settings.collectAsState()
    val chosen = settings.design
    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = "Style du lecteur", onBack = navigator::back) }
        items(PlayerDesign.entries, key = { it.name }) { design ->
            Row(
                Modifier.fillMaxWidth().clickable { store.update { it.copy(playerDesign = design.name) } }.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = design == chosen, onClick = null, modifier = Modifier.padding(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(design.label, style = MaterialTheme.typography.bodyLarge)
                    Text(design.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (chosen == PlayerDesign.CINEMATIC) {
            item {
                ChoiceChips("Fond du lecteur", PlayerBackdrop.entries.map { it to it.label }, settings.backdrop) { value ->
                    store.update { it.copy(playerBackdrop = value.name) }
                }
            }
        }
        if (chosen == PlayerDesign.CINEMATIC || chosen == PlayerDesign.IMMERSIVE) {
            item {
                ChoiceChips("Curseur", SliderLook.entries.map { it to it.label }, settings.slider) { value ->
                    store.update { it.copy(sliderLook = value.name) }
                }
            }
        }
    }
}
