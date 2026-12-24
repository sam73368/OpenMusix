/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.InternalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.Density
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
import moe.rukamori.archivetune.shared.platform.ArtworkPixelsCallback
import moe.rukamori.archivetune.shared.platform.NoPlatformServices
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.player.AudioEngine
import moe.rukamori.archivetune.shared.player.AudioEngineListener
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.player.PlayerTrack
import moe.rukamori.archivetune.shared.podcast.PodcastArea
import moe.rukamori.archivetune.shared.podcast.PodcastEpisodeRef
import moe.rukamori.archivetune.shared.podcast.PodcastLibrary
import moe.rukamori.archivetune.shared.podcast.PodcastStore
import moe.rukamori.archivetune.shared.podcast.PodcastsModel
import moe.rukamori.archivetune.shared.podcast.SearchPlace
import moe.rukamori.archivetune.shared.podcast.ShowsState
import moe.rukamori.archivetune.shared.podcast.toSongItem
import moe.rukamori.archivetune.shared.theme.AppFont
import java.awt.Image
import java.awt.image.BufferedImage
import java.io.File
import java.net.URI
import javax.imageio.ImageIO
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.time.Duration.Companion.minutes

/**
 * Draws the main screens at the size of an iPhone 15 with live YouTube Music content, so that a
 * change of look can be compared with Android's screenshots. Pictures land in build/screens.
 */
@OptIn(ExperimentalTestApi::class, InternalTestApi::class)
class ScreenPicturesTest {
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

    private val folder = File("build/screens").apply { mkdirs() }

    private val convictions =
        PodcastEpisodeRef(
            id = "ompod:https://ici.radio-canada.ca/ohdio/balados/8367/convictions/531172/societe-medias-science-pandemie-opposition?idMedia=8444334",
            title = "S1 EP1 - Comprendre les militants",
            showId = "omfeed:https://ici.radio-canada.ca/ohdio/balados/8367/convictions",
            showTitle = "Convictions",
            durationSec = 1343,
        )

    /** At the size of the sheet: a few dozen whole screens do not fit in memory. */
    private val pictures = mutableListOf<BufferedImage>()

    private fun SkikoComposeUiTest.settle(steps: Int) =
        // Drawing in software is the slow part: two steps make one frame.
        repeat((steps + 1) / 2) {
            mainClock.advanceTimeBy(2 * STEP_MS)
            Thread.sleep(2 * STEP_MS)
        }

    private fun SkikoComposeUiTest.picture(
        name: String,
        steps: Int = 80,
        go: () -> Unit = {},
    ) {
        runCatching(go).onFailure { println("screen $name: ${it.message?.lineSequence()?.firstOrNull()}") }
        settle(steps)
        val drawn = captureToImage().toAwtImage()
        val flat = BufferedImage(drawn.width, drawn.height, BufferedImage.TYPE_INT_RGB)
        flat.createGraphics().drawImage(drawn, 0, 0, null)
        ImageIO.write(flat, "png", File(folder, "${pictures.size.toString().padStart(2, '0')}-$name.png"))
        val small = BufferedImage(WIDTH - GAP, HEIGHT - GAP, BufferedImage.TYPE_INT_RGB)
        small.createGraphics().drawImage(flat.getScaledInstance(small.width, small.height, Image.SCALE_AREA_AVERAGING), 0, 0, null)
        pictures += small
    }

    private fun SkikoComposeUiTest.tapText(text: String) = onAllNodesWithText(text).onFirst().performClick()

    private fun SkikoComposeUiTest.tapTab(text: String) = onAllNodesWithText(text).onLast().performClick()

    private fun SkikoComposeUiTest.tapButton(label: String) = onAllNodesWithContentDescription(label).onLast().performClick()

    private fun writeSheet() {
        val rows = (pictures.size + COLUMNS - 1) / COLUMNS
        val sheet = BufferedImage(COLUMNS * WIDTH, rows * HEIGHT, BufferedImage.TYPE_INT_RGB)
        val canvas = sheet.createGraphics()
        pictures.forEachIndexed { index, picture ->
            canvas.drawImage(picture, index % COLUMNS * WIDTH, index / COLUMNS * HEIGHT, null)
        }
        ImageIO.write(sheet, "jpg", File(folder, "sheet.jpg"))
    }

