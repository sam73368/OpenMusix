/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.alarm

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.alarm.AlarmSource
import moe.rukamori.archivetune.alarm.AlarmToneExporter
import moe.rukamori.archivetune.ui.tv.LocalTvLayout

@Composable
fun WakeUpWithMusicListItem(
    source: AlarmSource,
    onMenuDismiss: () -> Unit,
) {
    if (LocalTvLayout.current) return
    val context = LocalContext.current
    var draft by remember { mutableStateOf<moe.rukamori.archivetune.alarm.MusicAlarm?>(null) }
    draft?.let { alarm ->
        MusicAlarmEditorDialog(
            initial = alarm,
            isNew = true,
            onDismiss = {
                draft = null
                onMenuDismiss()
            },
        )
    }
    ListItem(
        headlineContent = { Text(text = stringResource(R.string.alarm_wake_up_with)) },
        leadingContent = { Icon(painter = painterResource(R.drawable.alarm), contentDescription = null) },
        modifier = Modifier.clickable { draft = newMusicAlarm(context, source) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
fun SetAsAlarmToneListItem(
    songId: String,
    title: String,
    artist: String?,
    onMenuDismiss: () -> Unit,
) {
    if (LocalTvLayout.current) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showDialog by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    fun run(makeDefault: Boolean) {
        working = true
        scope.launch {
            val result =
                AlarmToneExporter.export(context, songId, title, artist, makeDefault) { value ->
                    progress = value.coerceIn(0f, 1f)
                }
            working = false
            showDialog = false
            val message =
                when (result) {
                    is AlarmToneExporter.Result.Saved ->
                        if (result.madeDefault) R.string.alarm_tone_saved_default else R.string.alarm_tone_saved
                    AlarmToneExporter.Result.NeedsWriteSettings -> R.string.alarm_tone_saved_needs_permission
                    AlarmToneExporter.Result.Unavailable -> R.string.alarm_tone_unavailable
                    AlarmToneExporter.Result.Failed -> R.string.alarm_tone_failed
                }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            if (result == AlarmToneExporter.Result.NeedsWriteSettings) {
                runCatching { context.startActivity(AlarmToneExporter.writeSettingsIntent(context)) }
            }
            onMenuDismiss()
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { if (!working) showDialog = false },
            icon = { Icon(painterResource(R.drawable.alarm), null) },
            title = { Text(stringResource(R.string.alarm_tone_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.alarm_tone_dialog_text))
                    if (working) {
                        Spacer(Modifier.height(16.dp))
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !working, onClick = { run(makeDefault = true) }) {
                    Text(stringResource(R.string.alarm_tone_add_default))
                }
            },
            dismissButton = {
                TextButton(enabled = !working, onClick = { run(makeDefault = false) }) {
                    Text(stringResource(R.string.alarm_tone_add_only))
                }
            },
        )
    }

    ListItem(
        headlineContent = { Text(text = stringResource(R.string.alarm_tone_menu)) },
        leadingContent = { Icon(painter = painterResource(R.drawable.music_note), contentDescription = null) },
        modifier = Modifier.clickable { showDialog = true },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}
