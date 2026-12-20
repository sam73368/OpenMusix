/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.alarm

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.alarm.AlarmArtistMode
import moe.rukamori.archivetune.alarm.AlarmChallenge
import moe.rukamori.archivetune.alarm.AlarmDismissMode
import moe.rukamori.archivetune.alarm.AlarmRingService
import moe.rukamori.archivetune.alarm.AlarmSongEnd
import moe.rukamori.archivetune.alarm.AlarmSource
import moe.rukamori.archivetune.alarm.AlarmSourceType
import moe.rukamori.archivetune.alarm.AlarmTimeoutAction
import moe.rukamori.archivetune.alarm.MusicAlarm
import moe.rukamori.archivetune.alarm.MusicAlarmScheduler
import moe.rukamori.archivetune.alarm.MusicAlarmStore
import moe.rukamori.archivetune.ui.component.ListPreference
import moe.rukamori.archivetune.ui.component.PreferenceEntry
import moe.rukamori.archivetune.ui.component.PreferenceGroup
import moe.rukamori.archivetune.ui.component.SegmentedPreference
import moe.rukamori.archivetune.ui.component.SwitchPreference
import java.time.format.TextStyle
import java.util.Locale

private val BrandCyan = Color(0xFF2FD8FF)
private val BrandPink = Color(0xFFFF4FA3)

