/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.rukamori.archivetune.shared.listentogether.ChatMessagePayload
import moe.rukamori.archivetune.shared.listentogether.CreateRoomPayload
import moe.rukamori.archivetune.shared.listentogether.ListenTogether
import moe.rukamori.archivetune.shared.listentogether.LtCodec
import moe.rukamori.archivetune.shared.listentogether.LtConnection
import moe.rukamori.archivetune.shared.listentogether.LtConnector
import moe.rukamori.archivetune.shared.listentogether.LtPlayer
import moe.rukamori.archivetune.shared.listentogether.LtRole
import moe.rukamori.archivetune.shared.listentogether.LtTypes
import moe.rukamori.archivetune.shared.listentogether.PlaybackActionPayload
import moe.rukamori.archivetune.shared.listentogether.RepliedMessage
import moe.rukamori.archivetune.shared.listentogether.TrackInfo
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ListenTogetherTest {
    private class FakeConnection : LtConnection {
        val sent = mutableListOf<String>()

        override suspend fun send(text: String) {
            sent += text
        }

        override fun close() = Unit

        fun types(): List<String> = sent.mapNotNull { LtCodec.decode(it)?.type }

        fun last(type: String) = sent.mapNotNull { LtCodec.decode(it) }.last { it.type == type }
    }

    private class FakeConnector(
        val connection: FakeConnection,
    ) : LtConnector {
        override suspend fun connect(
            url: String,
            onOpen: suspend (LtConnection) -> Unit,
            onText: suspend (String) -> Unit,
        ) {
            onOpen(connection)
            awaitCancellation()
        }
    }

    private class FakePlayer : LtPlayer {
        var queue: List<TrackInfo> = emptyList()
        var index = -1
        override var isPlaying = false
        override var isBuffering = false
        override var positionMs = 0L
        val seeks = mutableListOf<Long>()

        override val trackId: String?
            get() = queue.getOrNull(index)?.id

        override fun currentTrack(): TrackInfo? = queue.getOrNull(index)

        override fun currentQueue(): List<TrackInfo> = queue

        override fun queueTitle(): String? = "Album"

        override fun load(
            queue: List<TrackInfo>,
            index: Int,
            title: String?,
        ) {
            this.queue = queue
            this.index = index
            positionMs = 0L
            isBuffering = true
        }

        override fun play() {
            isPlaying = true
        }

        override fun pause() {
            isPlaying = false
        }

        override fun seek(positionMs: Long) {
            seeks += positionMs
            this.positionMs = positionMs
        }

        override fun next() {
            index++
        }

        override fun previous() {
            index--
        }

        override fun playNow(track: TrackInfo) {
            queue = queue + track
            index = queue.lastIndex
        }
    }

    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())
    private var clock = 1_000_000L

    @AfterTest
    fun tearDown() = scope.cancel()

    private fun track(id: String) = TrackInfo(id, "Titre $id", "Bigflo & Oli", "La cour des grands", 200_000L, "https://i.ytimg.com/$id.jpg")

    private fun session(
        player: FakePlayer,
        connection: FakeConnection,
    ) = ListenTogether(scope, player, connector = FakeConnector(connection), now = { clock })

    @Test
    fun messagesMatchAndroidFormat() {
        val text = LtCodec.encode(LtTypes.CREATE_ROOM, CreateRoomPayload.serializer(), CreateRoomPayload("Samy"))
        val obj = LtCodec.json.parseToJsonElement(text).jsonObject
        assertEquals("create_room", obj["type"]?.jsonPrimitive?.content)
        val payload = obj["payload"]!!.jsonObject
        assertEquals("Samy", payload["username"]?.jsonPrimitive?.content)
        assertEquals("0", payload["avatar_index"]?.jsonPrimitive?.content)
    }

    @Test
    fun chatEnvelopesRoundTrip() {
        val shared = track("abc")
        val wrapped = LtCodec.wrapChat("Écoute ça", RepliedMessage("Léa", "salut"), shared)
        assertTrue(wrapped.startsWith("\u200B[RPLY:"))
        val decoded = LtCodec.unwrapChat(ChatMessagePayload("u1", "Samy", wrapped))
        assertEquals("Écoute ça", decoded.message)
        assertEquals(RepliedMessage("Léa", "salut"), decoded.replyTo)
        assertEquals(shared, decoded.sharedTrack)
        assertTrue(LtCodec.isHidden("\u200B[LTA:abc]\u200B"))
    }

    @Test
    fun hostBroadcastsTrackPlayAndSeek() {
        val player = FakePlayer()
        val connection = FakeConnection()
        val lt = session(player, connection)
        player.queue = listOf(track("a"), track("b"))
        player.index = 0
        player.isPlaying = true
        player.positionMs = 5_000L
        lt.createRoom("Samy")
        assertEquals(listOf("create_room"), connection.types())
        lt.handle("""{"type":"room_created","payload":{"room_code":"ABCD12","user_id":"h","session_token":"t"}}""")
        assertEquals(LtRole.HOST, lt.role.value)
        lt.tick()
        val change = LtCodec.payload(connection.last("playback_action"), PlaybackActionPayload.serializer())!!
        assertEquals("change_track", change.action)
        assertEquals("a", change.trackInfo?.id)
        assertEquals(listOf("a", "b"), change.queue?.map { it.id })
        clock += 500
        player.positionMs += 500
        lt.tick()
        val play = LtCodec.payload(connection.last("playback_action"), PlaybackActionPayload.serializer())!!
        assertEquals("play", play.action)
        assertEquals(5_500L, play.position)
        clock += 500
        player.positionMs = 60_000L
        lt.tick()
        val seek = connection.sent.mapNotNull { LtCodec.decode(it) }.mapNotNull { LtCodec.payload(it, PlaybackActionPayload.serializer()) }
        assertTrue(seek.any { it.action == "seek" && it.position == 60_000L })
    }

    @Test
    fun guestLoadsWaitsForBufferThenPlays() {
        val player = FakePlayer()
        val connection = FakeConnection()
        val lt = session(player, connection)
        lt.joinRoom("abcd12", "Léa")
        val join = connection.last("join_room").payload!!.jsonObject
        assertEquals("ABCD12", join["room_code"]?.jsonPrimitive?.content)
        lt.handle(
            """{"type":"join_approved","payload":{"room_code":"ABCD12","user_id":"g","session_token":"t","state":{"room_code":"ABCD12","host_id":"h","users":[{"user_id":"h","username":"Samy","is_host":true}],"current_track":{"id":"a","title":"A","artist":"X","duration":200000},"is_playing":true,"position":30000,"last_update":1,"queue":[{"id":"a","title":"A","artist":"X","duration":200000},{"id":"b","title":"B","artist":"X","duration":200000}]}}}""",
        )
        assertEquals(LtRole.GUEST, lt.role.value)
        assertEquals("a", player.trackId)
        assertEquals(2, player.queue.size)
        assertTrue(!player.isPlaying)
        lt.tick()
        assertTrue("buffer_ready" !in connection.types())
        player.isBuffering = false
        lt.tick()
        assertEquals("a", connection.last("buffer_ready").payload!!.jsonObject["track_id"]?.jsonPrimitive?.content)
        clock += 1_000
        lt.handle("""{"type":"buffer_complete","payload":{"track_id":"a"}}""")
        assertTrue(player.isPlaying)
        assertEquals(31_000L, player.positionMs)
        player.positionMs = 31_500L
        lt.handle("""{"type":"sync_playback","payload":{"action":"play","position":45000}}""")
        assertEquals(45_000L, player.positionMs)
        lt.handle("""{"type":"sync_playback","payload":{"action":"pause","position":45200}}""")
        assertTrue(!player.isPlaying)
        lt.handle("""{"type":"sync_playback","payload":{"action":"change_track","track_info":{"id":"b","title":"B","artist":"X","duration":200000}}}""")
        assertEquals("b", player.trackId)
    }

    @Test
    fun chatHidesControlMessagesAndKeepsText() {
        val player = FakePlayer()
        val connection = FakeConnection()
        val lt = session(player, connection)
        lt.joinRoom("ABCD", "Léa")
        lt.handle("""{"type":"join_approved","payload":{"room_code":"ABCD","user_id":"g","session_token":"t","state":{"room_code":"ABCD","host_id":"h","users":[],"is_playing":false,"position":0,"last_update":1}}}""")
        val before = lt.chat.value.size
        lt.handle("""{"type":"chat","payload":{"user_id":"h","username":"Samy","message":"\u200B[LTA:AAAA]\u200B","timestamp":1}}""")
        assertEquals(before, lt.chat.value.size)
        lt.handle("""{"type":"chat","payload":{"user_id":"h","username":"Samy","message":"Salut","timestamp":2}}""")
        assertEquals("Salut", lt.chat.value.last().text)
        lt.handle("""{"type":"kicked","payload":{"reason":"bye"}}""")
        assertNull(lt.room.value)
        assertNotNull(lt.notice.value)
    }
}
