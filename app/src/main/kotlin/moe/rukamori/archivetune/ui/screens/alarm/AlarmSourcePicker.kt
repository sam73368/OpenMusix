/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.alarm

import moe.rukamori.archivetune.search.YouTubeSearch
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.alarm.AlarmSource
import moe.rukamori.archivetune.alarm.AlarmSourceType
import moe.rukamori.archivetune.constants.RadioFavoritesKey
import moe.rukamori.archivetune.db.entities.PlaylistEntity
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.radio.RadioFavorites
import moe.rukamori.archivetune.radio.RadioStations
import moe.rukamori.archivetune.utils.rememberPreference

private enum class PickerTab(
    val label: Int,
) {
    QUICK(R.string.alarm_tab_quick),
    PLAYLISTS(R.string.alarm_tab_playlists),
    ALBUMS(R.string.alarm_tab_albums),
    ARTISTS(R.string.alarm_tab_artists),
    SONGS(R.string.alarm_tab_songs),
    RADIO(R.string.alarm_tab_radio),
    ONLINE(R.string.alarm_tab_online),
}

private data class PickerRow(
    val source: AlarmSource,
    @DrawableRes val icon: Int,
)

@DrawableRes
fun AlarmSourceType.iconRes(): Int =
    when (this) {
        AlarmSourceType.SONG -> R.drawable.music_note
        AlarmSourceType.PLAYLIST, AlarmSourceType.ONLINE_PLAYLIST -> R.drawable.queue_music
        AlarmSourceType.ALBUM -> R.drawable.album
        AlarmSourceType.ARTIST -> R.drawable.artist
        AlarmSourceType.RADIO -> R.drawable.radio
        AlarmSourceType.LIKED -> R.drawable.favorite
        AlarmSourceType.DOWNLOADED -> R.drawable.download
        AlarmSourceType.LIBRARY_MIX -> R.drawable.shuffle
        AlarmSourceType.QUICK_PICKS -> R.drawable.playlist_play
        AlarmSourceType.RESUME -> R.drawable.play
        AlarmSourceType.SEARCH -> R.drawable.search
    }

@Composable
fun AlarmSourceType.label(): String =
    stringResource(
        when (this) {
            AlarmSourceType.SONG -> R.string.alarm_source_song
            AlarmSourceType.PLAYLIST, AlarmSourceType.ONLINE_PLAYLIST -> R.string.alarm_source_playlist
            AlarmSourceType.ALBUM -> R.string.alarm_source_album
            AlarmSourceType.ARTIST -> R.string.alarm_source_artist
            AlarmSourceType.RADIO -> R.string.alarm_source_radio
            AlarmSourceType.LIKED -> R.string.alarm_source_liked
            AlarmSourceType.DOWNLOADED -> R.string.alarm_source_downloaded
            AlarmSourceType.LIBRARY_MIX -> R.string.alarm_source_library_mix
            AlarmSourceType.QUICK_PICKS -> R.string.alarm_source_quick_picks
            AlarmSourceType.RESUME -> R.string.alarm_source_resume
            AlarmSourceType.SEARCH -> R.string.alarm_source_search
        },
    )

@Composable
fun AlarmSource.displayTitle(): String = title.ifBlank { type.label() }

