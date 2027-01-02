/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.InternalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.Density
import java.awt.image.BufferedImage
import java.io.File
import java.net.URI
import javax.imageio.ImageIO
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.runBlocking
import moe.rukamori.archivetune.innertube.SearchFilter
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.ArtistItem
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.automix.AutoMixPlan
import moe.rukamori.archivetune.shared.library.FollowedArtist
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.LibraryStore
import moe.rukamori.archivetune.shared.listentogether.ChatControlEvent
import moe.rukamori.archivetune.shared.listentogether.ChatMessagePayload
import moe.rukamori.archivetune.shared.listentogether.ListenTogether
import moe.rukamori.archivetune.shared.listentogether.LtCodec
import moe.rukamori.archivetune.shared.listentogether.LtTypes
import moe.rukamori.archivetune.shared.listentogether.PlayerLtPlayer
import moe.rukamori.archivetune.shared.platform.ArtworkPixelsCallback
import moe.rukamori.archivetune.shared.platform.NoPlatformServices
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.player.AudioEngine
import moe.rukamori.archivetune.shared.player.AudioEngineListener
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.player.PlayerTrack
import moe.rukamori.archivetune.shared.stats.StatsStore
import moe.rukamori.archivetune.shared.theme.AppFont
import moe.rukamori.archivetune.shared.ui.LibrarySection
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.SettingsPage
import moe.rukamori.archivetune.shared.ui.Tab
import moe.rukamori.archivetune.shared.ui.TextSharing

/**
 * Draws every page of the app, scrolled down, with its texts, to compare it with Android. Pictures land in build/pages.
 */
@OptIn(ExperimentalTestApi::class, InternalTestApi::class)
class PagePicturesTest {
    private class SilentEngine : AudioEngine {
        private var listener: AudioEngineListener? = null

        override fun setListener(listener: AudioEngineListener) {
            this.listener = listener
            listener.onOutputChanged("iPhone")
        }

        override fun load(
            track: PlayerTrack,
            autoplay: Boolean,
        ) {
            listener?.onPlaybackStateChanged(isPlaying = true, isBuffering = false)
            listener?.onProgress(POSITION_MS, track.durationMs)
        }

        override fun play() = Unit

        override fun pause() = Unit

        override fun seekTo(positionMs: Long) = Unit

        override fun stop() = Unit

        override fun setPlaybackRate(rate: Float) = Unit

        override fun preload(track: PlayerTrack) = Unit

        override fun fadeIntoNextLoad(seconds: Float) = Unit

        override fun armMix(
            track: PlayerTrack,
            plan: AutoMixPlan,
        ): Boolean = false

        override fun setEqualizer(
            enabled: Boolean,
            gainsDb: FloatArray,
            preampDb: Float,
            bassBoostDb: Float,
            balance: Float,
        ) = Unit

        override fun setQueueNavigation(
            hasNext: Boolean,
            hasPrevious: Boolean,
        ) = Unit
    }

    private object Platform : PlatformServices by NoPlatformServices {
        override fun alarmsSupported(): Boolean = true

        override fun loadArtworkPixels(
            url: String,
            callback: ArtworkPixelsCallback,
        ) {
            val picture = runCatching { ImageIO.read(URI(url).toURL()) }.getOrNull() ?: return callback.onPixels(null)
            val small = BufferedImage(SAMPLE, SAMPLE, BufferedImage.TYPE_INT_ARGB)
            small.createGraphics().drawImage(picture, 0, 0, SAMPLE, SAMPLE, null)
            callback.onPixels(small.getRGB(0, 0, SAMPLE, SAMPLE, null, 0, SAMPLE))
        }
    }

    private val folder = File("build/pages").apply { mkdirs() }

    private val texts = StringBuilder()
    private val navigator = Navigator()

    private fun SkikoComposeUiTest.settle(steps: Int) =
        repeat((steps + 1) / 2) {
            mainClock.advanceTimeBy(2 * STEP_MS)
            Thread.sleep(2 * STEP_MS)
        }

