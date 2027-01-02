/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.innertube

import io.ktor.client.call.body
import io.ktor.client.statement.bodyAsText
import moe.rukamori.archivetune.innertube.models.AccountInfo
import moe.rukamori.archivetune.innertube.models.GridRenderer
import moe.rukamori.archivetune.innertube.models.MusicCarouselShelfRenderer
import moe.rukamori.archivetune.innertube.models.MusicShelfRenderer
import moe.rukamori.archivetune.innertube.models.SectionListRenderer
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.innertube.models.YouTubeClient.Companion.WEB_REMIX
import moe.rukamori.archivetune.innertube.models.body.Action
import moe.rukamori.archivetune.innertube.models.getContinuation
import moe.rukamori.archivetune.innertube.models.response.AccountMenuResponse
import moe.rukamori.archivetune.innertube.models.response.BrowseResponse
import moe.rukamori.archivetune.innertube.models.response.CreatePlaylistResponse
import moe.rukamori.archivetune.innertube.pages.LibraryContinuationPage
import moe.rukamori.archivetune.innertube.pages.LibraryPage

const val LIBRARY_PLAYLISTS_BROWSE_ID = "FEmusic_liked_playlists"
const val LIBRARY_ALBUMS_BROWSE_ID = "FEmusic_liked_albums"
const val LIBRARY_ARTISTS_BROWSE_ID = "FEmusic_library_corpus_artists"
const val LIKED_SONGS_PLAYLIST_ID = "LM"

fun YouTube.signIn(cookie: String?) {
    innerTube.cookie = cookie?.takeIf { it.isNotBlank() }
    innerTube.useLoginForBrowse = innerTube.cookie != null
}

val YouTube.isSignedIn: Boolean
    get() = innerTube.cookie != null

suspend fun YouTube.accountInfo(): Result<AccountInfo> =
    runCatching {
        val response = innerTube.accountMenu(WEB_REMIX).body<AccountMenuResponse>()
        response.actions
            .firstOrNull()
            ?.openPopupAction
            ?.popup
            ?.multiPageMenuRenderer
            ?.header
            ?.activeAccountHeaderRenderer
            ?.toAccountInfo()
            ?: throw IllegalStateException("Not signed in to YouTube Music")
    }

suspend fun YouTube.library(
    browseId: String,
    tabIndex: Int = 0,
): Result<LibraryPage> =
    runCatching {
        val response =
            innerTube.browse(client = WEB_REMIX, browseId = browseId, setLogin = true).body<BrowseResponse>()
        val tabs = response.contents?.singleColumnBrowseResultsRenderer?.tabs
        val contents =
            tabs
                ?.getOrNull(tabIndex)
                ?.tabRenderer
                ?.content
                ?.sectionListRenderer
                ?.contents
                .orEmpty()
        LibraryPage(
            items = contents.flatMap { it.libraryItems() },
            continuation = contents.firstNotNullOfOrNull { it.libraryContinuation() },
        )
    }

suspend fun YouTube.libraryContinuation(continuation: String): Result<LibraryContinuationPage> =
    runCatching {
        val response =
            innerTube.browse(client = WEB_REMIX, continuation = continuation, setLogin = true).body<BrowseResponse>()
        val contents = response.continuationContents
        val sectionContents = contents?.sectionListContinuation?.contents.orEmpty()
        val items =
            sectionContents.flatMap { it.libraryItems() } +
                contents
                    ?.gridContinuation
                    ?.items
                    .orEmpty()
                    .mapNotNull(GridRenderer.Item::musicTwoRowItemRenderer)
                    .mapNotNull { LibraryPage.fromMusicTwoRowItemRenderer(it) } +
                contents
                    ?.musicShelfContinuation
                    ?.contents
                    .orEmpty()
                    .mapNotNull(MusicShelfRenderer.Content::musicResponsiveListItemRenderer)
                    .mapNotNull { LibraryPage.fromMusicResponsiveListItemRenderer(it) }
        LibraryContinuationPage(
            items = items,
            continuation =
                if (items.isEmpty()) {
                    null
                } else {
                    sectionContents.firstNotNullOfOrNull { it.libraryContinuation() }
                        ?: contents?.sectionListContinuation?.continuations?.getContinuation()
                        ?: contents?.gridContinuation?.continuations?.getContinuation()
                        ?: contents?.musicShelfContinuation?.continuations?.getContinuation()
                },
        )
    }

