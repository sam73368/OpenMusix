/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.equalizer.Equalizer
import moe.rukamori.archivetune.shared.equalizer.EqualizerStore
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.ui.Navigator
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Clock

@Composable
fun EqualizerScreen(
    navigator: Navigator,
    contentPadding: PaddingValues,
) {
    val store = EqualizerStore.shared
    val settings by store.settings.collectAsState()
    val karaoke = LocalSettings.current.settings.collectAsState().value.karaoke
    val profiles by store.profiles.collectAsState()
    val gains = Equalizer.normalizedGains(settings.gainsDb)
    var naming by remember { mutableStateOf(false) }
    var profileName by remember { mutableStateOf("") }
    SettingsLayout("Égaliseur", navigator::back, contentPadding) {
        settingsGroup {
            row {
                SwitchRow(
                    title = "Activer l'égaliseur",
                    subtitle = if (karaoke) "En pause pendant le mode karaoké. Tes réglages reviennent quand tu le désactives." else "S'applique à YouTube Music, Plex et aux téléchargements. Les radios en direct ne passent pas par l'égaliseur.",
                    checked = settings.enabled,
                    onChange = { value -> store.update { it.copy(enabled = value) } },
                )
            }
        }
        item { SettingsSection("Préréglages") }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Equalizer.presets, key = { it.id }) { preset ->
                    FilterChip(selected = settings.presetId == preset.id, onClick = { store.applyPreset(preset.id) }, label = { Text(preset.name) })
                }
                items(profiles, key = { "profile-" + it.id }) { profile ->
                    FilterChip(selected = settings.presetId == profile.id, onClick = { store.applyPreset(profile.id) }, label = { Text(profile.name) })
                }
            }
        }
        item { SettingsSection("Bandes") }
        Equalizer.frequencies.forEachIndexed { index, hz ->
            item(key = "band-$hz") {
                LevelRow(
                    label = Equalizer.frequencyLabel(hz) + " Hz",
                    value = gains[index],
                    range = Equalizer.MIN_DB..Equalizer.MAX_DB,
                    valueLabel = formatDb(gains[index]),
                    onChange = { store.setBand(index, it.snap()) },
                )
            }
        }
        item { SettingsSection("Réglages") }
        item {
            LevelRow(
                label = "Gain",
                value = settings.preampDb,
                range = -12f..12f,
                valueLabel = formatDb(settings.preampDb),
                onChange = { value -> store.update { it.copy(preampDb = value.snap()) } },
            )
        }
        item {
            LevelRow(
                label = "Basses",
                value = settings.bassBoost.toFloat(),
                range = 0f..100f,
                valueLabel = "${settings.bassBoost} %",
                onChange = { value -> store.update { it.copy(bassBoost = value.roundToInt(), enabled = true) } },
            )
        }
        item {
            LevelRow(
                label = "Balance",
                value = settings.balance,
                range = -1f..1f,
                valueLabel =
                    when {
                        abs(settings.balance) < 0.05f -> "Centre"
                        settings.balance < 0 -> "G ${(-settings.balance * 100).roundToInt()} %"
                        else -> "D ${(settings.balance * 100).roundToInt()} %"
                    },
                onChange = { value -> store.update { it.copy(balance = if (abs(value) < 0.05f) 0f else value) } },
            )
        }
        settingsGroup {
            row {
                SwitchRow(
                    title = "Éviter la saturation",
                    subtitle = "Baisse un peu le volume quand des bandes sont montées, pour que le son ne grésille pas.",
                    checked = settings.autoHeadroom,
                    onChange = { value -> store.update { it.copy(autoHeadroom = value) } },
                )
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = {
                    profileName = ""
                    naming = true
                }) { Text("Enregistrer ce réglage") }
                OutlinedButton(onClick = { store.applyPreset(Equalizer.FLAT) }) { Text("Réinitialiser") }
            }
        }
        val custom = profiles.firstOrNull { it.id == settings.presetId }
        if (custom != null) {
            settingsGroup {
                row { ActionRow("Supprimer « ${custom.name} »", "Retire ce réglage de la liste.") { store.deleteProfile(custom.id) } }
            }
        }
    }
    if (naming) {
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("Nom du réglage") },
            text = { OutlinedTextField(profileName, { profileName = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    store.saveProfile("profile:" + Clock.System.now().toEpochMilliseconds(), profileName)
                    naming = false
                }) { Text("Enregistrer") }
            },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Annuler") } },
        )
    }
}

private fun Float.snap(): Float = (this * 2f).roundToInt() / 2f

private fun formatDb(value: Float): String {
    val tenths = (value * 10).roundToInt()
    val sign = if (tenths > 0) "+" else if (tenths < 0) "−" else ""
    val absolute = abs(tenths)
    val text = if (absolute % 10 == 0) "${absolute / 10}" else "${absolute / 10},${absolute % 10}"
    return "$sign$text dB"
}

@Composable
private fun LevelRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    onChange: (Float) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(76.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(valueLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.weight(1f),
        )
    }
}
