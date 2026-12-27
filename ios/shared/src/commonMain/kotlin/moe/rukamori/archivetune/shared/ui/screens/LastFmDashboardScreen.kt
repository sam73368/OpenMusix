/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import moe.rukamori.archivetune.shared.search.YouTubeSearch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.SearchFilter
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.scrobble.LastFmApi
import moe.rukamori.archivetune.shared.scrobble.LastFmDashboard
import moe.rukamori.archivetune.shared.scrobble.LastFmEntry
import moe.rukamori.archivetune.shared.scrobble.LastFmList
import moe.rukamori.archivetune.shared.scrobble.LastFmProfile
import moe.rukamori.archivetune.shared.scrobble.LocalScrobble
import moe.rukamori.archivetune.shared.ui.ErrorBox
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.Thumbnail

private enum class LastFmFilter(
    val label: String,
) {
    RECENT("Récents"),
    TRACKS("Titres favoris"),
    ARTISTS("Artistes favoris"),
    ALBUMS("Albums favoris"),
}

private class LastFmOverview(
    val profile: LastFmProfile?,
    val lists: Map<LastFmFilter, LastFmList>,
)

private suspend fun loadOverview(
    api: LastFmApi,
    user: String,
): LastFmOverview =
    coroutineScope {
        val profile = async { api.userInfo(user) }
        val recent = async { api.recentTracks(user) }
        val tracks = async { api.topTracks(user) }
        val artists = async { api.topArtists(user) }
        val albums = async { api.topAlbums(user) }
        LastFmOverview(
            profile.await(),
            mapOf(
                LastFmFilter.RECENT to recent.await().let { LastFmList(LastFmDashboard.mergeRepeats(it.entries), it.total) },
                LastFmFilter.TRACKS to tracks.await(),
                LastFmFilter.ARTISTS to artists.await(),
                LastFmFilter.ALBUMS to albums.await(),
            ),
        )
    }

private suspend fun findSong(entry: LastFmEntry): SongItem? =
    YouTubeSearch
        .search(listOfNotNull(entry.artist, entry.name).joinToString(" "), SearchFilter.FILTER_SONG)
        .getOrNull()
        ?.items
        ?.firstNotNullOfOrNull { it as? SongItem }

@Composable
fun LastFmDashboardScreen(
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val store = LocalScrobble.current
    val settings by store.settings.collectAsState()
    val user = settings.lastFmUser
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    var overview by remember { mutableStateOf<LastFmOverview?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf(LastFmFilter.RECENT) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<LastFmEntry?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(user, attempt) {
        if (user == null) return@LaunchedEffect
        error = null
        try {
            overview = loadOverview(store.lastFm, user)
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Throwable) {
            error = "Impossible de charger ton tableau de bord Last.fm."
        }
    }

    fun withSong(
        entry: LastFmEntry,
        action: (SongItem) -> Unit,
    ) {
        selected = null
        message = null
        scope.launch {
            val song = findSong(entry)
            if (song == null) message = "« ${entry.name} » est introuvable sur YouTube Music." else action(song)
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Last.fm", onBack = navigator::back) {
            if (user != null) TextButton(onClick = { attempt++ }) { Text("Actualiser") }
        }
        val current = overview
        when {
            user == null -> Text("Connecte ton compte Last.fm dans les réglages pour voir ton tableau de bord.", modifier = Modifier.padding(24.dp))
            error != null && current == null -> ErrorBox(error.orEmpty(), onRetry = { attempt++ })
            current == null -> LoadingBox()
            else -> {
                val entries =
                    current.lists.getValue(filter).entries.filter { entry ->
                        query.isBlank() || entry.name.contains(query.trim(), ignoreCase = true) || entry.artist?.contains(query.trim(), ignoreCase = true) == true
                    }
                LazyColumn(contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
                    item { OverviewCard(user, current) }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(LastFmFilter.entries) { option ->
                                FilterChip(selected = filter == option, onClick = { filter = option }, label = { Text(option.label) })
                            }
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text("Rechercher dans les scrobbles") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    (message ?: error)?.let { text -> item { Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) } }
                    if (entries.isEmpty()) {
                        item { Text(if (query.isBlank()) "Rien à afficher." else "Aucun résultat.", modifier = Modifier.padding(16.dp)) }
                    }
                    items(entries) { entry ->
                        EntryRow(entry, filter) {
                            when (filter) {
                                LastFmFilter.ARTISTS, LastFmFilter.ALBUMS -> navigator.search(listOfNotNull(entry.artist, entry.name).joinToString(" "))
                                else -> selected = entry
                            }
                        }
                    }
                }
            }
        }
    }

    selected?.let { entry ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(entry.name) },
            text = {
                Column {
                    entry.artist?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    TextButton(onClick = { withSong(entry) { player.playQueue(listOf(it), 0) } }) { Text("Lire dans OpenMusix") }
                    TextButton(onClick = { withSong(entry, player::playRadio) }) { Text("Lancer un mix avec ce titre") }
                    TextButton(onClick = { withSong(entry, player::playNext) }) { Text("Lire ensuite") }
                    TextButton(onClick = { withSong(entry) { player.addToQueue(listOf(it)) } }) { Text("Ajouter à la file d'attente") }
                    entry.url?.let { url ->
                        TextButton(onClick = {
                            selected = null
                            uriHandler.openUri(url)
                        }) { Text("Ouvrir dans Last.fm") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text("Fermer") } },
        )
    }
}

@Composable
private fun OverviewCard(
    user: String,
    overview: LastFmOverview,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(16.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Thumbnail(overview.profile?.image, 56.dp, shape = CircleShape)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(overview.profile?.name ?: user, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${spaced(overview.profile?.scrobbles ?: 0)} scrobbles",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Total("Titres", overview.lists[LastFmFilter.TRACKS]?.total)
                Total("Artistes", overview.lists[LastFmFilter.ARTISTS]?.total)
                Total("Albums", overview.lists[LastFmFilter.ALBUMS]?.total)
            }
        }
    }
}

@Composable
private fun Total(
    label: String,
    value: Long?,
) {
    Column {
        Text(spaced(value ?: 0), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EntryRow(
    entry: LastFmEntry,
    filter: LastFmFilter,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(entry.image, 48.dp, shape = if (filter == LastFmFilter.ARTISTS) CircleShape else RoundedCornerShape(8.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            entry.artist?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val detail =
            when {
                entry.nowPlaying -> "En cours"
                filter != LastFmFilter.RECENT -> "${spaced(entry.playCount.toLong())} écoutes"
                entry.playCount > 1 -> "× ${entry.playCount}"
                else -> null
            }
        detail?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
    }
}

private fun spaced(value: Long): String =
    value
        .toString()
        .reversed()
        .chunked(3)
        .joinToString("\u00A0")
        .reversed()
