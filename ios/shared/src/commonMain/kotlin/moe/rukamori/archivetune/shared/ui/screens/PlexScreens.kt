/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.material3.IconButton
import moe.rukamori.archivetune.shared.plex.PLEX_ID_PREFIX
import moe.rukamori.archivetune.shared.covers.albumCover
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.plex.LocalPlex
import moe.rukamori.archivetune.shared.plex.PlexAlbum
import moe.rukamori.archivetune.shared.plex.PlexApi
import moe.rukamori.archivetune.shared.plex.PlexArtist
import moe.rukamori.archivetune.shared.plex.PlexSearchResult
import moe.rukamori.archivetune.shared.plex.PlexServerInfo
import moe.rukamori.archivetune.shared.plex.PlexState
import moe.rukamori.archivetune.shared.plex.PlexStore
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.ErrorBox
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.SectionTitle
import moe.rukamori.archivetune.shared.ui.SongRow
import moe.rukamori.archivetune.shared.ui.Thumbnail
import moe.rukamori.archivetune.shared.ui.currentSongIdState

@Composable
private fun <T> rememberPlexLoad(
    key: Any,
    loader: suspend (PlexServerInfo) -> T,
): Triple<T?, String?, () -> Unit> {
    val plex = LocalPlex.current
    val state by plex.state.collectAsState()
    val server = (state as? PlexState.Connected)?.server
    var reload by remember(key) { mutableIntStateOf(0) }
    var data by remember(key) { mutableStateOf<T?>(null) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    LaunchedEffect(key, reload, server) {
        if (server == null) {
            error = "Plex n'est pas connecté."
            return@LaunchedEffect
        }
        error = null
        runCatching { loader(server) }.onSuccess { data = it }.onFailure { error = it.message ?: it.toString() }
    }
    return Triple(data, error, { reload++ })
}

@Composable
fun PlexAccountCard() {
    val plex = LocalPlex.current
    val state by plex.state.collectAsState()
    val uriHandler = LocalUriHandler.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Plex", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            when (val current = state) {
                PlexState.SignedOut -> {
                    Text(
                        "Connecte ton serveur Plex pour écouter ta propre musique, comme sur Android.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = plex::startLinking) { Text("Connecter Plex") }
                }
                is PlexState.Linking -> {
                    LaunchedEffect(current.code) { uriHandler.openUri(current.authUrl) }
                    Text(
                        "Autorise OpenMusix dans la page Plex qui vient de s'ouvrir. Code : ${current.code}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { uriHandler.openUri(current.authUrl) }) { Text("Rouvrir la page") }
                        TextButton(onClick = plex::signOut) { Text("Annuler") }
                    }
                }
                PlexState.Connecting ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Recherche de ton serveur…", style = MaterialTheme.typography.bodyMedium)
                    }
                is PlexState.Connected ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Connecté à ${current.server.name}",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = plex::reconnect) { Text("Actualiser") }
                        TextButton(onClick = plex::signOut) { Text("Déconnecter") }
                    }
                is PlexState.Failed -> {
                    Text(current.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = plex::startLinking) { Text("Reconnecter") }
                        TextButton(onClick = plex::signOut) { Text("Oublier") }
                    }
                }
            }
        }
    }
}

@Composable
fun PlexLibrary(navigator: Navigator) {
    val plex = LocalPlex.current
    val state by plex.state.collectAsState()
    Column {
        PlexAccountCard()
        if (state is PlexState.Connected) {
            PlexSyncRow(navigator)
            PlexPlaylists(navigator)
            val (artists, error, retry) = rememberPlexLoad("plex-artists") { plex.api.artists(it) }
            when {
                error != null -> ErrorBox(error, onRetry = retry)
                artists == null -> LoadingBox()
                artists.isEmpty() -> PlexNote("Aucun artiste dans ta bibliothèque Plex.")
                else -> artists.forEach { artist -> PlexArtistRow(artist, plex) { navigator.push(Screen.PlexArtist(artist.ratingKey, artist.title)) } }
            }
        }
    }
}

@Composable
private fun PlexPlaylists(navigator: Navigator) {
    val plex = LocalPlex.current
    val (playlists) = rememberPlexLoad("plex-playlists") { plex.api.playlists(it) }
    if (playlists.isNullOrEmpty()) return
    SectionTitle("Playlists du serveur")
    playlists.forEach { playlist ->
        PlexRow(
            thumbnail = plex.server?.let { PlexApi.thumbUrl(it, playlist.thumb, 200) },
            title = playlist.title,
            subtitle = playlist.count?.let { if (it > 1) "$it chansons" else "$it chanson" } ?: "Playlist · Plex",
            shape = RoundedCornerShape(8.dp),
            onClick = { navigator.push(Screen.PlexPlaylist(playlist.ratingKey, playlist.title)) },
        )
    }
    SectionTitle("Artistes")
}

@Composable
fun PlexPlaylistScreen(
    screen: Screen.PlexPlaylist,
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val plex = LocalPlex.current
    val currentId = player.currentSongIdState()
    val (tracks, error, retry) = rememberPlexLoad(screen.ratingKey) { plex.api.playlistTracks(it, screen.ratingKey) }
    val songs = remember(tracks) { tracks?.map(plex::toSongItem) }
    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = screen.title, onBack = navigator::back) }
        when {
            error != null -> item { ErrorBox(error, onRetry = retry) }
            songs == null -> item { LoadingBox() }
            songs.isEmpty() -> item { PlexNote("Aucune chanson.") }
            else -> {
                item {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { player.playQueue(songs, 0, title = screen.title, continueWithRadio = false) }) {
                            Icon(AppIcons.Play, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Lecture")
                        }
                        OutlinedButton(onClick = { player.playQueue(songs.shuffled(), 0, title = screen.title, continueWithRadio = false) }) {
                            Icon(AppIcons.Shuffle, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Aléatoire")
                        }
                    }
                }
                // A playlist may hold the same song twice, so its position is the key.
                itemsIndexed(songs, key = { index, _ -> index }) { index, song ->
                    SongRow(
                        song = song,
                        isCurrent = currentId == song.id,
                        onClick = { player.playQueue(songs, index, title = screen.title, continueWithRadio = false) },
                    )
                }
            }
        }
    }
}

