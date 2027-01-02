/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.ui.SongMarks
import moe.rukamori.archivetune.shared.ui.LocalSongMarks
import moe.rukamori.archivetune.shared.ui.SongSelection
import moe.rukamori.archivetune.shared.ui.SelectionBar
import moe.rukamori.archivetune.shared.ui.LocalSongSelection
import moe.rukamori.archivetune.shared.ui.screens.ReleaseNotesScreen
import moe.rukamori.archivetune.shared.ui.AppLock
import moe.rukamori.archivetune.shared.ui.screens.OwnPlaylistScreen
import moe.rukamori.archivetune.shared.ui.SongMenuAction
import moe.rukamori.archivetune.shared.ui.SongDetailsSheet
import moe.rukamori.archivetune.shared.ui.SleepTimerDialog
import moe.rukamori.archivetune.shared.ui.LocalSongMenuWith
import moe.rukamori.archivetune.shared.ui.LocalItemMenu
import moe.rukamori.archivetune.shared.ui.LocalAddToPlaylist
import moe.rukamori.archivetune.shared.ui.ItemMenuSheet
import moe.rukamori.archivetune.shared.ui.AddToPlaylistSheet
import moe.rukamori.archivetune.shared.library.isOwnPlaylistId
import moe.rukamori.archivetune.innertube.models.YTItem
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.nestedscroll.nestedScroll
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.platform.LocalPlatform
import moe.rukamori.archivetune.shared.theme.AppShapes
import moe.rukamori.archivetune.shared.theme.appTypography
import moe.rukamori.archivetune.shared.ui.Bars
import moe.rukamori.archivetune.shared.ui.BarsFade
import moe.rukamori.archivetune.shared.ui.BarsState
import moe.rukamori.archivetune.shared.ui.BottomBars
import moe.rukamori.archivetune.shared.ui.LocalBarsCompact
import moe.rukamori.archivetune.shared.ui.LocalBarsHeight
import moe.rukamori.archivetune.shared.ui.LocalSongMenu
import moe.rukamori.archivetune.shared.ui.LocalSongPlaying
import moe.rukamori.archivetune.shared.ui.SongMenuSheet
import moe.rukamori.archivetune.shared.ui.screens.LibraryListScreen
import moe.rukamori.archivetune.shared.ui.screens.PodcastsScreen
import moe.rukamori.archivetune.shared.ui.screens.SettingsPageScreen
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.network.ktor3.KtorNetworkFetcherFactory
import kotlinx.coroutines.MainScope
import moe.rukamori.archivetune.shared.account.AccountStore
import moe.rukamori.archivetune.shared.account.LocalAccount
import moe.rukamori.archivetune.shared.download.DownloadStore
import moe.rukamori.archivetune.shared.download.LocalDownloads
import moe.rukamori.archivetune.shared.plex.LocalPlex
import moe.rukamori.archivetune.shared.plex.PlexStore
import io.ktor.client.HttpClient
import io.ktor.client.plugins.UserAgent
import moe.rukamori.archivetune.shared.radio.LocalRadioFavorites
import moe.rukamori.archivetune.shared.radio.RadioDirectory
import moe.rukamori.archivetune.shared.ui.screens.PlexAlbumScreen
import moe.rukamori.archivetune.shared.ui.screens.PlexArtistScreen
import moe.rukamori.archivetune.shared.ui.screens.PlexPlaylistScreen
import moe.rukamori.archivetune.shared.radio.RadioFavoritesStore
import moe.rukamori.archivetune.shared.scrobble.LocalScrobble
import moe.rukamori.archivetune.shared.scrobble.ScrobbleStore
import moe.rukamori.archivetune.shared.stats.LocalStats
import moe.rukamori.archivetune.shared.stats.StatsStore
import moe.rukamori.archivetune.shared.platform.imageDiskCache
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.ui.screens.RadioScreen
import moe.rukamori.archivetune.shared.settings.SettingsStore
import moe.rukamori.archivetune.shared.settings.design
import moe.rukamori.archivetune.shared.ui.screens.SettingsScreen
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.listentogether.ListenTogether
import moe.rukamori.archivetune.shared.library.LibraryStore
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.platform.NoPlatformServices
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.ui.SigningExpiryBanner
import moe.rukamori.archivetune.shared.ui.rememberSigningStatus
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.Tab
import moe.rukamori.archivetune.shared.ui.player.FullPlayer
import moe.rukamori.archivetune.shared.ui.screens.AccountScreen
import moe.rukamori.archivetune.shared.ui.screens.ThemeScreen
import moe.rukamori.archivetune.shared.ui.screens.CoverPickerScreen
import moe.rukamori.archivetune.shared.ui.screens.EqualizerScreen
import moe.rukamori.archivetune.shared.ui.screens.BackupScreen
import moe.rukamori.archivetune.shared.ui.screens.AlarmEditorScreen
import moe.rukamori.archivetune.shared.ui.screens.AlarmsScreen
import moe.rukamori.archivetune.shared.ui.screens.SmartPlaylistEditorScreen
import moe.rukamori.archivetune.shared.ui.screens.SmartPlaylistScreen
import moe.rukamori.archivetune.shared.theme.DarkMode
import moe.rukamori.archivetune.shared.theme.ThemeCatalog
import moe.rukamori.archivetune.shared.theme.animateScheme
import moe.rukamori.archivetune.shared.theme.rememberArtworkSeed
import androidx.compose.foundation.isSystemInDarkTheme
import moe.rukamori.archivetune.shared.ui.screens.AlbumScreen
import moe.rukamori.archivetune.shared.ui.screens.ArtistItemsScreen
import moe.rukamori.archivetune.shared.ui.screens.ArtistScreen
import moe.rukamori.archivetune.shared.ui.screens.HomeScreen
import moe.rukamori.archivetune.shared.ui.screens.LibraryScreen
import moe.rukamori.archivetune.shared.ui.screens.ListenTogetherScreen
import moe.rukamori.archivetune.shared.ui.screens.DiscordScreen
import moe.rukamori.archivetune.shared.ui.screens.MusicRecognitionScreen
import moe.rukamori.archivetune.shared.ui.screens.MoodsScreen
import moe.rukamori.archivetune.shared.ui.screens.LyricsSettingsScreen
import moe.rukamori.archivetune.shared.ui.screens.YearInMusicScreen
import moe.rukamori.archivetune.shared.ui.screens.BrowseScreen
import moe.rukamori.archivetune.shared.ui.screens.CarModeScreen
import moe.rukamori.archivetune.shared.ui.screens.LastFmDashboardScreen
import moe.rukamori.archivetune.shared.ui.screens.PlexSongsScreen
import moe.rukamori.archivetune.shared.ui.screens.SoundCloudListScreen
import moe.rukamori.archivetune.shared.ui.screens.PlayerLookScreen
import moe.rukamori.archivetune.shared.ui.LocalSwipePlayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import moe.rukamori.archivetune.shared.ui.screens.SponsorBlockScreen
import moe.rukamori.archivetune.shared.ui.screens.PodcastScreen
import moe.rukamori.archivetune.shared.ui.screens.PodcastShowsScreen
import moe.rukamori.archivetune.shared.ui.screens.NewReleasesScreen
import moe.rukamori.archivetune.shared.ui.screens.PlaylistScreen
import moe.rukamori.archivetune.shared.ui.screens.SearchScreen
import moe.rukamori.archivetune.shared.ui.screens.StatsScreen

