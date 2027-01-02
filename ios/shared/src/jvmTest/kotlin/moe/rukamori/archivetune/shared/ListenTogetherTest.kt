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
import moe.rukamori.archivetune.shared.listentogether.ChatControlEvent
import moe.rukamori.archivetune.shared.listentogether.ChatMessagePayload
import moe.rukamori.archivetune.shared.listentogether.CreateRoomPayload
import moe.rukamori.archivetune.shared.listentogether.GiphyApi
import moe.rukamori.archivetune.shared.listentogether.ListenTogether
import moe.rukamori.archivetune.shared.listentogether.LtCodec
import moe.rukamori.archivetune.shared.listentogether.LtConnection
import moe.rukamori.archivetune.shared.listentogether.LtConnector
import moe.rukamori.archivetune.shared.listentogether.LtNoticeKind
import moe.rukamori.archivetune.shared.listentogether.LtNotification
import moe.rukamori.archivetune.shared.listentogether.LtNotifications
import moe.rukamori.archivetune.shared.listentogether.LtNotifier
import moe.rukamori.archivetune.shared.listentogether.LtPlayer
import moe.rukamori.archivetune.shared.listentogether.LtProto
import moe.rukamori.archivetune.shared.listentogether.LtRole
import moe.rukamori.archivetune.shared.listentogether.LtTypes
import moe.rukamori.archivetune.shared.listentogether.PlaybackActionPayload
import moe.rukamori.archivetune.shared.listentogether.RepliedMessage
import moe.rukamori.archivetune.shared.listentogether.SharedGif
import moe.rukamori.archivetune.shared.listentogether.SuggestionReceivedPayload
import moe.rukamori.archivetune.shared.listentogether.TrackInfo
import moe.rukamori.archivetune.shared.util.Inflate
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

        var gain = 1f

        override fun queueNext(tracks: List<TrackInfo>) {
            queue = queue.take(index + 1) + tracks + queue.drop(index + 1)
        }

        override fun queueLast(tracks: List<TrackInfo>) {
            queue = queue + tracks
        }

        override fun setRoomGain(gain: Float) {
            this.gain = gain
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

        override fun playQueued(trackId: String) {
            index = queue.indexOfFirst { it.id == trackId }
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
    fun mentionsTravelWithTheMessage() {
        val wrapped = LtCodec.wrapChat("Salut @Zoé et @sam_1", null, null)
        assertTrue(wrapped.startsWith("\u200B["))
        val decoded = LtCodec.unwrapChat(ChatMessagePayload("u1", "Samy", wrapped))
        assertEquals("Salut @Zoé et @sam_1", decoded.message)
        assertEquals(null, decoded.gifUrl)
        assertEquals("Salut", LtCodec.wrapChat("Salut", null, null))
        assertTrue(LtCodec.isMentioned(decoded.message, "zoé"))
        assertEquals("Zo", LtCodec.mentionBeingTyped("Salut @Zo"))
        assertEquals(null, LtCodec.mentionBeingTyped("moi@exemple"))
        assertEquals(null, LtCodec.mentionBeingTyped("@Zoé ça va"))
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
        lt.createRoom("Samy", " Salon du soir ")
        assertEquals(listOf("create_room"), connection.types())
        lt.handle("""{"type":"room_created","payload":{"room_code":"ABCD12","user_id":"h","session_token":"t"}}""")
        assertEquals(LtRole.HOST, lt.role.value)
        assertEquals("Salon du soir", lt.roomName.value)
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

    private class FakeNotifier : LtNotifier {
        val shown = mutableListOf<LtNotification>()
        val cancelled = mutableListOf<String>()
        var foreground = false

        override fun prepare() = Unit

        override fun show(notification: LtNotification) {
            shown += notification
        }

        override fun cancel(idPrefix: String) {
            cancelled += idPrefix
        }

        override fun inForeground(): Boolean = foreground
    }

    @Test
    fun messagesNotifyUnlessTheRoomIsOnScreen() {
        val connection = FakeConnection()
        val lt = guest(connection)
        val notifier = FakeNotifier().also { lt.notifier = it }
        lt.handle("""{"type":"chat","payload":{"user_id":"h","username":"Samy","message":"Salut","timestamp":2}}""")
        assertEquals("Samy" to "Salut", notifier.shown.single().let { it.title to it.body })
        lt.handle("""{"type":"chat","payload":{"user_id":"g","username":"Léa","message":"moi","timestamp":3}}""")
        assertEquals(1, notifier.shown.size)
        notifier.foreground = true
        lt.setRoomVisible(true)
        lt.handle("""{"type":"chat","payload":{"user_id":"h","username":"Samy","message":"Encore","timestamp":4}}""")
        assertEquals(1, notifier.shown.size)
        lt.setRoomVisible(false)
        lt.updateSettings { it.copy(chatNotifications = false) }
        lt.handle("""{"type":"chat","payload":{"user_id":"h","username":"Samy","message":"Muet","timestamp":5}}""")
        assertEquals(1, notifier.shown.size)
        lt.onNotificationAction(LtNotifications.REPLY, LtNoticeKind.CHAT, "", " Bien reçu ")
        assertEquals("Bien reçu", connection.last("chat").payload!!.jsonObject["message"]?.jsonPrimitive?.content)
    }

    @Test
    fun joinRequestsAreAnsweredFromTheNotification() {
        val connection = FakeConnection()
        val lt = session(FakePlayer(), connection)
        val notifier = FakeNotifier().also { lt.notifier = it }
        lt.createRoom("Samy")
        lt.handle("""{"type":"room_created","payload":{"room_code":"ABCD12","user_id":"h","session_token":"t"}}""")
        lt.handle("""{"type":"join_request","payload":{"user_id":"g","username":"Léa"}}""")
        val notification = notifier.shown.single()
        assertEquals(LtNoticeKind.JOIN, notification.kind)
        lt.onNotificationAction(LtNotifications.APPROVE, notification.kind, notification.target, null)
        assertEquals("g", connection.last("approve_join").payload!!.jsonObject["user_id"]?.jsonPrimitive?.content)
        assertTrue(lt.joinRequests.value.isEmpty())
        assertTrue(LtNotifications.joinId("g") in notifier.cancelled)
    }

    private fun guest(
        connection: FakeConnection,
        name: String = "Léa",
    ): ListenTogether {
        val lt = session(FakePlayer(), connection)
        lt.joinRoom("ABCD", name)
        lt.handle("""{"type":"join_approved","payload":{"room_code":"ABCD","user_id":"g","session_token":"t","state":{"room_code":"ABCD","host_id":"h","users":[],"is_playing":false,"position":0,"last_update":1}}}""")
        return lt
    }

    private fun chat(
        user: String,
        name: String,
        message: String,
        at: Long,
    ) = LtCodec.encode(LtTypes.CHAT, ChatMessagePayload.serializer(), ChatMessagePayload(user, name, message, at))

    @Test
    fun reactionsPinsEditsAndDeletesFollowAndroidRules() {
        val connection = FakeConnection()
        val lt = guest(connection)
        lt.handle(chat("h", "Samy", "Salut", 10L))
        lt.handle(chat("g", "Léa", "Allo", 11L))
        lt.toggleReaction(lt.chat.value.first { it.timestamp == 10L }, "🔥")
        assertEquals(listOf("Léa"), lt.chat.value.first { it.timestamp == 10L }.reactions["🔥"])
        val sent = connection.last("chat").payload!!.jsonObject["message"]!!.jsonPrimitive.content
        assertEquals("react", LtCodec.controlOf(sent)?.action)
        lt.toggleReaction(lt.chat.value.first { it.timestamp == 10L }, "🔥")
        assertTrue(lt.chat.value.first { it.timestamp == 10L }.reactions.isEmpty())
        lt.handle(chat("h", "Samy", LtCodec.control(ChatControlEvent("pin", 11L, "g")), 12L))
        assertTrue(lt.chat.value.first { it.timestamp == 11L }.pinned)
        lt.handle(chat("x", "Intrus", LtCodec.control(ChatControlEvent("edit", 10L, "h", text = "Faux")), 13L))
        assertEquals("Salut", lt.chat.value.first { it.timestamp == 10L }.text)
        lt.handle(chat("x", "Intrus", LtCodec.control(ChatControlEvent("delete", 10L, "h")), 14L))
        assertTrue(!lt.chat.value.first { it.timestamp == 10L }.deleted)
        lt.handle(chat("h", "Samy", LtCodec.control(ChatControlEvent("delete", 11L, "g")), 15L))
        assertTrue(lt.chat.value.first { it.timestamp == 11L }.deleted)
    }

    @Test
    fun eachPersonHasTheirOwnVolume() {
        val player = FakePlayer()
        val connection = FakeConnection()
        val lt = session(player, connection)
        lt.joinRoom("ABCD", "Léa")
        lt.handle("""{"type":"join_approved","payload":{"room_code":"ABCD","user_id":"g","session_token":"t","state":{"room_code":"ABCD","host_id":"h","users":[],"is_playing":false,"position":0,"last_update":1}}}""")

        fun lastControl() = LtCodec.controlOf(connection.last("chat").payload!!.jsonObject["message"]!!.jsonPrimitive.content)!!
        assertEquals(1f, lastControl().volume)

        lt.handle(chat("h", "Samy", LtCodec.control(ChatControlEvent("set_volume", targetUserId = "g", volume = 0.5f)), 1L))
        assertEquals(0.5f, lt.myVolume.value)
        assertEquals(0.25f, player.gain)
        assertEquals("volume", lastControl().action)
        assertEquals(0.5f, lastControl().volume)

        lt.handle(chat("x", "Intrus", LtCodec.control(ChatControlEvent("set_volume", targetUserId = "g", volume = 1f)), 2L))
        lt.handle(chat("h", "Samy", LtCodec.control(ChatControlEvent("set_volume", targetUserId = "x", volume = 0f)), 3L))
        lt.handle(chat("h", "Samy", LtCodec.control(ChatControlEvent("volume", volume = 0.1f)), 4L))
        assertEquals(0.5f, lt.myVolume.value)
        assertEquals(0.1f, lt.memberVolumes.value["h"])

        lt.setMemberVolume("h", 0f)
        assertEquals("volume", lastControl().action)
        assertEquals(0.1f, lt.memberVolumes.value["h"])

        lt.leaveRoom()
        assertEquals(1f, player.gain)
        assertEquals(1f, lt.myVolume.value)
    }

    private fun controls(connection: FakeConnection) =
        connection.sent.mapNotNull { LtCodec.decode(it) }.filter { it.type == "chat" }
            .mapNotNull { LtCodec.controlOf(it.payload!!.jsonObject["message"]!!.jsonPrimitive.content) }

    @Test
    fun aSongOfTheAlbumPickedByAGuestIsNotAddedTwice() {
        val player = FakePlayer()
        val host = session(player, FakeConnection())
        host.createRoom("Samy")
        host.handle("""{"type":"room_created","payload":{"room_code":"ABCD","user_id":"h","session_token":"t"}}""")
        val album = listOf(track("a"), track("b"), track("c"))
        player.load(album, 0, "Album")

        fun suggest(track: TrackInfo) =
            host.handle(LtCodec.encode(LtTypes.SUGGESTION_RECEIVED, SuggestionReceivedPayload.serializer(), SuggestionReceivedPayload("s", "g", "Maman", track)))

        suggest(track("c"))
        assertEquals(album, player.queue)
        assertEquals("c", player.trackId)
        suggest(track("b").copy(id = "b-clean"))
        suggest(track("b"))
        assertEquals(album, player.queue)
        assertEquals("b", player.trackId)
        suggest(track("z"))
        assertEquals(4, player.queue.size)
        assertEquals("z", player.trackId)
    }

    @Test
    fun coHostControlsTheHostPlayerUntilRemoved() {
        // Two real sessions: what one sends is handed to the other, as the server does.
        val hostPlayer = FakePlayer()
        val hostLine = FakeConnection()
        val host = session(hostPlayer, hostLine)
        host.createRoom("Samy")
        host.handle("""{"type":"room_created","payload":{"room_code":"ABCD","user_id":"h","session_token":"t"}}""")
        host.handle("""{"type":"user_joined","payload":{"user_id":"g","username":"Léa"}}""")
        val guestPlayer = FakePlayer()
        val guestLine = FakeConnection()
        val guest = session(guestPlayer, guestLine)
        guest.joinRoom("ABCD", "Léa")
        guest.handle("""{"type":"join_approved","payload":{"room_code":"ABCD","user_id":"g","session_token":"t","state":{"room_code":"ABCD","host_id":"h","users":[],"is_playing":false,"position":0,"last_update":1}}}""")

        fun tellGuest() = guest.handle(chat("h", "Samy", LtCodec.control(controls(hostLine).last { it.action == "co_hosts" }), 1L))

        fun lastCommand() = controls(guestLine).last { it.action == "host_command" }

        fun tellHost() = host.handle(chat("g", "Léa", LtCodec.control(lastCommand()), 2L))

        fun tick() {
            clock += 500L
            if (guestPlayer.isPlaying) guestPlayer.positionMs += 500L
            guest.tick()
        }

        val queue = listOf(track("a"), track("b"), track("c"))
        hostPlayer.load(queue, 0, "Album")
        hostPlayer.isBuffering = false
        hostPlayer.play()
        guest.handle(LtCodec.encode(LtTypes.SYNC_PLAYBACK, PlaybackActionPayload.serializer(), PlaybackActionPayload("change_track", trackInfo = track("a"), queue = queue)))
        guestPlayer.isBuffering = false
        guest.handle("""{"type":"buffer_complete","payload":{"track_id":"a"}}""")
        guest.handle(LtCodec.encode(LtTypes.SYNC_PLAYBACK, PlaybackActionPayload.serializer(), PlaybackActionPayload("play", position = 0L)))
        assertTrue(guestPlayer.isPlaying)
        repeat(4) { tick() }

        // An ordinary guest commands nothing.
        guestPlayer.pause()
        repeat(2) { tick() }
        assertTrue(controls(guestLine).none { it.action == "host_command" })
        host.handle(chat("g", "Léa", LtCodec.control(ChatControlEvent("host_command", text = "pause")), 3L))
        assertTrue(hostPlayer.isPlaying)
        guestPlayer.play()

        host.setCoHost("g", true)
        tellGuest()
        assertTrue(guest.isCoHost)
        repeat(2) { tick() }
        assertTrue(controls(guestLine).none { it.action == "host_command" })

        guestPlayer.pause()
        tick()
        assertEquals("pause", lastCommand().text)
        tellHost()
        assertTrue(!hostPlayer.isPlaying)
        guest.handle(LtCodec.encode(LtTypes.SYNC_PLAYBACK, PlaybackActionPayload.serializer(), PlaybackActionPayload("pause", position = guestPlayer.positionMs)))
        repeat(2) { tick() }

        guestPlayer.index = 2
        guestPlayer.positionMs = 0L
        tick()
        assertEquals("track", lastCommand().text)
        tellHost()
        assertEquals("c", hostPlayer.trackId)
        assertTrue(hostPlayer.isPlaying)

        host.setCoHost("g", false)
        tellGuest()
        assertTrue(!guest.isCoHost)
        host.handle(chat("g", "Léa", LtCodec.control(ChatControlEvent("host_command", text = "pause")), 4L))
        assertTrue(hostPlayer.isPlaying)
    }

    @Test
    fun typingExpiresAndGifRoundTrips() {
        val connection = FakeConnection()
        val lt = guest(connection)
        lt.handle(chat("h", "Samy", LtCodec.control(ChatControlEvent("typing")), 1L))
        assertEquals(listOf("Samy"), lt.typing.value.map { it.username })
        clock += 5_000L
        lt.tick()
        assertTrue(lt.typing.value.isEmpty())
        lt.sendGif(SharedGif("https://media.giphy.com/a.gif", 200, 100), "haha")
        val sent = connection.last("chat").payload!!.jsonObject["message"]!!.jsonPrimitive.content
        lt.handle(chat("g", "Léa", sent, 2L))
        val entry = lt.chat.value.last()
        assertEquals("https://media.giphy.com/a.gif", entry.gifUrl)
        assertEquals(200, entry.gifWidth)
        assertEquals("haha", entry.text)
        lt.handle(chat("h", "Samy", LtCodec.avatar("AQID"), 3L))
        assertEquals(listOf<Byte>(1, 2, 3), lt.avatars.value["h"]?.toList())
    }

    @Test
    fun protobufMatchesTheAndroidWireFormat() {
        val create = LtProto.encode(LtCodec.encode(LtTypes.CREATE_ROOM, CreateRoomPayload.serializer(), CreateRoomPayload("Samy")))!!
        val expected = byteArrayOf(0x0a, 11) + "create_room".encodeToByteArray() + byteArrayOf(0x12, 6, 0x0a, 4) + "Samy".encodeToByteArray()
        assertEquals(expected.toList(), create.toList())
        assertNull(LtProto.encode(LtCodec.encode(LtTypes.CHAT)))
        val action = PlaybackActionPayload("play", position = 300_000L, queue = listOf(track("a"), track("b")), volume = 0.5f)
        val decoded = LtCodec.decode(LtProto.decode(LtProto.encode(LtCodec.encode(LtTypes.PLAYBACK_ACTION, PlaybackActionPayload.serializer(), action))!!)!!)!!
        assertEquals(action, LtCodec.payload(decoded, PlaybackActionPayload.serializer()))
    }

    @Test
    fun compressedProtobufIsRead() {
        val body = byteArrayOf(0x0a, 100) + ByteArray(100) { 'A'.code.toByte() } + byteArrayOf(0x12, 1, 'g'.code.toByte(), 0x1a, 1, 't'.code.toByte())
        val zipped = java.io.ByteArrayOutputStream().also { out -> java.util.zip.GZIPOutputStream(out).use { it.write(body) } }.toByteArray()
        val envelope = byteArrayOf(0x0a, 13) + "join_approved".encodeToByteArray() + byteArrayOf(0x12, zipped.size.toByte()) + zipped + byteArrayOf(0x18, 1)
        assertTrue(zipped.size < 128)
        val message = LtCodec.decode(LtProto.decode(envelope)!!)!!
        assertEquals("A".repeat(100), message.payload!!.jsonObject["room_code"]?.jsonPrimitive?.content)
        assertNull(LtProto.decode(byteArrayOf(0x0a, 50, 1)))
    }

    @Test
    fun inflateReadsWhatTheJvmCompresses() {
        val random = kotlin.random.Random(7)
        val samples = listOf(ByteArray(5_000) { random.nextInt().toByte() }, ByteArray(60_000) { ('a'.code + random.nextInt(6)).toByte() }, "Bigflo & Oli ".repeat(3_000).encodeToByteArray())
        samples.forEach { sample ->
            val zipped = java.io.ByteArrayOutputStream().also { out -> java.util.zip.GZIPOutputStream(out).use { it.write(sample) } }.toByteArray()
            assertTrue(sample.contentEquals(Inflate.gunzip(zipped, 1_000_000)!!))
            assertNull(Inflate.gunzip(zipped, 100))
        }
    }

    @Test
    fun giphyAnswerIsParsed() {
        val body = """{"data":[{"id":"1","title":"Chat","images":{"fixed_height":{"url":"https://g/1.gif","width":"300","height":"200"},"fixed_height_still":{"url":"https://g/1s.gif"}}},{"id":"2","images":{}}],"pagination":{"total_count":50,"count":2,"offset":0}}"""
        val page = GiphyApi.parse(body, 0)
        assertEquals(SharedGif("https://g/1.gif", 300, 200), page.items.single().shared)
        assertEquals("https://g/1s.gif", page.items.single().preview)
        assertEquals(2, page.nextOffset)
    }
}
