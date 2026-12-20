/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.alarm

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.AlarmClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.delay
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.alarm.AlarmRingService
import moe.rukamori.archivetune.alarm.AlarmToneExporter
import moe.rukamori.archivetune.alarm.ClockIntentActivity
import moe.rukamori.archivetune.alarm.MusicAlarm
import moe.rukamori.archivetune.alarm.MusicAlarmScheduler
import moe.rukamori.archivetune.alarm.MusicAlarmStore
import moe.rukamori.archivetune.ui.component.PreferenceEntry
import moe.rukamori.archivetune.ui.component.PreferenceGroup
import moe.rukamori.archivetune.ui.component.SettingsPageTopBar
import moe.rukamori.archivetune.ui.screens.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.utils.backToMain

private val Cyan = Color(0xFF2FD8FF)
private val Pink = Color(0xFFFF4FA3)

@Composable
fun MusicAlarmsScreen(
    navController: NavController,
    editId: Int? = null,
) {
    val context = LocalContext.current
    val alarms by MusicAlarmStore.alarms(context).collectAsStateWithLifecycle()
    val defaultSource by MusicAlarmStore.defaultSource(context).collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Pair<MusicAlarm, Boolean>?>(null) }
    var pickDefaultSource by remember { mutableStateOf(false) }
    var permissionTick by remember { mutableIntStateOf(0) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var handledEdit by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(30_000)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        permissionTick++
        MusicAlarmScheduler.rescheduleAll(context)
    }
    LaunchedEffect(editId, alarms) {
        if (handledEdit || editId == null) return@LaunchedEffect
        handledEdit = true
        editing =
            if (editId == ClockIntentActivity.EDIT_NEW) {
                newMusicAlarm(context) to true
            } else {
                MusicAlarmStore.get(context, editId)?.let { it to false }
            }
    }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionTick++ }

    editing?.let { (alarm, isNew) ->
        MusicAlarmEditorDialog(initial = alarm, isNew = isNew, onDismiss = { editing = null })
    }
    if (pickDefaultSource) {
        AlarmSourcePicker(
            onDismiss = { pickDefaultSource = false },
            onPick = { source ->
                MusicAlarmStore.setDefaultSource(context, source)
                pickDefaultSource = false
            },
        )
    }

    Column(
        Modifier
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current)
            .verticalScroll(rememberScrollState())
            .padding(bottom = SettingsDimensions.ScreenBottomPadding),
    ) {
        NextAlarmHero(alarms = alarms, now = now, onNew = { editing = newMusicAlarm(context) to true })

        val warnings = remember(permissionTick, alarms) { permissionWarnings(context) }
        if (warnings.isNotEmpty() && alarms.any { it.enabled }) {
            PreferenceGroup(title = stringResource(R.string.alarm_section_permissions)) {
                warnings.forEach { warning ->
                    item {
                        PreferenceEntry(
                            title = { Text(stringResource(warning.title)) },
                            description = stringResource(warning.description),
                            icon = { Icon(painterResource(R.drawable.error), null, tint = MaterialTheme.colorScheme.error) },
                            onClick = {
                                if (warning == PermissionWarning.NOTIFICATIONS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    runCatching { context.startActivity(warning.intent(context)) }
                                }
                            },
                        )
                    }
                }
            }
        }

        if (alarms.isEmpty()) {
            Text(
                text = stringResource(R.string.alarm_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp),
            )
        } else {
            PreferenceGroup(title = stringResource(R.string.alarm_section_my_alarms)) {
                alarms.forEach { alarm ->
                    item {
                        AlarmRow(
                            alarm = alarm,
                            now = now,
                            onClick = { editing = alarm to false },
                            onToggle = { MusicAlarmScheduler.setEnabled(context, alarm.id, it) },
                            onTest = {
                                ContextCompat.startForegroundService(context, AlarmRingService.ringIntent(context, alarm.id, test = true))
                            },
                            onSkip = { MusicAlarmScheduler.toggleSkipNext(context, alarm.id) },
                            onDuplicate = {
                                MusicAlarmScheduler.save(context, alarm.copy(id = MusicAlarmStore.newId(context), snoozedUntil = 0L, snoozeCount = 0, skippedTrigger = 0L))
                            },
                            onDelete = { MusicAlarmScheduler.delete(context, alarm.id) },
                        )
                    }
                }
            }
        }

        PreferenceGroup(title = stringResource(R.string.alarm_section_clock_apps)) {
            item {
                PreferenceEntry(
                    title = { Text(stringResource(R.string.alarm_clock_system_title)) },
                    description = stringResource(R.string.alarm_clock_system_desc),
                    icon = { Icon(painterResource(R.drawable.alarm), null) },
                )
            }
            item {
                PreferenceEntry(
                    title = { Text(stringResource(R.string.alarm_default_source)) },
                    description = stringResource(R.string.alarm_default_source_desc, defaultSource.displayTitle()),
                    icon = { AlarmSourceThumbnail(source = defaultSource, size = 32) },
                    onClick = { pickDefaultSource = true },
                )
            }
            item {
                PreferenceEntry(
                    title = { Text(stringResource(R.string.alarm_tone_title)) },
                    description =
                        stringResource(
                            if (AlarmToneExporter.canSetDefault(context)) R.string.alarm_tone_desc else R.string.alarm_tone_desc_permission,
                        ),
                    icon = { Icon(painterResource(R.drawable.music_note), null) },
                    onClick =
                        if (AlarmToneExporter.canSetDefault(context)) {
                            null
                        } else {
                            { runCatching { context.startActivity(AlarmToneExporter.writeSettingsIntent(context)) } }
                        },
                )
            }
            item {
                PreferenceEntry(
                    title = { Text(stringResource(R.string.alarm_open_clock)) },
                    description = stringResource(R.string.alarm_open_clock_desc),
                    icon = { Icon(painterResource(R.drawable.alarm), null) },
                    onClick = { openPhoneClock(context) },
                )
            }
            item {
                PreferenceEntry(
                    title = { Text(stringResource(R.string.alarm_automation_title)) },
                    description = stringResource(R.string.alarm_automation_desc, ClockIntentActivity.ACTION_WAKE_WITH_MUSIC),
                    icon = { Icon(painterResource(R.drawable.content_copy), null) },
                    onClick = {
                        context.getSystemService<ClipboardManager>()?.setPrimaryClip(
                            ClipData.newPlainText("OpenMusix", ClockIntentActivity.ACTION_WAKE_WITH_MUSIC),
                        )
                        Toast.makeText(context, R.string.alarm_copied, Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }
    }

    SettingsPageTopBar(
        titleText = stringResource(R.string.music_alarms),
        onBack = navController::navigateUp,
        onBackLongClick = navController::backToMain,
    )
}

@Composable
private fun NextAlarmHero(
    alarms: List<MusicAlarm>,
    now: Long,
    onNew: () -> Unit,
) {
    val context = LocalContext.current
    val next =
        alarms
            .mapNotNull { alarm -> alarm.nextTriggerMillis(now)?.let { alarm to it } }
            .minByOrNull { it.second }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF0B1428), Color(0xFF1A2550))))
                .border(1.dp, Brush.linearGradient(listOf(Cyan, Pink)), RoundedCornerShape(30.dp))
                .padding(22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.alarm), null, tint = Cyan, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.alarm_next_title),
                color = Color.White.copy(alpha = 0.8f),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Spacer(Modifier.height(6.dp))
        if (next == null) {
            Text(
                text = stringResource(R.string.alarm_next_none),
                color = Color.White,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
        } else {
            val (alarm, trigger) = next
            val time = java.time.Instant.ofEpochMilli(trigger).atZone(java.time.ZoneId.systemDefault())
            Text(
                text = formatAlarmTime(context, time.hour, time.minute),
                color = Color.White,
                fontSize = 48.sp,
                fontWeight = FontWeight.Light,
            )
            Text(
                text = stringResource(R.string.alarm_rings_in, formatTimeUntil(context, trigger, now)),
                color = Color.White.copy(alpha = 0.85f),
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                AlarmSourceThumbnail(source = alarm.source, size = 36)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = alarm.source.displayTitle(),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = onNew, shape = CircleShape, modifier = Modifier.fillMaxWidth()) {
            Icon(painterResource(R.drawable.add), null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.alarm_new), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun AlarmRow(
    alarm: MusicAlarm,
    now: Long,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onTest: () -> Unit,
    onSkip: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val dim = if (alarm.enabled) 1f else 0.5f
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = formatAlarmTime(context, alarm.hour, alarm.minute),
                fontSize = 34.sp,
                fontWeight = FontWeight.Light,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = dim),
            )
            val status =
                when {
                    !alarm.enabled -> stringResource(R.string.alarm_status_off)
                    alarm.snoozedUntil > now -> stringResource(R.string.alarm_status_snoozed)
                    alarm.skippedTrigger > now -> stringResource(R.string.alarm_status_skipped)
                    else -> alarm.nextTriggerMillis(now)?.let { formatTimeUntil(context, it, now) }.orEmpty()
                }
            Text(
                text = listOfNotNull(alarm.label.takeIf { it.isNotBlank() }, daysSummary(context, alarm), status.takeIf { it.isNotBlank() }).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = dim),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                AlarmSourceThumbnail(source = alarm.source, size = 22)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = alarm.source.displayTitle(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = dim),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Switch(checked = alarm.enabled, onCheckedChange = onToggle)
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(painterResource(R.drawable.more_vert), contentDescription = null)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.alarm_test)) },
                    leadingIcon = { Icon(painterResource(R.drawable.play), null) },
                    onClick = {
                        menu = false
                        onTest()
                    },
                )
                if (alarm.enabled && alarm.repeats) {
                    DropdownMenuItem(
                        text = { Text(stringResource(if (alarm.skippedTrigger > now) R.string.alarm_unskip else R.string.alarm_skip_next)) },
                        leadingIcon = { Icon(painterResource(R.drawable.skip_next), null) },
                        onClick = {
                            menu = false
                            onSkip()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.alarm_duplicate)) },
                    leadingIcon = { Icon(painterResource(R.drawable.content_copy), null) },
                    onClick = {
                        menu = false
                        onDuplicate()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.alarm_delete)) },
                    leadingIcon = { Icon(painterResource(R.drawable.delete), null) },
                    onClick = {
                        menu = false
                        onDelete()
                    },
                )
            }
        }
    }
}