@Composable
fun App(
    player: PlayerController,
    platform: PlatformServices = NoPlatformServices,
    library: LibraryStore = remember { LibraryStore(InMemoryStorage()) },
    account: AccountStore = remember { AccountStore(platform, MainScope()) },
    downloads: DownloadStore = remember { DownloadStore(platform, InMemoryStorage()) },
    settings: SettingsStore = remember { SettingsStore(InMemoryStorage()) },
    radioFavorites: RadioFavoritesStore = remember { RadioFavoritesStore(InMemoryStorage()) },
    plex: PlexStore = remember { PlexStore(platform, InMemoryStorage(), MainScope()) },
    scrobble: ScrobbleStore = remember { ScrobbleStore(platform, InMemoryStorage(), MainScope()) },
    stats: StatsStore = remember { StatsStore(InMemoryStorage()) },
    navigator: Navigator = remember { Navigator(Tab.entries.firstOrNull { it.name == settings.current.startTab } ?: Tab.HOME) },
) {
    setSingletonImageLoaderFactory { context ->
        ImageLoader
            .Builder(context)
            // Wikimedia, where many radio logos are, refuses pictures to a client without a name.
            .diskCache { imageDiskCache(settings.current.imageCacheMb) }
            .components { add(KtorNetworkFetcherFactory(httpClient = { HttpClient { install(UserAgent) { agent = RadioDirectory.USER_AGENT } } })) }
            .build()
    }
    CompositionLocalProvider(LocalLibrary provides library, LocalAccount provides account, LocalDownloads provides downloads, LocalSettings provides settings, LocalRadioFavorites provides radioFavorites, LocalPlex provides plex, LocalScrobble provides scrobble, LocalStats provides stats, LocalPlatform provides platform) {
        val appSettings by settings.settings.collectAsState()
        LaunchedEffect(Unit) {
            if (settings.current.randomThemeOnStartup) {
                settings.update { it.copy(themeId = ThemeCatalog.randomId(it.themeId)) }
            }
        }
        val darkMode = ThemeCatalog.darkMode(appSettings.darkMode)
        val systemDark = isSystemInDarkTheme()
        val dark =
            when (darkMode) {
                DarkMode.AUTO -> systemDark
                DarkMode.ON -> true
                DarkMode.OFF -> false
            }
        LaunchedEffect(darkMode) {
            platform.applyInterfaceStyle(
                when (darkMode) {
                    DarkMode.AUTO -> 0
                    DarkMode.ON -> 1
                    DarkMode.OFF -> 2
                },
            )
        }
        val artworkSeed = rememberArtworkSeed(player, platform, appSettings.themeId == ThemeCatalog.ARTWORK || appSettings.design.usesArtworkColors)
        val colorScheme =
            remember(appSettings.themeId, artworkSeed, dark, appSettings.pureBlack) {
                ThemeCatalog.colorScheme(appSettings.themeId, artworkSeed, dark, appSettings.pureBlack)
            }
        val density = LocalDensity.current
        val scaledDensity = remember(density, appSettings.uiScale) { Density(density.density * appSettings.uiScale, density.fontScale) }
        val swipePlayer = player.takeIf { appSettings.swipeToQueue }
        CompositionLocalProvider(LocalDensity provides scaledDensity, LocalSwipePlayer provides swipePlayer) {
        MaterialTheme(colorScheme = animateScheme(colorScheme), typography = remember { appTypography() }, shapes = AppShapes) {
            var playerExpanded by remember { mutableStateOf(false) }
            var menuSong by remember { mutableStateOf<SongItem?>(null) }
            var menuActions by remember { mutableStateOf<List<SongMenuAction>>(emptyList()) }
            var menuItem by remember { mutableStateOf<YTItem?>(null) }
            var songsToAdd by remember { mutableStateOf<List<SongItem>?>(null) }
            var detailsSong by remember { mutableStateOf<SongItem?>(null) }
            var sleepTimer by remember { mutableStateOf(false) }
            var menuNote by remember { mutableStateOf<String?>(null) }
            val selection = remember { SongSelection() }
            val markedLibrary by LocalLibrary.current.data.collectAsState()
            val markedDownloads by LocalDownloads.current.songs.collectAsState()
            val marks =
                remember(markedLibrary.likedSongs, markedDownloads) {
                    SongMarks(markedLibrary.likedSongs.mapTo(HashSet()) { it.id }, markedDownloads.mapTo(HashSet()) { it.id })
                }
            val openSongMenu: (SongItem, List<SongMenuAction>, String?) -> Unit = { song, actions, note ->
                menuActions = actions
                menuNote = note
                menuSong = song
            }
            val bars = remember { BarsState() }
            val queueNow by player.queue.collectAsState()
            val indexNow by player.currentIndex.collectAsState()
            val songPlaying by player.isPlaying.collectAsState()
            val song = queueNow.getOrNull(indexNow)
            val signingStatus = rememberSigningStatus(platform)
            LaunchedEffect(Unit) {
                val session = ListenTogether.shared ?: return@LaunchedEffect
                session.openRequested.collect { requested ->
                    if (!requested) return@collect
                    playerExpanded = false
                    if (navigator.current != Screen.ListenTogether) navigator.push(Screen.ListenTogether)
                    session.openHandled()
                }
            }

            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box(Modifier.fillMaxSize()) {
                    val screenNow = navigator.current
                    val underStatusBar = screenNow.goesUnderStatusBar(navigator.tab.value)
                    val insets = WindowInsets.safeDrawing.asPaddingValues()
                    val topInset = insets.calculateTopPadding()
                    val homeInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                    val showNav = screenNow == null
                    val hasSong = song != null && screenNow != Screen.CarMode
                    val compact = bars.compact && hasSong && screenNow.allowsCompactBars()
                    val fullBars = homeInset + Bars.NavBottom + (if (hasSong) Bars.MiniHeight + Bars.MiniGap else 0.dp) + (if (showNav) Bars.NavHeight else 0.dp)
                    val barsHeight by animateDpAsState(
                        when {
                            typing -> 0.dp
                            compact -> homeInset + Bars.NavBottom + Bars.CompactHeight + Bars.MiniGap
                            else -> fullBars
                        },
                    )
                    LaunchedEffect(screenNow, navigator.tab.value) {
                        bars.reset()
                        selection.clear()
                    }
                    CompositionLocalProvider(
                        LocalSongMenu provides { openSongMenu(it, emptyList(), null) },
                        LocalSongSelection provides selection,
                        LocalSongMarks provides marks,
                        LocalSongMenuWith provides openSongMenu,
                        LocalItemMenu provides { menuItem = it },
                        LocalAddToPlaylist provides { songsToAdd = it },
                        LocalSongPlaying provides songPlaying,
                        LocalBarsHeight provides barsHeight,
                        LocalBarsCompact provides compact,
                    ) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .imePadding()
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                        ) {
                            SigningExpiryBanner(signingStatus, platform, Modifier.padding(top = topInset))
                            Box(
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .nestedScroll(bars.connection)
                                        .padding(top = if (underStatusBar) 0.dp else topInset),
                            ) {
                                val padding = PaddingValues(top = if (underStatusBar) topInset else 0.dp, bottom = (if (typing) 0.dp else fullBars) + 16.dp)
                                when (val screen = navigator.current) {
                                    is Screen.Album -> AlbumScreen(screen, navigator, player, padding)
                                    is Screen.Artist -> ArtistScreen(screen, navigator, player, padding)
                                    is Screen.Playlist ->
                                        if (screen.playlistId.isOwnPlaylistId()) {
                                            OwnPlaylistScreen(screen.playlistId, navigator, player, platform, padding)
                                        } else {
                                            PlaylistScreen(screen, navigator, player, platform, padding)
                                        }
                                    is Screen.ArtistItems -> ArtistItemsScreen(screen, navigator, player, padding)
                                    Screen.Settings -> SettingsScreen(navigator, padding, platform)
                                    is Screen.SettingsSection -> SettingsPageScreen(screen.page, navigator, padding, signingStatus, platform)
                                    is Screen.LibraryList -> LibraryListScreen(screen.section, navigator, player, padding, platform)
                                    Screen.Account -> AccountScreen(navigator, padding)
                                    Screen.NewReleases -> NewReleasesScreen(navigator, player, padding)
                                    Screen.Stats -> StatsScreen(navigator, player, padding)
                                    Screen.Themes -> ThemeScreen(navigator, padding)
                                    Screen.ReleaseNotes -> ReleaseNotesScreen(navigator, padding)
                                    Screen.Equalizer -> EqualizerScreen(navigator, padding)
                                    Screen.Backup -> BackupScreen(navigator, platform, padding)
                                    Screen.Alarms -> AlarmsScreen(navigator, platform, padding)
                                    Screen.ListenTogether -> ListenTogetherScreen(navigator, platform, padding)
                                    Screen.Discord -> DiscordScreen(navigator, padding)
                                    Screen.MusicRecognition -> MusicRecognitionScreen(navigator, player, platform, padding)
                                    Screen.Moods -> MoodsScreen(navigator, padding)
                                    Screen.LyricsSettings -> LyricsSettingsScreen(navigator, padding)
                                    Screen.YearInMusic -> YearInMusicScreen(navigator, player, padding)
                                    Screen.PlayerLook -> PlayerLookScreen(navigator, padding)
                                    is Screen.SoundCloudList -> SoundCloudListScreen(screen, navigator, player, padding)
                                    Screen.PlexSongs -> PlexSongsScreen(navigator, player, padding)
                                    Screen.LastFmDashboard -> LastFmDashboardScreen(navigator, player, padding)
                                    Screen.SponsorBlock -> SponsorBlockScreen(navigator, padding)
                                    Screen.CarMode -> CarModeScreen(navigator, player, platform)
                                    is Screen.Browse -> BrowseScreen(screen, navigator, player, padding)
                                    is Screen.Podcast -> PodcastScreen(screen, navigator, player, padding)
                                    is Screen.PodcastShows -> PodcastShowsScreen(screen, navigator, player, padding)
                                    is Screen.AlarmEditor -> AlarmEditorScreen(screen, navigator, platform, padding)
                                    is Screen.CoverPicker -> CoverPickerScreen(screen, navigator, platform, padding)
                                    is Screen.SmartPlaylist -> SmartPlaylistScreen(screen, navigator, player, padding)
                                    is Screen.SmartPlaylistEditor -> SmartPlaylistEditorScreen(screen, navigator, padding)
                                    is Screen.PlexArtist -> PlexArtistScreen(screen, navigator, padding)
                                    is Screen.PlexPlaylist -> PlexPlaylistScreen(screen, navigator, player, padding)
                                    is Screen.PlexAlbum -> PlexAlbumScreen(screen, navigator, player, padding)
                                    null ->
                                        when (navigator.tab.value) {
                                            Tab.HOME -> HomeScreen(navigator, player, padding)
                                            Tab.SEARCH -> SearchScreen(navigator, player, padding)
                                            Tab.LIBRARY -> LibraryScreen(navigator, player, padding)
                                            Tab.PODCASTS -> PodcastsScreen(navigator, player, padding)
                                            Tab.RADIO -> RadioScreen(player, padding)
                                        }
                                }
                            }
                        }
                    }
                    if (underStatusBar && screenNow.fadesUnderStatusBar(navigator.tab.value)) {
                        val shade = MaterialTheme.colorScheme.background
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(topInset + 12.dp)
                                .background(Brush.verticalGradient(0f to shade.copy(alpha = 0.92f), 0.7f to shade.copy(alpha = 0.7f), 1f to shade.copy(alpha = 0f))),
                        )
                    }
                    if (!typing && screenNow != Screen.CarMode) {
                        if (hasSong || showNav) BarsFade(barsHeight + 20.dp, Modifier.align(Alignment.BottomCenter))
                        BottomBars(
                            navigator = navigator,
                            player = player,
                            showNav = showNav,
                            compact = compact,
                            hasSong = hasSong,
                            swipeEnabled = appSettings.swipePlayer,
                            onExpand = { playerExpanded = true },
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = homeInset),
                        )
                    }

                    if (selection.active) SelectionBar(selection, player, { songsToAdd = it }, Modifier.align(Alignment.BottomCenter).padding(bottom = barsHeight + 8.dp))

                    AnimatedVisibility(
                        visible = playerExpanded,
                        enter = slideInVertically(initialOffsetY = { it }),
                        exit = slideOutVertically(targetOffsetY = { it }),
                    ) {
                        FullPlayer(
                            player = player,
                            artworkSeed = artworkSeed,
                            onCollapse = { playerExpanded = false },
                            onOpenEqualizer = {
                                playerExpanded = false
                                navigator.push(Screen.Equalizer)
                            },
                            onOpenCarMode = {
                                playerExpanded = false
                                navigator.push(Screen.CarMode)
                            },
                            onOpen = {
                                playerExpanded = false
                                navigator.push(it)
                            },
                            onSongMenu = { chosen, more -> openSongMenu(chosen, more, null) },
                            onAddToPlaylist = { songsToAdd = it },
                        )
                    }
                    menuSong?.let { chosen ->
                        CompositionLocalProvider(LocalSongSelection provides selection.takeUnless { playerExpanded }) {
                        SongMenuSheet(
                            song = chosen,
                            player = player,
                            onOpen = {
                                playerExpanded = false
                                navigator.push(it)
                            },
                            onAddToPlaylist = { songsToAdd = it },
                            onDetails = { detailsSong = it },
                            onSleepTimer = { sleepTimer = true },
                            actions = menuActions,
                            note = menuNote,
                            onDismiss = { menuSong = null },
                        )
                        }
                    }
                    menuItem?.let { chosen ->
                        ItemMenuSheet(chosen, player, onOpen = navigator::push, onAddToPlaylist = { songsToAdd = it }, onDismiss = { menuItem = null })
                    }
                    songsToAdd?.let { songs -> AddToPlaylistSheet(songs) { songsToAdd = null } }
                    detailsSong?.let { song -> SongDetailsSheet(song) { detailsSong = null } }
                    if (sleepTimer) SleepTimerDialog(player) { sleepTimer = false }
                    AppLock(appSettings, platform)
                }
            }
        }
        }
    }
}

private fun Screen?.goesUnderStatusBar(tab: Tab): Boolean =
    when (this) {
        null -> tab == Tab.HOME || tab == Tab.LIBRARY || tab == Tab.SEARCH || tab == Tab.PODCASTS
        is Screen.Album, is Screen.Artist, is Screen.Playlist, Screen.Settings, is Screen.SettingsSection, is Screen.Podcast, is Screen.PodcastShows -> true
        else -> false
    }

/** The others draw what they need themselves, over their own light. */
private fun Screen?.fadesUnderStatusBar(tab: Tab): Boolean =
    when (this) {
        null -> tab != Tab.PODCASTS
        is Screen.Album, is Screen.Artist, is Screen.Playlist, is Screen.Podcast, is Screen.PodcastShows -> false
        else -> true
    }

private fun Screen?.allowsCompactBars(): Boolean = this == null || this == Screen.Settings || this is Screen.LibraryList
