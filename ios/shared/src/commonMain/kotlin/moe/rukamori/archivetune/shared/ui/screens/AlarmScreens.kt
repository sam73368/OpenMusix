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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.time.Clock
import moe.rukamori.archivetune.shared.alarm.AlarmSource
import moe.rukamori.archivetune.shared.alarm.AlarmStore
import moe.rukamori.archivetune.shared.alarm.MusicAlarm
import moe.rukamori.archivetune.shared.alarm.MusicAlarms
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.platform.AlarmCallback
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.podcast.PodcastLibrary
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.OpenMusixCyan
import moe.rukamori.archivetune.shared.ui.OpenMusixPink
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
        alarm.song?.id?.takeIf { alarm.source == AlarmSource.SONG },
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
            }
        }
        item { NextAlarmCard(alarms, supported) { navigator.push(Screen.AlarmEditor(null)) } }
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
            item { EmptyText("Aucun réveil musical pour l'instant. Crées-en un pour te réveiller avec les chansons que tu aimes.") }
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
                        listOf(alarm.daysLabel, alarm.sourceLabel).joinToString(" · "),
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

private val startChoices = listOf(0 to "Depuis le début") + listOf(5, 10, 15, 20, 30, 45, 60, 90).map { it to "Après $it s" }

private val AlarmGlow = Brush.linearGradient(listOf(Color(0xFF0B2A33), Color(0xFF10121F), Color(0xFF3A1026)))
private val AlarmEdge = Brush.linearGradient(listOf(OpenMusixCyan.copy(alpha = 0.7f), OpenMusixPink.copy(alpha = 0.7f)))

@Composable
private fun NextAlarmCard(
    alarms: List<MusicAlarm>,
    supported: Boolean,
    onNew: () -> Unit,
) {
    val now = Clock.System.now().epochSeconds + PodcastLibrary.utcOffsetSec()
    val next = alarms.filter { it.enabled }.minByOrNull { MusicAlarms.minutesUntil(it, now) }
    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AlarmGlow)
            .border(1.dp, AlarmEdge, RoundedCornerShape(28.dp))
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.Alarm, contentDescription = null, tint = OpenMusixCyan, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text("Prochain réveil", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
        }
        Text(
            next?.timeLabel ?: "Aucun réveil prévu",
            style = if (next == null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            modifier = Modifier.padding(top = 10.dp),
        )
        next?.let {
            Text(
                "Sonne dans ${MusicAlarms.untilText(MusicAlarms.minutesUntil(it, now))} · ${it.sourceLabel}",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Button(onClick = onNew, enabled = supported, modifier = Modifier.padding(top = 16.dp).fillMaxWidth()) {
            Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Nouveau réveil")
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
            Column(Modifier.padding(16.dp).clip(RoundedCornerShape(28.dp)).background(AlarmGlow).border(1.dp, AlarmEdge, RoundedCornerShape(28.dp))) {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
                TimeInput(state = time)
            }
            Text(
                "Sonne dans ${MusicAlarms.untilText(MusicAlarms.minutesUntil(alarm.copy(hour = time.hour, minute = time.minute), Clock.System.now().epochSeconds + PodcastLibrary.utcOffsetSec()))}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
            )
            }
        }
        item {
            Column {
            Text("Répéter", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (listOf(7) + (1..6)).forEach { day ->
                    val letter = MusicAlarms.dayLetters[day - 1]
                    FilterChip(
                        selected = day in alarm.weekdays,
                        onClick = {
                            alarm = alarm.copy(weekdays = if (day in alarm.weekdays) alarm.weekdays - day else (alarm.weekdays + day).sorted())
                        },
                        label = { Text(letter) },
                    )
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Une fois" to emptyList(), "En semaine" to (1..5).toList(), "La fin de semaine" to listOf(6, 7), "Tous les jours" to (1..7).toList()).forEach { (label, days) ->
                    FilterChip(selected = alarm.weekdays == days, onClick = { alarm = alarm.copy(weekdays = days) }, label = { Text(label) })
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
                    Text("Musique", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        alarm.sourceLabel + if (alarm.source == AlarmSource.SONG && alarm.song?.id in downloadedIds) " (téléchargée : sonnerie)" else "",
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
            val sources =
                listOf(MusicAlarm(alarm.id, source = AlarmSource.LIKED, shuffle = false).sourceLabel to alarm.copy(song = null, source = AlarmSource.LIKED)) +
                    listOf("Mes téléchargements" to alarm.copy(song = null, source = AlarmSource.DOWNLOADS)) +
                    liked.ownPlaylists.map { it.name to alarm.copy(song = null, source = AlarmSource.PLAYLIST, playlistId = it.id, playlistName = it.name) }
            itemsIndexed(sources, key = { index, _ -> "source-$index" }) { _, (label, choice) ->
                Row(
                    modifier = Modifier.fillMaxWidth().clickable {
                        alarm = choice
                        choosing = false
                    }.padding(horizontal = 16.dp, vertical = 10.dp),
                ) { Text(label, style = MaterialTheme.typography.bodyLarge) }
            }
            items(candidates, key = { "pick-" + it.id }) { song ->
                Row(
                    modifier =
                        Modifier.fillMaxWidth().clickable {
                            alarm = alarm.copy(song = song, source = AlarmSource.SONG)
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
        if (alarm.source != AlarmSource.SONG) {
            item {
                SwitchRow("Lecture aléatoire", "Commence par une chanson différente chaque matin.", alarm.shuffle) { value -> alarm = alarm.copy(shuffle = value) }
            }
        }
        item {
            ChoiceRow("Position de départ", "Sauter l'intro de la première chanson", startChoices, alarm.startSeconds) { value -> alarm = alarm.copy(startSeconds = value) }
        }
        item {
            SwitchRow("Secours hors ligne", "Sans internet, joue plutôt tes chansons téléchargées.", alarm.offlineFallback) { value -> alarm = alarm.copy(offlineFallback = value) }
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