private enum class PermissionWarning(
    val title: Int,
    val description: Int,
) {
    EXACT(R.string.alarm_perm_exact, R.string.alarm_perm_exact_desc),
    NOTIFICATIONS(R.string.alarm_perm_notifications, R.string.alarm_perm_notifications_desc),
    FULL_SCREEN(R.string.alarm_perm_full_screen, R.string.alarm_perm_full_screen_desc),
    BATTERY(R.string.alarm_perm_battery, R.string.alarm_perm_battery_desc),
    ;

    fun intent(context: Context): Intent {
        val packageUri = "package:${context.packageName}".toUri()
        return when (this) {
            EXACT ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri)
                } else {
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
                }
            NOTIFICATIONS ->
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            FULL_SCREEN ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri)
                } else {
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
            BATTERY -> Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

private fun permissionWarnings(context: Context): List<PermissionWarning> =
    buildList {
        if (!MusicAlarmScheduler.canScheduleExact(context)) add(PermissionWarning.EXACT)
        val notificationsGranted =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!notificationsGranted) add(PermissionWarning.NOTIFICATIONS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            context.getSystemService<NotificationManager>()?.canUseFullScreenIntent() == false
        ) {
            add(PermissionWarning.FULL_SCREEN)
        }
        if (context.getSystemService<PowerManager>()?.isIgnoringBatteryOptimizations(context.packageName) == false) {
            add(PermissionWarning.BATTERY)
        }
    }

private fun openPhoneClock(context: Context) {
    val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val other =
        context.packageManager
            .queryIntentActivities(intent, 0)
            .firstOrNull { it.activityInfo.packageName != context.packageName }
    if (other == null) {
        Toast.makeText(context, R.string.alarm_no_clock_app, Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        context.startActivity(intent.setClassName(other.activityInfo.packageName, other.activityInfo.name))
    }
}
