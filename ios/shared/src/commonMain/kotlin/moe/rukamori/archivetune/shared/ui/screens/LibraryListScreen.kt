/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import moe.rukamori.archivetune.shared.ui.SongRow
import moe.rukamori.archivetune.shared.podcast.PodcastLibrary
import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.download.DownloadStore
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.ui.SongMenuAction
import moe.rukamori.archivetune.shared.ui.CreatePlaylistDialog
import moe.rukamori.archivetune.shared.library.toItem
import moe.rukamori.archivetune.shared.covers.albumCover
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.download.DownloadState
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.library.visiblePlaylists
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.stats.LocalStats
import moe.rukamori.archivetune.shared.stats.StatsPeriod
import moe.rukamori.archivetune.shared.stats.StatsStore
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.LibrarySection
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.currentSongIdState
import kotlin.time.Clock
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.shared.library.SavedAlbum
import moe.rukamori.archivetune.shared.library.SavedPlaylist

@Composable
fun LibraryListScreen(
    section: LibrarySection,
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
    platform: PlatformServices,
) {
    val library = LocalLibrary.current
    val data by library.data.collectAsState()
    val stats by LocalStats.current.data.collectAsState()
    val downloads = LocalDownloads.current
    val downloadedSongs by downloads.songs.collectAsState()
    val downloadStates by downloads.states.collectAsState()
    val currentId = player.currentSongIdState()
    val scope = rememberCoroutineScope()
    val order = rememberLibraryOrder(section)
    val isGrid = rememberLibraryGrid(section)
    val gridSize = rememberLibraryGridSize(if (section == LibrarySection.ARTISTS) LibraryArtistCell else LibraryGridCell)
    var tagId by rememberSaveable { mutableStateOf<String?>(null) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var songFilter by rememberSaveable { mutableStateOf(SongFilter.ALL) }
    var period by rememberSaveable { mutableStateOf(StatsPeriod.ALL) }
    var creating by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var exportMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(section == LibrarySection.SONGS) }
    var query by rememberSaveable { mutableStateOf("") }
    var showWaiting by rememberSaveable { mutableStateOf(false) }
    val settings by LocalSettings.current.settings.collectAsState()
    val topSongs = remember(stats, period, settings.topLength) { StatsStore.summarize(stats, period, Clock.System.now().epochSeconds, settings.topLength).topSongs }
    val liked = remember(data.likedSongs, order, query) { order.songs(data.likedSongs).matching(query) }
    val offline = remember(downloadedSongs, order, query) { order.songs(downloadedSongs).matching(query) }
    val songs =
        remember(data.likedSongs, downloadedSongs, order, songFilter, query) {
            order.songs(
                when (songFilter) {
                    SongFilter.ALL -> (data.likedSongs + downloadedSongs).distinctBy { it.id }.sortedByDescending { it.addedAt }
                    SongFilter.LIKED -> data.likedSongs
                    SongFilter.DOWNLOADED -> downloadedSongs
                },
            ).matching(query)
        }

    if (creating) {
        CreatePlaylistDialog(
            onCreated = { id ->
                creating = false
                navigator.push(Screen.Playlist(id))
            },
            onDismiss = { creating = false },
        )
    }
    if (importing) {
        ImportPlaylistDialog(
            platform = platform,
            onDone = { id ->
                importing = false
                navigator.push(Screen.Playlist(id))
            },
            onDismiss = { importing = false },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Effacer l'historique ?") },
            confirmButton = {
                TextButton(onClick = {
                    library.clearHistory()
                    confirmClear = false
                }) { Text("Effacer") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Annuler") } },
        )
    }

    LazyColumn(contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
        item(key = "back") {
            LibraryBackBar(
                onBack = navigator::back,
                actions =
                    when (section) {
                        LibrarySection.SMART -> {
                            { LibraryBarAction(AppIcons.Add, "Créer une playlist intelligente") { navigator.push(Screen.SmartPlaylistEditor(null)) } }
                        }
                        LibrarySection.PLAYLISTS -> {
                            {
                                LibraryBarAction(AppIcons.Folder, "Importer une playlist") { importing = true }
                                LibraryBarAction(AppIcons.Add, "Créer une playlist") { creating = true }
                            }
                        }
                        LibrarySection.LIKED, LibrarySection.TOP, LibrarySection.HISTORY, LibrarySection.DOWNLOADS, LibrarySection.SONGS -> {
                            {
                                if (section == LibrarySection.LIKED && liked.isNotEmpty()) {
                                    LibraryBarAction(AppIcons.Share, "Exporter en CSV") { exportCsv(platform, section.label, liked.map { it.toSongItem() }) { exportMessage = it } }
                                }
                                LibraryBarAction(AppIcons.Home, "Accueil", navigator::goHome)
                                LibraryBarAction(AppIcons.Search, "Chercher dans la liste") {
                                    searching = !searching
                                    if (!searching) query = ""
                                }
                            }
                        }
                        else -> null
                    },
            )
        }
        if (searching) item(key = "search") { LibrarySearchField(query) { query = it } }
        when (section) {
            LibrarySection.YOUTUBE -> {
                item(key = "heading") { LibraryHeading(section.label) }
                item { YouTubeLibrary(navigator) }
            }

            LibrarySection.PLEX -> {
                item(key = "heading") { LibraryHeading(section.label) }
                item { PlexLibrary(navigator) }
            }

            LibrarySection.STATS -> {
                item(key = "heading") { LibraryHeading(section.label) }
                item { StatsContent(navigator, player) }
            }

            LibrarySection.SMART -> smartPlaylistList(navigator)

            LibrarySection.SONGS -> {
                item(key = "heading") { LibraryHeading(section.label, songsSummary(songs)) }
                item(key = "filters") { LibraryPills(SongFilter.entries.map { it to it.label }, songFilter) { songFilter = it } }
                if (songs.isEmpty()) {
                    item(key = "empty") { LibraryEmpty(AppIcons.MusicNote, "Aucun titre ici pour le moment. Aime ou télécharge une chanson pour la retrouver ici.") }
                } else {
                    item(key = "controls") {
                        LibraryControls(section, SONG_SORTS) {
                            LibraryRoundButton(AppIcons.Shuffle, "Aléatoire") { player.playQueue(songs.shuffled().map { it.toSongItem() }, 0, title = section.label) }
                            LibraryRoundButton(AppIcons.Play, "Lecture", filled = true) { player.playQueue(songs.map { it.toSongItem() }, 0, title = section.label) }
                        }
                    }
                    librarySongs(songs, currentId, section.label, player)
                }
            }

            LibrarySection.TOP -> {
                val ranked = topSongs.map { it.song }.matching(query)
                val plays = topSongs.associate { it.song.id to it.plays }
                libraryHeroItem(LibraryHeroStyle.Top, "Mon top ${settings.topLength}", ranked, player, actions = downloadAction(ranked, downloads))
                item(key = "periods") { LibraryPills(PERIODS, period) { period = it } }
                if (ranked.isEmpty()) item(key = "empty") { LibraryEmpty(AppIcons.TrendingUp, "Aucun titre écouté pendant cette période.") }
                librarySongs(ranked, currentId, "Mon top ${settings.topLength}", player, numbered = true) { song ->
                    plays[song.id]?.let { if (it < 2) "$it écoute" else "$it écoutes" }
                }
            }

            LibrarySection.LIKED -> {
                libraryHeroItem(
                    LibraryHeroStyle.Favorites,
                    section.label,
                    liked,
                    player,
                    actions = downloadAction(liked, downloads),
                )
                exportMessage?.let { text -> item(key = "export") { LibraryNote(text) } }
                if (liked.isEmpty()) {
                    item(key = "empty") { LibraryEmpty(AppIcons.FavoriteBorder, "Touche le cœur dans le lecteur pour garder une chanson ici.") }
                } else {
                    item(key = "controls") { LibraryControls(section, SONG_SORTS) }
                }
                librarySongs(liked, currentId, section.label, player)
            }

            LibrarySection.DOWNLOADS -> {
                libraryHeroItem(LibraryHeroStyle.Offline, section.label, offline, player)
                item(key = "kinds") { LibraryPills(listOf(false to "Téléchargés", true to "En cours"), showWaiting) { showWaiting = it } }
                if (showWaiting) {
                    val waiting = downloads.waiting(downloadStates)
                    if (waiting.isEmpty()) item(key = "nothing") { LibraryEmpty(AppIcons.Download, "Aucun téléchargement en cours.") }
                    items(waiting, key = { "waiting-${it.first.id}" }) { (song, state) ->
                        SongRow(
                            song = song,
                            isCurrent = song.id == currentId,
                            onClick = { if (state is DownloadState.Failed) downloads.download(song) },
                            note =
                                when (state) {
                                    is DownloadState.Running -> "${(state.fraction * 100).toInt()} %"
                                    is DownloadState.Failed -> "Réessayer"
                                    else -> "En attente"
                                },
                        )
                    }
                    return@LazyColumn
                }
                if (offline.isEmpty()) {
                    item(key = "empty") {
                        LibraryEmpty(AppIcons.Download, "Touche ⬇ dans le lecteur, ou « Télécharger » sur un album ou une playlist, pour écouter sans connexion.")
                    }
                } else {
                    item(key = "controls") { LibraryControls(section, SONG_SORTS) }
                }
                librarySongs(offline, currentId, section.label, player)
            }

            LibrarySection.HISTORY -> {
                val now = Clock.System.now().toEpochMilliseconds()
                libraryHeroItem(
                    LibraryHeroStyle.History,
                    section.label,
                    data.history,
                    player,
                    actions =
                        if (data.history.isEmpty()) {
                            null
                        } else {
                            { LibraryHeroAction(AppIcons.Delete, "Effacer l'historique") { confirmClear = true } }
                        },
                )
                if (data.history.isEmpty()) {
                    item(key = "empty") { LibraryEmpty(AppIcons.History, "Les chansons que tu écoutes apparaîtront ici.") }
                } else {
                    item(key = "space") { Spacer(Modifier.height(10.dp)) }
                }
                val offset = PodcastLibrary.utcOffsetSec()
                val heard = data.history.matching(query)
                heard.groupBy { dayText(it.addedAt, now, offset) }.forEach { (day, songs) ->
                    item(key = "day-$day") { LibraryDay(day, songs.size) }
                    librarySongs(
                        songs,
                        currentId,
                        day,
                        player,
                        actions = { song -> listOf(SongMenuAction(AppIcons.Delete, "Retirer de l'historique") { library.removeFromHistory(song.id, song.addedAt) }) },
                    ) { song -> timeText(song.addedAt, offset) }
                }
            }

            LibrarySection.ALBUMS -> {
                val albums = order.albums(data.albums)
                item(key = "heading") { LibraryHeading(section.label, countText(albums.size, "album")) }
                if (albums.isEmpty()) {
                    item(key = "empty") { LibraryEmpty(AppIcons.Album, "Ajoute un album depuis sa page pour le retrouver ici.") }
                } else {
                    item(key = "controls") { LibraryControls(section, ALBUM_SORTS, canChangeView = true) }
                }
                val details: (SavedAlbum) -> String = { album ->
                    listOfNotNull(album.artists.joinToString { it.name }.takeIf { it.isNotBlank() }, album.year?.toString()).joinToString(" • ")
                }
                if (isGrid) {
                    libraryGrid(albums, gridSize.columns, key = { it.browseId }) { album ->
                        LibraryCard(album.title, details(album), albumCover(album.browseId, album.thumbnail), gridSize.cell, item = album.toItem()) { navigator.push(Screen.Album(album.browseId)) }
                    }
                } else {
                    items(albums, key = { "album-${it.browseId}" }) { album ->
                        LibraryCollectionRow(album.title, details(album), albumCover(album.browseId, album.thumbnail), item = album.toItem()) { navigator.push(Screen.Album(album.browseId)) }
                    }
                }
            }

            LibrarySection.ARTISTS -> {
                val artists = order.artists(data.artists)
                item(key = "heading") { LibraryHeading(section.label, countText(artists.size, "artiste")) }
                if (artists.isEmpty()) {
                    item(key = "empty") { LibraryEmpty(AppIcons.Person, "Touche le cœur sur la page d'un artiste pour le suivre et le retrouver ici.") }
                } else {
                    item(key = "controls") { LibraryControls(section, NAME_SORTS, canChangeView = true) }
                }
                if (isGrid) {
                    libraryGrid(artists, gridSize.columns, key = { it.id }) { artist ->
                        LibraryArtistCard(artist.name, artist.thumbnail, gridSize.cell, item = artist.toItem()) { navigator.push(Screen.Artist(artist.id)) }
                    }
                } else {
                    items(artists, key = { "artist-${it.id}" }) { artist ->
                        LibraryCollectionRow(artist.name, "", artist.thumbnail, shape = CircleShape, item = artist.toItem()) { navigator.push(Screen.Artist(artist.id)) }
                    }
                }
            }

            LibrarySection.PLAYLISTS -> {
                val playlists = order.playlists(visiblePlaylists(data, tagId, showHidden))
                item(key = "heading") { LibraryHeading(section.label, countText(playlists.size, "playlist")) }
                if (data.playlistTags.isNotEmpty() || data.hiddenPlaylists.isNotEmpty()) {
                    item(key = "tags") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = LibraryGutter, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(data.playlistTags, key = { it.id }) { tag ->
                                LibraryPill(tag.name, tagId == tag.id, leading = { TagDot(tag.color) }) { tagId = if (tagId == tag.id) null else tag.id }
                            }
                            if (data.hiddenPlaylists.isNotEmpty()) {
                                item { LibraryPill("Masquées (${data.hiddenPlaylists.size})", showHidden) { showHidden = !showHidden } }
                            }
                        }
                    }
                }
                if (playlists.isEmpty()) {
                    item(key = "empty") { LibraryEmpty(AppIcons.LibraryMusic, "Touche + pour créer une playlist, ou ajoute-en une depuis sa page.") }
                } else {
                    item(key = "controls") { LibraryControls(section, NAME_SORTS, canChangeView = true) }
                }
                val details: (SavedPlaylist) -> String = { listOfNotNull(it.author, it.songCountText).joinToString(" • ") }
                val play: (SavedPlaylist) -> Unit = { playlist -> scope.launch { player.playSavedPlaylist(playlist, library) } }
                if (isGrid) {
                    libraryGrid(playlists, gridSize.columns, key = { it.id }) { playlist ->
                        LibraryCard(playlist.title, details(playlist), playlist.thumbnail, gridSize.cell, onPlay = { play(playlist) }, item = playlist.toItem()) {
                            navigator.push(Screen.Playlist(playlist.id))
                        }
                    }
                } else {
                    items(playlists, key = { "playlist-${it.id}" }) { playlist ->
                        LibraryCollectionRow(playlist.title, details(playlist), playlist.thumbnail, onPlay = { play(playlist) }, item = playlist.toItem()) {
                            navigator.push(Screen.Playlist(playlist.id))
                        }
                    }
                }
            }
        }
    }
}

