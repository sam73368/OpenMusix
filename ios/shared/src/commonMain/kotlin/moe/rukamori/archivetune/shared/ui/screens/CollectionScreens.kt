/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import moe.rukamori.archivetune.innertube.renamePlaylist
import moe.rukamori.archivetune.innertube.removeFromPlaylist
import moe.rukamori.archivetune.innertube.deletePlaylist
import moe.rukamori.archivetune.shared.ui.SongMenuAction
import moe.rukamori.archivetune.shared.ui.LocalSongMenuWith
import moe.rukamori.archivetune.shared.ui.LocalAddToPlaylist
import moe.rukamori.archivetune.shared.library.Pin
import moe.rukamori.archivetune.shared.library.LibraryStore
import moe.rukamori.archivetune.shared.library.LibraryData
import moe.rukamori.archivetune.shared.covers.albumCover
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.innertube.pages.AlbumPage
import moe.rukamori.archivetune.innertube.pages.ArtistItemsPage
import moe.rukamori.archivetune.innertube.pages.ArtistPage
import moe.rukamori.archivetune.innertube.pages.PlaylistPage
import moe.rukamori.archivetune.shared.catalog.AlbumEditions
import moe.rukamori.archivetune.shared.catalog.SharedCatalog
import moe.rukamori.archivetune.shared.catalog.TextFold
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.library.FollowedArtist
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.library.PlaylistOrder
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.ErrorBox
import moe.rukamori.archivetune.shared.ui.ItemCard
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.LocalSwipePlayer
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.SectionTitle
import moe.rukamori.archivetune.shared.ui.SongRow
import moe.rukamori.archivetune.shared.ui.TextSharing
import moe.rukamori.archivetune.shared.ui.currentSongIdState
import moe.rukamori.archivetune.shared.ui.player.ReorderHandle
import moe.rukamori.archivetune.shared.ui.player.rememberQueueReorder

