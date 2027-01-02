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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.innertube.LIBRARY_ALBUMS_BROWSE_ID
import moe.rukamori.archivetune.innertube.LIBRARY_ARTISTS_BROWSE_ID
import moe.rukamori.archivetune.innertube.LIBRARY_PLAYLISTS_BROWSE_ID
import moe.rukamori.archivetune.innertube.LIKED_SONGS_PLAYLIST_ID
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.libraryAll
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.shared.account.AccountState
import moe.rukamori.archivetune.shared.account.LocalAccount
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.ErrorBox
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.SectionTitle
import moe.rukamori.archivetune.shared.ui.Thumbnail
import moe.rukamori.archivetune.shared.ui.subtitleText

@Composable
fun AccountCard() {
    val account = LocalAccount.current
    val state by account.state.collectAsState()
    val message by account.message.collectAsState()
    val saved by account.saved.collectAsState()
    val activeCookie by account.activeCookie.collectAsState()
    var showCookieDialog by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (val current = state) {
                AccountState.SignedOut -> {
                    Text("Compte YouTube Music", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Connecte-toi pour retrouver tes playlists, tes j'aime et un accueil personnalisé.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = account::startWebLogin) { Text("Se connecter") }
                        TextButton(onClick = { showCookieDialog = true }) { Text("Coller un cookie") }
                    }
                }
                AccountState.Checking ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Connexion en cours…", style = MaterialTheme.typography.bodyMedium)
                    }
                is AccountState.SignedIn -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Thumbnail(current.info?.thumbnailUrl, 48.dp, shape = CircleShape)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                current.info?.name ?: "Connecté à YouTube Music",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val detail = current.info?.email ?: current.info?.channelHandle
                            if (detail != null) {
                                Text(
                                    detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        TextButton(onClick = account::signOut) { Text("Se déconnecter") }
                    }
                    current.error?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (current.info != null && saved.none { it.cookie == activeCookie }) {
                            TextButton(onClick = { account.saveCurrent() }) { Text("Enregistrer ce compte") }
                        }
                        TextButton(onClick = account::addAnother) { Text("Ajouter un autre compte") }
                    }
                }
            }
            val others = saved.filterNot { it.cookie == activeCookie }
            if (others.isNotEmpty()) {
                Text("Comptes enregistrés", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                others.forEach { other ->
                    Row(
                        Modifier.fillMaxWidth().clickable { account.switchTo(other) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Thumbnail(other.picture, 36.dp, shape = CircleShape)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(other.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            other.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                        TextButton(onClick = { account.removeSaved(other) }) { Text("Retirer") }
                    }
                }
            }
            message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (showCookieDialog) {
        CookieDialog(
            onDismiss = { showCookieDialog = false },
            onConfirm = { cookie -> if (account.signInWithCookie(cookie)) showCookieDialog = false },
        )
    }
}

@Composable
private fun CookieDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var cookie by remember { mutableStateOf("") }
    val message by LocalAccount.current.message.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Coller un cookie") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Copie l'en-tête Cookie de music.youtube.com depuis un navigateur où tu es connecté. Il doit contenir SAPISID.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = cookie,
                    onValueChange = { cookie = it },
                    placeholder = { Text("SAPISID=…; SID=…") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(cookie) }, enabled = cookie.isNotBlank()) { Text("Se connecter") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
fun YouTubeLibrary(navigator: Navigator) {
    val account = LocalAccount.current
    val activeCookie by account.activeCookie.collectAsState()
    val state by account.state.collectAsState()
    if (state !is AccountState.SignedIn) {
        Text(
            "Connecte ton compte YouTube Music ci-dessus pour voir tes playlists et tes albums.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(32.dp),
        )
        return
    }

    var reloadKey by remember { mutableIntStateOf(0) }
    var playlists by remember { mutableStateOf<List<YTItem>?>(null) }
    var albums by remember { mutableStateOf<List<YTItem>?>(null) }
    var artists by remember { mutableStateOf<List<YTItem>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reloadKey, activeCookie) {
        error = null
        YouTube
            .libraryAll(LIBRARY_PLAYLISTS_BROWSE_ID)
            .onSuccess { items -> playlists = items.filterIsInstance<PlaylistItem>().filterNot { it.id == LIKED_SONGS_PLAYLIST_ID } }
            .onFailure { error = it.message ?: it.toString() }
        YouTube
            .libraryAll(LIBRARY_ALBUMS_BROWSE_ID)
            .onSuccess { items -> albums = items.filterIsInstance<AlbumItem>() }
            .onFailure { if (error == null) error = it.message ?: it.toString() }
        YouTube.libraryAll(LIBRARY_ARTISTS_BROWSE_ID).onSuccess { items -> artists = items.filterIsInstance<ArtistItem>() }
    }

    Column {
        YouTubeRow(
            thumbnail = null,
            title = "J'aime sur YouTube Music",
            subtitle = "Tes titres aimés",
            onClick = { navigator.push(Screen.Playlist(LIKED_SONGS_PLAYLIST_ID)) },
            leadingHeart = true,
        )
        when {
            error != null && playlists == null -> ErrorBox(error!!, onRetry = { reloadKey++ })
            playlists == null -> LoadingBox()
            else -> {
                SectionTitle("Playlists")
                if (playlists!!.isEmpty()) {
                    Text(
                        "Aucune playlist dans ton compte.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                playlists!!.forEach { item ->
                    YouTubeRow(
                        thumbnail = item.thumbnail,
                        title = item.title,
                        subtitle = item.subtitleText(),
                        onClick = { navigator.open(item) },
                    )
                }
                val savedAlbums = albums.orEmpty()
                if (savedAlbums.isNotEmpty()) {
                    SectionTitle("Albums")
                    savedAlbums.forEach { item ->
                        YouTubeRow(
                            thumbnail = item.thumbnail,
                            title = item.title,
                            subtitle = item.subtitleText(),
                            onClick = { navigator.open(item) },
                        )
                    }
                }
                if (artists.isNotEmpty()) {
                    SectionTitle("Artistes")
                    artists.forEach { item -> YouTubeRow(thumbnail = item.thumbnail, title = item.title, subtitle = item.subtitleText(), onClick = { navigator.open(item) }) }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun YouTubeRow(
    thumbnail: String?,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    leadingHeart: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingHeart) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(56.dp)) {
                Icon(AppIcons.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(14.dp))
            }
        } else {
            Thumbnail(thumbnail, 56.dp, shape = RoundedCornerShape(8.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