fun newMusicAlarm(
    context: Context,
    source: AlarmSource? = null,
): MusicAlarm =
    MusicAlarm(
        id = MusicAlarmStore.newId(context),
        source = source ?: MusicAlarmStore.defaultSource(context).value,
        songEnd = AlarmSongEnd.CONTINUE_RADIO,
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicAlarmEditorDialog(
    initial: MusicAlarm,
    isNew: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var alarm by remember(initial.id) { mutableStateOf(initial) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showSourcePicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun save(andTest: Boolean = false) {
        val toSave = alarm.copy(enabled = true, snoozedUntil = 0L, snoozeCount = 0)
        MusicAlarmScheduler.save(context, toSave)
        toSave.nextTriggerMillis()?.let { trigger ->
            Toast.makeText(context, context.getString(R.string.alarm_saved_toast, formatTimeUntil(context, trigger)), Toast.LENGTH_LONG).show()
        }
        if (andTest) {
            ContextCompat.startForegroundService(context, AlarmRingService.ringIntent(context, toSave.id, test = true))
        }
        onDismiss()
    }

    if (showTimePicker) {
        val state = rememberTimePickerState(initialHour = alarm.hour, initialMinute = alarm.minute, is24Hour = android.text.format.DateFormat.is24HourFormat(context))
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    alarm = alarm.copy(hour = state.hour, minute = state.minute, skippedTrigger = 0L)
                    showTimePicker = false
                }) { Text(stringResource(android.R.string.ok), fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text(stringResource(android.R.string.cancel)) } },
            text = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state = state) } },
        )
    }

    if (showSourcePicker) {
        AlarmSourcePicker(
            onDismiss = { showSourcePicker = false },
            onPick = { picked ->
                alarm = alarm.copy(source = picked)
                showSourcePicker = false
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.alarm_delete_title)) },
            confirmButton = {
                TextButton(onClick = {
                    MusicAlarmScheduler.delete(context, alarm.id)
                    confirmDelete = false
                    onDismiss()
                }) { Text(stringResource(R.string.alarm_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(painterResource(R.drawable.close), contentDescription = stringResource(R.string.close))
                    }
                    Text(
                        text = stringResource(if (isNew) R.string.alarm_new else R.string.alarm_edit),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = { save() }, shape = CircleShape) {
                        Text(stringResource(R.string.alarm_save), fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(8.dp))
                }

                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 32.dp),
                ) {
                    TimeHeader(alarm = alarm, onClick = { showTimePicker = true })
                    DaysRow(alarm = alarm, onChange = { alarm = it.copy(skippedTrigger = 0L) })
                    OutlinedTextField(
                        value = alarm.label,
                        onValueChange = { alarm = alarm.copy(label = it.take(60)) },
                        singleLine = true,
                        label = { Text(stringResource(R.string.alarm_label)) },
                        placeholder = { Text(stringResource(R.string.alarm_label_hint)) },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    )

                    MusicSection(alarm = alarm, onChange = { alarm = it }, onPickSource = { showSourcePicker = true })
                    SoundSection(alarm = alarm, onChange = { alarm = it })
                    SnoozeSection(alarm = alarm, onChange = { alarm = it })

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        FilledTonalButton(onClick = { save(andTest = true) }, modifier = Modifier.weight(1f), shape = CircleShape) {
                            Icon(painterResource(R.drawable.play), null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.alarm_save_and_test))
                        }
                        if (!isNew) {
                            OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.weight(1f), shape = CircleShape) {
                                Icon(painterResource(R.drawable.delete), null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.alarm_delete))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeHeader(
    alarm: MusicAlarm,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val trigger = alarm.copy(enabled = true, snoozedUntil = 0L).nextTriggerMillis()
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(BrandCyan.copy(alpha = 0.22f), BrandPink.copy(alpha = 0.22f))))
                .border(1.dp, Brush.linearGradient(listOf(BrandCyan, BrandPink)), RoundedCornerShape(28.dp))
                .clickable(onClick = onClick)
                .padding(vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = formatAlarmTime(context, alarm.hour, alarm.minute),
            fontSize = 64.sp,
            fontWeight = FontWeight.Light,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text =
                trigger?.let { stringResource(R.string.alarm_rings_in, formatTimeUntil(context, it)) }
                    ?: stringResource(R.string.alarm_tap_to_change_time),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DaysRow(
    alarm: MusicAlarm,
    onChange: (MusicAlarm) -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            orderedWeekDays().forEach { day ->
                val on = alarm.ringsOn(day)
                Box(
                    modifier =
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { onChange(alarm.withDay(day, !on)) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = day.getDisplayName(TextStyle.NARROW, Locale.getDefault()).uppercase(Locale.getDefault()),
                        color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                0 to R.string.alarm_days_once,
                MusicAlarm.WEEKDAYS to R.string.alarm_days_weekdays,
                MusicAlarm.WEEKEND to R.string.alarm_days_weekend,
                MusicAlarm.EVERY_DAY to R.string.alarm_days_every_day,
            ).forEach { (mask, label) ->
                AssistChip(
                    onClick = { onChange(alarm.copy(days = mask)) },
                    label = { Text(stringResource(label)) },
                    leadingIcon =
                        if (alarm.days == mask) {
                            { Icon(painterResource(R.drawable.check), null, modifier = Modifier.size(16.dp)) }
                        } else {
                            null
                        },
                )
            }
        }
    }
}

@Composable
private fun MusicSection(
    alarm: MusicAlarm,
    onChange: (MusicAlarm) -> Unit,
    onPickSource: () -> Unit,
) {
    val type = alarm.source.type
    val isList =
        type in
            setOf(
                AlarmSourceType.PLAYLIST,
                AlarmSourceType.ONLINE_PLAYLIST,
                AlarmSourceType.ALBUM,
                AlarmSourceType.LIKED,
                AlarmSourceType.DOWNLOADED,
                AlarmSourceType.QUICK_PICKS,
                AlarmSourceType.SEARCH,
            )
    val isLive = type == AlarmSourceType.RADIO || alarm.source.id.startsWith("omradio:")
    PreferenceGroup(title = stringResource(R.string.alarm_section_music), modifier = Modifier.padding(top = 8.dp)) {
        item {
            PreferenceEntry(
                title = {
                    Text(
                        text = alarm.source.displayTitle(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                description =
                    listOfNotNull(type.label(), alarm.source.subtitle?.takeIf { it.isNotBlank() && it != alarm.source.title })
                        .joinToString(" · "),
                icon = { AlarmSourceThumbnail(source = alarm.source, size = 44) },
                trailingContent = { Text(stringResource(R.string.alarm_change), color = MaterialTheme.colorScheme.primary) },
                onClick = onPickSource,
            )
        }
        item(visible = isList) {
            SwitchPreference(
                title = { Text(stringResource(R.string.alarm_shuffle)) },
                icon = { Icon(painterResource(R.drawable.shuffle), null) },
                checked = alarm.shuffle,
                onCheckedChange = { onChange(alarm.copy(shuffle = it)) },
            )
        }
        item(visible = isList && !alarm.shuffle) {
            SwitchPreference(
                title = { Text(stringResource(R.string.alarm_random_start)) },
                description = stringResource(R.string.alarm_random_start_desc),
                icon = { Icon(painterResource(R.drawable.playlist_play), null) },
                checked = alarm.randomStart,
                onCheckedChange = { onChange(alarm.copy(randomStart = it)) },
            )
        }
        item(visible = type == AlarmSourceType.ARTIST) {
            SegmentedPreference(
                title = { Text(stringResource(R.string.alarm_artist_mode)) },
                icon = { Icon(painterResource(R.drawable.artist), null) },
                selectedValue = alarm.artistMode,
                values = AlarmArtistMode.entries,
                valueText = { mode ->
                    stringResource(
                        when (mode) {
                            AlarmArtistMode.TOP_SONGS -> R.string.alarm_artist_top
                            AlarmArtistMode.SHUFFLE -> R.string.alarm_artist_shuffle
                            AlarmArtistMode.RADIO -> R.string.alarm_artist_radio
                        },
                    )
                },
                onValueSelected = { onChange(alarm.copy(artistMode = it)) },
            )
        }
        item(visible = type == AlarmSourceType.SONG && !isLive) {
            SegmentedPreference(
                title = { Text(stringResource(R.string.alarm_song_end)) },
                icon = { Icon(painterResource(R.drawable.repeat), null) },
                selectedValue = alarm.songEnd,
                values = AlarmSongEnd.entries,
                valueText = { end ->
                    stringResource(
                        when (end) {
                            AlarmSongEnd.CONTINUE_RADIO -> R.string.alarm_song_end_radio
                            AlarmSongEnd.REPEAT -> R.string.alarm_song_end_repeat
                            AlarmSongEnd.STOP -> R.string.alarm_song_end_stop
                        },
                    )
                },
                onValueSelected = { onChange(alarm.copy(songEnd = it)) },
            )
        }
        item(visible = !isLive && type != AlarmSourceType.RESUME) {
            ListPreference(
                title = { Text(stringResource(R.string.alarm_start_offset)) },
                description = stringResource(R.string.alarm_start_offset_desc),
                icon = { Icon(painterResource(R.drawable.timer), null) },
                selectedValue = alarm.startOffsetSec,
                values = listOf(0, 10, 20, 30, 45, 60, 90, 120),
                valueText = { seconds -> if (seconds == 0) stringResource(R.string.alarm_from_start) else stringResource(R.string.alarm_seconds, seconds) },
                onValueSelected = { onChange(alarm.copy(startOffsetSec = it)) },
            )
        }
        item {
            SwitchPreference(
                title = { Text(stringResource(R.string.alarm_offline_fallback)) },
                description = stringResource(R.string.alarm_offline_fallback_desc),
                icon = { Icon(painterResource(R.drawable.download), null) },
                checked = alarm.offlineFallback,
                onCheckedChange = { onChange(alarm.copy(offlineFallback = it)) },
            )
        }
        item {
            SwitchPreference(
                title = { Text(stringResource(R.string.alarm_backup_tone)) },
                description = stringResource(R.string.alarm_backup_tone_desc),
                icon = { Icon(painterResource(R.drawable.alarm), null) },
                checked = alarm.backupTone,
                onCheckedChange = { onChange(alarm.copy(backupTone = it)) },
            )
        }
    }
}

@Composable
private fun SoundSection(
    alarm: MusicAlarm,
    onChange: (MusicAlarm) -> Unit,
) {
    PreferenceGroup(title = stringResource(R.string.alarm_section_sound), modifier = Modifier.padding(top = 8.dp)) {
        item {
            PreferenceEntry(
                title = { Text(stringResource(R.string.alarm_volume)) },
                description =
                    if (alarm.volumePercent == 0) {
                        stringResource(R.string.alarm_volume_unchanged)
                    } else {
                        stringResource(R.string.alarm_volume_value, alarm.volumePercent)
                    },
                icon = { Icon(painterResource(R.drawable.volume_up), null) },
                content = {
                    Slider(
                        value = alarm.volumePercent.toFloat(),
                        onValueChange = { onChange(alarm.copy(volumePercent = (it / 5f).toInt() * 5)) },
                        valueRange = 0f..100f,
                    )
                },
            )
        }
        item {
            ListPreference(
                title = { Text(stringResource(R.string.alarm_fade_in)) },
                description = stringResource(R.string.alarm_fade_in_desc),
                icon = { Icon(painterResource(R.drawable.trending_up), null) },
                selectedValue = alarm.fadeInSec,
                values = listOf(0, 15, 30, 60, 120, 180, 300, 600),
                valueText = { seconds -> durationLabel(seconds) },
                onValueSelected = { onChange(alarm.copy(fadeInSec = it)) },
            )
        }
        item(visible = alarm.volumePercent > 0) {
            SwitchPreference(
                title = { Text(stringResource(R.string.alarm_restore_volume)) },
                description = stringResource(R.string.alarm_restore_volume_desc),
                icon = { Icon(painterResource(R.drawable.restore), null) },
                checked = alarm.restoreVolume,
                onCheckedChange = { onChange(alarm.copy(restoreVolume = it)) },
            )
        }
        item {
            SwitchPreference(
                title = { Text(stringResource(R.string.alarm_vibrate)) },
                icon = { Icon(painterResource(R.drawable.vibration), null) },
                checked = alarm.vibrate,
                onCheckedChange = { onChange(alarm.copy(vibrate = it)) },
            )
        }
        item {
            SwitchPreference(
                title = { Text(stringResource(R.string.alarm_announce_time)) },
                description = stringResource(R.string.alarm_announce_time_desc),
                icon = { Icon(painterResource(R.drawable.mic), null) },
                checked = alarm.announceTime,
                onCheckedChange = { onChange(alarm.copy(announceTime = it)) },
            )
        }
        item {
            SwitchPreference(
                title = { Text(stringResource(R.string.alarm_sunrise)) },
                description = stringResource(R.string.alarm_sunrise_desc),
                icon = { Icon(painterResource(R.drawable.wb_sunny), null) },
                checked = alarm.sunrise,
                onCheckedChange = { onChange(alarm.copy(sunrise = it)) },
            )
        }
    }
}

@Composable
private fun SnoozeSection(
    alarm: MusicAlarm,
    onChange: (MusicAlarm) -> Unit,
) {
    PreferenceGroup(title = stringResource(R.string.alarm_section_snooze), modifier = Modifier.padding(top = 8.dp)) {
        item {
            ListPreference(
                title = { Text(stringResource(R.string.alarm_snooze_length)) },
                icon = { Icon(painterResource(R.drawable.snooze), null) },
                selectedValue = alarm.snoozeMin,
                values = listOf(0, 3, 5, 9, 10, 15, 20, 30),
                valueText = { minutes -> if (minutes == 0) stringResource(R.string.alarm_snooze_off) else stringResource(R.string.alarm_minutes, minutes) },
                onValueSelected = { onChange(alarm.copy(snoozeMin = it)) },
            )
        }
        item(visible = alarm.snoozeMin > 0) {
            ListPreference(
                title = { Text(stringResource(R.string.alarm_max_snoozes)) },
                icon = { Icon(painterResource(R.drawable.repeat), null) },
                selectedValue = alarm.maxSnoozes,
                values = listOf(0, 1, 2, 3, 5, 10),
                valueText = { count -> if (count == 0) stringResource(R.string.alarm_unlimited) else count.toString() },
                onValueSelected = { onChange(alarm.copy(maxSnoozes = it)) },
            )
        }
        item {
            ListPreference(
                title = { Text(stringResource(R.string.alarm_auto_stop)) },
                description = stringResource(R.string.alarm_auto_stop_desc),
                icon = { Icon(painterResource(R.drawable.timer), null) },
                selectedValue = alarm.autoStopMin,
                values = listOf(0, 5, 10, 15, 20, 30, 45, 60, 90),
                valueText = { minutes -> if (minutes == 0) stringResource(R.string.alarm_never) else stringResource(R.string.alarm_minutes, minutes) },
                onValueSelected = { onChange(alarm.copy(autoStopMin = it)) },
            )
        }
        item(visible = alarm.autoStopMin > 0 && alarm.snoozeMin > 0) {
            SegmentedPreference(
                title = { Text(stringResource(R.string.alarm_timeout_action)) },
                selectedValue = alarm.timeoutAction,
                values = AlarmTimeoutAction.entries,
                valueText = { action ->
                    stringResource(if (action == AlarmTimeoutAction.SNOOZE) R.string.alarm_timeout_snooze else R.string.alarm_timeout_stop)
                },
                onValueSelected = { onChange(alarm.copy(timeoutAction = it)) },
            )
        }
        item {
            SegmentedPreference(
                title = { Text(stringResource(R.string.alarm_dismiss_mode)) },
                description = stringResource(R.string.alarm_dismiss_mode_desc),
                selectedValue = alarm.dismissMode,
                values = AlarmDismissMode.entries,
                valueText = { mode ->
                    stringResource(if (mode == AlarmDismissMode.KEEP_PLAYING) R.string.alarm_keep_playing else R.string.alarm_stop_music)
                },
                onValueSelected = { onChange(alarm.copy(dismissMode = it)) },
            )
        }
        item {
            SegmentedPreference(
                title = { Text(stringResource(R.string.alarm_challenge)) },
                description = stringResource(R.string.alarm_challenge_desc),
                selectedValue = alarm.challenge,
                values = AlarmChallenge.entries,
                valueText = { challenge ->
                    stringResource(
                        when (challenge) {
                            AlarmChallenge.NONE -> R.string.alarm_challenge_none
                            AlarmChallenge.HOLD -> R.string.alarm_challenge_hold
                            AlarmChallenge.MATH -> R.string.alarm_challenge_math
                        },
                    )
                },
                onValueSelected = { onChange(alarm.copy(challenge = it)) },
            )
        }
        item(visible = !alarm.repeats) {
            SwitchPreference(
                title = { Text(stringResource(R.string.alarm_delete_after)) },
                description = stringResource(R.string.alarm_delete_after_desc),
                icon = { Icon(painterResource(R.drawable.delete), null) },
                checked = alarm.deleteAfterRing,
                onCheckedChange = { onChange(alarm.copy(deleteAfterRing = it)) },
            )
        }
    }
}

@Composable
private fun durationLabel(seconds: Int): String =
    when {
        seconds == 0 -> stringResource(R.string.alarm_fade_off)
        seconds < 60 -> stringResource(R.string.alarm_seconds, seconds)
        else -> stringResource(R.string.alarm_minutes, seconds / 60)
    }
