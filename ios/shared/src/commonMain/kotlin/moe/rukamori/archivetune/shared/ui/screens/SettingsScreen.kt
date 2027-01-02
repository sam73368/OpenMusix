/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.catalog.TextFold
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.LocalBarsCompact
import moe.rukamori.archivetune.shared.ui.LocalBarsHeight
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.SettingsPage

private class SettingsEntry(
    val icon: ImageVector,
    val color: Long,
    val title: String,
    val subtitle: String,
    val screen: Screen,
    val keywords: String = "",
)

private fun page(page: SettingsPage) = Screen.SettingsSection(page)

private val groups: List<Pair<String?, List<SettingsEntry>>> =
    listOf(
        null to
            listOf(
                SettingsEntry(AppIcons.Account, 0xFF4285F4, "Compte", "Se connecter et gérer la synchronisation du compte", page(SettingsPage.ACCOUNT), "youtube google plex connexion"),
                SettingsEntry(AppIcons.BarChart, 0xFFEC407A, "Statistiques d'écoute", "Vos titres, artistes préférés et votre historique d'écoute", Screen.Stats, "année temps"),
            ),
        "Personnalisation" to
            listOf(
                SettingsEntry(AppIcons.Palette, 0xFFAB47BC, "Apparence", "Thèmes, mise en page et styles visuels", page(SettingsPage.APPEARANCE), "couleur sombre noir lecteur style curseur taille échelle onglet vues minimal"),
            ),
        "Écoute" to
            listOf(
                SettingsEntry(AppIcons.PlaylistPlay, 0xFFEF5350, "Lecteur et audio", "Comportement audio, fondu enchaîné et lecture en arrière-plan", page(SettingsPage.PLAYBACK), "égaliseur automix silence sponsorblock voiture file aléatoire radio balayer canvas pochette animée données plex"),
                SettingsEntry(AppIcons.Alarm, 0xFFFFB547, "Réveils musicaux", "Se réveiller avec ses chansons, playlists, artistes ou radios", Screen.Alarms, "alarme"),
                SettingsEntry(AppIcons.Lyrics, 0xFF42A5F5, "Paroles", "Fournisseurs de paroles, préchargement et traduction", Screen.LyricsSettings, "romanisation ia"),
                SettingsEntry(AppIcons.Language, 0xFFFFB300, "Contenu", "Langue, pays, contenu explicite et recherche", page(SettingsPage.CONTENT), "vidéos clips mon top"),
                SettingsEntry(AppIcons.Swipe, 0xFF78909C, "Comportement", "Historique et paramètres de confidentialité", page(SettingsPage.BEHAVIOR), "effacer verrou face id code"),
            ),
        "Connexions" to
            listOf(
                SettingsEntry(AppIcons.Integration, 0xFF7C4DFF, "Intégration", "Discord, Last.fm, Libre.fm et ListenBrainz", page(SettingsPage.INTEGRATION), "scrobble statut"),
            ),
        "Données" to
            listOf(
                SettingsEntry(AppIcons.Storage, 0xFF5C6BC0, "Stockage", "Cache, téléchargements et stockage hors ligne", page(SettingsPage.STORAGE), "images paroles vider espace"),
                SettingsEntry(AppIcons.Download, 0xFF66BB6A, "Téléchargements", "Gérer les titres téléchargés", page(SettingsPage.DOWNLOADS), "hors ligne stockage"),
                SettingsEntry(AppIcons.Backup, 0xFF8D6E63, "Sauvegarde & Restauration", "Exporter et récupérer vos données personnelles", Screen.Backup, "fichier"),
            ),
        "Application" to
            listOf(
                SettingsEntry(AppIcons.Refresh, 0xFF26A69A, "Mises à jour", "Version, signature et SideStore", page(SettingsPage.UPDATES), "sidestore version notes nouveautés"),
                SettingsEntry(AppIcons.Info, 0xFF29B6F6, "À propos", "Informations sur l'application, licences et contributeurs", page(SettingsPage.ABOUT), "code source github"),
            ),
    )

@Composable
fun SettingsScreen(
    navigator: Navigator,
    contentPadding: PaddingValues,
    platform: PlatformServices,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val scheme = MaterialTheme.colorScheme
    val shown =
        TextFold.fold(query).trim().let { wanted ->
            if (wanted.isEmpty()) {
                groups
            } else {
                groups.map { (title, entries) -> title to entries.filter { TextFold.fold("${it.title} ${it.subtitle} ${it.keywords}").contains(wanted) } }.filter { it.second.isNotEmpty() }
            }
        }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(top = contentPadding.calculateTopPadding(), bottom = contentPadding.calculateBottomPadding() + 72.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "title") {
                Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
                    Text("Paramètres", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
            }
            if (shown.isEmpty()) item { EmptyText("Aucun réglage trouvé.") }
            items(shown, key = { it.first ?: "account" }) { (title, entries) ->
                Column {
                    if (title != null) {
                        Text(
                            title,
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 24.dp, bottom = 6.dp),
                        )
                    }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp)).background(scheme.surfaceContainerHigh)) {
                        entries.forEachIndexed { index, entry ->
                            if (index > 0) HorizontalDivider(Modifier.padding(start = 58.dp), color = scheme.outlineVariant.copy(alpha = 0.4f))
                            EntryRow(entry, platform.appVersion().takeIf { entry.screen == Screen.SettingsSection(SettingsPage.UPDATES) }) { navigator.push(entry.screen) }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = !LocalBarsCompact.current || query.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBarsHeight.current + 10.dp),
        ) {
            FloatingSearchRow(
                value = query,
                onValueChange = { query = it },
                placeholder = "Rechercher dans les paramètres",
                onBack = navigator::back,
            )
        }
    }
}

@Composable
private fun EntryRow(
    entry: SettingsEntry,
    badge: String?,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Color(entry.color)), contentAlignment = Alignment.Center) {
            Icon(entry.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(entry.subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (badge != null) {
            Text(
                badge,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSecondaryContainer,
                modifier = Modifier.padding(start = 8.dp).clip(CircleShape).background(scheme.secondaryContainer).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Icon(AppIcons.NavigateNext, contentDescription = null, tint = scheme.onSurfaceVariant.copy(alpha = 0.55f), modifier = Modifier.padding(start = 8.dp).size(18.dp))
    }
}

@Composable
internal fun FloatingSearchRow(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onBack: () -> Unit,
    onSubmit: () -> Unit = {},
    onFocus: (Boolean) -> Unit = {},
    trailing: @Composable () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val glass = scheme.surfaceContainerHigh.copy(alpha = 0.96f)
    val edge = Color.White.copy(alpha = 0.08f)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(glass).border(1.dp, edge, CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
            Icon(AppIcons.Back, contentDescription = "Retour", tint = scheme.onSurface, modifier = Modifier.size(22.dp))
        }
        Row(
            Modifier.weight(1f).height(48.dp).clip(CircleShape).background(glass).border(1.dp, edge, CircleShape).padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.Search, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier.fillMaxWidth().onFocusChanged { onFocus(it.isFocused) },
                )
            }
            if (value.isNotEmpty()) {
                Box(Modifier.size(36.dp).clip(CircleShape).clickable { onValueChange("") }, contentAlignment = Alignment.Center) {
                    Icon(AppIcons.Close, contentDescription = "Effacer", tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
            trailing()
        }
    }
}
