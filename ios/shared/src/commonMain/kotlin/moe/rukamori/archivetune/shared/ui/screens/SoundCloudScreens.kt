/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.soundcloud.SoundCloud
import moe.rukamori.archivetune.shared.soundcloud.SoundCloudResults
import moe.rukamori.archivetune.shared.ui.ErrorBox
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.SongRow
import moe.rukamori.archivetune.shared.ui.currentSongIdState

internal fun LazyListScope.soundCloudResults(
    results: SoundCloudResults,
    query: String,
    navigator: Navigator,
    player: PlayerController,
    currentId: String?,
) {
    if (results.tracks.isEmpty() && results.sets.isEmpty() && results.users.isEmpty()) {
        item {
            Text("Aucun résultat sur SoundCloud.", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().padding(32.dp))
        }
        return
    }
    if (results.users.isNotEmpty()) {
        item { SettingsSection("Artistes") }
        items(results.users, key = { "sc-user-${it.id}" }) { user ->
            ActionRow(user.username, "Artiste SoundCloud") { navigator.push(Screen.SoundCloudList(user.id, user.username, isUser = true)) }
        }
    }
    if (results.tracks.isNotEmpty()) {
        item { SettingsSection("Chansons") }
        itemsIndexed(results.tracks, key = { _, song -> "sc-${song.id}" }) { index, song ->
            SongRow(
                song = song,
                isCurrent = currentId == song.id,
                onClick = { player.playQueue(results.tracks, index, title = "SoundCloud : $query", continueWithRadio = false) },
            )
        }
    }
    if (results.sets.isNotEmpty()) {
        item { SettingsSection("Albums et playlists") }
        items(results.sets, key = { "sc-set-${it.id}" }) { set ->
            ActionRow(set.title, listOfNotNull(set.user?.username, "${set.trackCount} titres").joinToString(" • ")) {
                navigator.push(Screen.SoundCloudList(set.id, set.title, isUser = false))
            }
        }
    }
}

@Composable
fun SoundCloudListScreen(
    screen: Screen.SoundCloudList,
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    var songs by remember(screen) { mutableStateOf<List<SongItem>?>(null) }
    var failed by remember(screen) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val currentId = player.currentSongIdState()

    LaunchedEffect(screen, retry) {
        failed = false
        try {
            songs = if (screen.isUser) SoundCloud.shared.userTracks(screen.id) else SoundCloud.shared.setTracks(screen.id)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            failed = true
        }
    }

    fun play(
        list: List<SongItem>,
        index: Int,
    ) = player.playQueue(list, index, title = screen.title, continueWithRadio = false)

    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = screen.title, onBack = navigator::back) }
        val list = songs
        when {
            failed -> item { ErrorBox("SoundCloud ne répond pas.", onRetry = { retry++ }) }
            list == null -> item { LoadingBox() }
            list.isEmpty() -> item { Text("Aucune chanson à écouter ici.", modifier = Modifier.padding(32.dp)) }
            else -> {
                item {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { play(list, 0) }) { Text("Lecture") }
                        OutlinedButton(onClick = { play(list.shuffled(), 0) }) { Text("Aléatoire") }
                    }
                }
                itemsIndexed(list, key = { _, song -> song.id }) { index, song ->
                    SongRow(song = song, isCurrent = currentId == song.id, onClick = { play(list, index) })
                }
            }
        }
    }
}