/** Loads something once per key, with retry. */
@Composable
private fun <T> rememberLoad(
    key: Any,
    loader: suspend () -> Result<T>,
): Triple<T?, String?, () -> Unit> {
    var reload by remember(key) { mutableIntStateOf(0) }
    var data by remember(key) { mutableStateOf<T?>(null) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    LaunchedEffect(key, reload) {
        error = null
        loader().onSuccess { data = it }.onFailure { error = it.message ?: it.toString() }
    }
    return Triple(data, error, { reload++ })
}

@Composable
fun AlbumScreen(
    screen: Screen.Album,
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val (page, error, retry) = rememberLoad<AlbumPage>(screen.browseId) { YouTube.album(screen.browseId) }
    val currentId = player.currentSongIdState()
    val addToPlaylist = LocalAddToPlaylist.current
    val library = LocalLibrary.current
    val libraryData by library.data.collectAsState()
    val downloads = LocalDownloads.current
    val downloadedSongs by downloads.songs.collectAsState()
    val versions =
        remember(page) {
            val loaded = page ?: return@remember emptyList<AlbumItem>()
            val album = loaded.album
            val related =
                loaded.otherVersions.filter { version ->
                    version.id != album.id &&
                        AlbumEditions.sameFamilyTitles(version.title, album.title) &&
                        AlbumEditions.sharesArtist(album, version)
                }
            (SharedCatalog.editions.siblingsOf(album.id) + related)
                .filter { it.id != album.id }
                .distinctBy { it.id }
                .let { withoutRepeats(it, album) }
                .sortedBy { it.year ?: Int.MAX_VALUE }
        }
    val artwork = page?.album?.let { albumCover(it.id, it.thumbnail) }
    val tone = rememberPageTone(artwork)
    val topInset = contentPadding.calculateTopPadding()
    ToneBackground(tone) {
        val list = rememberLazyListState()
        LazyColumn(state = list, contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()), modifier = Modifier.fillMaxSize()) {
            if (page == null) item { Spacer(Modifier.height(topInset + 56.dp)) }
            when {
                error != null -> item { ErrorBox(error, onRetry = retry) }
                page == null -> item { LoadingBox() }
                else -> {
                    val album = page.album
                    val songs = page.songs
                    val seconds = songs.sumOf { (it.duration ?: 0).toLong() }
                    item {
                        CollectionHero(
                            artwork = artwork,
                            tone = tone,
                            title = album.title,
                            subtitle = album.artists.orEmpty().joinToString { it.name },
                            details = listOfNotNull(album.year?.toString(), "${songs.size} titres", longDuration(seconds).takeIf { seconds > 0 }).joinToString(" • "),
                            onSubtitle = album.artists?.firstNotNullOfOrNull { it.id }?.let { id -> { navigator.push(Screen.Artist(id)) } },
                            onPlay = { player.playQueue(songs, 0, title = album.title) },
                            onShuffle = { player.playQueue(songs.shuffled(), 0, title = album.title) },
                            downloadedCount = songs.count { song -> downloadedSongs.any { it.id == song.id } },
                            totalCount = songs.size,
                            onDownloadAll = { downloads.downloadAll(songs) },
                        )
                    }
                    item { SectionTitle("Titres") }
                    itemsIndexed(songs, key = { index, song -> "$index-${song.id}" }) { index, song ->
                        SongRow(
                            song = song,
                            isCurrent = currentId == song.id,
                            index = index + 1,
                            showThumbnail = false,
                            // Album semantics fixed on Android too: the queue is the whole album,
                            // starting from the tapped track.
                            onClick = { player.playQueue(songs, index, title = album.title) },
                        )
                    }
                    if (versions.isNotEmpty()) {
                        item { SectionTitle("Autres versions") }
                        item { ItemRow(versions, navigator, player) }
                    }
                }
            }
        }
        val album = page?.album
        HeroHeader(
            navigator = navigator,
            topInset = topInset,
            title = album?.title,
            list = list,
            liked = album?.let { loaded -> libraryData.albums.any { it.browseId == loaded.browseId } },
            onLike = { album?.let(library::toggleAlbum) },
            menu =
                if (album == null) {
                    emptyList()
                } else {
                    listOfNotNull(
                        HeroMenuItem(AppIcons.Queue, "Ajouter à la file d'attente") { player.addToQueue(page?.songs.orEmpty()) },
                        addToPlaylist?.let { add -> HeroMenuItem(AppIcons.PlaylistAdd, "Ajouter à une playlist") { add(page?.songs.orEmpty()) } },
                        pinMenuItem(album, libraryData, library),
                        HeroMenuItem(AppIcons.Image, "Changer la pochette") {
                            navigator.push(
                                Screen.CoverPicker(
                                    albumId = album.id,
                                    title = album.title,
                                    query = (album.artists.orEmpty().map { it.name } + album.title).joinToString(" "),
                                    currentThumbnail = album.thumbnail,
                                ),
                            )
                        },
                        TextSharing.share?.let { share -> HeroMenuItem(AppIcons.Share, "Partager") { share(album.shareLink) } },
                    )
                },
        )
    }
}

internal fun withoutRepeats(
    versions: List<AlbumItem>,
    album: AlbumItem,
): List<AlbumItem> {
    fun key(item: AlbumItem) = TextFold.spaceNonWord(TextFold.fold(item.title)).trim()

    return versions
        .filterNot { key(it) == key(album) && it.explicit == album.explicit && it.year == album.year }
        .groupBy { key(it) }
        .values
        .flatMap { same ->
            val years = same.mapNotNull { it.year }.distinct()
            if (years.size <= 1) {
                listOf(same.firstOrNull { it.explicit && it.year != null } ?: same.firstOrNull { it.year != null } ?: same.first())
            } else {
                same.filter { it.year != null }.groupBy { it.year }.values.map { twins -> twins.firstOrNull { it.explicit } ?: twins.first() }
            }
        }
}

