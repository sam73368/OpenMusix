/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.downloads

import moe.rukamori.archivetune.ui.tv.tvBackButtonFocus
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import moe.rukamori.archivetune.ui.component.ItemThumbnail
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.downloads.DownloadEntryUiModel
import moe.rukamori.archivetune.downloads.DownloadMediaType
import moe.rukamori.archivetune.downloads.DownloadSectionUiModel
import moe.rukamori.archivetune.extensions.toMediaItem
import moe.rukamori.archivetune.playback.queues.ListQueue
import moe.rukamori.archivetune.ui.component.ObserveOpenSearchRequest
import moe.rukamori.archivetune.ui.utils.formatFileSize
import moe.rukamori.archivetune.utils.makeTimeString
import moe.rukamori.archivetune.viewmodels.DownloadLibraryEvent
import moe.rukamori.archivetune.viewmodels.DownloadLibraryScreenState
import moe.rukamori.archivetune.viewmodels.DownloadLibraryTab
import moe.rukamori.archivetune.viewmodels.DownloadLibraryViewModel
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.ui.screens.library.LibraryBarAction
import moe.rukamori.archivetune.ui.screens.library.LibraryEmptyState
import moe.rukamori.archivetune.ui.screens.library.LibraryFilterPills
import moe.rukamori.archivetune.ui.screens.library.LibraryPageGutter
import moe.rukamori.archivetune.ui.screens.library.LibrarySectionHero
import moe.rukamori.archivetune.ui.screens.library.LibrarySectionStyle
import moe.rukamori.archivetune.ui.screens.library.LibrarySubpage
import moe.rukamori.archivetune.ui.screens.library.LibraryTitleFollowsListOnTv
import moe.rukamori.archivetune.ui.screens.library.libraryPressable
import moe.rukamori.archivetune.ui.screens.library.librarySecondaryTextColor
import moe.rukamori.archivetune.ui.screens.library.librarySongsSummary

@Composable
fun DownloadLibraryScreen(
    navController: NavController,
    viewModel: DownloadLibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.screenState.collectAsStateWithLifecycle()

    ObserveOpenSearchRequest(navController) { viewModel.activateSearch() }

    val playerConnection = LocalPlayerConnection.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel, playerConnection) {
        viewModel.events.collect { event ->
            when (event) {
                is DownloadLibraryEvent.Message -> {
                    snackbarHostState.showSnackbar(navController.context.getString(event.messageRes))
                }

                is DownloadLibraryEvent.Navigate -> {
                    navController.navigate(event.route)
                }

                is DownloadLibraryEvent.PlaySong -> {
                    playerConnection?.playQueue(
                        ListQueue(
                            title = event.metadata.title,
                            items = event.queue.map { metadata -> metadata.toMediaItem() },
                            startIndex = event.startIndex,
                        ),
                    )
                }
            }
        }
    }

    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val downloadsTitle = stringResource(R.string.offline_shortcut)
    val selectedTab = state.selectedTab()
    val query = state.query()
    val isSearchActive = state.isSearchActive()
    val library = (state as? DownloadLibraryScreenState.Success)?.library
    val downloadedSections = library?.downloadedSections.orEmpty()
    val songIds = remember(downloadedSections) { downloadedSections.flatMap(DownloadSectionUiModel::songIds).distinct() }
    val heroCovers =
        remember(downloadedSections) {
            downloadedSections.flatMap(DownloadSectionUiModel::entries).mapNotNull(DownloadEntryUiModel::thumbnailUrl).distinct().take(2)
        }
    val inProgress = selectedTab == DownloadLibraryTab.PROGRESS
    val sections = if (inProgress) library?.progressSections.orEmpty() else downloadedSections
    val playAll: (Boolean) -> Unit = { shuffled ->
        scope.launch {
            val songs =
                withContext(Dispatchers.IO) {
                    val byId = songIds.chunked(SONG_QUERY_CHUNK).flatMap { database.getSongsByIds(it) }.associateBy { it.id }
                    songIds.mapNotNull(byId::get)
                }
            if (songs.isNotEmpty()) {
                val items = (if (shuffled) songs.shuffled() else songs).map { it.toMediaItem() }
                playerConnection?.playQueue(ListQueue(title = downloadsTitle, items = items))
            }
        }
    }

    BackHandler(enabled = isSearchActive, onBack = viewModel::closeSearch)

    Box(modifier = Modifier.fillMaxSize()) {
        LibrarySubpage(
            navController = navController,
            listState = listState,
            actions = {
                LibraryBarAction(R.drawable.search, stringResource(R.string.search), viewModel::activateSearch)
            },
            searchBar =
                if (isSearchActive) {
                    {
                        DownloadSearchBar(
                            query = query,
                            onQueryChange = viewModel::updateQuery,
                            onSubmitSearch = viewModel::submitSearch,
                            onClearQuery = viewModel::clearQuery,
                            onCloseSearch = viewModel::closeSearch,
                        )
                    }
                } else {
                    null
                },
        ) { contentPadding ->
            LibraryTitleFollowsListOnTv(listState)
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
            ) {
                item(key = "hero") {
                    LibrarySectionHero(
                        style = LibrarySectionStyle.Offline,
                        title = downloadsTitle,
                        subtitle = librarySongsSummary(songIds.size, 0),
                        artworkUrls = heroCovers,
                        onPlay =
                            if (songIds.isEmpty()) {
                                null
                            } else {
                                { playAll(false) }
                            },
                        onShuffle =
                            if (songIds.isEmpty()) {
                                null
                            } else {
                                { playAll(true) }
                            },
                    )
                }
                item(key = "tabs") {
                    Box(modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)) {
                        LibraryFilterPills(
                            options =
                                listOf(
                                    DownloadLibraryTab.DOWNLOADED to stringResource(R.string.library_filter_downloaded),
                                    DownloadLibraryTab.PROGRESS to stringResource(R.string.download_in_progress),
                                ),
                            selected = selectedTab,
                            onSelect = viewModel::selectTab,
                        )
                    }
                }

                val currentState = state
                when {
                    currentState is DownloadLibraryScreenState.Loading -> {
                        item(key = "loading") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                ContainedLoadingIndicator()
                            }
                        }
                    }

                    currentState is DownloadLibraryScreenState.Error -> {
                        item(key = "error") {
                            LibraryEmptyState(R.drawable.error, stringResource(currentState.messageRes))
                        }
                    }

                    sections.isEmpty() -> {
                        item(key = "empty") {
                            LibraryEmptyState(
                                iconRes = if (query.isNotBlank()) R.drawable.search else R.drawable.download,
                                text =
                                    stringResource(
                                        if (query.isNotBlank()) {
                                            R.string.no_matching_downloads
                                        } else if (inProgress) {
                                            R.string.no_downloads_in_progress
                                        } else {
                                            R.string.no_downloads
                                        },
                                    ),
                            )
                        }
                    }

                    else -> {
                        downloadSections(
                            sections = sections,
                            inProgress = inProgress,
                            viewModel = viewModel,
                        )
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
        )
    }
}

