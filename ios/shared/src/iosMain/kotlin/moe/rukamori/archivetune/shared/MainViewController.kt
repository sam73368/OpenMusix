/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.uikit.OnFocusBehavior
import androidx.compose.ui.window.ComposeUIViewController
import kotlin.time.Clock
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.account.AccountStore
import moe.rukamori.archivetune.shared.alarm.AlarmStore
import moe.rukamori.archivetune.shared.alarm.MusicAlarm
import moe.rukamori.archivetune.shared.automix.AutoMix
import moe.rukamori.archivetune.shared.automix.SongAnalyzer
import moe.rukamori.archivetune.shared.backup.AutoBackup
import moe.rukamori.archivetune.shared.backup.Backup
import moe.rukamori.archivetune.shared.catalog.AlbumEditionService
import moe.rukamori.archivetune.shared.catalog.AlbumKindRepository
import moe.rukamori.archivetune.shared.catalog.NewReleasesLoader
import moe.rukamori.archivetune.shared.catalog.SharedCatalog
import moe.rukamori.archivetune.shared.covers.CoverStore
import moe.rukamori.archivetune.shared.discord.DiscordStore
import moe.rukamori.archivetune.shared.download.DownloadStore
import moe.rukamori.archivetune.shared.equalizer.Equalizer
import moe.rukamori.archivetune.shared.equalizer.EqualizerStore
import moe.rukamori.archivetune.shared.library.FileStorage
import moe.rukamori.archivetune.shared.library.LibraryStore
import moe.rukamori.archivetune.shared.library.UserDefaultsStorage
import moe.rukamori.archivetune.shared.library.deleteStoredFiles
import moe.rukamori.archivetune.shared.library.folderBytes
import moe.rukamori.archivetune.shared.library.freeDiskBytes
import moe.rukamori.archivetune.shared.listentogether.ListenTogether
import moe.rukamori.archivetune.shared.listentogether.LtRole
import moe.rukamori.archivetune.shared.listentogether.PlatformLtNotifier
import moe.rukamori.archivetune.shared.listentogether.PlayerLtPlayer
import moe.rukamori.archivetune.shared.lyrics.LyricsExtras
import moe.rukamori.archivetune.shared.platform.DeviceStorage
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.player.AudioEngine
import moe.rukamori.archivetune.shared.player.PlayState
import moe.rukamori.archivetune.shared.player.PlaybackProgressTracker
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.player.PlayerOptions
import moe.rukamori.archivetune.shared.player.QueueStore
import moe.rukamori.archivetune.shared.plex.PlexStore
import moe.rukamori.archivetune.shared.plex.PlexSync
import moe.rukamori.archivetune.shared.plex.PlexTimeline
import moe.rukamori.archivetune.shared.plex.isPlexId
import moe.rukamori.archivetune.shared.podcast.PodcastDirectory
import moe.rukamori.archivetune.shared.podcast.PodcastLibrary
import moe.rukamori.archivetune.shared.podcast.PodcastNetwork
import moe.rukamori.archivetune.shared.podcast.PodcastStore
import moe.rukamori.archivetune.shared.podcast.isPodcastMediaId
import moe.rukamori.archivetune.shared.radio.RadioDirectory
import moe.rukamori.archivetune.shared.radio.RadioFavoritesStore
import moe.rukamori.archivetune.shared.radio.RadioLogos
import moe.rukamori.archivetune.shared.radio.isRadioMediaId
import moe.rukamori.archivetune.shared.scrobble.ListenListener
import moe.rukamori.archivetune.shared.scrobble.ListenTracker
import moe.rukamori.archivetune.shared.scrobble.ScrobbleStore
import moe.rukamori.archivetune.shared.settings.AiContentFilter
import moe.rukamori.archivetune.shared.settings.SettingsStore
import moe.rukamori.archivetune.shared.shazam.MusicRecognitionStore
import moe.rukamori.archivetune.shared.smart.SmartPlaylistStore
import moe.rukamori.archivetune.shared.soundcloud.SoundCloud
import moe.rukamori.archivetune.shared.soundcloud.isOutsideYouTube
import moe.rukamori.archivetune.shared.soundcloud.isSoundCloudId
import moe.rukamori.archivetune.shared.sponsorblock.SponsorBlock
import moe.rukamori.archivetune.shared.stats.StatsStore
import moe.rukamori.archivetune.shared.theme.AppFont
import moe.rukamori.archivetune.shared.ui.GifLoader
import moe.rukamori.archivetune.shared.ui.ImageSharing
import moe.rukamori.archivetune.shared.ui.LoopingVideo
import moe.rukamori.archivetune.shared.ui.NativeLoopingVideo
import moe.rukamori.archivetune.shared.ui.SkiaGif
import moe.rukamori.archivetune.shared.ui.TextSharing
import moe.rukamori.archivetune.shared.ui.VideoViewFactory
import moe.rukamori.archivetune.shared.ui.bundledFontFamily
import moe.rukamori.archivetune.shared.ui.player.SharedLyrics
import moe.rukamori.archivetune.shared.ui.shareImageWithSystem
import moe.rukamori.archivetune.shared.ui.shareTextWithSystem
import moe.rukamori.archivetune.shared.views.ViewCounts
import platform.Foundation.NSTimeZone
import platform.Foundation.localTimeZone
import platform.Foundation.secondsFromGMT
import platform.UIKit.UIViewController

