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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.shared.alarm.AlarmStore
import moe.rukamori.archivetune.shared.alarm.MusicAlarm
import moe.rukamori.archivetune.shared.alarm.MusicAlarms
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.platform.AlarmCallback
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.Thumbnail

private fun schedule(
    platform: PlatformServices,
    alarm: MusicAlarm,
    done: (String?) -> Unit,
) {
    if (!alarm.enabled) {
        platform.cancelAlarm(alarm.id)
        done(null)
        return
    }
    platform.scheduleAlarm(
        alarm.id,
        alarm.hour,
        alarm.minute,
        alarm.weekdays.toIntArray(),
        alarm.title,
        alarm.song?.id,
        object : AlarmCallback {
            override fun onResult(error: String?) = done(error)
        },
    )
}

@Composable
fun AlarmsScreen(
    navigator: Navigator,
    platform: PlatformServices,
    contentPadding: PaddingValues,
) {
    val store = AlarmStore.shared
    val alarms by store.alarms.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    val supported = remember { platform.alarmsSupported() }
    LazyColumn(contentPadding = contentPadding) {
        item {
            ScreenHeader(title = "Réveils musicaux", onBack = navigator::back) {
                if (supported) {
                    IconButton(onClick = { navigator.push(Screen.AlarmEditor(null)) }) { Icon(AppIcons.Add, contentDescription = "Nouveau réveil") }
                }
            }
        }
        item {
            Text(
                if (supported) {
                    "Le réveil sonne comme celui de l'horloge, même en silencieux. La sonnerie est le début de la chanson si elle est téléchargée. Touche « Écouter » pour ouvrir OpenMusix et lancer la chanson en entier, puis la radio."
                } else {
                    "Les réveils musicaux demandent iOS 26 ou plus récent. Mets ton iPhone à jour pour les utiliser."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        error?.let { message ->
            item { Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
        }
        if (supported && alarms.isEmpty()) {
            item { EmptyText("Aucun réveil. Touche + pour en créer un.") }
        }
        items(alarms, key = { it.id }) { alarm ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable(enabled = supported) { navigator.push(Screen.AlarmEditor(alarm.id)) }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        alarm.timeLabel,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Light,
                        color = if (alarm.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        listOf(alarm.daysLabel, alarm.song?.title ?: "Mes favoris au hasard").joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Switch(
                    checked = alarm.enabled,
                    enabled = supported,
                    onCheckedChange = { value ->
                        val updated = alarm.copy(enabled = value)
                        store.save(updated)
                        schedule(platform, updated) { failure ->
                            error = failure
                            if (failure != null) store.save(updated.copy(enabled = false))
                        }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmEditorScreen(
    screen: Screen.AlarmEditor,
    navigator: Navigator,
    platform: PlatformServices,
    contentPadding: PaddingValues,
) {
    val store = AlarmStore.shared
    val existing = remember(screen.id) { screen.id?.let(store::alarm) }
    var alarm by remember { mutableStateOf(existing ?: MusicAlarm(id = MusicAlarms.newId())) }
    val time = rememberTimePickerState(initialHour = alarm.hour, initialMinute = alarm.minute, is24Hour = true)
    var choosing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val liked by LocalLibrary.current.data.collectAsState()
    val downloaded by LocalDownloads.current.songs.collectAsState()
    val candidates: List<SavedSong> =
        remember(liked.likedSongs, downloaded) { (downloaded + liked.likedSongs).distinctBy { it.id } }
    val downloadedIds = downloaded.map { it.id }.toSet()
    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = if (existing == null) "Nouveau réveil" else "Modifier le réveil", onBack = navigator::back) }
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
                TimeInput(state = time)
            }
        }
        item {
            Column {
            Text("Répéter", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                MusicAlarms.dayLetters.forEachIndexed { index, letter ->
                    val day = index + 1
                    FilterChip(
                        selected = day in alarm.weekdays,
                        onClick = {
                            alarm = alarm.copy(weekdays = if (day in alarm.weekdays) alarm.weekdays - day else (alarm.weekdays + day).sorted())
                        },
                        label = { Text(letter) },
                    )
                }
            }
            }
        }
        item {
            OutlinedTextField(
                value = alarm.label,
                onValueChange = { alarm = alarm.copy(label = it) },
                label = { Text("Nom (facultatif)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { choosing = !choosing }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Chanson", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        alarm.song?.let { song -> song.title + if (song.id in downloadedIds) " (téléchargée : sonnerie)" else "" } ?: "Mes favoris au hasard",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(AppIcons.ChevronRight, contentDescription = null)
            }
        }
        if (choosing) {
            item {
                Text(
                    "Choisis parmi tes téléchargements et tes favoris. Une chanson téléchargée sert aussi de sonnerie.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable {
                        alarm = alarm.copy(song = null)
                        choosing = false
                    }.padding(horizontal = 16.dp, vertical = 10.dp),
                ) { Text("Mes favoris au hasard", style = MaterialTheme.typography.bodyLarge) }
            }
            items(candidates, key = { "pick-" + it.id }) { song ->
                Row(
                    modifier =
                        Modifier.fillMaxWidth().clickable {
                            alarm = alarm.copy(song = song)
                            choosing = false
                        }.padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Thumbnail(song.thumbnail, 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(song.artists.joinToString { it.name }.takeIf { it.isNotBlank() }, if (song.id in downloadedIds) "téléchargée" else null).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        item {
            SwitchRow(
                title = "Continuer avec la radio",
                subtitle = "Après la chanson, enchaîner avec des titres semblables.",
                checked = alarm.continueWithRadio,
                onChange = { value -> alarm = alarm.copy(continueWithRadio = value) },
            )
        }
        error?.let { message ->
            item { Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp)) }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = {
                    val saved = alarm.copy(hour = time.hour, minute = time.minute, enabled = true)
                    store.save(saved)
                    schedule(platform, saved) { failure ->
                        if (failure == null) {
                            navigator.back()
                        } else {
                            error = failure
                            store.save(saved.copy(enabled = false))
                        }
                    }
                }) { Text("Enregistrer") }
                if (existing != null) {
                    OutlinedButton(onClick = {
                        platform.cancelAlarm(existing.id)
                        store.delete(existing.id)
                        navigator.back()
                    }) { Text("Supprimer") }
                }
            }
        }
    }
}