@Composable
fun AlarmSourcePicker(
    onDismiss: () -> Unit,
    onPick: (AlarmSource) -> Unit,
) {
    val database = LocalDatabase.current
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(PickerTab.QUICK) }
    var query by rememberSaveable { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<PickerRow>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    val radioFavoritesJson by rememberPreference(RadioFavoritesKey, "")

    val quickRows =
        listOf(
            AlarmSourceType.LIKED,
            AlarmSourceType.DOWNLOADED,
            AlarmSourceType.LIBRARY_MIX,
            AlarmSourceType.QUICK_PICKS,
            AlarmSourceType.RESUME,
        ).map { type -> PickerRow(AlarmSource(type), type.iconRes()) }

    LaunchedEffect(tab, query, radioFavoritesJson) {
        if (tab == PickerTab.QUICK) {
            rows = emptyList()
            return@LaunchedEffect
        }
        loading = true
        if (tab == PickerTab.ONLINE) delay(350)
        val text = query.trim()
        rows =
            runCatching {
                withContext(Dispatchers.IO) {
                    when (tab) {
                        PickerTab.QUICK -> emptyList()
                        PickerTab.PLAYLISTS -> {
                            val fixed =
                                listOf(
                                    PickerRow(
                                        AlarmSource(AlarmSourceType.PLAYLIST, PlaylistEntity.LIKED_PLAYLIST_ID, context.getString(R.string.liked_songs)),
                                        R.drawable.favorite,
                                    ),
                                    PickerRow(
                                        AlarmSource(AlarmSourceType.PLAYLIST, PlaylistEntity.DOWNLOADED_PLAYLIST_ID, context.getString(R.string.downloaded_songs)),
                                        R.drawable.download,
                                    ),
                                )
                            val playlists =
                                (if (text.isBlank()) database.playlistsByNameAsc().first() else database.searchPlaylists(text, 80).first())
                                    .filterNot { it.playlist.isHidden }
                                    .map { playlist ->
                                        PickerRow(
                                            AlarmSource(
                                                type = AlarmSourceType.PLAYLIST,
                                                id = playlist.id,
                                                title = playlist.playlist.name,
                                                subtitle = playlist.songCount.toString(),
                                                thumbnailUrl = playlist.thumbnails.firstOrNull(),
                                            ),
                                            R.drawable.queue_music,
                                        )
                                    }
                            if (text.isBlank()) fixed + playlists else playlists
                        }
                        PickerTab.ALBUMS ->
                            (if (text.isBlank()) database.albumsByNameAsc().first() else database.searchAlbums(text, 80).first())
                                .map { album ->
                                    PickerRow(
                                        AlarmSource(
                                            type = AlarmSourceType.ALBUM,
                                            id = album.id,
                                            title = album.album.title,
                                            subtitle = album.artists.joinToString { it.name },
                                            thumbnailUrl = album.album.thumbnailUrl,
                                        ),
                                        R.drawable.album,
                                    )
                                }
                        PickerTab.ARTISTS ->
                            (if (text.isBlank()) database.artistsByNameAsc().first() else database.searchArtists(text, 80).first())
                                .map { artist ->
                                    PickerRow(
                                        AlarmSource(
                                            type = AlarmSourceType.ARTIST,
                                            id = artist.id,
                                            title = artist.artist.name,
                                            thumbnailUrl = artist.artist.thumbnailUrl,
                                        ),
                                        R.drawable.artist,
                                    )
                                }
                        PickerTab.SONGS ->
                            (
                                if (text.isBlank()) {
                                    database.likedSongs(moe.rukamori.archivetune.constants.SongSortType.CREATE_DATE, true).first().take(200)
                                } else {
                                    database.searchSongs(text, 100).first()
                                }
                            ).map { song ->
                                PickerRow(
                                    AlarmSource(
                                        type = AlarmSourceType.SONG,
                                        id = song.id,
                                        title = song.song.title,
                                        subtitle = song.artists.joinToString { it.name },
                                        thumbnailUrl = song.song.thumbnailUrl,
                                    ),
                                    R.drawable.music_note,
                                )
                            }
                        PickerTab.RADIO -> {
                            val favorites =
                                RadioFavorites.decode(radioFavoritesJson).map { favorite ->
                                    AlarmSource(AlarmSourceType.RADIO, favorite.mediaId, favorite.name, favorite.subtitle, favorite.artwork)
                                }
                            val curated =
                                RadioStations.all.map { station ->
                                    AlarmSource(AlarmSourceType.RADIO, station.mediaId, station.name, station.subtitle, station.logoUrl)
                                }
                            (favorites + curated)
                                .distinctBy { it.id }
                                .filter { text.isBlank() || it.title.contains(text, ignoreCase = true) }
                                .map { PickerRow(it, R.drawable.radio) }
                        }
                        PickerTab.ONLINE -> if (text.isBlank()) emptyList() else onlineRows(text)
                    }
                }
            }.getOrDefault(emptyList())
        loading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(painterResource(R.drawable.close), contentDescription = stringResource(R.string.close))
                    }
                    Text(
                        text = stringResource(R.string.alarm_pick_music),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PickerTab.entries.forEach { entry ->
                        FilterChip(
                            selected = tab == entry,
                            onClick = { tab = entry },
                            label = { Text(stringResource(entry.label)) },
                        )
                    }
                }
                if (tab != PickerTab.QUICK) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = {
                            Text(
                                stringResource(
                                    if (tab == PickerTab.ONLINE) R.string.alarm_search_online_hint else R.string.alarm_search_library_hint,
                                ),
                            )
                        },
                        leadingIcon = { Icon(painterResource(R.drawable.search), null) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {}),
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                        if (tab == PickerTab.QUICK) {
                            items(quickRows, key = { it.source.type.name }) { row ->
                                SourceRow(row = row, onClick = { onPick(row.source) })
                            }
                        } else {
                            if (tab == PickerTab.ONLINE && query.isNotBlank()) {
                                item(key = "free_search") {
                                    val source = AlarmSource(AlarmSourceType.SEARCH, query.trim(), query.trim())
                                    SourceRow(row = PickerRow(source, R.drawable.search), onClick = { onPick(source) })
                                }
                            }
                            items(rows, key = { "${it.source.type}:${it.source.id}" }) { row ->
                                SourceRow(row = row, onClick = { onPick(row.source) })
                            }
                        }
                    }
                    if (loading) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp))
                    } else if (tab != PickerTab.QUICK && rows.isEmpty()) {
                        Text(
                            text =
                                stringResource(
                                    if (tab == PickerTab.ONLINE && query.isBlank()) R.string.alarm_search_online_empty else R.string.alarm_nothing_found,
                                ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 72.dp, start = 24.dp, end = 24.dp),
                        )
                    }
                }
            }
        }
    }
}

