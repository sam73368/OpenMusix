/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import androidx.compose.ui.window.ComposeUIViewController
import kotlinx.coroutines.MainScope
import moe.rukamori.archivetune.shared.account.AccountStore
import moe.rukamori.archivetune.shared.download.DownloadStore
import moe.rukamori.archivetune.shared.library.LibraryStore
import moe.rukamori.archivetune.shared.library.UserDefaultsStorage
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.plex.PlexStore
import moe.rukamori.archivetune.shared.radio.RadioFavoritesStore
import moe.rukamori.archivetune.shared.settings.SettingsStore
import moe.rukamori.archivetune.shared.player.AudioEngine
import moe.rukamori.archivetune.shared.player.PlayerController
import platform.UIKit.UIViewController

/**
 * Entry point used by the Swift app:
 * `MainViewControllerKt.MainViewController(engine: engine, platform: platform)`.
 * [engine] is the Swift AVPlayer-based [AudioEngine]; [platform] the Swift [PlatformServices].
 */
fun MainViewController(
    engine: AudioEngine,
    platform: PlatformServices,
): UIViewController {
    val scope = MainScope()
    val library = LibraryStore(UserDefaultsStorage())
    val account = AccountStore(platform, scope)
    val downloads = DownloadStore(platform, UserDefaultsStorage())
    val settings = SettingsStore(UserDefaultsStorage())
    val radioFavorites = RadioFavoritesStore(UserDefaultsStorage())
    val plex = PlexStore(platform, UserDefaultsStorage(), scope)
    val player =
        PlayerController(
            engine,
            scope,
            onSongStarted = { song -> if (settings.current.recordHistory) library.recordPlay(song) },
            radioWhenQueueEnds = { settings.current.radioWhenQueueEnds },
            plexStreamUrl = plex::streamUrl,
        )
    return ComposeUIViewController { App(player, platform, library, account, downloads, settings, radioFavorites, plex) }
}