private fun pinMenuItem(
    item: YTItem,
    data: LibraryData,
    library: LibraryStore,
): HeroMenuItem? {
    val pin = Pin.of(item) ?: return null
    val pinned = data.pins.any { it.id == pin.id }
    return HeroMenuItem(if (pinned) AppIcons.BookmarkFilled else AppIcons.Bookmark, if (pinned) "Retirer de l'accès rapide" else "Épingler à l'accès rapide") {
        library.togglePin(pin)
    }
}

@Composable
fun PlaylistScreen(
    screen: Screen.Playlist,
    navigator: Navigator,
    player: PlayerController,
    platform: PlatformServices,
    contentPadding: PaddingValues,
) {
    val (data, error, retry) =
        rememberLoad<Pair<PlaylistPage, List<SongItem>>>(screen.playlistId) { YouTube.playlistAllSongs(screen.playlistId) }
    val currentId = player.currentSongIdState()
    val library = LocalLibrary.current
    val libraryData by library.data.collectAsState()
    val downloads = LocalDownloads.current
    val downloadedSongs by downloads.songs.collectAsState()
    val artwork = data?.first?.playlist?.thumbnail
    val tone = rememberPageTone(artwork)
    val settingsStore = LocalSettings.current
    val settings by settingsStore.settings.collectAsState()
    var order by remember(data) { mutableStateOf(data?.second.orEmpty()) }
    var moveError by remember(screen.playlistId) { mutableStateOf<String?>(null) }
    val editable = data?.first?.playlist?.isEditable == true && PlaylistOrder.canMove(order)
    val unlocked = editable && !settings.playlistLocked
    val listState = rememberLazyListState()
    val reorder = rememberQueueReorder(listState, order, itemsAbove = 2)
    val drop: () -> Unit = {
        reorder.finish(order)?.let { move ->
            moveError = null
            order =
                PlaylistOrder.move(screen.playlistId, order, move.from, move.to) {
                    moveError = "Le déplacement n'a pas été enregistré sur YouTube Music."
                    order = data?.second.orEmpty()
                    retry()
                }
        }
    }
    val scope = rememberCoroutineScope()
    val addToPlaylist = LocalAddToPlaylist.current
    val songMenu = LocalSongMenuWith.current
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val remove: (SongItem, String) -> Unit = { song, entry ->
        moveError = null
        val before = order
        order = order.filterNot { it.setVideoId == entry }
        scope.launch {
            YouTube.removeFromPlaylist(screen.playlistId, song.id, entry).onFailure {
                moveError = "La chanson n'a pas été retirée sur YouTube Music."
                order = before
            }
        }
    }
    data?.first?.playlist?.let { playlist ->
        if (renaming) {
            RenamePlaylistDialog(
                playlist.title,
                onRename = { name ->
                    scope.launch {
                        YouTube.renamePlaylist(playlist.id, name).onSuccess { retry() }.onFailure { moveError = "Le nom n'a pas été changé sur YouTube Music." }
                    }
                },
                onDismiss = { renaming = false },
            )
        }
        if (deleting) {
            DeletePlaylistDialog(
                playlist.title,
                onDelete = {
                    scope.launch {
                        YouTube
                            .deletePlaylist(playlist.id)
                            .onSuccess {
                                if (library.isPlaylistSaved(playlist.id)) library.togglePlaylist(playlist)
                                navigator.back()
                            }.onFailure { moveError = "La playlist n'a pas été supprimée sur YouTube Music." }
                    }
                },
                onDismiss = { deleting = false },
            )
        }
    }
    val topInset = contentPadding.calculateTopPadding()
    ToneBackground(tone) {
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()), modifier = Modifier.fillMaxSize()) {
            if (data == null) item { Spacer(Modifier.height(topInset + 56.dp)) }
            when {
                error != null -> item { ErrorBox(error, onRetry = retry) }
                data == null -> item { LoadingBox() }
                else -> {
                    val page = data.first
                    val songs = order
                    val playlist = page.playlist
                    val seconds = songs.sumOf { (it.duration ?: 0).toLong() }
                    item {
                        CollectionHero(
                            artwork = artwork,
                            tone = tone,
                            title = playlist.title,
                            subtitle = playlist.author?.name.orEmpty(),
                            details = listOfNotNull(playlist.songCountText ?: "${songs.size} titres", longDuration(seconds).takeIf { seconds > 0 }).joinToString(" • "),
                            onSubtitle = null,
                            onPlay = { player.playQueue(songs, 0, title = playlist.title) },
                            onShuffle = { player.playQueue(songs.shuffled(), 0, title = playlist.title) },
                            downloadedCount = songs.count { song -> downloadedSongs.any { it.id == song.id } },
                            totalCount = songs.size,
                            onDownloadAll = { downloads.downloadAll(songs) },
                        )
                    }
                    item {
                        PlaylistTools(
                            playlist = playlist,
                            songs = songs,
                            platform = platform,
                            locked = settings.playlistLocked.takeIf { editable },
                            onLock = { settingsStore.update { it.copy(playlistLocked = !it.playlistLocked) } },
                            error = moveError,
                        )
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
                                    onClick = { player.playQueue(songs, index, title = playlist.title) },
                                    onMore =
                                        row.song.setVideoId?.takeIf { playlist.isEditable }?.let { entry ->
                                            songMenu?.let { open ->
                                                { open(row.song, listOf(SongMenuAction(AppIcons.Delete, "Retirer de la playlist") { remove(row.song, entry) }), null) }
                                            }
                                        },
                                    trailing = if (unlocked) ({ tint -> ReorderHandle(reorder, row.key, tint, drop) }) else null,
                                )
                            }
                        }
                    }
                }
            }
        }
        val playlist = data?.first?.playlist
        HeroHeader(
            navigator = navigator,
            topInset = topInset,
            title = playlist?.title,
            list = listState,
            liked = playlist?.let { loaded -> libraryData.playlists.any { it.id == loaded.id } },
            onLike = { playlist?.let(library::togglePlaylist) },
            menu =
                if (playlist == null) {
                    emptyList()
                } else {
                    listOfNotNull(
                        HeroMenuItem(AppIcons.Queue, "Ajouter à la file d'attente") { player.addToQueue(order) },
                        addToPlaylist?.let { add -> HeroMenuItem(AppIcons.PlaylistAdd, "Ajouter à une playlist") { add(order) } },
                        pinMenuItem(playlist, libraryData, library),
                        HeroMenuItem(AppIcons.Edit, "Modifier le nom") { renaming = true }.takeIf { playlist.isEditable },
                        HeroMenuItem(AppIcons.Delete, "Supprimer la playlist") { deleting = true }.takeIf { playlist.isEditable },
                        TextSharing.share?.let { share -> HeroMenuItem(AppIcons.Share, "Partager") { share(playlist.shareLink) } },
                        HeroMenuItem(AppIcons.Download, "Exporter en CSV") { exportCsv(platform, playlist.title, order) { moveError = it } },
                    )
                },
        )
    }
}