    private fun SkikoComposeUiTest.shot(name: String): IntArray {
        val drawn = captureToImage().toAwtImage()
        val flat = BufferedImage(drawn.width, drawn.height, BufferedImage.TYPE_INT_RGB)
        flat.createGraphics().drawImage(drawn, 0, 0, null)
        ImageIO.write(flat, "png", File(folder, "$name.png"))
        val found = LinkedHashSet<String>()

        fun read(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { found += it.text }
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { found += it }
            node.children.forEach(::read)
        }
        runCatching { onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::read) }
        texts.append("TEXT $name [").append(found.joinToString { "\"" + it.replace("\n", " / ").replace("\"", "'") + "\"" }).append("]\n")
        return flat.getRGB(0, 250, flat.width, flat.height - 700, null, 0, flat.width)
    }

    private fun SkikoComposeUiTest.scrolled(
        name: String,
        more: Int,
    ) {
        var last = shot("$name-0")
        for (i in 1..more) {
            onAllNodes(isRoot()).onLast().performTouchInput { swipe(Offset(width / 2f, height * 0.72f), Offset(width / 2f, height * 0.27f), 700) }
            settle(24)
            val now = shot("$name-$i")
            if (now.contentEquals(last)) {
                File(folder, "$name-$i.png").delete()
                break
            }
            last = now
        }
    }

    private fun SkikoComposeUiTest.page(
        name: String,
        screen: Screen?,
        more: Int = 0,
        steps: Int = 20,
        tab: Tab = Tab.HOME,
    ) {
        runCatching {
            runOnUiThread {
                navigator.goHome()
                navigator.selectTab(tab)
                while (navigator.canGoBack) navigator.back()
                screen?.let(navigator::push)
            }
            settle(steps)
            scrolled(name, more)
        }.onFailure { println("page $name: $it") }
    }

    @Test
    fun drawsEveryPage() {
        // Slow and needs the network: only on request.
        if (System.getenv("PAGE_PICTURES") == null) return
        AppFont.family = FontFamily(Font(File("../iosApp/iosApp/Fonts/poppins.ttf")))
        val songs = runBlocking { YouTube.album(ALBUM).getOrThrow().songs }
        val loved =
            runBlocking {
                ARTISTS.map { YouTube.search(it, SearchFilter.FILTER_SONG).getOrNull()?.items.orEmpty().filterIsInstance<SongItem>().take(6) }
            }
        val mixed = (0 until 6).flatMap { rank -> loved.mapNotNull { it.getOrNull(rank) } } + songs.take(4)
        val library = LibraryStore(InMemoryStorage())
        mixed.take(24).reversed().forEach(library::recordPlay)
        fillLibrary(library, mixed)
        val stats = StatsStore(InMemoryStorage())
        repeat(160) { index -> stats.record(mixed[index * index % 20], System.currentTimeMillis() - index * 3_700_000L, 200_000L) }
        val player = PlayerController(SilentEngine(), MainScope())
        shownPlayer = player
        TextSharing.share = {}
        ListenTogether.shared = ListenTogether(MainScope(), PlayerLtPlayer(player))
        try {
            SkikoComposeUiTest(WIDTH * 2, HEIGHT * 2, EmptyCoroutineContext, EmptyCoroutineContext, 30.minutes, Density(2f)).runTest {
                mainClock.autoAdvance = false
                setContent { App(player = player, platform = Platform, library = library, stats = stats, navigator = navigator) }
                if (System.getenv("PAGE_PICTURES") == "player") {
                    playerPages()
                    return@runTest
                }
                page("accueil", null, 4, 120)
                page("recherche", null, 2, 60, Tab.SEARCH)
                runOnUiThread { navigator.search("Stromae") }
                settle(160)
                scrolled("resultats", 3)
                page("bibliotheque", null, 2, 40, Tab.LIBRARY)
                page("balados", null, 3, 200, Tab.PODCASTS)
                page("balado", Screen.Podcast("omfeed:https://ici.radio-canada.ca/ohdio/balados/8367/convictions"), 1, 100)
                page("radio", null, 1, 60, Tab.RADIO)
                page("album", Screen.Album(ALBUM), 2, 120)
                page("artiste", Screen.Artist(ARTIST), 4, 160)
                page("playlist", Screen.Playlist("PL4fGSI1pDJn6puJdseH2Rt9sMvt9E2M4i"), 1, 120)
                listOf(
                    "bib-playlists" to LibrarySection.PLAYLISTS,
                    "bib-titres" to LibrarySection.SONGS,
                    "bib-artistes" to LibrarySection.ARTISTS,
                    "bib-albums" to LibrarySection.ALBUMS,
                    "bib-favoris" to LibrarySection.LIKED,
                    "bib-horsligne" to LibrarySection.DOWNLOADS,
                    "bib-plex" to LibrarySection.PLEX,
                    "bib-youtube" to LibrarySection.YOUTUBE,
                    "bib-top" to LibrarySection.TOP,
                    "bib-historique" to LibrarySection.HISTORY,
                    "bib-statistiques" to LibrarySection.STATS,
                    "intelligentes" to LibrarySection.SMART,
                ).forEach { (name, section) -> page(name, Screen.LibraryList(section), 1, 30) }
                page("intelligente", Screen.SmartPlaylist("preset_recently_added"))
                page("intelligente-editeur", Screen.SmartPlaylistEditor(null), 1)
                page("statistiques", Screen.Stats, 3)
                page("annee", Screen.YearInMusic, 2, 40)
                page("compte", Screen.Account, 2)
                page("nouveautes", Screen.NewReleases, 1, 80)
                page("humeurs", Screen.Moods, 1, 60)
                page("reconnaissance", Screen.MusicRecognition)
                page("reveils", Screen.Alarms)
                page("reveil-nouveau", Screen.AlarmEditor(null), 2)
                page("ecoute-partagee", Screen.ListenTogether, 3)
                page("lastfm-tableau", Screen.LastFmDashboard)
                page("reglages", Screen.Settings, 3)
                SettingsPage.entries.forEach { page("r-${it.name.lowercase()}", Screen.SettingsSection(it), 4) }
                page("r-themes", Screen.Themes, 3)
                page("r-look", Screen.PlayerLook, 3)
                page("r-egaliseur", Screen.Equalizer, 2)
                page("r-sauvegarde", Screen.Backup, 2)
                page("r-paroles", Screen.LyricsSettings, 3)
                page("r-discord", Screen.Discord, 4)
                page("r-sponsorblock", Screen.SponsorBlock, 2)
                page("menu-album", Screen.Album(ALBUM), 0, 100)
                runCatching {
                    onAllNodesWithContentDescription("Plus").onLast().performClick()
                    settle(30)
                    shot("menu-chanson-0")
                    onAllNodesWithText("Sélectionner plusieurs titres").onLast().performClick()
                    settle(30)
                    shot("selection-0")
                    onAllNodes(isRoot()).onFirst().performTouchInput { swipe(Offset(300f, 60f), Offset(300f, 61f), 50) }
                    settle(30)
                }.onFailure { println("page menu: $it") }
                runOnUiThread { player.playQueue(songs, 1, "Album") }
                page("voiture", Screen.CarMode, 0, 60)
                page("album-lecture", Screen.Album(ALBUM), 0, 80)
                runCatching {
                    onAllNodesWithText(songs[1].title).onLast().performClick()
                    settle(80)
                    shot("lecteur-0")
                    onAllNodesWithContentDescription("File d'attente").onLast().performClick()
                    settle(40)
                    scrolled("lecteur-file", 1)
                }.onFailure { println("page player: $it") }
            }
        } finally {
            File(folder, "texts.txt").writeText(texts.toString())
        }
    }

    private fun SkikoComposeUiTest.playerPages() {
        val songs = runBlocking { listOf("Papaoutai", "Formidable", "Tous les mêmes", "Ta fête").mapNotNull { YouTube.search("$it Stromae", SearchFilter.FILTER_SONG).getOrNull()?.items.orEmpty().filterIsInstance<SongItem>().firstOrNull() } }

        fun step(
            name: String,
            work: () -> Unit,
        ) = runCatching(work).onFailure { println("step $name: $it") }

        fun tap(label: String) = onAllNodesWithContentDescription(label).onLast().performClick()
        runOnUiThread { shownPlayer?.playQueue(songs, 0, "Racine carrée") }
        settle(40)
        page("voiture", Screen.CarMode, 0, 60)
        page("reveil-nouveau", Screen.AlarmEditor(null), 2)
        page("r-paroles", Screen.LyricsSettings, 3)
        page("r-egaliseur", Screen.Equalizer, 2)
        step("room") {
            val session = ListenTogether.shared ?: return@step
            runOnUiThread {
                session.updateSettings { it.copy(username = "Samy") }
                session.handle("""{"type":"room_created","payload":{"room_code":"K7QX2M9P","user_id":"h","session_token":"t"}}""")
                session.handle("""{"type":"user_joined","payload":{"user_id":"m","username":"Alex"}}""")
                session.handle("""{"type":"join_request","payload":{"user_id":"z","username":"Camille"}}""")
                listOf(LtCodec.control(ChatControlEvent(ChatControlEvent.VOLUME, volume = 1f)), "Bonne idée, celle-là !").forEachIndexed { index, text ->
                    session.handle(LtCodec.encode(LtTypes.CHAT, ChatMessagePayload.serializer(), ChatMessagePayload("m", "Alex", text, index + 1L)))
                }
                session.tick()
            }
            page("salon", Screen.ListenTogether, 3, 40)
        }
        step("player") {
            runOnUiThread { shownPlayer?.playQueue(songs, 0, "Racine carrée") }
            settle(60)
            page("accueil", null)
            shot("avec-mini-0")
            onAllNodesWithText(songs[0].title).onLast().performClick()
            settle(100)
            shot("lecteur-0")
        }
        step("menu") {
            tap("Plus")
            settle(40)
            scrolled("lecteur-menu", 2)
            onAllNodesWithText("Copier le lien").onLast().performClick()
            settle(40)
        }
        step("lyrics") {
            tap("Paroles")
            settle(260)
            shot("lecteur-paroles-0")
            tap("Traduction et romanisation")
            settle(30)
            shot("lecteur-paroles-options-0")
            onAllNodesWithText("Exporter").onLast().performClick()
            settle(30)
            shot("paroles-export-0")
            onAllNodesWithText("Annuler").onLast().performClick()
            settle(20)
            tap("Fermer les paroles")
            settle(30)
        }
        step("queue") {
            tap("File d'attente")
            settle(40)
            shot("lecteur-file-0")
            onAllNodesWithContentDescription("Plus").onLast().performClick()
            settle(30)
            onAllNodesWithText("Sélectionner plusieurs titres").onLast().performClick()
            settle(30)
            shot("lecteur-file-selection-0")
        }
    }

    private var shownPlayer: PlayerController? = null

    private fun fillLibrary(
        library: LibraryStore,
        songs: List<SongItem>,
    ) = runBlocking {
        songs.take(14).forEach(library::toggleLike)
        YouTube.search("Orelsan", SearchFilter.FILTER_ALBUM).getOrNull()?.items.orEmpty().filterIsInstance<AlbumItem>().take(5).forEach(library::toggleAlbum)
        YouTube.search("Stromae", SearchFilter.FILTER_ARTIST).getOrNull()?.items.orEmpty().filterIsInstance<ArtistItem>().take(5).forEach {
            library.toggleArtist(FollowedArtist(it.id, it.title, it.thumbnail))
        }
        YouTube.search("Chanson française", SearchFilter.FILTER_COMMUNITY_PLAYLIST).getOrNull()?.items.orEmpty().filterIsInstance<PlaylistItem>().take(5).forEach(library::togglePlaylist)
    }

    private companion object {
        const val WIDTH = 393
        const val HEIGHT = 852
        const val SAMPLE = 48
        const val STEP_MS = 50L
        const val POSITION_MS = 42_000L
        val ARTISTS = listOf("Stromae", "Les Cowboys Fringants", "Cœur de pirate", "Orelsan", "Angèle")
        const val ALBUM = "MPREb_9nqEki4ZDpp"
        const val ARTIST = "UCedvOgsKFzcK3hA5taf3KoQ"
    }
}
