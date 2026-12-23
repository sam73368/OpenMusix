/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.theme.DarkMode
import moe.rukamori.archivetune.shared.theme.ThemeCatalog
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.Navigator

private data class ThemeChoice(
    val id: String,
    val name: String,
    val swatch: Brush,
    val dot: Color,
)

@Composable
fun ThemeScreen(
    navigator: Navigator,
    contentPadding: PaddingValues,
) {
    val store = LocalSettings.current
    val settings by store.settings.collectAsState()
    val darkMode = ThemeCatalog.darkMode(settings.darkMode)
    val choices =
        listOf(
            ThemeChoice(
                ThemeCatalog.OPENMUSIX,
                "OpenMusix",
                Brush.linearGradient(listOf(ThemeCatalog.openMusixCyan, ThemeCatalog.openMusixPink)),
                ThemeCatalog.openMusixCyan,
            ),
            ThemeChoice(
                ThemeCatalog.ARTWORK,
                "Couleur de la pochette",
                Brush.sweepGradient(listOf(Color(0xFFFF5F6D), Color(0xFFFFC371), Color(0xFF4FE3FF), Color(0xFFA98BFF), Color(0xFFFF5F6D))),
                Color.White,
            ),
        ) +
            ThemeCatalog.seeds.map { seed -> ThemeChoice(seed.id, seed.name, Brush.linearGradient(listOf(seed.color, seed.color)), seed.color) }
    val top = contentPadding.calculateTopPadding()
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(92.dp),
            contentPadding = PaddingValues(top = top + 64.dp, bottom = contentPadding.calculateBottomPadding() + 16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { SettingsSection("Mode") }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkMode.entries.forEach { mode ->
                        FilterChip(
                            selected = darkMode == mode,
                            onClick = { store.update { it.copy(darkMode = mode.name) } },
                            label = { Text(mode.label) },
                        )
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SwitchRow(
                    title = "Noir pur",
                    subtitle = "Fond entièrement noir en mode sombre (économise la batterie sur les écrans OLED).",
                    checked = settings.pureBlack,
                    onChange = { value -> store.update { it.copy(pureBlack = value) } },
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SwitchRow(
                    title = "Thème au hasard au démarrage",
                    subtitle = "Choisir une nouvelle couleur à chaque ouverture de l'app.",
                    checked = settings.randomThemeOnStartup,
                    onChange = { value -> store.update { it.copy(randomThemeOnStartup = value) } },
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) { SettingsSection("Couleurs") }
            items(choices, key = { it.id }) { choice ->
                ThemeTile(choice, selected = settings.themeId == choice.id) {
                    store.update { it.copy(themeId = choice.id) }
                }
            }
        }
        SettingsTopBar("Thème", navigator::back, top)
    }
}

@Composable
private fun ThemeTile(
    choice: ThemeChoice,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier =
                Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(choice.swatch)
                    .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape,
                    ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    AppIcons.Check,
                    contentDescription = null,
                    tint = if (choice.dot.luminance() > 0.5f) Color.Black else Color.White,
                )
            }
        }
        Text(
            choice.name,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp).fillMaxWidth(),
        )
    }
}
