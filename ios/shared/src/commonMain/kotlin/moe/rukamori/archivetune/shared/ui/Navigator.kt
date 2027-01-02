/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.BrowseEndpoint
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.PodcastItem
import moe.rukamori.archivetune.innertube.models.YTItem

enum class Tab { HOME, SEARCH, LIBRARY, PODCASTS, RADIO }

enum class SettingsPage(
    val title: String,
) {
    ACCOUNT("Compte"),
    APPEARANCE("Apparence"),
    PLAYBACK("Lecteur et audio"),
    TRANSITIONS("Lecture et transitions"),
    ARTWORK("Pochettes"),
    QUEUE("File d'attente"),
    PLAYBACK_MISC("Divers"),
    STORAGE("Stockage"),
    CONTENT("Contenu"),
    BEHAVIOR("Comportement"),
    INTEGRATION("Intégration"),
    DOWNLOADS("Téléchargements"),
    UPDATES("Mises à jour"),
    ABOUT("À propos"),
}

enum class LibrarySection(
    val label: String,
) {
    PLAYLISTS("Playlists"),
    SONGS("Titres"),
    ARTISTS("Artistes"),
    ALBUMS("Albums"),
    LIKED("Favoris"),
    DOWNLOADS("Hors ligne"),
    PLEX("Plex"),
    YOUTUBE("YouTube Music"),
    TOP("Mon top 50"),
    HISTORY("Historique"),
    STATS("Statistiques"),
    SMART("Playlists intelligentes"),
}

sealed interface Screen {
    data object ReleaseNotes : Screen

    data class Album(
        val browseId: String,
    ) : Screen

    data class Artist(
        val browseId: String,
    ) : Screen

    data class Playlist(
        val playlistId: String,
    ) : Screen

    data object Settings : Screen

    data class SettingsSection(
        val page: SettingsPage,
    ) : Screen

    data class LibraryList(
        val section: LibrarySection,
    ) : Screen

    data object Account : Screen

    data object NewReleases : Screen

    data object Stats : Screen

    data object Themes : Screen

    data object Equalizer : Screen

    data object Backup : Screen

    data object Alarms : Screen

    data object ListenTogether : Screen

    data object PlayerLook : Screen

    data object Discord : Screen

    data object MusicRecognition : Screen

    data object Moods : Screen

    data object LyricsSettings : Screen

    data object YearInMusic : Screen

    data object SponsorBlock : Screen

    data object CarMode : Screen

    data object LastFmDashboard : Screen

    data object PlexSongs : Screen

    data class SoundCloudList(
        val id: Long,
        val title: String,
        val isUser: Boolean,
    ) : Screen

    data class Browse(
        val browseId: String,
        val params: String?,
        val title: String,
    ) : Screen

    data class Podcast(
        val browseId: String,
    ) : Screen

    /** Shows of a theme, of a publisher, or all of them. */
    data class PodcastShows(
        val collection: String,
    ) : Screen

    data class AlarmEditor(
        val id: String?,
    ) : Screen

    data class SmartPlaylist(
        val id: String,
    ) : Screen

    data class SmartPlaylistEditor(
        val id: String?,
    ) : Screen

    data class CoverPicker(
        val albumId: String,
        val title: String,
        val query: String,
        val currentThumbnail: String?,
    ) : Screen

    data class PlexArtist(
        val ratingKey: String,
        val title: String,
    ) : Screen

    data class PlexAlbum(
        val ratingKey: String,
        val title: String,
    ) : Screen

    data class PlexPlaylist(
        val ratingKey: String,
        val title: String,
    ) : Screen

    data class ArtistItems(
        val title: String,
        val endpoint: BrowseEndpoint,
        val artistName: String? = null,
    ) : Screen
}

/** Minimal per-tab back stack (each tab keeps its own history, like the Android app). */
class Navigator(
    startTab: Tab = Tab.HOME,
) {
    var tab = mutableStateOf(startTab)
        private set

    private val stacks: Map<Tab, MutableList<Screen>> = Tab.entries.associateWith { mutableStateListOf() }

    val current: Screen?
        get() = stacks.getValue(tab.value).lastOrNull()

    val pendingSearch = mutableStateOf<String?>(null)

    val canGoBack: Boolean
        get() = stacks.getValue(tab.value).isNotEmpty()

    fun selectTab(newTab: Tab) {
        if (tab.value == newTab) stacks.getValue(newTab).clear() else tab.value = newTab
    }

    fun goHome() {
        stacks.getValue(Tab.HOME).clear()
        tab.value = Tab.HOME
    }

    fun search(query: String) {
        val text = query.trim()
        if (text.isEmpty()) return
        stacks.getValue(Tab.SEARCH).clear()
        tab.value = Tab.SEARCH
        pendingSearch.value = text
    }

    fun push(screen: Screen) {
        stacks.getValue(tab.value).add(screen)
    }

    fun back() {
        val stack = stacks.getValue(tab.value)
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
    }

    /** Opens albums, artists and playlists; returns false for songs (caller plays them). */
    fun open(item: YTItem): Boolean =
        when (item) {
            is AlbumItem -> {
                push(Screen.Album(item.browseId))
                true
            }
            is ArtistItem -> {
                push(Screen.Artist(item.id))
                true
            }
            is PlaylistItem -> {
                push(Screen.Playlist(item.id))
                true
            }
            is PodcastItem -> {
                push(Screen.Podcast(item.browseId))
                true
            }
            else -> false
        }
}