suspend fun YouTube.libraryAll(
    browseId: String,
    maxPages: Int = 10,
): Result<List<YTItem>> =
    library(browseId).mapCatching { first ->
        val items = first.items.toMutableList()
        var continuation = first.continuation
        var pages = 0
        while (continuation != null && pages < maxPages) {
            val next = libraryContinuation(continuation).getOrNull() ?: break
            items += next.items
            continuation = next.continuation
            pages++
        }
        items.distinctBy { it.id }
    }

suspend fun YouTube.likeVideo(
    videoId: String,
    like: Boolean,
): Result<Unit> =
    runCatching {
        innerTube.likeVideo(WEB_REMIX, videoId, like)
        Unit
    }

suspend fun YouTube.moveSongPlaylist(
    playlistId: String,
    setVideoId: String,
    successorSetVideoId: String?,
): Result<Unit> =
    runCatching {
        val answer = innerTube.moveSongPlaylist(WEB_REMIX, playlistId.removePrefix("VL"), setVideoId, successorSetVideoId).bodyAsText()
        check("STATUS_FAILED" !in answer) { "The playlist was not changed" }
    }

private suspend fun YouTube.editPlaylist(
    playlistId: String,
    actions: List<Action>,
) {
    val answer = innerTube.editPlaylist(WEB_REMIX, playlistId, actions).bodyAsText()
    check("STATUS_FAILED" !in answer) { "The playlist was not changed" }
}

suspend fun YouTube.addSongsToPlaylist(
    playlistId: String,
    videoIds: List<String>,
): Result<Unit> = runCatching { videoIds.chunked(50).forEach { batch -> editPlaylist(playlistId, batch.map { Action.AddVideoAction(addedVideoId = it) }) } }

suspend fun YouTube.removeFromPlaylist(
    playlistId: String,
    videoId: String,
    setVideoId: String,
): Result<Unit> = runCatching { editPlaylist(playlistId, listOf(Action.RemoveVideoAction(setVideoId = setVideoId, removedVideoId = videoId))) }

suspend fun YouTube.renamePlaylist(
    playlistId: String,
    name: String,
): Result<Unit> = runCatching { editPlaylist(playlistId, listOf(Action.RenamePlaylistAction(playlistName = name))) }

suspend fun YouTube.createPlaylist(
    title: String,
    videoIds: List<String> = emptyList(),
): Result<String> = runCatching { innerTube.createPlaylist(WEB_REMIX, title, videoIds).body<CreatePlaylistResponse>().playlistId }

suspend fun YouTube.deletePlaylist(playlistId: String): Result<Unit> =
    runCatching {
        innerTube.deletePlaylist(WEB_REMIX, playlistId)
        Unit
    }

suspend fun YouTube.viewCount(videoId: String): Result<Long?> = runCatching { innerTube.viewCount(videoId) }

private fun SectionListRenderer.Content.libraryItems(): List<YTItem> =
    buildList {
        addAll(
            gridRenderer
                ?.items
                .orEmpty()
                .mapNotNull(GridRenderer.Item::musicTwoRowItemRenderer)
                .mapNotNull { LibraryPage.fromMusicTwoRowItemRenderer(it) },
        )
        addAll(
            musicCarouselShelfRenderer
                ?.contents
                .orEmpty()
                .mapNotNull(MusicCarouselShelfRenderer.Content::musicTwoRowItemRenderer)
                .mapNotNull { LibraryPage.fromMusicTwoRowItemRenderer(it) },
        )
        addAll(
            musicShelfRenderer
                ?.contents
                .orEmpty()
                .mapNotNull(MusicShelfRenderer.Content::musicResponsiveListItemRenderer)
                .mapNotNull { LibraryPage.fromMusicResponsiveListItemRenderer(it) },
        )
        itemSectionRenderer?.contents.orEmpty().forEach { content ->
            content.musicResponsiveListItemRenderer
                ?.let { LibraryPage.fromMusicResponsiveListItemRenderer(it) }
                ?.let(::add)
            addAll(
                content.gridRenderer
                    ?.items
                    .orEmpty()
                    .mapNotNull(GridRenderer.Item::musicTwoRowItemRenderer)
                    .mapNotNull { LibraryPage.fromMusicTwoRowItemRenderer(it) },
            )
        }
    }

private fun SectionListRenderer.Content.libraryContinuation(): String? =
    gridRenderer?.continuations?.getContinuation()
        ?: musicShelfRenderer?.contents.orEmpty().getContinuation()
        ?: musicShelfRenderer?.continuations?.getContinuation()
        ?: itemSectionRenderer?.contents.orEmpty().firstNotNullOfOrNull { content ->
            content.gridRenderer?.continuations?.getContinuation()
        }
