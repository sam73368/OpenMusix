/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.InternalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import moe.rukamori.archivetune.shared.listentogether.ChatControlEvent
import moe.rukamori.archivetune.shared.listentogether.ChatMessagePayload
import moe.rukamori.archivetune.shared.listentogether.ListenTogether
import moe.rukamori.archivetune.shared.listentogether.LtCodec
import moe.rukamori.archivetune.shared.listentogether.LtConnection
import moe.rukamori.archivetune.shared.listentogether.LtConnector
import moe.rukamori.archivetune.shared.listentogether.LtPlayer
import moe.rukamori.archivetune.shared.listentogether.LtTypes
import moe.rukamori.archivetune.shared.listentogether.TrackInfo
import moe.rukamori.archivetune.shared.platform.NoPlatformServices
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.screens.ListenTogetherScreen
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The host silences their own phone while the music goes on in the other person's car. */
@OptIn(ExperimentalTestApi::class, InternalTestApi::class)
class ListenTogetherVolumeScreenTest {
    private class Speaker : LtPlayer {
        var gain = 1f
        var paused = false
        override val trackId: String? = null
        override val isPlaying = true
        override val isBuffering = false
        override val positionMs = 0L

        override fun currentTrack(): TrackInfo? = null

        override fun currentQueue(): List<TrackInfo> = emptyList()

        override fun queueTitle(): String? = null

        override fun load(
            queue: List<TrackInfo>,
            index: Int,
            title: String?,
        ) = Unit

        override fun play() = Unit

        override fun pause() {
            paused = true
        }

        override fun seek(positionMs: Long) = Unit

        override fun queueNext(tracks: List<TrackInfo>) = Unit

        override fun queueLast(tracks: List<TrackInfo>) = Unit

        override fun setRoomGain(gain: Float) {
            this.gain = gain
        }

        override fun next() = Unit

        override fun previous() = Unit

        override fun playNow(track: TrackInfo) = Unit

        override fun playQueued(trackId: String) = Unit
    }

    private object Silent : LtConnector {
        override suspend fun connect(
            url: String,
            onOpen: suspend (LtConnection) -> Unit,
            onText: suspend (String) -> Unit,
        ) = awaitCancellation()
    }

    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())

    @AfterTest
    fun tearDown() {
        ListenTogether.shared = null
        scope.cancel()
    }

    @Test
    fun hostMutesOnlyTheirOwnPhone() {
        val speaker = Speaker()
        val session = ListenTogether(scope, speaker, connector = Silent)
        session.updateSettings { it.copy(username = "Samy") }
        session.handle("""{"type":"room_created","payload":{"room_code":"K7QX","user_id":"h","session_token":"t"}}""")
        session.handle("""{"type":"user_joined","payload":{"user_id":"m","username":"Maman"}}""")
        val report = LtCodec.control(ChatControlEvent(ChatControlEvent.VOLUME, volume = 1f))
        session.handle(LtCodec.encode(LtTypes.CHAT, ChatMessagePayload.serializer(), ChatMessagePayload("m", "Maman", report, 1L)))
        ListenTogether.shared = session

        SkikoComposeUiTest(393 * 2, 852 * 2, density = Density(2f)).runTest {
            setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Surface { ListenTogetherScreen(Navigator(), NoPlatformServices, PaddingValues()) }
                }
            }
            onNodeWithContentDescription("Gérer Maman").performClick()
            onNodeWithText("Nommer co-hôte").performClick()
            waitForIdle()
            assertEquals(setOf("m"), session.coHostIds.value)
            onNodeWithContentDescription("Couper le son de Samy (toi)").performClick()
            waitForIdle()
            assertEquals(0f, speaker.gain)
            assertEquals(false, speaker.paused)
            assertEquals(1f, session.memberVolumes.value["m"])
            onNodeWithContentDescription("Remettre le son de Samy (toi)").assertExists()

            val folder = File("build/screens").apply { mkdirs() }
            ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File(folder, "ecoute-partagee-volumes.png"))
        }
    }
}