@Composable
private fun DownloadSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onClearQuery: () -> Unit,
    onCloseSearch: () -> Unit,
) {
    SearchBar(
        inputField = {
            SearchBarDefaults.InputField(
                query = query,
                onQueryChange = onQueryChange,
                onSearch = { onSubmitSearch() },
                expanded = false,
                onExpandedChange = {},
                placeholder = { Text(stringResource(R.string.search_downloads)) },
                leadingIcon = {
                    IconButton(modifier = Modifier.tvBackButtonFocus(), onClick = onCloseSearch) {
                        Icon(
                            painter = painterResource(R.drawable.arrow_back),
                            contentDescription = stringResource(R.string.back_button_desc),
                        )
                    }
                },
                trailingIcon =
                    if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = onClearQuery) {
                                Icon(
                                    painter = painterResource(R.drawable.close),
                                    contentDescription = stringResource(R.string.close),
                                )
                            }
                        }
                    } else {
                        null
                    },
            )
        },
        expanded = false,
        onExpandedChange = {},
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 4.dp),
    ) {}
}

private fun LazyListScope.downloadSections(
    sections: List<DownloadSectionUiModel>,
    inProgress: Boolean,
    viewModel: DownloadLibraryViewModel,
) {
    sections.forEach { section ->
        item(
            key = "header:${section.mediaType}",
            contentType = CONTENT_TYPE_SECTION_HEADER,
        ) {
            DownloadSectionHeader(
                section = section,
                inProgress = inProgress,
                onPause = { viewModel.pause(section) },
                onResume = { viewModel.resume(section) },
                onRemove = { viewModel.remove(section) },
                modifier = Modifier.animateItem(),
            )
        }
        items(
            items = section.entries,
            key = DownloadEntryUiModel::id,
            contentType = { CONTENT_TYPE_DOWNLOAD_ENTRY },
        ) { entry ->
            DownloadEntry(
                entry = entry,
                inProgress = inProgress,
                onOpen = { viewModel.open(entry) },
                onPause = { viewModel.pause(entry) },
                onResume = { viewModel.resume(entry) },
                onRemove = { viewModel.remove(entry) },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@Composable
private fun DownloadSectionHeader(
    section: DownloadSectionUiModel,
    inProgress: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = LibraryPageGutter, end = 10.dp, top = 16.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(section.mediaType.titleRes()),
                fontSize = 20.sp,
                letterSpacing = 0.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text =
                    if (inProgress) {
                        stringResource(
                            R.string.download_progress_summary,
                            section.percent,
                            formatFileSize(section.speedBytesPerSecond),
                        )
                    } else {
                        section.countText()
                    },
                color = librarySecondaryTextColor(),
                fontSize = 13.sp,
                letterSpacing = 0.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (inProgress) {
            DownloadAction(
                icon = if (section.paused) R.drawable.play else R.drawable.pause,
                contentDescription = stringResource(if (section.paused) R.string.resume_download else R.string.pause_download),
                onClick = if (section.paused) onResume else onPause,
            )
        }
        DownloadAction(
            icon = if (inProgress) R.drawable.close else R.drawable.delete,
            contentDescription = stringResource(if (inProgress) android.R.string.cancel else R.string.remove_download),
            onClick = onRemove,
        )
    }
}

@Composable
private fun DownloadEntry(
    entry: DownloadEntryUiModel,
    inProgress: Boolean,
    onOpen: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val details =
        listOfNotNull(
            entry.supportingText?.takeIf { it.isNotBlank() },
            if (!inProgress && (entry.destinationRoute != null || entry.totalCount > 1)) {
                pluralStringResource(R.plurals.n_song, entry.totalCount, entry.totalCount)
            } else {
                null
            },
            entry.durationSeconds?.takeIf { !inProgress && it > 0 }?.let { makeTimeString(it * 1_000L) },
        ).joinToString(" • ")

    Row(
        modifier =
            modifier
                .padding(horizontal = 10.dp)
                .fillMaxWidth()
                .libraryPressable(shape = RoundedCornerShape(16.dp), onClick = onOpen)
                .padding(start = LibraryPageGutter - 10.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ItemThumbnail(
            thumbnailUrl = entry.thumbnailUrl,
            isActive = false,
            isPlaying = false,
            shape = RoundedCornerShape(10.dp),
            placeholderIconRes = entry.placeholderIcon(),
            modifier = Modifier.size(56.dp),
        )
        Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
            Text(
                text = entry.title,
                fontSize = 15.5.sp,
                lineHeight = 21.sp,
                letterSpacing = 0.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (details.isNotEmpty()) {
                Text(
                    text = details,
                    color = librarySecondaryTextColor(),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    letterSpacing = 0.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (inProgress) {
                LinearWavyProgressIndicator(
                    progress = { entry.progress },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    amplitude = { if (entry.paused) 0f else 1f },
                )
                Text(
                    text =
                        if (entry.failed) {
                            stringResource(R.string.download_failed_state)
                        } else {
                            stringResource(R.string.download_progress_percent, entry.percent) + " • " +
                                stringResource(R.string.download_speed, formatFileSize(entry.speedBytesPerSecond))
                        },
                    color = if (entry.failed) MaterialTheme.colorScheme.error else librarySecondaryTextColor(),
                    fontSize = 12.sp,
                    letterSpacing = 0.sp,
                )
            }
        }
        if (inProgress) {
            DownloadAction(
                icon = if (entry.paused) R.drawable.play else R.drawable.pause,
                contentDescription = stringResource(if (entry.paused) R.string.resume_download else R.string.pause_download),
                onClick = if (entry.paused) onResume else onPause,
            )
        }
        DownloadAction(
            icon = if (inProgress) R.drawable.close else R.drawable.delete,
            contentDescription = stringResource(if (inProgress) android.R.string.cancel else R.string.remove_download),
            onClick = onRemove,
        )
    }
}

@Composable
private fun DownloadAction(
    icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        Icon(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            tint = librarySecondaryTextColor(),
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun DownloadSectionUiModel.countText(): String =
    when (mediaType) {
        DownloadMediaType.PLAYLIST -> pluralStringResource(R.plurals.n_playlist, entries.size, entries.size)
        DownloadMediaType.ALBUM -> pluralStringResource(R.plurals.n_album, entries.size, entries.size)
        DownloadMediaType.SONG -> pluralStringResource(R.plurals.n_song, entries.size, entries.size)
    }

private fun DownloadMediaType.titleRes(): Int =
    when (this) {
        DownloadMediaType.PLAYLIST -> R.string.playlists
        DownloadMediaType.ALBUM -> R.string.albums
        DownloadMediaType.SONG -> R.string.songs
    }

private fun DownloadEntryUiModel.placeholderIcon(): Int =
    when {
        destinationRoute?.startsWith("album/") == true -> R.drawable.album
        destinationRoute != null -> R.drawable.queue_music
        else -> R.drawable.music_note
    }

private fun DownloadLibraryScreenState.selectedTab(): DownloadLibraryTab =
    when (this) {
        is DownloadLibraryScreenState.Loading -> selectedTab
        is DownloadLibraryScreenState.Success -> selectedTab
        is DownloadLibraryScreenState.Empty -> selectedTab
        is DownloadLibraryScreenState.Error -> selectedTab
    }

private fun DownloadLibraryScreenState.query(): String =
    when (this) {
        is DownloadLibraryScreenState.Loading -> query
        is DownloadLibraryScreenState.Success -> query
        is DownloadLibraryScreenState.Empty -> query
        is DownloadLibraryScreenState.Error -> query
    }

private fun DownloadLibraryScreenState.isSearchActive(): Boolean =
    when (this) {
        is DownloadLibraryScreenState.Loading -> isSearchActive
        is DownloadLibraryScreenState.Success -> isSearchActive
        is DownloadLibraryScreenState.Empty -> isSearchActive
        is DownloadLibraryScreenState.Error -> isSearchActive
    }

private const val CONTENT_TYPE_SECTION_HEADER = "download_section_header"
private const val CONTENT_TYPE_DOWNLOAD_ENTRY = "download_entry"
private const val SONG_QUERY_CHUNK = 500