@Composable
fun ArtistScreen(
    screen: Screen.Artist,
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val (page, error, retry) = rememberLoad<ArtistPage>(screen.browseId) { YouTube.artist(screen.browseId) }
    val currentId = player.currentSongIdState()
    val albums =
        remember(page) {
            page?.sections.orEmpty().flatMap { it.items }.filterIsInstance<AlbumItem>().cleanForDisplay().distinctBy { it.id }
        }
    val albumView = rememberAlbumView(albums, page?.artist?.title)
    val sections =
        remember(page, albumView) {
            page?.sections.orEmpty().mapNotNull { section ->
                val items = section.items.cleanForDisplay()
                val sectionAlbums = items.filterIsInstance<AlbumItem>()
                when {
                    items.isEmpty() -> null
                    sectionAlbums.size == items.size -> section.copy(items = albumView.newestFirst(sectionAlbums))
                    else -> section.copy(items = items)
                }
            }
        }
    val library = LocalLibrary.current
    val libraryData by library.data.collectAsState()
    val latest = remember(albumView, albums) { albumView.newestFirst(albums).firstOrNull { it.year != null } }
    val tone = rememberPageTone(page?.artist?.thumbnail)
    val topInset = contentPadding.calculateTopPadding()
    ToneBackground(tone) {
        val list = rememberLazyListState()
        LazyColumn(state = list, contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()), modifier = Modifier.fillMaxSize()) {
            if (page == null) item { Spacer(Modifier.height(topInset + 56.dp)) }
            when {
                error != null -> item { ErrorBox(error, onRetry = retry) }
                page == null -> item { LoadingBox() }
                else -> {
                    val artist = page.artist
                    val topSongs = sections.firstOrNull { section -> section.items.isNotEmpty() && section.items.all { it is SongItem } }?.items.orEmpty().filterIsInstance<SongItem>()
                    item {
                        ArtistHero(
                            artist = artist,
                            tone = tone,
                            counts = listOfNotNull("${topSongs.size}+ Titres".takeIf { topSongs.isNotEmpty() }, "${albums.size}+ Albums".takeIf { albums.isNotEmpty() }).joinToString(" • "),
                            followed = libraryData.artists.any { it.id == artist.id },
                            onFollow = { library.toggleArtist(FollowedArtist(artist.id, artist.title, artist.thumbnail)) },
                            onShare = TextSharing.share?.let { share -> { share(artist.shareLink) } },
                            onPlay = { player.playQueue(topSongs, 0, title = artist.title) }.takeIf { topSongs.isNotEmpty() },
                        )
                    }
                    if (latest != null) item { LatestReleaseCard(latest) { navigator.open(latest) } }
                    sections.forEachIndexed { sectionIndex, section ->
                        item(key = "t$sectionIndex") {
                            SectionTitle(
                                section.title,
                                color = MaterialTheme.colorScheme.onBackground,
                                onClick = section.moreEndpoint?.let { endpoint -> { navigator.push(Screen.ArtistItems(section.title, endpoint, artist.title)) } },
                            )
                        }
                        val songs = section.items.filterIsInstance<SongItem>()
                        if (songs.size == section.items.size && songs.isNotEmpty()) {
                            itemsIndexed(songs.take(10), key = { i, song -> "s$sectionIndex-$i-${song.id}" }) { index, song ->
                                SongRow(
                                    song = song,
                                    isCurrent = currentId == song.id,
                                    onClick = { player.playQueue(songs, index, title = artist.title) },
                                )
                            }
                        } else {
                            item(key = "r$sectionIndex") { ItemRow(section.items, navigator, player) }
                        }
                    }
                    page.description?.let { description ->
                        item { SectionTitle("À propos", color = MaterialTheme.colorScheme.onBackground) }
                        item {
                            Text(
                                description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                }
            }
        }
        HeroHeader(
            navigator = navigator,
            topInset = topInset,
            title = page?.artist?.title,
            list = list,
            menu =
                listOfNotNull(
                    page?.artist?.radioEndpoint?.videoId?.let { videoId -> HeroMenuItem(AppIcons.Radio, "Lancer la radio") { playEndpointRadio(player, videoId) } },
                ),
        )
    }
}

@Composable
fun ArtistItemsScreen(
    screen: Screen.ArtistItems,
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val (page, error, retry) = rememberLoad<ArtistItemsPage>(screen.endpoint) { YouTube.artistItems(screen.endpoint) }
    val currentId = player.currentSongIdState()
    var allItems by remember(page) { mutableStateOf(page?.items.orEmpty().cleanForDisplay()) }
    var loadingMore by remember(page) { mutableStateOf(false) }
    val onlyAlbums = allItems.isNotEmpty() && allItems.all { it is AlbumItem }
    LaunchedEffect(page) {
        val first = page ?: return@LaunchedEffect
        if (first.items.isEmpty() || first.items.any { it !is AlbumItem }) return@LaunchedEffect
        var continuation = first.continuation
        var pages = 0
        loadingMore = continuation != null
        while (continuation != null && pages < MAX_ALBUM_PAGES) {
            val next = YouTube.artistItemsContinuation(continuation).getOrNull() ?: break
            allItems = (allItems + next.items.cleanForDisplay()).distinctBy { it.id }
            continuation = next.continuation
            pages++
        }
        loadingMore = false
    }
    val albums = remember(allItems, loadingMore) { if (onlyAlbums && !loadingMore) allItems.filterIsInstance<AlbumItem>() else emptyList() }
    val albumView = rememberAlbumView(albums, screen.artistName)
    val groups = remember(albums, albumView) { albumView.groups(albums) }
    LazyColumn(contentPadding = contentPadding) {
        item {
            ScreenHeader(title = page?.title?.takeIf { it.isNotBlank() } ?: screen.title, onBack = navigator::back) {
                IconButton(onClick = navigator::goHome) { Icon(AppIcons.Home, contentDescription = "Accueil") }
            }
        }
        when {
            error != null -> item { ErrorBox(error, onRetry = retry) }
            page == null -> item { LoadingBox() }
            onlyAlbums && (loadingMore || groups.isEmpty()) -> item { LoadingBox() }
            onlyAlbums -> {
                groups.forEach { group ->
                    if (groups.size > 1) item(key = "g-${group.kind}") { SectionTitle("${group.kind.label} (${group.albums.size})") }
                    items(group.albums.chunked(2), key = { pair -> "${group.kind}-${pair.first().id}" }) { pair ->
                        GridPair(pair, navigator, player)
                    }
                }
            }
            else -> {
                val songs = allItems.filterIsInstance<SongItem>()
                if (songs.isNotEmpty() && songs.size == allItems.size) {
                    itemsIndexed(songs, key = { i, song -> "$i-${song.id}" }) { index, song ->
                        SongRow(song = song, isCurrent = currentId == song.id, onClick = { player.playQueue(songs, index, title = screen.title) })
                    }
                } else {
                    items(allItems.chunked(2)) { pair ->
                        GridPair(pair, navigator, player)
                    }
                }
            }
        }
    }
}

private const val MAX_ALBUM_PAGES = 12

@Composable
private fun GridPair(
    pair: List<YTItem>,
    navigator: Navigator,
    player: PlayerController,
) {
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        val size = maxWidth / 2 - 24.dp
        Row {
            pair.forEach { item ->
                ItemCard(item, onClick = { openOrPlay(item, navigator, player) }, size = size, onPlay = playAlbum(item, player, scope))
            }
        }
    }
}

private fun playAlbum(
    item: YTItem,
    player: PlayerController,
    scope: CoroutineScope,
): (() -> Unit)? {
    val album = item as? AlbumItem ?: return null
    return {
        scope.launch {
            YouTube.album(album.browseId).getOrNull()?.songs?.takeIf { it.isNotEmpty() }?.let { player.playQueue(it, 0, title = album.title) }
        }
    }
}

@Composable
private fun ItemRow(
    items: List<YTItem>,
    navigator: Navigator,
    player: PlayerController,
) {
    val scope = rememberCoroutineScope()
    LazyRow(contentPadding = PaddingValues(horizontal = 4.dp)) {
        items(items.distinctBy { it.id }, key = { it.id }) { item ->
            ItemCard(item, onClick = { openOrPlay(item, navigator, player) }, onPlay = playAlbum(item, player, scope))
        }
    }
}

private fun openOrPlay(
    item: YTItem,
    navigator: Navigator,
    player: PlayerController,
) {
    if (!navigator.open(item) && item is SongItem) player.playRadio(item)
}

private fun playEndpointRadio(
    player: PlayerController,
    videoId: String,
) {
    player.playRadio(
        SongItem(id = videoId, title = "Radio", artists = emptyList(), thumbnail = ""),
    )
}
