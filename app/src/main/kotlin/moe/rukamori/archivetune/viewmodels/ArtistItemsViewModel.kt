/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.viewmodels

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.constants.HideExplicitKey
import moe.rukamori.archivetune.constants.HideVideoKey
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.extensions.filterBlockedArtists
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.BrowseEndpoint
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.filterExplicit
import moe.rukamori.archivetune.innertube.models.filterVideo
import moe.rukamori.archivetune.innertube.pages.ArtistItemsPage
import moe.rukamori.archivetune.innertube.pages.ArtistItemsPageLayout
import moe.rukamori.archivetune.models.ItemsPage
import moe.rukamori.archivetune.utils.AlbumEditionService
import moe.rukamori.archivetune.utils.AlbumKindRepository
import moe.rukamori.archivetune.utils.ArtistAlbumGrouping
import moe.rukamori.archivetune.utils.ArtistSectionRegistry
import moe.rukamori.archivetune.utils.ExplicitDuplicates.dropCleanTwins
import moe.rukamori.archivetune.utils.SongViewRanking
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.utils.get
import moe.rukamori.archivetune.utils.isLowDataModeActive
import moe.rukamori.archivetune.utils.reportException
import javax.inject.Inject

@HiltViewModel
class ArtistItemsViewModel
    @Inject
    constructor(
        @ApplicationContext val context: Context,
        private val database: MusicDatabase,
        private val albumKindRepository: AlbumKindRepository,
        private val albumEditionService: AlbumEditionService,
        savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        private val browseId = savedStateHandle.get<String>("browseId")!!
        val routeArtistId: String = savedStateHandle.get<String>("artistId") ?: browseId
        val songsSection: Boolean =
            savedStateHandle.get<String>("songs")?.equals("true", ignoreCase = true) == true
        private val params =
            savedStateHandle
                .get<String>("params")
                ?.takeUnless { it.isBlank() || it == "null" }

        private val routeTitle =
            savedStateHandle
                .get<String>("title")
                ?.takeUnless { it.isBlank() || it == "null" }

        val title = MutableStateFlow(routeTitle.orEmpty())
        val itemsPage = MutableStateFlow<ItemsPage?>(null)
        var loadFailed by mutableStateOf(false)
            private set
        var loadMoreFailed by mutableStateOf(false)
            private set
        @Volatile
        private var isLoadingMore = false
        val itemsLayout = MutableStateFlow(ArtistItemsPageLayout.LIST)
        val albumOverrides = MutableStateFlow<Map<String, ArtistAlbumGrouping.Override>>(emptyMap())
        val albumReplacements = MutableStateFlow<Map<String, AlbumItem>>(emptyMap())
        val otherVersions = MutableStateFlow<List<AlbumItem>>(emptyList())
        private var mbOverrides: Map<String, ArtistAlbumGrouping.Override> = emptyMap()
        private var editionResult: AlbumEditionService.Result? = null

        val artist =
            database
                .artist(routeArtistId)
                .stateIn(viewModelScope, SharingStarted.Lazily, null)
        @Volatile
        private var ranking = false

        private companion object {
            const val MAX_ALBUM_PAGES = 12
            const val RANKING_WAIT_MS = 300L
        }

        private fun startAlbumPipeline(
            hasMorePages: Boolean,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                if (hasMorePages) {
                    ranking = true
                    try {
                        loadRemainingAlbumPages()
                    } finally {
                        ranking = false
                    }
                }
                val albums = itemsPage.value?.items.orEmpty().filterIsInstance<AlbumItem>()
                if (albums.isEmpty()) return@launch
                editionResult = albumEditionService.quick(albums)
                publishAlbumState()
                launch { resolveAlbumKinds(albums) }
                if (!context.isLowDataModeActive()) {
                    editionResult = runCatching { albumEditionService.refine(albums) }.getOrNull() ?: editionResult
                    publishAlbumState()
                    editionResult?.display?.let { display -> resolveAlbumKinds((albums + display).distinctBy { it.id }) }
                }
            }
        }

        private suspend fun loadLocalSection() {
            val stored = params?.let(ArtistSectionRegistry::get)
            if (stored == null) {
                itemsPage.value = ItemsPage(items = emptyList(), continuation = null)
                return
            }
            val items =
                stored
                    .distinctBy { it.id }
                    .filterExplicit(context.dataStore.get(HideExplicitKey, false))
                    .filterVideo(context.dataStore.get(HideVideoKey, true))
                    .filterBlockedArtists(database.getBlockedArtistIds().toSet())
                    .dropCleanTwins()
            itemsLayout.value = ArtistItemsPageLayout.GRID
            itemsPage.value = ItemsPage(items = items, continuation = null)
            if (items.isNotEmpty() && items.all { it is AlbumItem }) startAlbumPipeline(hasMorePages = false)
        }

        init {
            if (browseId == ArtistSectionRegistry.LOCAL_BROWSE_ID) {
                viewModelScope.launch { loadLocalSection() }
            } else {
                loadRemote()
            }
        }

        fun retry() {
            if (browseId == ArtistSectionRegistry.LOCAL_BROWSE_ID) return
            loadFailed = false
            loadRemote()
        }

        private fun loadRemote() {
            viewModelScope.launch {
                YouTube
                    .artistItems(
                        BrowseEndpoint(
                            browseId = browseId,
                            params = params,
                        ),
                    ).onSuccess { artistItemsPage ->
                        loadFailed = false
                        title.value = artistItemsPage.title.ifBlank { title.value }
                        itemsLayout.value = artistItemsPage.layout
                        itemsPage.value =
                            ItemsPage(
                                items =
                                    artistItemsPage.items
                                        .distinctBy { it.id }
                                        .filterExplicit(context.dataStore.get(HideExplicitKey, false))
                                        .filterVideo(context.dataStore.get(HideVideoKey, true))
                                        .filterBlockedArtists(database.getBlockedArtistIds().toSet())
                                        .dropCleanTwins()
                                        .let { items ->
                                            if (artistItemsPage.layout == ArtistItemsPageLayout.LIST) {
                                                SongViewRanking.sortByKnownCounts(items)
                                            } else {
                                                items
                                            }
                                        },
                                continuation = artistItemsPage.continuation,
                            )

                        val onlySongs =
                            artistItemsPage.layout == ArtistItemsPageLayout.LIST &&
                                artistItemsPage.items.isNotEmpty() &&
                                artistItemsPage.items.all { it is SongItem }
                        val onlyAlbums =
                            artistItemsPage.layout == ArtistItemsPageLayout.GRID &&
                                artistItemsPage.items.isNotEmpty() &&
                                artistItemsPage.items.all { it is AlbumItem }
                        if (onlyAlbums) startAlbumPipeline(hasMorePages = artistItemsPage.continuation != null)
                        if (onlySongs) {
                            ranking = true
                            viewModelScope.launch(Dispatchers.IO) {
                                try {
                                    rankBySongViews(artistItemsPage)
                                } finally {
                                    ranking = false
                                }
                            }
                        }
                    }.onFailure {
                        reportException(it)
                        if (itemsPage.value == null) loadFailed = true
                    }
            }
        }

        @Synchronized
        private fun publishAlbumState() {
            val result = editionResult
            val others = result?.otherVersions.orEmpty()
            albumOverrides.value =
                ArtistAlbumGrouping.withOtherVersions(ArtistAlbumGrouping.withEditionBases(mbOverrides, result?.baseOf.orEmpty()), others)
            albumReplacements.value = result?.replacements.orEmpty()
            otherVersions.value = others
        }

        private suspend fun resolveAlbumKinds(albums: List<AlbumItem>) {
            val name =
                database.artist(routeArtistId).first()?.artist?.name?.takeIf { it.isNotBlank() }
                    ?: YouTube.artist(routeArtistId).getOrNull()?.artist?.title?.takeIf { it.isNotBlank() }
                    ?: return
            val entries =
                albumKindRepository.entriesFor(name, allowNetwork = !context.isLowDataModeActive())
                    ?.takeIf { it.isNotEmpty() }
                    ?: return
            val overrides = ArtistAlbumGrouping.musicBrainzOverrides(albums, entries)
            if (overrides.isNotEmpty()) {
                mbOverrides = overrides
                publishAlbumState()
            }
        }

        private suspend fun loadRemainingAlbumPages() {
            var pages = 0
            while (pages < MAX_ALBUM_PAGES) {
                val current = itemsPage.value ?: return
                val continuation = current.continuation ?: return
                val next = YouTube.artistItemsContinuation(continuation).getOrNull() ?: return
                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                val hideVideo = context.dataStore.get(HideVideoKey, true)
                val blocked = database.getBlockedArtistIds().toSet()
                itemsPage.value =
                    ItemsPage(
                        items =
                            (current.items + next.items)
                                .distinctBy { it.id }
                                .filterExplicit(hideExplicit)
                                .filterVideo(hideVideo)
                                .filterBlockedArtists(blocked)
                                .dropCleanTwins(),
                        continuation = next.continuation,
                    )
                pages++
            }
        }

        private suspend fun rankBySongViews(firstPage: ArtistItemsPage) {
            val collected = SongViewRanking.collectSongs(firstPage)
            val filtered =
                collected.songs
                    .filterExplicit(context.dataStore.get(HideExplicitKey, false))
                    .filterVideo(context.dataStore.get(HideVideoKey, true))
                    .filterBlockedArtists(database.getBlockedArtistIds().toSet())
                    .dropCleanTwins()
            val quick = SongViewRanking.sortByKnownCounts(filtered)
            if (quick.isNotEmpty()) itemsPage.value = ItemsPage(items = quick, continuation = collected.continuation)
            val ranked = SongViewRanking.rank(context, filtered)
            if (ranked.isEmpty()) return
            itemsPage.value = ItemsPage(items = ranked, continuation = collected.continuation)
        }

        fun loadMore() {
            if (isLoadingMore) return
            isLoadingMore = true
            loadMoreFailed = false
            viewModelScope.launch {
                try {
                    while (ranking) delay(RANKING_WAIT_MS)
                    val oldItemsPage = itemsPage.value ?: return@launch
                    val continuation = oldItemsPage.continuation ?: return@launch
                    YouTube
                        .artistItemsContinuation(continuation)
                        .onSuccess { artistItemsContinuationPage ->
                            val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                            val hideVideo = context.dataStore.get(HideVideoKey, true)
                            val blocked = database.getBlockedArtistIds().toSet()
                            itemsPage.update { current ->
                                ItemsPage(
                                    items =
                                        ((current ?: oldItemsPage).items + artistItemsContinuationPage.items)
                                            .distinctBy { it.id }
                                            .filterExplicit(hideExplicit)
                                            .filterVideo(hideVideo)
                                            .filterBlockedArtists(blocked)
                                            .dropCleanTwins(),
                                    continuation = artistItemsContinuationPage.continuation,
                                )
                            }
                        }.onFailure {
                            reportException(it)
                            loadMoreFailed = true
                        }
                } finally {
                    isLoadingMore = false
                }
            }
        }
    }