    @Test
    fun drawsTheMainScreens() {
        AppFont.family = FontFamily(Font(File("../iosApp/iosApp/Fonts/poppins.ttf")))
        val songs =
            runBlocking {
                val album = YouTube.search("Bigflo et Oli La vie de rêve", SearchFilter.FILTER_ALBUM).getOrThrow().items.filterIsInstance<AlbumItem>().first()
                YouTube.album(album.browseId).getOrThrow().songs
            }
        val library = LibraryStore(InMemoryStorage())
        songs.take(8).forEach(library::recordPlay)
        fillLibrary(library, songs)
        val player = PlayerController(SilentEngine(), MainScope())
        SkikoComposeUiTest(WIDTH * 2, HEIGHT * 2, EmptyCoroutineContext, EmptyCoroutineContext, 15.minutes, Density(2f)).runTest {
            mainClock.autoAdvance = false
            setContent { App(player = player, platform = Platform, library = library) }
            picture("accueil", steps = 160)
            picture("reglages") { tapButton("Paramètres") }
            picture("apparence", steps = 30) { tapText("Apparence") }
            tapBack()
            picture("lecteur-audio", steps = 30) { tapText("Lecteur et audio") }
            picture("file-attente-reglages", steps = 30) { tapText("File d'attente") }
            tapBack()
            tapBack()
            picture("stockage", steps = 30) {
                onNode(hasScrollToNodeAction()).performTouchInput { swipeUp() }
                settle(20)
                tapText("Stockage")
            }
            tapBack()
            tapBack()
            picture("bibliotheque", steps = 60) { tapTab("Bibliothèque") }
            listOf("Titres", "Playlists", "Albums", "Artistes", "Favoris", "Hors ligne", "Mon top 50", "Historique").forEach { section ->
                picture("bibliotheque-$section", steps = 60) { tapText(section) }
                tapBack()
            }
            picture("bibliotheque-playlists-liste", steps = 40) {
                tapText("Playlists")
                settle(20)
                tapButton("Afficher en liste")
            }
            tapBack()
            picture("bibliotheque-intelligentes", steps = 30) { tapText("Intelligentes") }
            picture("bibliotheque-ajoutes", steps = 60) { tapText("Ajoutés ce mois-ci") }
            tapBack()
            tapBack()
            picture("bibliotheque-suite", steps = 60) { onAllNodes(hasScrollToNodeAction()).onFirst().performTouchInput { swipeUp() } }
            picture("balados", steps = 240) { tapTab("Balados") }
            picture("balados-theme", steps = 60) { onAllNodesWithText("Actualités").onFirst().performClick() }
            tapBack()
            picture("balados-recherche", steps = 160) { runOnUiThread { PodcastsModel.shared.onQueryChange("pire moment histoir") } }
            picture("balados-episodes", steps = 20) { runOnUiThread { PodcastsModel.shared.episodesChosen.value = true } }
            picture("balado-saisons", steps = 160) {
                runOnUiThread {
                    PodcastsModel.shared.episodesChosen.value = false
                    PodcastsModel.shared.themeChosen.value = null
                }
                settle(20)
                onAllNodesWithText("Les Pires Moments", substring = true).onLast().performClick()
            }
            picture("balado-saisons-suite", steps = 40) { onAllNodes(hasScrollToNodeAction()).onFirst().performTouchInput { swipeUp() } }
            tapBack()
            picture("balados-lieu", steps = 160) {
                runOnUiThread {
                    PodcastLibrary.shared.choosePlace(SearchPlace.QUEBEC)
                    PodcastsModel.shared.onQueryChange("libraire")
                }
            }
            picture("livre-audio", steps = 100) { onAllNodesWithText("Le libraire", substring = true).onFirst().performClick() }
            tapBack()
            runOnUiThread { PodcastsModel.shared.onQueryChange("convictions") }
            settle(160)
            picture("balado-histoire", steps = 100) { onAllNodesWithText("Convictions", substring = true).onFirst().performClick() }
            tapBack()
            runOnUiThread { PodcastsModel.shared.onQueryChange("") }
            picture("livres-audio", steps = 60) {
                runOnUiThread { PodcastsModel.shared.listState.requestScrollToItem(PODCAST_SHELVES) }
                settle(20)
                onAllNodesWithText("Tout voir").onLast().performClick()
            }
            tapBack()
            picture("balados-suite", steps = 40) { runOnUiThread { PodcastsModel.shared.listState.requestScrollToItem(PODCAST_SHELVES) } }
            val shows = (PodcastsModel.shared.featured.value as? ShowsState.Loaded)?.shows.orEmpty()
            println("screen podcasts: ${shows.size} shows, ${shows.take(5).map { it.title }}")
            picture("balados-canada", steps = 100) {
                runOnUiThread {
                    PodcastsModel.shared.listState.requestScrollToItem(0)
                    PodcastLibrary.shared.chooseArea(PodcastArea.CANADA)
                }
            }
            runOnUiThread { PodcastLibrary.shared.chooseArea(PodcastArea.QUEBEC) }
            picture("balados-pour-toi", steps = 160) {
                runOnUiThread {
                    shows.take(6).reversed().forEach(PodcastLibrary.shared::toggle)
                    PodcastsModel.shared.forYou.value = true
                }
            }
            picture("balados-reprendre", steps = 40) {
                runOnUiThread {
                    PodcastsModel.shared.newEpisodes.value.take(2).forEach { episode ->
                        PodcastLibrary.shared.recordPlay(episode.toSongItem())
                        PodcastStore.shared.record(episode.id, 600_000L, 1_800_000L, flush = true)
                    }
                }
            }
            picture("balados-plus-tard", steps = 40) {
                runOnUiThread { PodcastsModel.shared.newEpisodes.value.drop(2).take(2).forEach(PodcastLibrary.shared::toggleLater) }
            }
            picture("balados-menu", steps = 40) { onAllNodesWithContentDescription("Plus d'options").onFirst().performClick() }
            picture("balados-retire", steps = 40) { tapText("Retirer de « Reprendre l'écoute »") }
            picture("balados-historique", steps = 60) { runOnUiThread { PodcastsModel.shared.listState.requestScrollToItem(LAST) } }
            runOnUiThread { PodcastsModel.shared.listState.requestScrollToItem(0) }
            settle(20)
            picture("balado", steps = 100) { tapText(shows.first().title) }
            tapBack()
            picture("radio", steps = 60) { tapTab("Radio") }
            picture("recherche", steps = 60) { tapTab("Recherche") }
            picture("resultats", steps = 160) {
                onNode(hasSetTextAction()).performTextInput("Bigflo & Oli")
                onNode(hasSetTextAction()).performImeAction()
            }
            picture("artiste", steps = 160) { onAllNodesWithText("Bigflo & Oli")[1].performClick() }
            picture("album", steps = 160) { tapText("DERNIÈRE SORTIE") }
            picture("album-en-lecture", steps = 60) { runOnUiThread { player.playQueue(songs, 1, "La vie de rêve") } }
            picture("lecteur", steps = 100) { onAllNodesWithText(songs[1].title).onLast().performClick() }
            picture("paroles", steps = 160) { tapButton("Paroles") }
            picture("balado-transcription", steps = 160) { runOnUiThread { player.playQueue(listOf(convictions.toSongItem()), 0, "Convictions") } }
            runOnUiThread { player.playQueue(songs, 1, "La vie de rêve") }
            settle(20)
            picture("file", steps = 60) {
                tapButton("Fermer les paroles")
                settle(20)
                tapButton("File d'attente")
            }
            picture("file-deverrouillee", steps = 20) { tapButton("Déverrouiller la file") }
            val before = player.queue.value.map { it.id }
            val handles = onAllNodesWithContentDescription("Déplacer", useUnmergedTree = true)
            handles[1].performTouchInput { down(center) }
            repeat(DRAG_STEPS) {
                handles[1].performTouchInput { moveBy(Offset(0f, DRAG_STEP)) }
                settle(1)
            }
            picture("file-en-deplacement", steps = 4)
            handles[1].performTouchInput { up() }
            settle(10)
            writeSheet()
            val after = player.queue.value.map { it.id }
            println("screen queue move: ${before.take(6)} -> ${after.take(6)}")
            assertEquals(before.toSet(), after.toSet())
            assertNotEquals(before, after)
            assertEquals(songs[1].id, player.currentSong?.id)
        }
    }

