/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.innertube.models.filterVideo
import moe.rukamori.archivetune.shared.catalog.AlbumEditionService
import moe.rukamori.archivetune.shared.catalog.AlbumKindCatalog
import moe.rukamori.archivetune.shared.catalog.ArtistAlbumGrouping
import moe.rukamori.archivetune.shared.catalog.ExplicitDuplicates.dropCleanTwins
import moe.rukamori.archivetune.shared.catalog.SharedCatalog
import kotlin.coroutines.cancellation.CancellationException

data class AlbumView(
    val replacements: Map<String, AlbumItem> = emptyMap(),
    val overrides: Map<String, ArtistAlbumGrouping.Override> = emptyMap(),
    val otherVersions: List<AlbumItem> = emptyList(),
) {
    fun apply(albums: List<AlbumItem>): List<AlbumItem> = albums.map { replacements[it.id] ?: it }.distinctBy { it.id }

    fun newestFirst(albums: List<AlbumItem>): List<AlbumItem> = ArtistAlbumGrouping.newestFirst(apply(albums), overrides)

    fun groups(albums: List<AlbumItem>): List<ArtistAlbumGrouping.Group> = ArtistAlbumGrouping.group(
            ArtistAlbumGrouping.withEditions(albums, replacements, otherVersions),
            ArtistAlbumGrouping.withOtherVersions(overrides, otherVersions),
        )
}

val ArtistAlbumGrouping.Kind.label: String
    get() =
        when (this) {
            ArtistAlbumGrouping.Kind.ALBUMS -> "Albums"
            ArtistAlbumGrouping.Kind.LIVE -> "Live"
            ArtistAlbumGrouping.Kind.COMPILATIONS -> "Compilations"
            ArtistAlbumGrouping.Kind.EPS -> "EP"
            ArtistAlbumGrouping.Kind.SINGLES -> "Singles"
            ArtistAlbumGrouping.Kind.OTHER_VERSIONS -> "Autres versions"
        }

fun <T : YTItem> List<T>.cleanForDisplay(): List<T> = filterVideo().dropCleanTwins()

private suspend fun <T> attempt(block: suspend () -> T): T? =
    try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        null
    }

@Composable
fun rememberAlbumView(
    albums: List<AlbumItem>,
    artistName: String?,
): AlbumView {
    var view by remember(albums) { mutableStateOf(AlbumView()) }
    LaunchedEffect(albums, artistName) {
        if (albums.isEmpty()) return@LaunchedEffect
        var edition: AlbumEditionService.Result = SharedCatalog.editions.quick(albums)
        var entries: List<AlbumKindCatalog.Entry> = emptyList()

        fun publish() {
            val known = (albums + edition.display).distinctBy { it.id }
            val musicBrainz = if (entries.isEmpty()) emptyMap() else ArtistAlbumGrouping.musicBrainzOverrides(known, entries)
            view =
                AlbumView(
                    edition.replacements,
                    ArtistAlbumGrouping.withEditionBases(musicBrainz, edition.baseOf),
                    edition.otherVersions,
                )
        }
        publish()
        val name = artistName?.takeIf { it.isNotBlank() }
        if (name != null) {
            launch {
                attempt { SharedCatalog.albumKinds.entriesFor(name) }?.takeIf { it.isNotEmpty() }?.let {
                    entries = it
                    publish()
                }
            }
        }
        attempt { SharedCatalog.editions.refine(albums) }?.let {
            edition = it
            publish()
        }
    }
    return view
}