private suspend fun onlineRows(query: String): List<PickerRow> {
    val songs = YouTubeSearch.search(query, YouTube.SearchFilter.FILTER_SONG).getOrNull()?.items.orEmpty().take(8)
    val artists = YouTubeSearch.search(query, YouTube.SearchFilter.FILTER_ARTIST).getOrNull()?.items.orEmpty().take(4)
    val albums = YouTubeSearch.search(query, YouTube.SearchFilter.FILTER_ALBUM).getOrNull()?.items.orEmpty().take(6)
    val playlists = YouTubeSearch.search(query, YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST).getOrNull()?.items.orEmpty().take(6)
    return (artists + songs + albums + playlists).mapNotNull { item ->
        when (item) {
            is SongItem ->
                PickerRow(
                    AlarmSource(AlarmSourceType.SONG, item.id, item.title, item.artists.joinToString { it.name }, item.thumbnail),
                    R.drawable.music_note,
                )
            is ArtistItem ->
                PickerRow(AlarmSource(AlarmSourceType.ARTIST, item.id, item.title, null, item.thumbnail), R.drawable.artist)
            is AlbumItem ->
                PickerRow(
                    AlarmSource(AlarmSourceType.ALBUM, item.browseId, item.title, item.artists?.joinToString { it.name }, item.thumbnail),
                    R.drawable.album,
                )
            is PlaylistItem ->
                PickerRow(
                    AlarmSource(AlarmSourceType.ONLINE_PLAYLIST, item.id, item.title, item.author?.name, item.thumbnail),
                    R.drawable.queue_music,
                )
            else -> null
        }
    }
}

@Composable
private fun SourceRow(
    row: PickerRow,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlarmSourceThumbnail(source = row.source, size = 52)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.source.displayTitle(),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle =
                listOfNotNull(row.source.type.label(), row.source.subtitle?.takeIf { it.isNotBlank() && it != row.source.title })
                    .joinToString(" · ")
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun AlarmSourceThumbnail(
    source: AlarmSource,
    size: Int,
    modifier: Modifier = Modifier,
) {
    val shape =
        if (source.type == AlarmSourceType.ARTIST) CircleShape else RoundedCornerShape((size / 5).dp)
    if (source.thumbnailUrl != null) {
        AsyncImage(
            model = source.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size.dp).clip(shape),
        )
    } else {
        Box(
            modifier =
                modifier
                    .size(size.dp)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(source.type.iconRes()),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size((size / 2).dp),
            )
        }
    }
}
