/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.platform.authenticate
import moe.rukamori.archivetune.shared.settings.AppSettings
import kotlin.time.Clock

/** Covers the whole app until the phone's owner is recognised. */
@Composable
fun AppLock(
    settings: AppSettings,
    platform: PlatformServices,
) {
    var locked by remember { mutableStateOf(settings.appLock) }
    var message by remember { mutableStateOf<String?>(null) }
    var request by remember { mutableStateOf(0) }

    LaunchedEffect(settings.appLock, settings.appLockDelaySeconds) {
        if (!settings.appLock) {
            locked = false
            return@LaunchedEffect
        }
        var handled = platform.lastLeftAtMs()
        while (true) {
            val left = platform.lastLeftAtMs()
            if (left > handled && platform.isInForeground()) {
                handled = left
                if (!locked && Clock.System.now().toEpochMilliseconds() - left >= settings.appLockDelaySeconds * 1000L) {
                    message = null
                    locked = true
                    request++
                }
            }
            delay(200)
        }
    }
    if (!locked) return
    LaunchedEffect(request) {
        while (!platform.isInForeground()) delay(100)
        platform.authenticate("Déverrouiller OpenMusix") { error ->
            message = error
            if (error == null) locked = false
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .clickable(interactionSource = null, indication = null) {}
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Icon(AppIcons.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
        Text("OpenMusix est verrouillé", style = MaterialTheme.typography.titleLarge)
        message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Button(onClick = { request++ }) { Text("Déverrouiller") }
    }
}