private const val LYRICS_PRELOAD_AFTER_MS = 8_000L

/**
 * Entry point used by the Swift app:
 * `MainViewControllerKt.MainViewController(engine: engine, platform: platform, video: video)`.
 * [engine] is the Swift AVPlayer-based [AudioEngine]; [platform] the Swift [PlatformServices].
 */
fun MainViewController(
    engine: AudioEngine,
    platform: PlatformServices,
    video: VideoViewFactory,
): UIViewController {
    val scope = MainScope()
    AppFont.family = bundledFontFamily("poppins") ?: FontFamily.Default
    TextSharing.share = { text -> shareTextWithSystem(text) }
    LoopingVideo.content = { url, playing, modifier -> NativeLoopingVideo(video, url, playing, modifier) }
    ImageSharing.decode = { bytes -> org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap() }
    GifLoader.decoder = { bytes -> SkiaGif(bytes) }
    val settings = SettingsStore(UserDefaultsStorage())
    val downloads = DownloadStore(platform, UserDefaultsStorage(), mayStart = { !settings.current.downloadOnWifiOnly || !platform.isMeteredNetwork() })
    val library =
        LibraryStore(UserDefaultsStorage()) { song ->
            if (settings.current.downloadLiked && !song.id.isOutsideYouTube() && !song.id.isRadioMediaId()) downloads.download(song)
        }
    val account = AccountStore(platform, scope)
    val radioFavorites = RadioFavoritesStore(UserDefaultsStorage())
    RadioDirectory.storage = FileStorage()
    RadioLogos.shared = RadioLogos(FileStorage())
    val plex = PlexStore(platform, UserDefaultsStorage(), scope)
    plex.lowDataActive = { settings.current.lowDataMode && platform.isMeteredNetwork() }
    ViewCounts.shared = ViewCounts(FileStorage(), scope, lowDataActive = { settings.current.lowDataMode && platform.isMeteredNetwork() })
    val plexTimeline = PlexTimeline(plex, scope)
    val podcasts = PodcastStore(UserDefaultsStorage()).also { PodcastStore.shared = it }
    PodcastLibrary.shared = PodcastLibrary(UserDefaultsStorage())
    PodcastLibrary.directory = PodcastDirectory(PodcastNetwork(FileStorage()))
    PodcastLibrary.utcOffsetSec = { NSTimeZone.localTimeZone.secondsFromGMT.toInt() }
    PlexSync.shared = PlexSync(plex, FileStorage(), scope).also { it.start() }
    val autoMix = AutoMix(SongAnalyzer(engine, scope, FileStorage()))
    val player =
        PlayerController(
            engine,
            scope,
            onSongStarted = { song ->
                if (settings.current.recordHistory && settings.current.historySeconds == 0) library.recordPlay(song)
                PodcastLibrary.shared.recordPlay(song)
            },
            rejected = { library.data.value.notRecommended.toSet() },
            radioWhenQueueEnds = { settings.current.radioWhenQueueEnds },
            outsideStreamUrl = { id ->
                when {
                    id.isPodcastMediaId() -> PodcastLibrary.directory.audioAddress(id)
                    id.isSoundCloudId() -> SoundCloud.shared.streamUrl(id)
                    else -> plex.streamUrl(id)
                }
            },
            options = {
                val current = settings.current
                val guest = ListenTogether.shared?.role?.value == LtRole.GUEST
                PlayerOptions(
                    crossfadeSeconds = if (guest) 0 else current.crossfadeSeconds,
                    preloadNext = current.preloadNext,
                    skipOnError = current.skipOnError,
                    permanentShuffle = current.permanentShuffle && !guest,
                    autoMix = current.autoMix && !guest,
                    smartShuffleEvery = if (current.smartShuffle && !guest) current.smartShuffleEvery else 0,
                    noFadeInAlbums = current.noFadeInAlbums,
                    playSongKeepsQueue = current.playSongKeepsQueue,
                )
            },
            mixPlan = autoMix::plan,
            podcasts = podcasts,
            retryOutside = { id, started -> id.isPlexId() && plex.onStreamFailed(id, started) },
        )
    val queueStore = QueueStore(FileStorage())
    if (settings.current.keepQueue) {
        queueStore.load()?.let { saved -> player.restore(saved.songs.map { it.toSongItem() }, saved.index, saved.positionMs, saved.title) }
    }
    SharedCatalog.editions = AlbumEditionService(UserDefaultsStorage())
    SharedCatalog.albumKinds = AlbumKindRepository(UserDefaultsStorage())
    SharedCatalog.newReleases = NewReleasesLoader(UserDefaultsStorage())
    CoverStore.shared = CoverStore(UserDefaultsStorage())
    CoverStore.localBase = platform.coverDirectoryUrl()
    SmartPlaylistStore.shared = SmartPlaylistStore(UserDefaultsStorage())
    EqualizerStore.shared = EqualizerStore(UserDefaultsStorage())
    Backup.storage = UserDefaultsStorage()
    AutoBackup.shared = AutoBackup(platform, UserDefaultsStorage()).also { it.start(scope) }
    AlarmStore.shared = AlarmStore(UserDefaultsStorage())
    AiContentFilter.shared = AiContentFilter(FileStorage())
    if (settings.current.hideAiContent) scope.launch { AiContentFilter.shared.refresh(Clock.System.now().toEpochMilliseconds()) }
    MusicRecognitionStore.shared = MusicRecognitionStore(UserDefaultsStorage())
    LyricsExtras.shared = LyricsExtras(platform)
    SharedLyrics.storage = FileStorage()
    DeviceStorage.freeBytes = ::freeDiskBytes
    DeviceStorage.downloadsBytes = { folderBytes("OpenMusixDownloads") }
    DeviceStorage.clearLyrics = {
        SharedLyrics.repository.forgetAll()
        deleteStoredFiles("lyrics.")
    }
    ImageSharing.share = ::shareImageWithSystem
    ListenTogether.shared =
        ListenTogether(scope, PlayerLtPlayer(player), UserDefaultsStorage()).also {
            PlatformLtNotifier(platform).attach(it)
            it.start()
        }
    SponsorBlock.start(scope, player, settings)
    autoMix.start(
        scope,
        player,
        mixing = { settings.current.autoMix && ListenTogether.shared?.role?.value != LtRole.GUEST },
        skippingSilence = { settings.current.skipSilence && ListenTogether.shared?.role?.value == LtRole.NONE },
    )
    val discord = DiscordStore(platform, UserDefaultsStorage(), scope).also { DiscordStore.shared = it }
    scope.launch {
        // Karaoke pauses the equalizer without touching what is saved.
        combine(EqualizerStore.shared.settings, settings.settings.map { it.karaoke }.distinctUntilChanged()) { current, karaoke ->
            Equalizer.toEngine(current) to karaoke
        }.collect { (eq, karaoke) ->
            engine.setEqualizer(eq.enabled && !karaoke, eq.gainsDb, eq.preampDb, eq.bassBoostDb, eq.balance)
        }
    }
    scope.launch {
        settings.settings.map { it.karaoke }.distinctUntilChanged().collect { engine.setKaraoke(it) }
    }
    val scrobble = ScrobbleStore(platform, UserDefaultsStorage(), scope)
    val stats = StatsStore(UserDefaultsStorage())
    val tracker =
        ListenTracker(
            object : ListenListener {
                override fun onNowPlaying(song: SongItem) {
                    if (settings.current.scrobbleNowPlaying) scrobble.nowPlaying(song)
                }

                override fun onScrobble(
                    song: SongItem,
                    startedAtSec: Long,
                ) = scrobble.scrobble(song, startedAtSec)

                override fun onListenEnded(
                    song: SongItem,
                    startedAtMs: Long,
                    listenedMs: Long,
                ) {
                    val wanted = settings.current.historySeconds * 1000L
                    if (!settings.current.recordHistory || listenedMs < wanted) return
                    if (wanted > 0) library.recordPlay(song)
                    stats.record(song, startedAtMs, listenedMs)
                }
            },
            timing = { scrobble.settings.value.timing },
        )
    val progressTracker =
        PlaybackProgressTracker(follows = { it.isPodcast || it.id.isPlexId() }) { song, state, positionMs, durationMs ->
            if (song.isPodcast) podcasts.record(song.id, positionMs, durationMs, flush = state != PlayState.PLAYING)
            // Not when the same song starts over: its conversion is already a new one.
            if (state == PlayState.STOPPED && player.currentSong?.id != song.id) plex.endReducedStream(song.id)
            if (song.id.isPlexId() && settings.current.plexReportPlays && settings.current.recordHistory) {
                plexTimeline.report(song.id, state, positionMs, durationMs)
            }
        }
    scope.launch {
        // The words of the next songs are ready before their turn.
        player.currentIndex.collectLatest { index ->
            delay(LYRICS_PRELOAD_AFTER_MS)
            val count = settings.current.lyricsPreload
            if (count == 0 || !platform.isOnline()) return@collectLatest
            player.queue.value.drop(index + 1).take(count).filterNot { it.isPodcast || it.id.isRadioMediaId() }.forEach { song ->
                runCatching { SharedLyrics.repository.lyricsFor(song, settings.current.lyricsWordByWord) }
            }
        }
    }
    scope.launch {
        scrobble.flushPending()
        while (isActive) {
            platform.consumeTriggeredAlarm()?.let { id ->
                val alarm = AlarmStore.shared.alarm(id)
                AlarmStore.shared.markFired(id)
                val data = library.data.value
                val wake =
                    (alarm ?: MusicAlarm(id))
                        .wakeSongs(data.likedSongs, downloads.songs.value, data.ownPlaylists, platform.isOnline())
                        .map { it.toSongItem() }
                if (wake.isNotEmpty()) {
                    player.playQueue(
                        wake,
                        0,
                        title = alarm?.title ?: "Réveil",
                        continueWithRadio = alarm?.continueWithRadio ?: true,
                        startPositionMs = (alarm?.startSeconds ?: 0) * 1000L,
                    )
                }
            }
            val song = player.currentSong?.takeUnless { it.id.isRadioMediaId() }
            val key = song?.let { "${player.playGeneration}:${it.id}" }
            val nowMs = Clock.System.now().toEpochMilliseconds()
            tracker.tick(song, key, player.isPlaying.value, nowMs)
            progressTracker.tick(song, key, player.isPlaying.value, player.isBuffering.value, player.positionMs.value, player.durationMs.value, nowMs)
            discord.onPlayback(player.currentSong, player.isPlaying.value, player.positionMs.value, player.durationMs.value)
            if (settings.current.keepQueue) queueStore.save(player)
            downloads.retryWaiting()
            delay(1000)
        }
    }
    return ComposeUIViewController(configure = { onFocusBehavior = OnFocusBehavior.DoNothing }) { App(player, platform, library, account, downloads, settings, radioFavorites, plex, scrobble, stats) }
}