@Composable
fun PlexArtistScreen(
    screen: Screen.PlexArtist,
    navigator: Navigator,
    contentPadding: PaddingValues,
) {
    val plex = LocalPlex.current
    val (albums, error, retry) = rememberPlexLoad(screen.ratingKey) { plex.api.artistAlbums(it, screen.ratingKey) }
    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = screen.title, onBack = navigator::back) }
        when {
            error != null -> item { ErrorBox(error, onRetry = retry) }
            albums == null -> item { LoadingBox() }
            albums.isEmpty() -> item { PlexNote("Aucun album.") }
            else ->
                items(albums, key = { it.ratingKey }) { album ->
                    PlexAlbumRow(album, plex) { navigator.push(Screen.PlexAlbum(album.ratingKey, album.title)) }
                }
        }
    }
}

@Composable
fun PlexAlbumScreen(
    screen: Screen.PlexAlbum,
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val plex = LocalPlex.current
    val currentId = player.currentSongIdState()
    val (tracks, error, retry) = rememberPlexLoad(screen.ratingKey) { plex.api.albumTracks(it, screen.ratingKey) }
    LazyColumn(contentPadding = contentPadding) {
        item {
            ScreenHeader(title = screen.title, onBack = navigator::back) {
                IconButton(onClick = {
                    navigator.push(
                        Screen.CoverPicker(
                            albumId = PLEX_ID_PREFIX + screen.ratingKey,
                            title = screen.title,
                            query = listOfNotNull(tracks?.firstOrNull()?.artist, screen.title).joinToString(" "),
                            currentThumbnail = tracks?.firstOrNull()?.let(plex::toSongItem)?.thumbnail,
                        ),
                    )
                }) { Icon(AppIcons.Image, contentDescription = "Changer la pochette") }
            }
        }
        when {
            error != null -> item { ErrorBox(error, onRetry = retry) }
            tracks == null -> item { LoadingBox() }
            tracks.isEmpty() -> item { PlexNote("Aucune chanson.") }
            else -> {
                val songs = tracks.map(plex::toSongItem)
                item {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Thumbnail(albumCover(PLEX_ID_PREFIX + screen.ratingKey, songs.first().thumbnail), 200.dp, shape = RoundedCornerShape(16.dp))
                        Spacer(Modifier.size(12.dp))
                        Text(screen.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(tracks.first().artist, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.size(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { player.playQueue(songs, 0, title = screen.title, continueWithRadio = false) }) {
                                Icon(AppIcons.Play, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Lecture")
                            }
                            OutlinedButton(onClick = { player.playQueue(songs.shuffled(), 0, title = screen.title, continueWithRadio = false) }) {
                                Icon(AppIcons.Shuffle, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Aléatoire")
                            }
                        }
                    }
                }
                itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
                    SongRow(
                        song = song,
                        isCurrent = currentId == song.id,
                        index = tracks[index].index ?: (index + 1),
                        showThumbnail = false,
                        onClick = { player.playQueue(songs, index, title = screen.title, continueWithRadio = false) },
                    )
                }
            }
        }
    }
}

fun LazyListScope.plexSearchSection(
    result: PlexSearchResult,
    plex: PlexStore,
    navigator: Navigator,
    player: PlayerController,
    currentId: String?,
) {
    if (result.artists.isEmpty() && result.albums.isEmpty() && result.tracks.isEmpty()) return
    item(key = "plex-title") { SectionTitle("Sur ton Plex") }
    items(result.artists, key = { "plex-artist-${it.ratingKey}" }) { artist ->
        PlexArtistRow(artist, plex) { navigator.push(Screen.PlexArtist(artist.ratingKey, artist.title)) }
    }
    items(result.albums, key = { "plex-album-${it.ratingKey}" }) { album ->
        PlexAlbumRow(album, plex) { navigator.push(Screen.PlexAlbum(album.ratingKey, album.title)) }
    }
    val songs = result.tracks.map(plex::toSongItem)
    itemsIndexed(songs, key = { _, song -> "plex-track-${song.id}" }) { index, song ->
        SongRow(
            song = song,
            isCurrent = currentId == song.id,
            onClick = { player.playQueue(songs, index, title = "Plex", continueWithRadio = false) },
        )
    }
}

@Composable
private fun PlexArtistRow(
    artist: PlexArtist,
    plex: PlexStore,
    onClick: () -> Unit,
) {
    PlexRow(plex.server?.let { PlexApi.thumbUrl(it, artist.thumb, 200) }, artist.title, "Artiste · Plex", CircleShape, onClick)
}

@Composable
private fun PlexAlbumRow(
    album: PlexAlbum,
    plex: PlexStore,
    onClick: () -> Unit,
) {
    PlexRow(
        albumCover(PLEX_ID_PREFIX + album.ratingKey, plex.server?.let { PlexApi.thumbUrl(it, album.thumb, 300) }),
        album.title,
        listOfNotNull(album.artist, album.year?.toString()).joinToString(" · "),
        RoundedCornerShape(8.dp),
        onClick,
    )
}

@Composable
private fun PlexRow(
    thumbnail: String?,
    title: String,
    subtitle: String,
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(thumbnail, 52.dp, shape = shape)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun PlexNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(24.dp),
    )
}

