/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.smart.LikedFilter
import moe.rukamori.archivetune.shared.smart.PlayFilter
import moe.rukamori.archivetune.shared.smart.SmartPlaylistStore
import moe.rukamori.archivetune.shared.smart.SmartPlaylists
import moe.rukamori.archivetune.shared.smart.SmartRule
import moe.rukamori.archivetune.shared.smart.SmartSort
import moe.rukamori.archivetune.shared.stats.LocalStats
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.currentSongIdState
import kotlin.time.Clock

internal fun LazyListScope.smartPlaylistList(navigator: Navigator) {
    item {
        Text(
            "Ces playlists sont recalculées à chaque ouverture, à partir de tes favoris, tes téléchargements et ton historique d'écoute. Crée les tiennes avec le bouton +.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
    item { SmartListContent(navigator) }
}

@Composable
private fun SmartListContent(navigator: Navigator) {
    val store = SmartPlaylistStore.shared
    val custom by store.custom.collectAsState()
    Column {
        (SmartPlaylists.presets + custom).forEach { rule ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { navigator.push(Screen.SmartPlaylist(rule.id)) }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AppIcons.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(rule.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        rule.description.ifEmpty { "Règles personnalisées" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().clickable { navigator.push(Screen.SmartPlaylistEditor(null)) }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Text("Créer une playlist intelligente", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun SmartPlaylistScreen(
    screen: Screen.SmartPlaylist,
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val store = SmartPlaylistStore.shared
    val custom by store.custom.collectAsState()
    val rule = (SmartPlaylists.presets + custom).firstOrNull { it.id == screen.id }
    val library by LocalLibrary.current.data.collectAsState()
    val downloaded by LocalDownloads.current.songs.collectAsState()
    val stats by LocalStats.current.data.collectAsState()
    val currentId = player.currentSongIdState()
    val songs: List<SavedSong> =
        remember(rule, library.likedSongs, downloaded, stats.events) {
            if (rule == null) {
                emptyList()
            } else {
                SmartPlaylists.evaluate(
                    rule,
                    SmartPlaylists.library(library.likedSongs, downloaded),
                    SmartPlaylists.stats(stats.events),
                    Clock.System.now().toEpochMilliseconds(),
                )
            }
        }
    LazyColumn(contentPadding = contentPadding) {
        item {
            ScreenHeader(title = rule?.name ?: "Playlist intelligente", onBack = navigator::back) {
                if (rule != null && !rule.preset) {
                    IconButton(onClick = { navigator.push(Screen.SmartPlaylistEditor(rule.id)) }) {
                        Icon(AppIcons.Edit, contentDescription = "Modifier")
                    }
                }
            }
        }
        if (rule != null && rule.description.isNotEmpty()) {
            item {
                Text(
                    rule.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
        songSection(
            songs = songs,
            currentId = currentId,
            title = rule?.name ?: "Playlist intelligente",
            empty = "Aucun titre ne correspond à ces règles pour l'instant.",
            player = player,
        )
    }
}

private val dayChoices = listOf(0, 7, 30, 90, 180, 365)
private val playChoices = listOf(0, 2, 5, 10, 20)
private val limitChoices = listOf(0, 25, 50, 100, 200)

@Composable
fun SmartPlaylistEditorScreen(
    screen: Screen.SmartPlaylistEditor,
    navigator: Navigator,
    contentPadding: PaddingValues,
) {
    val store = SmartPlaylistStore.shared
    val existing = screen.id?.let { id -> store.custom.value.firstOrNull { it.id == id } }
    var rule by remember {
        mutableStateOf(existing ?: SmartRule(id = "custom_" + Clock.System.now().toEpochMilliseconds(), name = ""))
    }
    var confirmDelete by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = "Playlist intelligente", onBack = navigator::back) }
        item {
            OutlinedTextField(
                value = rule.name,
                onValueChange = {
                    rule = rule.copy(name = it)
                },
                label = { Text("Nom") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        }
        choiceRow("Aimés", LikedFilter.entries, rule.liked, { it.label }) { rule = rule.copy(liked = it) }
        choiceRow("Écoute", PlayFilter.entries, rule.plays, { it.label }) { rule = rule.copy(plays = it) }
        choiceRow("Pas écoutés depuis au moins", dayChoices, rule.idleDays, ::daysLabel) { rule = rule.copy(idleDays = it) }
        choiceRow("Écoutés au moins (fois)", playChoices, rule.minPlays, { if (it == 0) "Désactivé" else "$it" }) { rule = rule.copy(minPlays = it) }
        choiceRow("Ajoutés ces derniers", dayChoices, rule.addedWithinDays, ::daysLabel) { rule = rule.copy(addedWithinDays = it) }
        choiceRow("Ordre", SmartSort.entries, rule.sort, { it.label }) { rule = rule.copy(sort = it) }
        choiceRow("Nombre maximum de titres", limitChoices, rule.limit, { if (it == 0) "Sans limite" else "$it" }) { rule = rule.copy(limit = it) }
        item {
            SwitchRow(
                title = "Inclure les titres explicites",
                subtitle = "Décoche pour une playlist sans titres explicites.",
                checked = rule.allowExplicit,
                onChange = { value -> rule = rule.copy(allowExplicit = value) },
            )
        }
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = {
                    store.save(rule)
                    navigator.back()
                }) { Text("Enregistrer") }
                if (existing != null) {
                    OutlinedButton(onClick = { confirmDelete = true }) { Text("Supprimer") }
                }
            }
        }
    }
    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Supprimer cette playlist intelligente ?") },
            confirmButton = {
                TextButton(onClick = {
                    store.delete(existing.id)
                    confirmDelete = false
                    navigator.back()
                    navigator.back()
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annuler") } },
        )
    }
}

private fun daysLabel(days: Int): String = if (days == 0) "Désactivé" else "$days jours"

private fun <T> LazyListScope.choiceRow(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    item {
        Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(options) { option ->
                    FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(label(option)) })
                }
            }
        }
    }
}