    private fun fillLibrary(
        library: LibraryStore,
        songs: List<SongItem>,
    ) = runBlocking {
        songs.take(6).forEach(library::toggleLike)
        YouTube.search("Orelsan", SearchFilter.FILTER_ALBUM).getOrNull()?.items.orEmpty().filterIsInstance<AlbumItem>().take(5).forEach(library::toggleAlbum)
        YouTube.search("Stromae", SearchFilter.FILTER_ARTIST).getOrNull()?.items.orEmpty().filterIsInstance<ArtistItem>().take(5).forEach {
            library.toggleArtist(FollowedArtist(it.id, it.title, it.thumbnail))
        }
        YouTube.search("Chanson française", SearchFilter.FILTER_COMMUNITY_PLAYLIST).getOrNull()?.items.orEmpty().filterIsInstance<PlaylistItem>().take(5).forEach(library::togglePlaylist)
    }

    private fun SkikoComposeUiTest.tapBack() {
        runCatching { tapButton("Retour") }.onFailure { println("no back button") }
        settle(15)
    }

    private companion object {
        const val WIDTH = 393
        const val HEIGHT = 852
        const val COLUMNS = 6
        const val GAP = 8
        const val SAMPLE = 48

        /** Past the end of any list. */
        const val LAST = 500
        const val DRAG_STEPS = 12
        const val DRAG_STEP = 30f
        const val STEP_MS = 50L

        // The popular shows, under the categories.
        const val PODCAST_SHELVES = 6
        const val POSITION_MS = 42_000L
    }
}
