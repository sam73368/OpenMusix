/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.library.Pin
import moe.rukamori.archivetune.shared.library.toItem
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.LocalAddToPlaylist
import moe.rukamori.archivetune.shared.ui.LocalSongMenuWith
import moe.rukamori.archivetune.shared.ui.LocalSwipePlayer
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.SongMenuAction
import moe.rukamori.archivetune.shared.ui.SongRow
import moe.rukamori.archivetune.shared.ui.currentSongIdState
import moe.rukamori.archivetune.shared.ui.player.ReorderHandle
import moe.rukamori.archivetune.shared.ui.player.rememberQueueReorder

/** A playlist kept on the phone: same page as a YouTube one, and everything in it can be changed. */
@Composable
internal fun OwnPlaylistScreen(
    playlistId: String,
    navigator: Navigator,
    player: PlayerController,
    platform: PlatformServices,
    contentPadding: PaddingValues,
) {
    val library = LocalLibrary.current
    val data by library.data.collectAsState()
    val downloads = LocalDownloads.current
    val downloadedSongs by downloads.songs.collectAsState()
    val settingsStore = LocalSettings.current
    val settings by settingsStore.settings.collectAsState()
    val addToPlaylist = LocalAddToPlaylist.current
    val songMenu = LocalSongMenuWith.current
    val currentId = player.currentSongIdState()
    val playlist = data.ownPlaylists.firstOrNull { it.id == playlistId }
    val songs = remember(playlist?.songs) { playlist?.songs.orEmpty().map { it.toSongItem() } }
    val shown = remember(playlist) { playlist?.toSaved()?.toItem() }
    val tone = rememberPageTone(playlist?.cover)
    val topInset = contentPadding.calculateTopPadding()
    val unlocked = songs.size > 1 && !settings.playlistLocked
    val listState = rememberLazyListState()
    val reorder = rememberQueueReorder(listState, songs, itemsAbove = 2)
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val drop: () -> Unit = { reorder.finish(songs)?.let { move -> library.moveInOwnPlaylist(playlistId, move.from, move.to) } }

    if (renaming && playlist != null) {
        RenamePlaylistDialog(playlist.name, onRename = { library.renameOwnPlaylist(playlistId, it) }, onDismiss = { renaming = false })
    }
    if (deleting && playlist != null) {
        DeletePlaylistDialog(
            playlist.name,
            onDelete = {
                navigator.back()
                library.deleteOwnPlaylist(playlistId)
            },
            onDismiss = { deleting = false },
        )
    }
    ToneBackground(tone) {
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()), modifier = Modifier.fillMaxSize()) {
            if (playlist != null && shown != null) {
                item(key = "hero") {
                    val seconds = songs.sumOf { (it.duration ?: 0).toLong() }
                    CollectionHero(
                        artwork = playlist.cover,
                        tone = tone,
                        title = playlist.name,
                        subtitle = "Sur l'iPhone",
                        details = listOfNotNull(songsText(songs.size), longDuration(seconds).takeIf { seconds > 0 }).joinToString(" • "),
                        onSubtitle = null,
                        onPlay = { player.playQueue(songs, 0, title = playlist.name) },
                        onShuffle = { player.playQueue(songs.shuffled(), 0, title = playlist.name) },
                        downloadedCount = songs.count { song -> downloadedSongs.any { it.id == song.id } },
                        totalCount = songs.size,
                        onDownloadAll = { downloads.downloadAll(songs) },
                    )
                }
                item(key = "tools") {
                    PlaylistTools(
                        playlist = shown,
                        songs = songs,
                        platform = platform,
                        locked = settings.playlistLocked.takeIf { songs.size > 1 },
                        onLock = { settingsStore.update { it.copy(playlistLocked = !it.playlistLocked) } },
                        error = null,
                    )
                }
                if (songs.isEmpty()) {
                    item(key = "empty") { LibraryEmpty(AppIcons.MusicNote, "Ouvre le menu d'une chanson, puis « Ajouter à une playlist », pour la mettre ici.") }
                }
                itemsIndexed(reorder.rows, key = { _, row -> row.key }) { index, row ->
                    val moving = reorder.dragged == row.key
                    CompositionLocalProvider(LocalSwipePlayer provides if (unlocked) null else LocalSwipePlayer.current) {
                        Box(
                            (if (moving || !unlocked) Modifier else Modifier.animateItem())
                                .zIndex(if (moving) 1f else 0f)
                                .graphicsLayer { translationY = reorder.offsetOf(row.key) }
                                .background(if (moving) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent),
                        ) {
                            SongRow(
                                song = row.song,
                                isCurrent = currentId == row.song.id,
                                onClick = { player.playQueue(songs, index, title = playlist.name) },
                                onMore =
                                    songMenu?.let { open ->
                                        {
                                            open(
                                                row.song,
                                                listOf(
                                                    SongMenuAction(AppIcons.Delete, "Retirer de la playlist") {
                                                        library.removeFromOwnPlaylist(playlistId, index, row.song.id)
                                                    },
                                                ),
                                                null,
                                            )
                                        }
                                    },
                                trailing = if (unlocked) ({ tint -> ReorderHandle(reorder, row.key, tint, drop) }) else null,
                            )
                        }
                    }
                }
            }
        }
        val pinned = data.pins.any { it.id == playlistId }
        HeroHeader(
            navigator = navigator,
            topInset = topInset,
            title = playlist?.name,
            list = listState,
            menu =
                if (shown == null) {
                    emptyList()
                } else {
                    listOfNotNull(
                        HeroMenuItem(AppIcons.Edit, "Modifier le nom") { renaming = true },
                        HeroMenuItem(AppIcons.Queue, "Ajouter à la file d'attente") { player.addToQueue(songs) }.takeIf { songs.isNotEmpty() },
                        addToPlaylist?.takeIf { songs.isNotEmpty() }?.let { add -> HeroMenuItem(AppIcons.PlaylistAdd, "Ajouter à une playlist") { add(songs) } },
                        HeroMenuItem(if (pinned) AppIcons.BookmarkFilled else AppIcons.Bookmark, if (pinned) "Retirer de l'accès rapide" else "Épingler à l'accès rapide") {
                            Pin.of(shown)?.let(library::togglePin)
                        },
                        HeroMenuItem(AppIcons.Delete, "Supprimer la playlist") { deleting = true },
                    )
                },
        )
    }
}
