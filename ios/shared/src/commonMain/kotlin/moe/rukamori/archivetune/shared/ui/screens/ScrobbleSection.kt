/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.scrobble.LocalScrobble
import moe.rukamori.archivetune.shared.scrobble.ScrobbleService
import moe.rukamori.archivetune.shared.scrobble.ScrobbleTiming

@Composable
private fun TimingOptions(
    timing: ScrobbleTiming,
    onChange: (ScrobbleTiming) -> Unit,
) {
    ChoiceChips("Une écoute compte après", listOf(25, 50, 75, 90).map { it to "$it % de la chanson" }, timing.percent) { onChange(timing.copy(percent = it)) }
    ChoiceChips("Ou au plus tard après", listOf(60 to "1 min", 120 to "2 min", 180 to "3 min", 240 to "4 min"), timing.maxSeconds) { onChange(timing.copy(maxSeconds = it)) }
    ChoiceChips("Ignorer les chansons de moins de", listOf(10, 30, 45, 60).map { it to "$it s" }, timing.minSongSeconds) { onChange(timing.copy(minSongSeconds = it)) }
}

@Composable
fun ScrobbleCards() {
    val store = LocalScrobble.current
    val settings by store.settings.collectAsState()
    val busy by store.busy.collectAsState()
    val message by store.message.collectAsState()
    var passwordService by remember { mutableStateOf<ScrobbleService?>(null) }
    var listenBrainzDialog by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ServiceCard(
            name = "Last.fm",
            user = settings.lastFmUser,
            enabled = settings.lastFmEnabled,
            description = "Envoie chaque chanson écoutée à ton profil Last.fm.",
            onEnabled = store::setLastFmEnabled,
            onConnect = { passwordService = ScrobbleService.LASTFM },
            onDisconnect = store::signOutLastFm,
        )
        ServiceCard(
            name = "ListenBrainz",
            user = settings.listenBrainzUser,
            enabled = settings.listenBrainzEnabled,
            description = "Envoie tes écoutes à ListenBrainz (MetaBrainz), libre et ouvert.",
            onEnabled = store::setListenBrainzEnabled,
            onConnect = { listenBrainzDialog = true },
            onDisconnect = store::signOutListenBrainz,
        )
        ServiceCard(
            name = "Libre.fm",
            user = settings.libreFmUser,
            enabled = settings.libreFmEnabled,
            description = "Envoie tes écoutes à Libre.fm, l'équivalent libre de Last.fm.",
            onEnabled = store::setLibreFmEnabled,
            onConnect = { passwordService = ScrobbleService.LIBREFM },
            onDisconnect = store::signOutLibreFm,
        )
        if (listOf(settings.lastFmUser, settings.listenBrainzUser, settings.libreFmUser).any { it != null }) TimingOptions(settings.timing, store::setTiming)
        val details =
            listOfNotNull(
                "${settings.scrobbledCount} écoutes envoyées".takeIf { settings.scrobbledCount > 0 },
                "${settings.pending.size} en attente de connexion".takeIf { settings.pending.isNotEmpty() },
            )
        if (details.isNotEmpty()) {
            Text(details.joinToString(" • "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Connexion…", style = MaterialTheme.typography.bodySmall)
            }
        }
        message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        }
    }

    passwordService?.let { service ->
        var username by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { passwordService = null },
            title = { Text(if (service == ScrobbleService.LIBREFM) "Connecter Libre.fm" else "Connecter Last.fm") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Ton mot de passe sert une seule fois à obtenir une session. Il n'est pas gardé sur l'iPhone.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(username, { username = it }, label = { Text("Nom d'utilisateur") }, singleLine = true)
                    OutlinedTextField(
                        password,
                        { password = it },
                        label = { Text("Mot de passe") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = username.isNotBlank() && password.isNotBlank(),
                    onClick = {
                        store.clearMessage()
                        if (service == ScrobbleService.LIBREFM) store.signInLibreFm(username, password) else store.signInLastFm(username, password)
                        passwordService = null
                    },
                ) { Text("Connecter") }
            },
            dismissButton = { TextButton(onClick = { passwordService = null }) { Text("Annuler") } },
        )
    }

    if (listenBrainzDialog) {
        var token by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { listenBrainzDialog = false },
            title = { Text("Connecter ListenBrainz") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Copie ton jeton personnel depuis la page des réglages de ListenBrainz, puis colle-le ici.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(onClick = { uriHandler.openUri("https://listenbrainz.org/settings/") }) {
                        Text("Ouvrir listenbrainz.org")
                    }
                    OutlinedTextField(token, { token = it }, label = { Text("Jeton") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = token.isNotBlank(),
                    onClick = {
                        store.clearMessage()
                        store.signInListenBrainz(token)
                        listenBrainzDialog = false
                    },
                ) { Text("Connecter") }
            },
            dismissButton = { TextButton(onClick = { listenBrainzDialog = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun ServiceCard(
    name: String,
    user: String?,
    enabled: Boolean,
    description: String,
    onEnabled: (Boolean) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (user != null) "Connecté comme $user" else description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (user != null) {
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = enabled, onCheckedChange = onEnabled)
                }
            }
            Spacer(Modifier.height(10.dp))
            if (user == null) {
                Button(onClick = onConnect) { Text("Connecter") }
            } else {
                OutlinedButton(onClick = onDisconnect) { Text("Déconnecter") }
            }
        }
    }
}