private enum class SongFilter(
    val label: String,
) {
    ALL("Tous"),
    LIKED("Aimés"),
    DOWNLOADED("Téléchargés"),
}

private val PERIODS = listOf(StatsPeriod.ALL to "Toujours", StatsPeriod.DAY to "24 h", StatsPeriod.WEEK to "Semaine", StatsPeriod.MONTH to "Mois", StatsPeriod.YEAR to "Année")
private val SONG_SORTS = listOf(LibrarySort.RECENT, LibrarySort.TITLE, LibrarySort.ARTIST)
private val ALBUM_SORTS = listOf(LibrarySort.RECENT, LibrarySort.TITLE, LibrarySort.ARTIST, LibrarySort.YEAR)
private val NAME_SORTS = listOf(LibrarySort.RECENT, LibrarySort.TITLE)

private fun downloadAction(
    songs: List<SavedSong>,
    downloads: DownloadStore,
): (@Composable RowScope.() -> Unit)? = if (songs.isEmpty()) null else ({ LibraryHeroAction(AppIcons.Download, "Tout télécharger") { downloads.downloadAll(songs.map { it.toSongItem() }) } })

private const val DAY_MS = 86_400_000L
private val WEEKDAYS = listOf("Dimanche", "Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi", "Samedi")

internal fun dayText(
    atMs: Long,
    nowMs: Long,
    offsetSec: Int,
): String {
    val day = (atMs + offsetSec * 1000L).floorDiv(DAY_MS)
    return when (val ago = (nowMs + offsetSec * 1000L).floorDiv(DAY_MS) - day) {
        0L -> "Aujourd'hui"
        1L -> "Hier"
        in 2L..6L -> WEEKDAYS[StatsStore.weekday(atMs / 1000, offsetSec)]
        in 7L..13L -> "La semaine dernière"
        in 14L..30L -> "Ce mois-ci"
        else -> if (ago < 0 || ago > 365) "Plus ancien" else "Il y a plus d'un mois"
    }
}

internal fun timeText(
    atMs: Long,
    offsetSec: Int,
): String? {
    if (atMs <= 0L) return null
    val minutes = (atMs + offsetSec * 1000L).mod(DAY_MS) / 60_000L
    return "${(minutes / 60).toString().padStart(2, '0')} h ${(minutes % 60).toString().padStart(2, '0')}"
}

@Composable
private fun LibraryDay(
    day: String,
    count: Int,
) = Row(Modifier.fillMaxWidth().padding(start = LibraryGutter, end = LibraryGutter, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(day, color = MaterialTheme.colorScheme.onBackground, fontSize = 20.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
    Text(songsText(count), color = librarySecondaryTextColor(), fontSize = 13.sp, letterSpacing = 0.sp)
}

private fun countText(
    count: Int,
    word: String,
): String = "${groupedCount(count)} $word${if (count < 2) "" else "s"}"

@Composable
internal fun LibraryNote(text: String) {
    Text(
        text,
        color = librarySecondaryTextColor(),
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
        modifier = Modifier.padding(horizontal = LibraryGutter, vertical = 10.dp),
    )
}

@Composable
internal fun EmptyText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(32.dp),
    )
}
